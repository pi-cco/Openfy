package com.openspotify.app.data.artist

import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
import java.util.Locale

data class ArtistAlbumCatalogSnapshot(
    val updatedAtMillis: Long,
    val albums: List<SearchCollection>
)

object ArtistAlbumCatalogPolicy {
    const val REFRESH_INTERVAL_MILLIS = 7L * 24 * 60 * 60 * 1000
    const val MAX_DISPLAYED_ONLINE_ALBUMS = 5

    fun shouldRefresh(updatedAtMillis: Long?, nowMillis: Long, force: Boolean = false): Boolean =
        force || updatedAtMillis == null || nowMillis - updatedAtMillis >= REFRESH_INTERVAL_MILLIS

    fun matchesArtistChannel(artistName: String, channelName: String): Boolean {
        val artist = normalize(artistName)
        val channel = normalize(channelName).removeSuffix(" - topic").removeSuffix(" topic").trim()
        return artist.isNotEmpty() && artist == channel
    }

    fun sameAlbumTitle(first: String, second: String): Boolean =
        normalize(first).isNotEmpty() && normalize(first) == normalize(second)

    fun <T> matchingArtistChannels(
        artistName: String,
        channels: List<T>,
        channelName: (T) -> String
    ): List<T> = channels.filter { matchesArtistChannel(artistName, channelName(it)) }

    fun forArtist(artistName: String, albums: List<SearchCollection>): List<SearchCollection> =
        albums.filter {
            it.kind == CollectionKind.ALBUM &&
                (it.subtitle.isBlank() || matchesArtistChannel(artistName, it.subtitle))
        }.distinctBy { it.id }

    fun creditedSearchAlbums(
        artistName: String,
        albums: List<SearchCollection>
    ): List<SearchCollection> = albums.filter { album ->
        album.kind == CollectionKind.ALBUM &&
            album.subtitle.split(Regex("\\s*[•·|]\\s*"))
                .any { creditedArtist -> matchesArtistChannel(artistName, creditedArtist) }
    }.distinctBy { it.id }

    fun notDownloaded(
        albums: List<SearchCollection>,
        downloadedAlbumNames: Set<String>,
        limit: Int = MAX_DISPLAYED_ONLINE_ALBUMS
    ): List<SearchCollection> {
        require(limit >= 0) { "Album display limit must not be negative" }
        val downloaded = downloadedAlbumNames.mapTo(mutableSetOf(), ::normalize)
        return albums.filter {
            it.kind == CollectionKind.ALBUM && normalize(it.title) !in downloaded
        }.take(limit)
    }

    private fun normalize(value: String): String =
        value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
}
