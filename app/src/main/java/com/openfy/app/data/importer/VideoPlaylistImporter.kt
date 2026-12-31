package com.openfy.app.data.importer

import android.util.Log
import com.openfy.app.data.search.InnertubeContinuationPage
import com.openfy.app.data.search.InnertubeContinuationPagination
import com.openfy.app.data.search.NewPipeDownloader
import com.openfy.app.data.model.Track
import com.openfy.app.data.search.SourceCredits
import com.openfy.app.data.search.TrackTitleParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Fetches YouTube and YouTube Music playlists via InnerTube WEB_REMIX browse (scoped strictly to
 * `musicPlaylistShelfRenderer` with continuations via `InnertubeContinuationPagination`), with
 * fallback to NewPipeExtractor `PlaylistInfo`.
 */
class VideoPlaylistImporter(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    suspend fun fetchPlaylist(
        rawInput: String,
        onProgress: (String) -> Unit = {}
    ): PlaylistFetchResult = withContext(Dispatchers.IO) {
        val parsed = when (val result = VideoPlaylistUrlParser.parse(rawInput)) {
            is YouTubeUrlParseResult.Playlist -> result
            is YouTubeUrlParseResult.Error -> return@withContext PlaylistFetchResult.Failure(result.error)
            YouTubeUrlParseResult.NotVideoPlaylist -> return@withContext PlaylistFetchResult.Failure(
                ImportError.InvalidUrl("Not a YouTube or YouTube Music playlist link.")
            )
        }

        onProgress("Loading ${parsed.source.label} playlist...")

        // Primary: InnerTube WEB_REMIX browse + continuations
        val innertubeResult = try {
            fetchViaInnertube(parsed, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "InnerTube playlist fetch failed for ${parsed.playlistId}: ${e.message}")
            PlaylistFetchResult.Failure(ImportError.NetworkError())
        }

        if (innertubeResult is PlaylistFetchResult.Success) {
            return@withContext innertubeResult
        }
        val primaryError = (innertubeResult as PlaylistFetchResult.Failure).error
        if (primaryError is ImportError.PrivatePlaylist) {
            return@withContext innertubeResult
        }

        // Fallback: NewPipeExtractor PlaylistInfo
        onProgress("Trying fallback YouTube loader...")
        val fallbackResult = try {
            fetchViaNewPipe(parsed, onProgress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "NewPipe playlist fallback failed for ${parsed.playlistId}: ${e.message}")
            mapFallbackError(e, primaryError)
        }

        fallbackResult
    }

    private suspend fun fetchViaInnertube(
        parsed: YouTubeUrlParseResult.Playlist,
        onProgress: (String) -> Unit
    ): PlaylistFetchResult {
        val initialRoot = postBrowse(browseId = parsed.browseId, continuation = null)
            ?: return PlaylistFetchResult.Failure(ImportError.NetworkError())

        val initialPage = when (val initial = VideoPlaylistParser.parseInitialPage(initialRoot, parsed.playlistId, parsed.source)) {
            is VideoInitialParseResult.Success -> initial.page
            is VideoInitialParseResult.Failure -> return PlaylistFetchResult.Failure(initial.error)
        }

        var loadedCount = initialPage.tracks.size
        val allTracks = InnertubeContinuationPagination.collect(
            initialItems = initialPage.tracks,
            continuationToken = initialPage.continuationToken,
            limit = MAX_TRACKS
        ) { token ->
            currentCoroutineContext().ensureActive()
            val pageRoot = postBrowse(browseId = null, continuation = token)
                ?: return@collect InnertubeContinuationPage(emptyList(), null)
            val next = VideoPlaylistParser.parseContinuationPage(pageRoot, parsed.source)
            loadedCount += next.tracks.size
            onProgress("Loading ${parsed.source.label} tracks ($loadedCount)...")
            InnertubeContinuationPage(
                items = next.tracks,
                continuationToken = next.continuationToken
            )
        }

        if (allTracks.isEmpty()) {
            return PlaylistFetchResult.Failure(ImportError.EmptyPlaylist())
        }

        val partialNote = if (allTracks.size >= MAX_TRACKS && initialPage.continuationToken != null) {
            "Imported the first $MAX_TRACKS tracks."
        } else {
            null
        }

        return PlaylistFetchResult.Success(
            ImportedPlaylist(
                externalId = parsed.playlistId,
                source = parsed.source,
                name = initialPage.title?.takeIf { it.isNotBlank() } ?: "YouTube Playlist",
                description = initialPage.description,
                ownerName = initialPage.ownerName,
                artworkUrl = initialPage.artworkUrl ?: allTracks.firstOrNull()?.thumbnailUrl,
                sourceUrl = parsed.canonicalUrl,
                tracks = allTracks,
                partialImportNote = partialNote
            )
        )
    }

    private suspend fun postBrowse(
        browseId: String?,
        continuation: String?
    ): JSONObject? {
        val body = JSONObject()
            .put(
                "context",
                JSONObject().put(
                    "client",
                    JSONObject()
                        .put("clientName", "WEB_REMIX")
                        .put("clientVersion", WEB_REMIX_VERSION)
                        .put("hl", "en")
                        .put("gl", "US")
                )
            )
        if (!browseId.isNullOrBlank()) {
            body.put("browseId", browseId)
        }
        if (!continuation.isNullOrBlank()) {
            body.put("continuation", continuation)
        }

        val url = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Content-Type", "application/json")
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", WEB_REMIX_VERSION)
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        return httpClient.executeCancellable(request) { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IOException("InnerTube browse HTTP ${response.code}")
            }
            JSONObject(text)
        }
    }

    private suspend fun fetchViaNewPipe(
        parsed: YouTubeUrlParseResult.Playlist,
        onProgress: (String) -> Unit
    ): PlaylistFetchResult {
        ensureNewPipeInitialized()
        currentCoroutineContext().ensureActive()

        val service = ServiceList.YouTube
        val url = "https://www.youtube.com/playlist?list=${parsed.playlistId}"
        val info = PlaylistInfo.getInfo(service, url)
        val rawItems = ArrayList<StreamInfoItem>()
        rawItems += info.relatedItems.orEmpty().filterIsInstance<StreamInfoItem>()

        var page: Page? = info.nextPage
        val seenPages = HashSet<String>()
        while (page != null && rawItems.size < MAX_TRACKS) {
            currentCoroutineContext().ensureActive()
            val key = listOf(page.url.orEmpty(), page.id.orEmpty(), page.ids.orEmpty().joinToString(","))
                .joinToString("|")
            if (!seenPages.add(key)) break
            val more = PlaylistInfo.getMoreItems(service, url, page)
            val moreStreams = more.items.filterIsInstance<StreamInfoItem>()
            if (moreStreams.isEmpty()) break
            rawItems += moreStreams
            onProgress("Loading YouTube tracks (${rawItems.size})...")
            page = more.nextPage
        }

        val extracted = rawItems.take(MAX_TRACKS).mapNotNull { stream ->
            streamToImportedTrack(stream, parsed.source)
        }
        val credits = SourceCredits.forCollection(extracted.map { Track(it.externalId.orEmpty(), it.title, it.artist) })
        val tracks = extracted.zip(credits) { track, credit ->
            track.copy(title = credit.title, artist = credit.artist, album = credit.album)
        }

        if (tracks.isEmpty()) {
            return PlaylistFetchResult.Failure(ImportError.EmptyPlaylist())
        }

        val playlistName = normalizeSpaces(info.name).ifBlank { "YouTube Playlist" }
        val ownerName = normalizeSpaces(info.uploaderName).ifBlank { null }
        val artworkUrl = info.thumbnails.maxByOrNull { it.width }?.url
            ?: tracks.firstOrNull()?.thumbnailUrl

        return PlaylistFetchResult.Success(
            ImportedPlaylist(
                externalId = parsed.playlistId,
                source = parsed.source,
                name = playlistName,
                ownerName = ownerName,
                artworkUrl = artworkUrl,
                sourceUrl = parsed.canonicalUrl,
                tracks = tracks,
                totalExpectedTracks = info.streamCount.toInt().takeIf { it > 0 },
                partialImportNote = if (rawItems.size >= MAX_TRACKS && page != null) {
                    "Imported the first $MAX_TRACKS tracks."
                } else {
                    null
                }
            )
        )
    }

    private fun streamToImportedTrack(item: StreamInfoItem, source: ImportSource): ImportedTrack? {
        val rawTitle = normalizeSpaces(item.name)
        if (rawTitle.isBlank()) return null
        val lower = rawTitle.lowercase()
        if (lower == "[deleted video]" || lower == "[private video]") return null

        val videoId = extractVideoIdFromUrl(item.url) ?: return null
        val (cleanTitle, artist) = TrackTitleParser.parseVideo(rawTitle, item.uploaderName.orEmpty())
        val thumb = item.thumbnails.maxByOrNull { it.width }?.url
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        return ImportedTrack(
            title = cleanTitle.ifBlank { rawTitle },
            artist = artist,
            durationSeconds = item.duration.coerceAtLeast(0L),
            thumbnailUrl = thumb,
            externalId = videoId,
            sourceUrl = "https://www.youtube.com/watch?v=$videoId",
            isLocal = false,
            source = source
        )
    }

    private fun extractVideoIdFromUrl(url: String?): String? {
        if (url.isNullOrBlank()) return null
        Regex("""[?&]v=([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.getOrNull(1)?.let { return it }
        Regex("""youtu\.be/([A-Za-z0-9_-]{11})""").find(url)?.groupValues?.getOrNull(1)?.let { return it }
        return null
    }

    private fun mapFallbackError(e: Exception, primaryError: ImportError): PlaylistFetchResult.Failure {
        val msg = e.message.orEmpty()
        return when {
            msg.contains("private", ignoreCase = true) ->
                PlaylistFetchResult.Failure(ImportError.PrivatePlaylist())
            msg.contains("does not exist", ignoreCase = true) || msg.contains("404") ->
                PlaylistFetchResult.Failure(ImportError.NotFound("YouTube playlist not found or unavailable."))
            else -> PlaylistFetchResult.Failure(primaryError)
        }
    }

    private fun ensureNewPipeInitialized() {
        val initialized = runCatching { NewPipe.getDownloader() != null }.getOrDefault(false)
        if (!initialized) {
            synchronized(VideoPlaylistImporter::class.java) {
                val alreadyInit = runCatching { NewPipe.getDownloader() != null }.getOrDefault(false)
                if (!alreadyInit) {
                    NewPipe.init(NewPipeDownloader())
                }
            }
        }
    }

    companion object {
        private const val TAG = "VideoPlaylistImporter"
        private const val WEB_REMIX_VERSION = "1.20240724.01.00"
        private const val MAX_TRACKS = 2_000
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

        private fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(35, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}
