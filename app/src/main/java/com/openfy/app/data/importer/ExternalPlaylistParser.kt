package com.openfy.app.data.importer

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.util.Locale

data class ExternalOEmbedMetadata(
    val title: String,
    val thumbnailUrl: String?
)

data class ExternalPathfinderPage(
    val playlistName: String?,
    val description: String?,
    val ownerName: String?,
    val artworkUrl: String?,
    val totalCount: Int,
    val tracks: List<ImportedTrack>
)

sealed class ExternalPathfinderParseResult {
    data class Success(val page: ExternalPathfinderPage) : ExternalPathfinderParseResult()
    data object NotFound : ExternalPathfinderParseResult()
    data object PersistedQueryMismatch : ExternalPathfinderParseResult()
    data class Error(val reason: String) : ExternalPathfinderParseResult()
}

/**
 * Pure JVM parser for Spotify embed HTML (__NEXT_DATA__), Pathfinder v2 GraphQL responses,
 * oEmbed metadata, anonymous session tokens, and web-player persisted query hashes.
 */
object ExternalPlaylistParser {

    private val NEXT_DATA_REGEX = Regex(
        """<script[^>]*\bid\s*=\s*["']__NEXT_DATA__["'][^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )
    private val SESSION_SCRIPT_REGEX = Regex(
        """<script[^>]*\bid\s*=\s*["']session["'][^>]*>([\s\S]*?)</script>""",
        RegexOption.IGNORE_CASE
    )
    private val ACCESS_TOKEN_REGEX = Regex(""""accessToken"\s*:\s*"([^"]+)"""")
    private val WEB_PLAYER_BUNDLE_REGEX = Regex(
        """https://open\.spotifycdn\.com/cdn/build/web-player/web-player\.[A-Za-z0-9._-]+\.js"""
    )

    fun parseEmbedHtml(html: String, playlistId: String): PlaylistFetchResult {
        val nextDataRaw = NEXT_DATA_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()
            ?: return PlaylistFetchResult.Failure(
                ImportError.ParseError("Could not locate Spotify playlist data in embed response.")
            )

        val root = runCatching { JSONObject(nextDataRaw) }.getOrNull()
            ?: return PlaylistFetchResult.Failure(
                ImportError.ParseError("Malformed Spotify embed JSON.")
            )

        val pageProps = root.optJSONObject("props")?.optJSONObject("pageProps")
            ?: return PlaylistFetchResult.Failure(
                ImportError.ParseError("Missing Spotify pageProps payload.")
            )

        val status = pageProps.optInt("status", 200)
        if (status == 404) {
            return PlaylistFetchResult.Failure(
                ImportError.NotFound("Spotify playlist not found or is set to private.")
            )
        }
        if (status == 401 || status == 403) {
            return PlaylistFetchResult.Failure(ImportError.PrivatePlaylist())
        }

        val entity = pageProps.optJSONObject("state")
            ?.optJSONObject("data")
            ?.optJSONObject("entity")
            ?: return PlaylistFetchResult.Failure(
                ImportError.ParseError("Missing Spotify playlist entity in embed response.")
            )

        val entityType = entity.optString("type").lowercase(Locale.ROOT)
        if (entityType.isNotEmpty() && entityType != "playlist") {
            return PlaylistFetchResult.Failure(
                ImportError.UnsupportedUrlType("Spotify link points to a $entityType, not a playlist.")
            )
        }

        val name = normalizeSpaces(
            entity.optCleanString("name").ifBlank { entity.optCleanString("title") }
        ).ifBlank { "Spotify Playlist" }
        val ownerName = normalizeSpaces(
            entity.optCleanString("subtitle").ifBlank {
                entity.optJSONObject("ownerV2")?.optJSONObject("data")?.optCleanString("name").orEmpty()
            }
        ).ifBlank { null }
        val artworkUrl = extractEmbedArtwork(entity)

        val trackList = entity.optJSONArray("trackList") ?: JSONArray()
        val tracks = ArrayList<ImportedTrack>(trackList.length())

        for (i in 0 until trackList.length()) {
            val item = trackList.optJSONObject(i) ?: continue
            parseEmbedTrackItem(item)?.let(tracks::add)
        }

        if (tracks.isEmpty()) {
            return PlaylistFetchResult.Failure(ImportError.EmptyPlaylist())
        }

        val totalExpected = entity.optInt("totalCount", -1).takeIf { it > 0 }
        return PlaylistFetchResult.Success(
            ImportedPlaylist(
                externalId = playlistId,
                source = ImportSource.EXTERNAL_PLAYLIST,
                name = name,
                ownerName = ownerName,
                artworkUrl = artworkUrl,
                sourceUrl = "https://open.spotify.com/playlist/$playlistId",
                tracks = tracks,
                totalExpectedTracks = totalExpected
            )
        )
    }

    fun parsePathfinderResponse(root: JSONObject): ExternalPathfinderParseResult {
        val errors = root.optJSONArray("errors")
        if (errors != null && errors.length() > 0) {
            for (i in 0 until errors.length()) {
                val msg = errors.optJSONObject(i)?.optString("message").orEmpty()
                if (msg.contains("PersistedQueryNotFound", ignoreCase = true) ||
                    msg.contains("PersistedQueryNotSupported", ignoreCase = true)
                ) {
                    return ExternalPathfinderParseResult.PersistedQueryMismatch
                }
            }
        }

        val data = root.optJSONObject("data")
            ?: return ExternalPathfinderParseResult.Error("Missing data object in Pathfinder response.")
        val playlistV2 = data.optJSONObject("playlistV2")
            ?: return ExternalPathfinderParseResult.NotFound

        val typeName = playlistV2.optString("__typename")
        if (typeName.equals("NotFound", ignoreCase = true) ||
            typeName.equals("GenericError", ignoreCase = true)
        ) {
            return ExternalPathfinderParseResult.NotFound
        }

        val playlistName = normalizeSpaces(playlistV2.optCleanString("name")).ifBlank { null }
        val description = normalizeSpaces(playlistV2.optCleanString("description")).ifBlank { null }
        val ownerName = normalizeSpaces(
            playlistV2.optJSONObject("ownerV2")?.optJSONObject("data")?.optCleanString("name")
        ).ifBlank { null }
        val artworkUrl = extractPathfinderPlaylistArtwork(playlistV2)

        val content = playlistV2.optJSONObject("content")
            ?: return ExternalPathfinderParseResult.Error("Missing playlistV2.content.")
        val totalCount = content.optInt("totalCount", 0)
        val items = content.optJSONArray("items") ?: JSONArray()
        val tracks = ArrayList<ImportedTrack>(items.length())

        for (i in 0 until items.length()) {
            val wrapper = items.optJSONObject(i) ?: continue
            val itemData = wrapper.optJSONObject("itemV2")?.optJSONObject("data")
                ?: wrapper.optJSONObject("item")?.optJSONObject("data")
                ?: continue
            parsePathfinderTrackItem(itemData)?.let(tracks::add)
        }

        return ExternalPathfinderParseResult.Success(
            ExternalPathfinderPage(
                playlistName = playlistName,
                description = description,
                ownerName = ownerName,
                artworkUrl = artworkUrl,
                totalCount = totalCount,
                tracks = tracks
            )
        )
    }

    fun parseOEmbed(root: JSONObject): ExternalOEmbedMetadata? {
        val title = normalizeSpaces(root.optString("title"))
        if (title.isBlank()) return null
        val thumb = root.optString("thumbnail_url").trim().takeIf { it.isNotEmpty() && it != "null" }
        return ExternalOEmbedMetadata(title = title, thumbnailUrl = thumb)
    }

    fun extractAnonymousTokenFromHtml(html: String): String? {
        SESSION_SCRIPT_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()?.let { raw ->
            val session = runCatching { JSONObject(raw) }.getOrNull()
            val token = session?.optString("accessToken")?.trim()
            if (!token.isNullOrEmpty() && token != "null") return token
        }
        return ACCESS_TOKEN_REGEX.find(html)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun extractWebPlayerBundleUrls(html: String): List<String> =
        WEB_PLAYER_BUNDLE_REGEX.findAll(html).map { it.value }.distinct().toList()

    fun extractQueryHashFromBundle(
        jsBundle: String,
        operationName: String = "fetchPlaylistContents"
    ): String? {
        val escaped = Regex.escape(operationName)
        val exactPattern = Regex(
            """["']$escaped["']\s*,\s*["']query["']\s*,\s*["']([a-fA-F0-9]{64})["']"""
        )
        exactPattern.find(jsBundle)?.groupValues?.getOrNull(1)?.let { return it.lowercase(Locale.ROOT) }

        val loosePattern = Regex(
            """$escaped[^a-fA-F0-9]{0,120}([a-fA-F0-9]{64})"""
        )
        return loosePattern.find(jsBundle)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
    }

    fun parseLocalTrackUri(uri: String): ImportedTrack? {
        if (!uri.startsWith("spotify:local:", ignoreCase = true)) return null
        val body = uri.substring("spotify:local:".length)
        val parts = body.split(':')
        if (parts.size < 3) return null

        val artist = decodeLocalSegment(parts.getOrNull(0).orEmpty())
        val album = decodeLocalSegment(parts.getOrNull(1).orEmpty()).ifBlank { null }
        val title = decodeLocalSegment(parts.getOrNull(2).orEmpty())
        val durationSec = parts.getOrNull(3)?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L

        if (title.isBlank()) return null
        return ImportedTrack(
            title = title,
            artist = artist,
            album = album,
            durationSeconds = durationSec,
            externalId = null,
            sourceUrl = DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
            isLocal = true,
            source = ImportSource.EXTERNAL_PLAYLIST
        )
    }

    private fun parseEmbedTrackItem(item: JSONObject): ImportedTrack? {
        val uri = item.optCleanString("uri").trim()
        if (uri.startsWith("spotify:episode:", ignoreCase = true) ||
            uri.startsWith("spotify:show:", ignoreCase = true)
        ) {
            return null
        }

        val rawTitle = normalizeSpaces(item.optCleanString("title"))
        val rawSubtitle = normalizeSpaces(item.optCleanString("subtitle"))
        val durationMs = item.optLong("duration", 0L).coerceAtLeast(0L)
        val durationSeconds = durationMs / 1000L

        if (uri.startsWith("spotify:local:", ignoreCase = true)) {
            val fromUri = parseLocalTrackUri(uri)
            val finalTitle = rawTitle.ifBlank { fromUri?.title.orEmpty() }
            if (finalTitle.isBlank()) return null
            val finalArtist = rawSubtitle.ifBlank { fromUri?.artist.orEmpty() }
            val finalDuration = if (durationSeconds > 0L) durationSeconds else (fromUri?.durationSeconds ?: 0L)
            return ImportedTrack(
                title = finalTitle,
                artist = finalArtist,
                album = fromUri?.album,
                durationSeconds = finalDuration,
                externalId = null,
                sourceUrl = DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
                isLocal = true,
                source = ImportSource.EXTERNAL_PLAYLIST
            )
        }

        if (rawTitle.isBlank()) return null
        val trackId = extractTrackIdFromUri(uri)
        return ImportedTrack(
            title = rawTitle,
            artist = rawSubtitle,
            durationSeconds = durationSeconds,
            externalId = trackId,
            sourceUrl = trackId?.let { "${DeferredTrackResolutionPolicy.SOURCE_EXTERNAL_TRACK}$it" }
                ?: DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
            isLocal = false,
            source = ImportSource.EXTERNAL_PLAYLIST
        )
    }

    private fun parsePathfinderTrackItem(itemData: JSONObject): ImportedTrack? {
        val typeName = itemData.optString("__typename")
        return when {
            typeName.equals("Track", ignoreCase = true) || typeName.isBlank() -> {
                val uri = itemData.optString("uri").trim()
                if (uri.startsWith("spotify:episode:", ignoreCase = true)) return null
                val title = normalizeSpaces(itemData.optString("name"))
                if (title.isBlank()) return null

                val artistsArray = itemData.optJSONObject("artists")?.optJSONArray("items")
                val artists = buildList {
                    if (artistsArray != null) {
                        for (i in 0 until artistsArray.length()) {
                            val artistName = normalizeSpaces(
                                artistsArray.optJSONObject(i)
                                    ?.optJSONObject("profile")
                                    ?.optString("name")
                            )
                            if (artistName.isNotEmpty()) add(artistName)
                        }
                    }
                }.joinToString(", ")

                val albumObj = itemData.optJSONObject("albumOfTrack")
                val albumName = normalizeSpaces(albumObj?.optCleanString("name")).ifBlank { null }
                val thumbnailUrl = largestImageUrl(
                    albumObj?.optJSONObject("coverArt")?.optJSONArray("sources")
                )
                val durationMs = itemData.optJSONObject("trackDuration")?.optLong("totalMilliseconds", 0L)
                    ?: itemData.optJSONObject("duration")?.optLong("totalMilliseconds", 0L)
                    ?: 0L

                val trackId = extractTrackIdFromUri(uri)
                ImportedTrack(
                    title = title,
                    artist = artists,
                    album = albumName,
                    durationSeconds = (durationMs.coerceAtLeast(0L)) / 1000L,
                    thumbnailUrl = thumbnailUrl,
                    externalId = trackId,
                    sourceUrl = trackId?.let { "${DeferredTrackResolutionPolicy.SOURCE_EXTERNAL_TRACK}$it" }
                        ?: DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
                    isLocal = false,
                    source = ImportSource.EXTERNAL_PLAYLIST
                )
            }
            typeName.equals("LocalTrack", ignoreCase = true) -> {
                val uri = itemData.optCleanString("uri").trim()
                val fromUri = parseLocalTrackUri(uri)
                val title = normalizeSpaces(itemData.optCleanString("name")).ifBlank { fromUri?.title.orEmpty() }
                if (title.isBlank()) return null
                val artist = normalizeSpaces(itemData.optCleanString("artistName")).ifBlank { fromUri?.artist.orEmpty() }
                val album = normalizeSpaces(itemData.optCleanString("albumName")).ifBlank { fromUri?.album.orEmpty() }
                    .ifBlank { null }
                val durationMs = itemData.optJSONObject("localTrackDuration")?.optLong("totalMilliseconds", 0L)
                    ?: itemData.optJSONObject("duration")?.optLong("totalMilliseconds", 0L)
                    ?: 0L
                val durationSec = if (durationMs > 0L) durationMs / 1000L else (fromUri?.durationSeconds ?: 0L)
                ImportedTrack(
                    title = title,
                    artist = artist,
                    album = album,
                    durationSeconds = durationSec,
                    externalId = null,
                    sourceUrl = DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
                    isLocal = true,
                    source = ImportSource.EXTERNAL_PLAYLIST
                )
            }
            else -> null
        }
    }

    private fun extractEmbedArtwork(entity: JSONObject): String? {
        largestImageUrl(entity.optJSONObject("visualIdentity")?.optJSONArray("image"))?.let { return it }
        largestImageUrl(entity.optJSONObject("coverArt")?.optJSONArray("sources"))?.let { return it }
        return null
    }

    private fun extractPathfinderPlaylistArtwork(playlistV2: JSONObject): String? {
        val items = playlistV2.optJSONObject("images")?.optJSONArray("items") ?: return null
        for (i in 0 until items.length()) {
            val sources = items.optJSONObject(i)?.optJSONArray("sources")
            largestImageUrl(sources)?.let { return it }
        }
        return null
    }

    private fun largestImageUrl(sources: JSONArray?): String? {
        if (sources == null || sources.length() == 0) return null
        var bestUrl: String? = null
        var bestWidth = -1
        for (i in 0 until sources.length()) {
            val obj = sources.optJSONObject(i) ?: continue
            val url = obj.optString("url").trim().takeIf { it.isNotEmpty() && it != "null" } ?: continue
            val width = obj.optInt("width", obj.optInt("maxWidth", 0))
            if (bestUrl == null || width >= bestWidth) {
                bestUrl = url
                bestWidth = width
            }
        }
        return bestUrl
    }

    private fun extractTrackIdFromUri(uri: String): String? {
        val prefix = "spotify:track:"
        if (!uri.startsWith(prefix, ignoreCase = true)) return null
        val id = uri.substring(prefix.length).trim()
        return id.takeIf { it.matches(Regex("^[A-Za-z0-9]{22}$")) }
    }

    private fun decodeLocalSegment(raw: String): String {
        if (raw.isBlank()) return ""
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        return normalizeSpaces(decoded)
    }
}
