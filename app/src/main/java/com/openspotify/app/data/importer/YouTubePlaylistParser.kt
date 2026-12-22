package com.openspotify.app.data.importer

import com.openspotify.app.data.search.TrackTitleParser
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

data class YouTubePlaylistPage(
    val title: String?,
    val description: String?,
    val ownerName: String?,
    val artworkUrl: String?,
    val tracks: List<ImportedTrack>,
    val continuationToken: String?
)

sealed class YouTubeInitialParseResult {
    data class Success(val page: YouTubePlaylistPage) : YouTubeInitialParseResult()
    data class Failure(val error: ImportError) : YouTubeInitialParseResult()
}

/**
 * Pure JVM parser for YouTube Music InnerTube (WEB_REMIX) playlist browse and continuation
 * responses. Strictly scopes initial track extraction to `musicPlaylistShelfRenderer` (or the
 * primary album shelf when absent) so related/recommended shelves are never scraped.
 */
object YouTubePlaylistParser {

    private val DURATION_REGEX = Regex("""^(?:(\d{1,2}):)?(\d{1,2}):(\d{2})$""")
    private val INLINE_DURATION_REGEX = Regex("""\b(?:(\d{1,2}):)?(\d{1,2}):(\d{2})\b""")
    private val NON_ARTIST_SUBTITLE_TOKENS = setOf(
        "song",
        "video",
        "album",
        "single",
        "ep",
        "explicit"
    )
    private val SKIPPED_TITLES = setOf(
        "[deleted video]",
        "[private video]",
        "deleted video",
        "private video"
    )
    private val RELATED_SHELF_TITLES = listOf(
        "related",
        "suggestion",
        "recommended",
        "you might also like",
        "similar",
        "more from"
    )

    fun parseInitialPage(
        root: JSONObject,
        @Suppress("UNUSED_PARAMETER") playlistId: String,
        source: ImportSource = ImportSource.YOUTUBE_MUSIC
    ): YouTubeInitialParseResult {
        detectAlertError(root)?.let { return YouTubeInitialParseResult.Failure(it) }

        val header = extractHeaderMetadata(root)
        val playlistShelf = findFirstByKey(root, "musicPlaylistShelfRenderer")
            ?: findFallbackAlbumShelf(root)

        if (playlistShelf == null) {
            val microformatTitle = root.optJSONObject("microformat")
                ?.optJSONObject("microformatDataRenderer")
                ?.optString("title")
                .orEmpty()
            return if (microformatTitle.isBlank() && header.title.isNullOrBlank()) {
                YouTubeInitialParseResult.Failure(
                    ImportError.NotFound("YouTube playlist not found or is private.")
                )
            } else {
                YouTubeInitialParseResult.Failure(ImportError.EmptyPlaylist())
            }
        }

        val contents = playlistShelf.optJSONArray("contents") ?: JSONArray()
        val tracks = parseTrackList(contents, source)
        val continuation = extractShelfContinuation(playlistShelf, contents)

        return YouTubeInitialParseResult.Success(
            YouTubePlaylistPage(
                title = header.title ?: "YouTube Playlist",
                description = header.description,
                ownerName = header.ownerName,
                artworkUrl = header.artworkUrl,
                tracks = tracks,
                continuationToken = continuation
            )
        )
    }

    fun parseContinuationPage(
        root: JSONObject,
        source: ImportSource = ImportSource.YOUTUBE_MUSIC
    ): YouTubePlaylistPage {
        val tracks = mutableListOf<ImportedTrack>()
        var continuation: String? = null

        val shelfContinuation = root.optJSONObject("continuationContents")
            ?.optJSONObject("musicPlaylistShelfContinuation")
        if (shelfContinuation != null) {
            val contents = shelfContinuation.optJSONArray("contents") ?: JSONArray()
            tracks += parseTrackList(contents, source)
            continuation = extractShelfContinuation(shelfContinuation, contents)
        } else {
            val actionLists = listOfNotNull(
                root.optJSONArray("onResponseReceivedActions"),
                root.optJSONArray("onResponseReceivedCommands")
            )
            for (actions in actionLists) {
                for (i in 0 until actions.length()) {
                    val appendAction = actions.optJSONObject(i)
                        ?.optJSONObject("appendContinuationItemsAction")
                        ?: continue
                    val items = appendAction.optJSONArray("continuationItems") ?: continue
                    tracks += parseTrackList(items, source)
                    if (continuation == null) {
                        continuation = extractContinuationFromItems(items)
                    }
                }
            }
        }

        return YouTubePlaylistPage(
            title = null,
            description = null,
            ownerName = null,
            artworkUrl = null,
            tracks = tracks,
            continuationToken = continuation
        )
    }

