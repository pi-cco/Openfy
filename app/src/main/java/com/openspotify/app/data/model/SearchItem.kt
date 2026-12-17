package com.openspotify.app.data.model

/** The four result types YouTube itself reports in its internal search API. */
enum class SearchItemKind(val label: String) {
    SONG("Song"),
    ALBUM("Album"),
    ARTIST("Artist"),
    PLAYLIST("Playlist")
}

/**
 * One search result, typed before it reaches the UI. Songs carry a [Track];
 * albums, artists and playlists carry a [SearchCollection] that can be played
 * or downloaded as a whole.
 */
data class SearchItem(
    val id: String,
    val kind: SearchItemKind,
    val title: String,
    val subtitle: String,
    val thumbnailUrl: String? = null,
    val durationSeconds: Long = 0,
    val track: Track? = null,
    val collection: SearchCollection? = null,
    val publishedTime: String? = null
) {
    val key: String get() = "${kind.name}:$id"
}
