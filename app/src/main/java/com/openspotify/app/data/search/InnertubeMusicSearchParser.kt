package com.openspotify.app.data.search

import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
import org.json.JSONArray
import org.json.JSONObject

internal object InnertubeMusicSearchParser {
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
            return (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() }
        }
        return node.optString("simpleText")
    }
}
