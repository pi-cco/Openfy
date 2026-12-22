package com.openfy.app.data.importer

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Fetches public Spotify playlists without user login using:
 * 1. Embed page (__NEXT_DATA__) as reliable baseline & status verification
 * 2. Pathfinder v2 GraphQL (fetchPlaylistContents) paginated up to 2,000 tracks with 250ms pacing
 *    and automatic persisted-query hash healing from Spotify's web-player JS bundle
 * 3. oEmbed metadata enrichment fallback
 * 4. Graceful fallback to Embed's 100 tracks with partialImportNote when Pathfinder is unavailable
 */
class ExternalPlaylistImporter(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    private val queryHashRef = AtomicReference(DEFAULT_FETCH_PLAYLIST_CONTENTS_HASH)

    suspend fun fetchPlaylist(
        rawInput: String,
        onProgress: (String) -> Unit = {}
    ): PlaylistFetchResult = withContext(Dispatchers.IO) {
        val parsed = when (val initial = ExternalPlaylistUrlParser.parse(rawInput)) {
            is ExternalPlaylistUrlParseResult.Playlist -> initial
            is ExternalPlaylistUrlParseResult.ShortLink -> {
                onProgress("Resolving Spotify short link...")
                when (val resolved = resolveShortLink(initial.url)) {
                    is ExternalPlaylistUrlParseResult.Playlist -> resolved
                    is ExternalPlaylistUrlParseResult.Error -> return@withContext PlaylistFetchResult.Failure(resolved.error)
                    else -> return@withContext PlaylistFetchResult.Failure(
                        ImportError.InvalidUrl("Could not resolve Spotify short link to a playlist.")
                    )
                }
            }
            is ExternalPlaylistUrlParseResult.Error -> return@withContext PlaylistFetchResult.Failure(initial.error)
            ExternalPlaylistUrlParseResult.NotExternalPlaylist -> return@withContext PlaylistFetchResult.Failure(
                ImportError.InvalidUrl("Not a Spotify playlist link.")
            )
        }

        val playlistId = parsed.playlistId
        onProgress("Loading Spotify playlist...")

        // Step 1: Fetch embed page for status validation + baseline tracks + optional anonymous token
        val embedAttempt = fetchEmbed(playlistId)
        var embedPlaylist: ImportedPlaylist? = null
        var embedAccessToken: String? = null
        var embedError: ImportError? = null

        when (embedAttempt) {
            is EmbedAttempt.Success -> {
                embedPlaylist = embedAttempt.playlist
                embedAccessToken = embedAttempt.accessToken
            }
            is EmbedAttempt.Failure -> {
                if (embedAttempt.error is ImportError.NotFound ||
                    embedAttempt.error is ImportError.PrivatePlaylist ||
                    embedAttempt.error is ImportError.UnsupportedUrlType ||
                    embedAttempt.error is ImportError.RateLimited
                ) {
                    return@withContext PlaylistFetchResult.Failure(embedAttempt.error)
                }
                embedError = embedAttempt.error
            }
        }

        // Step 2: Try Pathfinder v2 for complete track metadata and >100 track pagination
        val pathfinderPlaylist = try {
            fetchViaPathfinder(
                playlistId = playlistId,
                initialToken = embedAccessToken,
                baseline = embedPlaylist,
                onProgress = onProgress
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Pathfinder fetch fell back for $playlistId: ${e.message}")
            null
        }

        val chosen = pathfinderPlaylist ?: embedPlaylist
        if (chosen == null) {
            return@withContext PlaylistFetchResult.Failure(
                embedError ?: ImportError.NetworkError()
            )
        }

        // Step 3: Enrich title/artwork via oEmbed if missing
        var enriched = chosen
        if (enriched.artworkUrl.isNullOrBlank() || enriched.name == "Spotify Playlist") {
            val oembed = try {
                fetchOEmbed(playlistId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (oembed != null) {
                enriched = enriched.copy(
                    name = if (enriched.name == "Spotify Playlist") oembed.title else enriched.name,
                    artworkUrl = enriched.artworkUrl ?: oembed.thumbnailUrl
                )
            }
        }

        // Step 4: Attach partial import notice if we fell back to Embed's 100-track cap
        if (pathfinderPlaylist == null &&
            enriched.partialImportNote == null &&
            enriched.tracks.size >= EMBED_TRACK_CAP
        ) {
            enriched = enriched.copy(
                partialImportNote = "Imported first ${enriched.tracks.size} tracks via Spotify preview. " +
                    "For playlists over 100 tracks, import a Spotify export file."
            )
        }

        PlaylistFetchResult.Success(enriched)
    }

    private suspend fun resolveShortLink(shortUrl: String): ExternalPlaylistUrlParseResult {
        return try {
            val request = Request.Builder()
                .url(shortUrl)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            httpClient.executeCancellable(request) { response ->
                val finalUrl = response.request.url.toString()
                val direct = ExternalPlaylistUrlParser.parse(finalUrl)
                if (direct !is ExternalPlaylistUrlParseResult.NotExternalPlaylist && direct !is ExternalPlaylistUrlParseResult.ShortLink) {
                    direct
                } else {
                    val body = response.body?.string().orEmpty()
                    val canonical = Regex("""https://open\.spotify\.com/(?:intl-[a-z-]+/)?(?:playlist|track|album|artist|episode|show)/[A-Za-z0-9]+""")
                        .find(body)
                        ?.value
                    if (canonical != null) ExternalPlaylistUrlParser.parse(canonical) else ExternalPlaylistUrlParseResult.NotExternalPlaylist
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            ExternalPlaylistUrlParseResult.Error(ImportError.NetworkError("Could not resolve Spotify short link."))
        } catch (_: Exception) {
            ExternalPlaylistUrlParseResult.Error(ImportError.InvalidUrl("Could not resolve Spotify short link."))
        }
    }

    private sealed class EmbedAttempt {
        data class Success(val playlist: ImportedPlaylist, val accessToken: String?) : EmbedAttempt()
        data class Failure(val error: ImportError) : EmbedAttempt()
    }

    private suspend fun fetchEmbed(playlistId: String): EmbedAttempt {
        val request = Request.Builder()
            .url("https://open.spotify.com/embed/playlist/$playlistId")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "en-US,en;q=0.9")
            .get()
            .build()

        return try {
            httpClient.executeCancellable(request) { response ->
                val code = response.code
                val body = response.body?.string().orEmpty()
                when (code) {
                    404 -> EmbedAttempt.Failure(ImportError.NotFound("Spotify playlist not found or is private."))
                    401, 403 -> EmbedAttempt.Failure(ImportError.PrivatePlaylist())
                    429 -> EmbedAttempt.Failure(ImportError.RateLimited())
                    in 200..299 -> {
                        val token = ExternalPlaylistParser.extractAnonymousTokenFromHtml(body)
                        when (val parsed = ExternalPlaylistParser.parseEmbedHtml(body, playlistId)) {
                            is PlaylistFetchResult.Success -> EmbedAttempt.Success(parsed.playlist, token)
                            is PlaylistFetchResult.Failure -> EmbedAttempt.Failure(parsed.error)
                        }
                    }
                    else -> EmbedAttempt.Failure(
                        ImportError.NetworkError("Spotify returned HTTP $code while loading playlist.")
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            EmbedAttempt.Failure(ImportError.NetworkError())
        } catch (_: Exception) {
            EmbedAttempt.Failure(ImportError.ParseError())
        }
    }

    private suspend fun fetchViaPathfinder(
        playlistId: String,
        initialToken: String?,
        baseline: ImportedPlaylist?,
        onProgress: (String) -> Unit
    ): ImportedPlaylist? {
        val token = initialToken ?: fetchAnonymousToken() ?: return null
        val allTracks = ArrayList<ImportedTrack>()
        var offset = 0
        var totalCount = Int.MAX_VALUE
        var playlistName = baseline?.name
        var description = baseline?.description
        var ownerName = baseline?.ownerName
        var artworkUrl = baseline?.artworkUrl
        var hashHealed = false

        while (allTracks.size < MAX_TRACKS && offset < totalCount) {
            currentCoroutineContext().ensureActive()
            if (offset > 0) {
                delay(PAGE_PACING_MS)
            }

            val currentHash = queryHashRef.get()
            val result = executePathfinderPage(
                playlistId = playlistId,
                offset = offset,
                limit = PAGE_SIZE,
                accessToken = token,
                sha256Hash = currentHash
            )

            when (result) {
                is ExternalPathfinderParseResult.PersistedQueryMismatch -> {
                    if (hashHealed) return null
                    hashHealed = true
                    val updatedHash = healQueryHash(playlistId) ?: return null
                    queryHashRef.set(updatedHash)
                    continue
                }
                is ExternalPathfinderParseResult.NotFound,
                is ExternalPathfinderParseResult.Error -> {
                    return if (allTracks.isNotEmpty()) {
                        buildPathfinderPlaylist(
                            playlistId = playlistId,
                            name = playlistName,
                            description = description,
                            ownerName = ownerName,
                            artworkUrl = artworkUrl,
                            tracks = allTracks,
                            totalCount = totalCount
                        )
                    } else {
                        null
                    }
                }
                is ExternalPathfinderParseResult.Success -> {
                    val page = result.page
                    if (playlistName.isNullOrBlank() || playlistName == "Spotify Playlist") {
                        playlistName = page.playlistName ?: playlistName
                    }
                    if (description.isNullOrBlank()) description = page.description
                    if (ownerName.isNullOrBlank()) ownerName = page.ownerName
                    if (artworkUrl.isNullOrBlank()) artworkUrl = page.artworkUrl
                    if (page.totalCount > 0) totalCount = page.totalCount

                    if (page.tracks.isEmpty()) break
                    val remaining = MAX_TRACKS - allTracks.size
                    allTracks.addAll(page.tracks.take(remaining))
                    offset += PAGE_SIZE

                    val target = minOf(totalCount, MAX_TRACKS)
                    if (target > PAGE_SIZE) {
                        onProgress("Loading Spotify tracks (${allTracks.size}/$target)...")
                    }
                    if (page.tracks.size < PAGE_SIZE && totalCount == Int.MAX_VALUE) break
                }
            }
        }

        if (allTracks.isEmpty()) return null
        return buildPathfinderPlaylist(
            playlistId = playlistId,
            name = playlistName,
            description = description,
            ownerName = ownerName,
            artworkUrl = artworkUrl,
            tracks = allTracks,
            totalCount = totalCount
        )
    }

    private fun buildPathfinderPlaylist(
        playlistId: String,
        name: String?,
        description: String?,
        ownerName: String?,
        artworkUrl: String?,
        tracks: List<ImportedTrack>,
        totalCount: Int
    ): ImportedPlaylist {
        val knownTotal = totalCount.takeIf { it in 1 until Int.MAX_VALUE }
        val note = if (knownTotal != null && knownTotal > MAX_TRACKS && tracks.size >= MAX_TRACKS) {
            "Imported the first $MAX_TRACKS of $knownTotal tracks."
        } else {
            null
        }
        return ImportedPlaylist(
            externalId = playlistId,
            source = ImportSource.EXTERNAL_PLAYLIST,
            name = name?.takeIf { it.isNotBlank() } ?: "Spotify Playlist",
            description = description,
            ownerName = ownerName,
            artworkUrl = artworkUrl,
            sourceUrl = "https://open.spotify.com/playlist/$playlistId",
            tracks = tracks,
            totalExpectedTracks = knownTotal,
            partialImportNote = note
        )
    }

    private suspend fun executePathfinderPage(
        playlistId: String,
        offset: Int,
        limit: Int,
        accessToken: String,
        sha256Hash: String
    ): ExternalPathfinderParseResult {
        val variables = JSONObject()
            .put("uri", "spotify:playlist:$playlistId")
            .put("offset", offset)
            .put("limit", limit)
            .toString()
        val extensions = JSONObject()
            .put(
                "persistedQuery",
                JSONObject()
                    .put("version", 1)
                    .put("sha256Hash", sha256Hash)
            )
            .toString()

        val url = PATHFINDER_URL.toHttpUrl().newBuilder()
            .addQueryParameter("operationName", OPERATION_NAME)
            .addQueryParameter("variables", variables)
            .addQueryParameter("extensions", extensions)
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .header("Accept", "application/json")
            .header("App-Platform", "WebPlayer")
            .header("Spotify-App-Version", "1.2.46.25.g7f189073")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        return httpClient.executeCancellable(request) { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                return@executeCancellable ExternalPathfinderParseResult.Error("HTTP ${response.code}")
            }
            val json = runCatching { JSONObject(body) }.getOrNull()
                ?: return@executeCancellable ExternalPathfinderParseResult.Error("Invalid JSON")
            ExternalPlaylistParser.parsePathfinderResponse(json)
        }
    }

    private suspend fun fetchAnonymousToken(): String? {
        val request = Request.Builder()
            .url("https://open.spotify.com/get_access_token?reason=transport&productType=embed")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        return try {
            httpClient.executeCancellable(request) { response ->
                if (!response.isSuccessful) return@executeCancellable null
                val body = response.body?.string().orEmpty()
                val json = runCatching { JSONObject(body) }.getOrNull() ?: return@executeCancellable null
                json.optString("accessToken").trim().takeIf { it.isNotEmpty() && it != "null" }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun healQueryHash(playlistId: String): String? {
        val pageRequest = Request.Builder()
            .url("https://open.spotify.com/playlist/$playlistId")
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        val bundleUrls = try {
            httpClient.executeCancellable(pageRequest) { response ->
                if (!response.isSuccessful) return@executeCancellable emptyList()
                ExternalPlaylistParser.extractWebPlayerBundleUrls(response.body?.string().orEmpty())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

        for (bundleUrl in bundleUrls.take(3)) {
            currentCoroutineContext().ensureActive()
            val bundleRequest = Request.Builder()
                .url(bundleUrl)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()
            val foundHash = try {
                httpClient.executeCancellable(bundleRequest) { response ->
                    if (!response.isSuccessful) return@executeCancellable null
                    ExternalPlaylistParser.extractQueryHashFromBundle(
                        response.body?.string().orEmpty(),
                        OPERATION_NAME
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (!foundHash.isNullOrBlank()) return foundHash
        }
        return null
    }

    private suspend fun fetchOEmbed(playlistId: String): ExternalOEmbedMetadata? {
        val url = "https://open.spotify.com/oembed".toHttpUrl().newBuilder()
            .addQueryParameter("url", "https://open.spotify.com/playlist/$playlistId")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        return httpClient.executeCancellable(request) { response ->
            if (!response.isSuccessful) return@executeCancellable null
            val json = runCatching { JSONObject(response.body?.string().orEmpty()) }.getOrNull()
                ?: return@executeCancellable null
            ExternalPlaylistParser.parseOEmbed(json)
        }
    }

    companion object {
        private const val TAG = "ExternalPlaylistImporter"
        private const val PATHFINDER_URL = "https://api-partner.spotify.com/pathfinder/v2/query"
        private const val OPERATION_NAME = "fetchPlaylistContents"
        private const val DEFAULT_FETCH_PLAYLIST_CONTENTS_HASH =
            "346811f856fb0b7e4f6589f2c9043389b26a9941d0f13c21b0525c07047f75d2"
        private const val PAGE_SIZE = 100
        private const val MAX_TRACKS = 2_000
        private const val PAGE_PACING_MS = 250L
        private const val EMBED_TRACK_CAP = 100
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }
}
