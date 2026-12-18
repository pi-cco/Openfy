package com.openspotify.app.ui

import com.openspotify.app.data.db.DownloadedTrackEntity

enum class HomeFeedKind {
    ALBUM,
    ARTIST,
    PLAYLIST,
    LIKED,
    GENRE
}

object HomeFeedPolicy {
    private val placeholderNames = setOf(
        "uncategorized",
        "unknown album",
        "unknown artist"
    )

    fun isPlaceholderName(name: String): Boolean {
        val normalized = name.trim().lowercase()
        return normalized.isEmpty() || normalized in placeholderNames
    }

    fun <T> filterNamed(items: List<T>, name: (T) -> String): List<T> {
        if (items.isEmpty()) return items
        val named = items.filterNot { isPlaceholderName(name(it)) }
        return if (named.isNotEmpty()) named else items
    }

    fun filterNamedGroups(groups: List<AppViewModel.LibraryGroup>): List<AppViewModel.LibraryGroup> =
        filterNamed(groups) { it.name }

    fun topPlayed(
        tracks: List<DownloadedTrackEntity>,
        limit: Int = 10
    ): List<DownloadedTrackEntity> {
        if (limit <= 0) return emptyList()
        return tracks
            .filter { it.playCount > 0 }
            .sortedWith(
                compareByDescending<DownloadedTrackEntity> { it.playCount }
                    .thenByDescending { it.lastPlayedAt }
                    .thenByDescending { it.addedAt }
                    .thenBy { it.title.lowercase() }
                    .thenBy { it.id }
            )
            .take(limit)
    }

    fun hasPlayableTarget(
        kind: HomeFeedKind,
        tracks: List<DownloadedTrackEntity>,
        playlistId: String? = null
    ): Boolean = when (kind) {
        HomeFeedKind.PLAYLIST -> !playlistId.isNullOrBlank() || tracks.isNotEmpty()
        HomeFeedKind.LIKED -> true
        HomeFeedKind.ALBUM,
        HomeFeedKind.ARTIST,
        HomeFeedKind.GENRE -> tracks.isNotEmpty()
    }
}
