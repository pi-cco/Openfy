package com.openspotify.app.util

object FileNames {
    private val INVALID_CHARS = Regex("[^A-Za-z0-9 ._-]")
    private val DOT_RUNS = Regex("\\.{2,}")

    fun safe(value: String, maxLength: Int = 80): String {
        val limit = maxLength.coerceAtLeast(1)
        val cleaned = value
            .replace(INVALID_CHARS, "_")
            .trim { it == '.' || it == ' ' }
            .replace(DOT_RUNS, "_")
            .take(limit)
            .trim { it == '.' || it == ' ' }
        return cleaned.ifBlank { "track".take(limit) }
    }

    fun trackStem(artist: String, title: String, trackId: String): String =
        "${safe(artist, 55)} - ${safe(title, 75)}_${safe(trackId, 16)}"
}