    private fun parseTrackList(contents: JSONArray, source: ImportSource): List<ImportedTrack> {
        val result = ArrayList<ImportedTrack>(contents.length())
        for (i in 0 until contents.length()) {
            val itemWrapper = contents.optJSONObject(i) ?: continue
            val renderer = itemWrapper.optJSONObject("musicResponsiveListItemRenderer") ?: continue
            parseTrackRenderer(renderer, source)?.let(result::add)
        }
        return result
    }

    private fun parseTrackRenderer(item: JSONObject, source: ImportSource): ImportedTrack? {
        val videoId = extractVideoId(item) ?: return null
        val flexColumns = item.optJSONArray("flexColumns") ?: return null

        val rawTitle = normalizeSpaces(flexColumnText(flexColumns, 0))
        if (rawTitle.isBlank() || rawTitle.lowercase(Locale.ROOT) in SKIPPED_TITLES) {
            return null
        }

        val subtitleText = normalizeSpaces(flexColumnText(flexColumns, 1))
        val artistFromRuns = extractArtistFromFlexColumn(flexColumns, 1)
        val (parsedTitle, parsedArtist) = TrackTitleParser.parse(rawTitle)
        val artist = artistFromRuns
            .ifBlank { extractArtistFromSubtitle(subtitleText) }
            .ifBlank { parsedArtist }
        val finalTitle = if (artistFromRuns.isNotBlank() || extractArtistFromSubtitle(subtitleText).isNotBlank()) {
            rawTitle
        } else {
            parsedTitle.ifBlank { rawTitle }
        }

        val albumCandidate = normalizeSpaces(flexColumnText(flexColumns, 2))
        val album = albumCandidate.takeIf {
            it.isNotBlank() &&
                !DURATION_REGEX.matches(it) &&
                !it.contains("plays", ignoreCase = true) &&
                !it.contains("views", ignoreCase = true)
        }

        val fixedDurationText = extractFixedDurationText(item)
        val durationSeconds = parseDurationSeconds(fixedDurationText)
            .takeIf { it > 0L }
            ?: parseDurationFromText(subtitleText)

        val thumbnailUrl = extractLargestThumbnail(
            item.optJSONObject("thumbnail")
                ?.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
        ) ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        return ImportedTrack(
            title = finalTitle,
            artist = artist,
            album = album,
            durationSeconds = durationSeconds,
            thumbnailUrl = thumbnailUrl,
            externalId = videoId,
            sourceUrl = "https://www.youtube.com/watch?v=$videoId",
            isLocal = false,
            source = source
        )
    }

    private fun extractVideoId(item: JSONObject): String? {
        item.optJSONObject("playlistItemData")
            ?.optString("videoId")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        item.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        item.optJSONObject("navigationEndpoint")
            ?.optJSONObject("watchEndpoint")
            ?.optString("videoId")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }

