package com.openspotify.app.data.library

import com.openspotify.app.data.db.DownloadedTrackEntity

enum class LibrarySortOrder(val label: String) {
    RECENTLY_ADDED("Recently added"),
    TITLE_ASC("Title A–Z"),
    ARTIST_ASC("Artist"),
    MOST_PLAYED("Most played"),
    DURATION_DESC("Duration")
}

object LibrarySortPolicy {
    fun sort(
        tracks: List<DownloadedTrackEntity>,
        order: LibrarySortOrder
    ): List<DownloadedTrackEntity> = when (order) {
        LibrarySortOrder.RECENTLY_ADDED -> tracks.sortedWith(
            compareByDescending<DownloadedTrackEntity> { it.addedAt }
                .thenBy { it.title.lowercase() }
                .thenBy { it.artist.lowercase() }
                .thenBy { it.id }
        )
        LibrarySortOrder.TITLE_ASC -> tracks.sortedWith(
            compareBy<DownloadedTrackEntity> { it.title.lowercase() }
                .thenBy { it.artist.lowercase() }
                .thenByDescending { it.addedAt }
                .thenBy { it.id }
        )
        LibrarySortOrder.ARTIST_ASC -> tracks.sortedWith(
            compareBy<DownloadedTrackEntity> { it.artist.lowercase() }
                .thenBy { it.title.lowercase() }
                .thenByDescending { it.addedAt }
                .thenBy { it.id }
        )
        LibrarySortOrder.MOST_PLAYED -> tracks.sortedWith(
            compareByDescending<DownloadedTrackEntity> { it.playCount }
                .thenByDescending { it.lastPlayedAt }
                .thenByDescending { it.addedAt }
                .thenBy { it.title.lowercase() }
                .thenBy { it.id }
        )
        LibrarySortOrder.DURATION_DESC -> tracks.sortedWith(
            compareByDescending<DownloadedTrackEntity> { it.durationSeconds }
                .thenBy { it.title.lowercase() }
                .thenBy { it.artist.lowercase() }
                .thenBy { it.id }
        )
    }
}
