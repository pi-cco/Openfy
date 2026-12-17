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
            val minutes = maxOf(1, ((durationSeconds + 30) / 60).toInt())
            return "$minutes min"
        }
}