        val runs = item.optJSONArray("flexColumns")
            ?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")
        if (runs != null) {
            for (i in 0 until runs.length()) {
                val vid = runs.optJSONObject(i)
                    ?.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("watchEndpoint")
                    ?.optString("videoId")
                    ?.trim()
                if (!vid.isNullOrEmpty()) return vid
            }
        }
        return null
    }

    private fun extractArtistFromFlexColumn(flex: JSONArray, index: Int): String {
        val runs = flex.optJSONObject(index)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
            ?.optJSONArray("runs")
            ?: return ""

        val explicitArtists = mutableListOf<String>()
        for (i in 0 until runs.length()) {
            val run = runs.optJSONObject(i) ?: continue
            val text = normalizeSpaces(run.optString("text"))
            if (text.isBlank()) continue
            val pageType = run.optJSONObject("navigationEndpoint")
                ?.optJSONObject("browseEndpoint")
                ?.optJSONObject("browseEndpointContextSupportedConfigs")
                ?.optJSONObject("browseEndpointContextMusicConfig")
                ?.optString("pageType")
                .orEmpty()
            if (pageType == "MUSIC_PAGE_TYPE_ARTIST" || pageType == "MUSIC_PAGE_TYPE_USER_CHANNEL") {
                explicitArtists += text
            }
        }
        if (explicitArtists.isNotEmpty()) {
            return explicitArtists.distinct().joinToString(", ")
        }
        return ""
    }

    private fun extractArtistFromSubtitle(subtitle: String): String {
        if (subtitle.isBlank()) return ""
        val parts = subtitle.split('•', '·')
            .map { normalizeSpaces(it) }
            .filter { token ->
                token.isNotBlank() &&
                    token.lowercase(Locale.ROOT) !in NON_ARTIST_SUBTITLE_TOKENS &&
                    !DURATION_REGEX.matches(token) &&
                    !token.matches(Regex("""^\d{4}$""")) &&
                    !token.contains("views", ignoreCase = true) &&
                    !token.contains("plays", ignoreCase = true)
            }
        return parts.firstOrNull().orEmpty()
    }

    private fun extractFixedDurationText(item: JSONObject): String {
        val fixed = item.optJSONArray("fixedColumns") ?: return ""
        for (i in 0 until fixed.length()) {
            val text = normalizeSpaces(
                textOf(
                    fixed.optJSONObject(i)
                        ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                        ?.optJSONObject("text")
                )
            )
            if (DURATION_REGEX.matches(text)) return text
        }
        return ""
    }

    internal fun parseDurationSeconds(raw: String): Long {
        val match = DURATION_REGEX.matchEntire(raw.trim()) ?: return 0L
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toLongOrNull() ?: 0L
        return hours * 3600L + minutes * 60L + seconds
    }

    private fun parseDurationFromText(text: String): Long {
        val match = INLINE_DURATION_REGEX.find(text) ?: return 0L
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toLongOrNull() ?: 0L
        return hours * 3600L + minutes * 60L + seconds
    }

    private data class HeaderMetadata(
        val title: String?,
        val description: String?,
        val ownerName: String?,
        val artworkUrl: String?
    )

    private fun extractHeaderMetadata(root: JSONObject): HeaderMetadata {
        val responsiveHeader = findFirstByKey(root, "musicResponsiveHeaderRenderer")
        val editableInner = findFirstByKey(root, "musicEditablePlaylistDetailHeaderRenderer")
            ?.optJSONObject("header")
            ?.optJSONObject("musicDetailHeaderRenderer")
        val detailHeader = editableInner ?: findFirstByKey(root, "musicDetailHeaderRenderer")
        val microformat = root.optJSONObject("microformat")?.optJSONObject("microformatDataRenderer")

        val primary = detailHeader ?: responsiveHeader
        val title = normalizeSpaces(textOf(primary?.optJSONObject("title")))
            .ifBlank { normalizeSpaces(microformat?.optCleanString("title")) }
            .ifBlank { null }

        val description = normalizeSpaces(
            textOf(primary?.optJSONObject("description"))
                .ifBlank {
                    textOf(
                        primary?.optJSONObject("description")
                            ?.optJSONObject("musicDescriptionShelfRenderer")
                            ?.optJSONObject("description")
                    )
                }
        ).ifBlank { normalizeSpaces(microformat?.optCleanString("description")) }
            .ifBlank { null }

        val ownerName = normalizeSpaces(
            textOf(primary?.optJSONObject("straplineTextOne"))
                .ifBlank { textOf(primary?.optJSONObject("subtitle")) }
        ).ifBlank { null }

        val artworkUrl = extractHeaderArtwork(primary)
            ?: extractLargestThumbnail(microformat?.optJSONObject("thumbnail")?.optJSONArray("thumbnails"))

        return HeaderMetadata(title, description, ownerName, artworkUrl)
    }

    private fun extractHeaderArtwork(header: JSONObject?): String? {
        if (header == null) return null
        val thumb = header.optJSONObject("thumbnail") ?: return null
        extractLargestThumbnail(
            thumb.optJSONObject("croppedSquareThumbnailRenderer")
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
        )?.let { return it }
        extractLargestThumbnail(
            thumb.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")
                ?.optJSONArray("thumbnails")
        )?.let { return it }
        return null
    }

    private fun detectAlertError(root: JSONObject): ImportError? {
        val alerts = root.optJSONArray("alerts") ?: return null
        for (i in 0 until alerts.length()) {
            val alert = alerts.optJSONObject(i)?.optJSONObject("alertRenderer")
                ?: alerts.optJSONObject(i)?.optJSONObject("alertWithButtonRenderer")
                ?: continue
            val type = alert.optString("type").uppercase(Locale.ROOT)
            val text = normalizeSpaces(textOf(alert.optJSONObject("text")))
            if (type == "ERROR" || text.contains("does not exist", ignoreCase = true) ||
                text.contains("private", ignoreCase = true) ||
                text.contains("unavailable", ignoreCase = true)
            ) {
                return if (text.contains("private", ignoreCase = true)) {
                    ImportError.PrivatePlaylist(
                        "This YouTube playlist is private. Make it public or unlisted to import it."
                    )
                } else {
                    ImportError.NotFound(text.ifBlank { "YouTube playlist not found." })
                }
            }
        }
        return null
    }

    /**
     * Fallback ONLY for YouTube Music album-like browse responses (OLAK5uy_*) where tracks live
     * directly inside `twoColumnBrowseResultsRenderer.secondaryContents.sectionListRenderer.contents[0].musicShelfRenderer`.
     * Never matches carousels or related/suggestion shelves.
     */
    private fun findFallbackAlbumShelf(root: JSONObject): JSONObject? {
        val secondaryContents = root.optJSONObject("contents")
            ?.optJSONObject("twoColumnBrowseResultsRenderer")
            ?.optJSONObject("secondaryContents")
            ?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents")
            ?: return null
        val firstShelf = secondaryContents.optJSONObject(0)?.optJSONObject("musicShelfRenderer")
            ?: return null
        val shelfTitle = normalizeSpaces(textOf(firstShelf.optJSONObject("title"))).lowercase(Locale.ROOT)
        if (RELATED_SHELF_TITLES.any { shelfTitle.contains(it) }) return null
        return firstShelf
    }

    private fun extractShelfContinuation(shelf: JSONObject, contents: JSONArray): String? {
        val continuations = shelf.optJSONArray("continuations")
        if (continuations != null) {
            for (i in 0 until continuations.length()) {
                val obj = continuations.optJSONObject(i) ?: continue
                obj.optJSONObject("nextContinuationData")
                    ?.optString("continuation")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
                obj.optJSONObject("reloadContinuationData")
                    ?.optString("continuation")
                    ?.takeIf { it.isNotBlank() }
                    ?.let { return it }
            }
        }
        return extractContinuationFromItems(contents)
    }

    private fun extractContinuationFromItems(items: JSONArray): String? {
        for (i in 0 until items.length()) {
            val contItem = items.optJSONObject(i)?.optJSONObject("continuationItemRenderer") ?: continue
            contItem.optJSONObject("continuationEndpoint")
                ?.optJSONObject("continuationCommand")
                ?.optString("token")
                ?.takeIf { it.isNotBlank() }
                ?.let { return it }
        }
        return null
    }

    private fun findFirstByKey(value: Any?, targetKey: String): JSONObject? = when (value) {
        is JSONObject -> {
            value.optJSONObject(targetKey)?.let { return it }
            val keys = value.keys()
            var found: JSONObject? = null
            while (keys.hasNext() && found == null) {
                val key = keys.next()
                // Never descend into unrelated carousels when looking for playlist shelf
                if (key == "musicCarouselShelfRenderer") continue
                found = findFirstByKey(value.opt(key), targetKey)
            }
            found
        }
        is JSONArray -> {
            var found: JSONObject? = null
            for (i in 0 until value.length()) {
                found = findFirstByKey(value.opt(i), targetKey)
                if (found != null) break
            }
            found
        }
        else -> null
    }

    private fun flexColumnText(flex: JSONArray, index: Int): String {
        if (index >= flex.length()) return ""
        return textOf(
            flex.optJSONObject(index)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
        )
    }

    private fun textOf(node: JSONObject?): String {
        if (node == null) return ""
        val runs = node.optJSONArray("runs")
        if (runs != null && runs.length() > 0) {
            return (0 until runs.length()).joinToString("") {
                runs.optJSONObject(it)?.optString("text").orEmpty()
            }
        }
        return node.optString("simpleText")
    }

    private fun extractLargestThumbnail(thumbnails: JSONArray?): String? {
        if (thumbnails == null || thumbnails.length() == 0) return null
        var bestUrl: String? = null
        var bestWidth = -1
        for (i in 0 until thumbnails.length()) {
            val obj = thumbnails.optJSONObject(i) ?: continue
            val url = obj.optString("url").trim().takeIf { it.isNotEmpty() && it != "null" } ?: continue
            val width = obj.optInt("width", 0)
            if (bestUrl == null || width >= bestWidth) {
                bestUrl = url
                bestWidth = width
            }
        }
        return bestUrl
    }
}
