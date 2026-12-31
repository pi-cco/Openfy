package com.openfy.app.data.model

enum class CollectionKind(val label: String) {
    ALBUM("Album"),
    ARTIST("Artist"),
    PLAYLIST("Playlist")
}

/** An online video album, artist/channel or playlist returned by search. */
data class SearchCollection(
    val id: String,
    val title: String,
    val subtitle: String,
    val kind: CollectionKind,
    val thumbnailUrl: String? = null,
    val sourceUrl: String? = null
)

internal fun Track.inCollection(collection: SearchCollection): Track {
    if (collection.kind != CollectionKind.ALBUM || collection.title.isBlank()) return this
    if (!album.isNullOrBlank() && !album.equals("Uncategorized", ignoreCase = true)) return this
    return copy(album = collection.title.trim())
}
