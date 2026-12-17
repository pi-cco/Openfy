package com.openspotify.app.data.model

data class Track(
    val id: String,
    val title: String,
    val artist: String = "",
    val durationSeconds: Long = 0,
    val thumbnailUrl: String? = null,
    val sourceUrl: String? = null,
    val localPath: String? = null,
    val album: String? = null,
    val genre: String? = null
) {
    val displayTitle: String get() = title.ifBlank { "Untitled" }
    val displayArtist: String get() = artist.ifBlank { "Unknown artist" }
    val durationText: String
        get() {
            if (durationSeconds <= 0) return ""
            val minutes = durationSeconds / 60
            val seconds = durationSeconds % 60
            return "$minutes:${seconds.toString().padStart(2, '0')}"
        }
}
