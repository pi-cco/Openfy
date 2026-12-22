package com.openspotify.app.player

object PlaybackUrlPolicy {
    const val MIME_TYPE_HLS = "application/x-mpegURL"
    private const val MIME_TYPE_HLS_ALT = "application/vnd.apple.mpegurl"

    fun isHlsUrl(url: String, mimeType: String? = null): Boolean {
        val normalizedMime = mimeType?.trim()
        if (normalizedMime.equals(MIME_TYPE_HLS, ignoreCase = true) ||
            normalizedMime.equals(MIME_TYPE_HLS_ALT, ignoreCase = true)
        ) {
            return true
        }
        val lower = url.trim().lowercase()
        if (lower.isEmpty()) return false
        return lower.contains(".m3u8") ||
            lower.contains("hls_playlist") ||
            lower.contains("/manifest/hls_")
    }

    fun isLocalPath(uri: String): Boolean {
        val trimmed = uri.trim()
        return trimmed.startsWith("/") ||
            trimmed.startsWith("file://", ignoreCase = true) ||
            trimmed.startsWith("content://", ignoreCase = true)
    }

    fun isAllowedRemoteStreamUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://", ignoreCase = true)) return false
        val remainder = trimmed.substring(8)
        return remainder.isNotBlank() && !remainder.startsWith("/")
    }

    fun canByteRangePrefetch(url: String, isHls: Boolean = false): Boolean =
        isAllowedRemoteStreamUrl(url) && !isHls && !isHlsUrl(url)

    fun mimeTypeForPlayback(url: String, explicitMimeType: String? = null): String? {
        val explicit = explicitMimeType?.trim()?.takeIf { it.isNotEmpty() }
        if (explicit != null) return explicit
        return if (isHlsUrl(url)) MIME_TYPE_HLS else null
    }
}
