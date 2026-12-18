package com.openspotify.app.data.download

import com.openspotify.app.data.model.DownloadQueueItem
import com.openspotify.app.data.model.DownloadState
import org.json.JSONArray
import org.json.JSONObject

object DownloadQueueCodec {
    fun encode(items: List<DownloadQueueItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("trackId", item.trackId)
                    .put("title", item.title)
                    .put("artist", item.artist)
                    .put("sourceUrl", item.sourceUrl ?: "")
                    .put("durationSeconds", item.durationSeconds)
                    .put("thumbnailUrl", item.thumbnailUrl ?: "")
                    .put("album", item.album ?: "")
                    .put("genre", item.genre ?: "")
            )
        }
        return arr.toString()
    }

    fun decode(raw: String): List<DownloadQueueItem> {
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val restored = mutableListOf<DownloadQueueItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val trackId = o.optString("trackId")
            if (id.isBlank() || trackId.isBlank()) continue
            restored += DownloadQueueItem(
                id = id,
                trackId = trackId,
                title = o.optString("title"),
                artist = o.optString("artist"),
                state = DownloadState.QUEUED,
                sourceUrl = o.optString("sourceUrl").takeIf { it.isNotBlank() },
                durationSeconds = o.optLong("durationSeconds", 0L).coerceAtLeast(0L),
                thumbnailUrl = o.optString("thumbnailUrl").takeIf { it.isNotBlank() },
                album = o.optString("album").takeIf { it.isNotBlank() },
                genre = o.optString("genre").takeIf { it.isNotBlank() }
            )
        }
        return restored
    }
}
