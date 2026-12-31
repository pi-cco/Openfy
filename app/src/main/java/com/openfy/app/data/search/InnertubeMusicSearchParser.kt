package com.openfy.app.data.search

import com.openfy.app.data.model.CollectionKind
import com.openfy.app.data.model.SearchCollection
import com.openfy.app.data.model.Track
import com.openfy.app.util.optNullableString
import org.json.JSONArray
import org.json.JSONObject

internal object InnertubeMusicSearchParser {
    private val itemLabels = setOf("song", "video", "album", "single", "ep", "explicit")
    private val nonCredit = Regex(
        """(?:\d+:)?\d{1,2}:\d{2}|[\d,.]+\s*[KMB]?\s*(?:plays?|views?)|""" +
            """(?:streamed\s+)?\d+\s+(?:second|minute|hour|day|week|month|year)s?\s+ago""",
        RegexOption.IGNORE_CASE
    )
    private val year = Regex("""(?:19|20)\d{2}""")

    private fun linkedCredits(subtitle: JSONObject?, allowChannel: Boolean): Pair<Set<String>, String?> {
        val runs = subtitle?.optJSONArray("runs")
        val artists = linkedSetOf<String>()
        var album: String? = null
        if (runs != null) {
            for (i in 0 until runs.length()) {
                val run = runs.optJSONObject(i) ?: continue
                val credit = run.optNullableString("text") ?: continue
                val pageType = run.optJSONObject("navigationEndpoint")
                    ?.optJSONObject("browseEndpoint")
                    ?.optJSONObject("browseEndpointContextSupportedConfigs")
                    ?.optJSONObject("browseEndpointContextMusicConfig")
                    ?.optNullableString("pageType")
                when (pageType) {
                    "MUSIC_PAGE_TYPE_ARTIST" -> artists += credit
                    "MUSIC_PAGE_TYPE_USER_CHANNEL" -> if (allowChannel) artists += credit
                    "MUSIC_PAGE_TYPE_ALBUM" -> album = credit
                }
            }
        }
        return artists to album
    }

    fun sourceCredits(root: JSONObject, requested: Set<String>): List<Track> {
        val entries = root.optJSONArray("queueDatas") ?: return emptyList()
        return buildList {
            for (index in 0 until entries.length()) {
                val item = entries.optJSONObject(index)?.optJSONObject("content")
                    ?.optJSONObject("playlistPanelVideoRenderer") ?: continue
                val id = item.optNullableString("videoId")?.takeIf { it in requested } ?: continue
                val title = text(item.optJSONObject("title")).trim().takeIf { it.isNotBlank() } ?: continue
                val (artists, album) = linkedCredits(item.optJSONObject("longBylineText"), allowChannel = false)
                if (artists.isEmpty()) continue
                val (song, artist) = TrackTitleParser.parse(title, artists.joinToString(", "))
                if (artist.isNotBlank()) add(Track(id, song, artist, album = album))
            }
        }
    }

    /** Search combines credits in one column. Playlist rows may supply a separate album column. */
    fun songCredits(flex: JSONArray): Pair<String, String?> {
        fun column(index: Int) = flex.optJSONObject(index)
            ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
            ?.optJSONObject("text")
        val subtitle = column(1)
        val (artists, album) = linkedCredits(subtitle, allowChannel = true)
        val fields = text(subtitle).split('•', '·').map(String::trim)
            .dropWhile { it.lowercase() in itemLabels }
        fun credit(value: String?) = value?.trim()?.takeUnless {
            it.isBlank() || it.equals("null", true) || nonCredit.matches(it)
        }
        val artist = artists.joinToString(", ").ifBlank {
            credit(fields.firstOrNull())?.takeUnless { it == album }.orEmpty()
        }
        val inlineAlbum = credit(fields.getOrNull(1))?.takeUnless { year.matches(it) || it in artists }
        return artist to (album ?: credit(text(column(2))) ?: inlineAlbum)
    }

    fun items(root: JSONObject): List<JSONObject> = buildList {
        visit(root) { value ->
            val renderer = value.optJSONObject("musicResponsiveListItemRenderer")
            if (renderer != null) {
                add(renderer)
                false
            } else {
                true
            }
        }
    }

    fun albumItems(root: JSONObject): List<JSONObject> = buildList {
        visit(root) { value ->
            val renderer = value.optJSONObject("musicTwoRowItemRenderer")
            if (renderer != null) {
                add(renderer)
                false
            } else {
                true
            }
        }
    }

    fun album(item: JSONObject, artistName: String): SearchCollection? {
        val titleNode = item.optJSONObject("title")
        val title = text(titleNode).takeIf { it.isNotBlank() } ?: return null
        val browseId = titleNode?.optJSONObject("navigationEndpoint")
            ?.optJSONObject("browseEndpoint")
            ?.optString("browseId")
            ?.takeIf { it.isNotBlank() }
        val playlistId = item.optJSONObject("overlay")
            ?.optJSONObject("musicItemThumbnailOverlayRenderer")
            ?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")
            ?.optJSONObject("playNavigationEndpoint")
            ?.optJSONObject("watchPlaylistEndpoint")
            ?.optString("playlistId")
            ?.takeIf { it.isNotBlank() }
            ?: browseId?.takeIf { it.startsWith("OLAK") }
        val id = playlistId ?: browseId ?: return null
        val thumbnail = item.optJSONObject("thumbnailRenderer")
            ?.optJSONObject("musicThumbnailRenderer")
            ?.optJSONObject("thumbnail")
            ?.optJSONArray("thumbnails")
            ?.let { thumbs -> thumbs.optJSONObject(thumbs.length() - 1)?.optString("url") }
            ?.takeIf { it.isNotBlank() }
        val sourceUrl = if (playlistId != null) {
            "https://www.youtube.com/playlist?list=$playlistId"
        } else {
            "https://music.youtube.com/browse/$browseId"
        }
        return SearchCollection(
            id = id,
            title = title,
            subtitle = artistName,
            kind = CollectionKind.ALBUM,
            thumbnailUrl = thumbnail,
            sourceUrl = sourceUrl
        )
    }

    fun continuationToken(root: JSONObject): String? = findContinuation(root)

    private fun findContinuation(value: Any?): String? = when (value) {
        is JSONObject -> {
            value.optJSONObject("nextContinuationData")
                ?.optString("continuation")
                ?.takeIf { it.isNotBlank() }
                ?: value.optJSONObject("reloadContinuationData")
                    ?.optString("continuation")
                    ?.takeIf { it.isNotBlank() }
                ?: value.optJSONObject("continuationCommand")
                    ?.optString("token")
                    ?.takeIf { it.isNotBlank() }
                ?: value.keys().asSequence().mapNotNull { key -> findContinuation(value.opt(key)) }.firstOrNull()
        }
        is JSONArray -> (0 until value.length()).asSequence()
            .mapNotNull { index -> findContinuation(value.opt(index)) }
            .firstOrNull()
        else -> null
    }

    private fun visit(value: Any?, visitor: (JSONObject) -> Boolean) {
        when (value) {
            is JSONObject -> {
                if (!visitor(value)) return
                val keys = value.keys()
                while (keys.hasNext()) visit(value.opt(keys.next()), visitor)
            }
            is JSONArray -> {
                for (index in 0 until value.length()) visit(value.opt(index), visitor)
            }
        }
    }

    private fun text(node: JSONObject?): String {
        if (node == null) return ""
        val runs = node.optJSONArray("runs")
        if (runs != null) {
            return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.opt("text") as? String ?: "" }
        }
        return node.optNullableString("simpleText").orEmpty()
    }
}
