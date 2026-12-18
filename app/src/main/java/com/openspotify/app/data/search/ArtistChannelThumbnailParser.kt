package com.openspotify.app.data.search

import org.json.JSONArray
import org.json.JSONObject

object ArtistChannelThumbnailParser {
    private const val REQUESTED_SIZE = 512

    fun thumbnailUrl(channelRenderer: JSONObject): String? {
        val thumbnail = channelRenderer.opt("thumbnail")
        val thumbnails = when (thumbnail) {
            is JSONObject -> thumbnail.optJSONArray("thumbnails")
            is JSONArray -> thumbnail
            else -> null
        } ?: return null

        for (index in 0 until thumbnails.length()) {
            val url = thumbnails.optJSONObject(index)?.optString("url")
                ?.takeIf { it.isNotBlank() && it != "null" }
            if (url != null) return requestHigherResolution(url)
        }
        return null
    }

    private fun requestHigherResolution(url: String): String =
        Regex("=w\\d+-h\\d+").replace(url, "=w$REQUESTED_SIZE-h$REQUESTED_SIZE")
            .let { sizedUrl ->
                if (sizedUrl != url) sizedUrl
                else Regex("=s\\d+").replace(url, "=s$REQUESTED_SIZE")
            }
}
