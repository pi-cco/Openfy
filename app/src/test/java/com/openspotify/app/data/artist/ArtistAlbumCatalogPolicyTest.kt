package com.openspotify.app.data.artist

import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistAlbumCatalogPolicyTest {
    @Test
    fun cachedArtistCatalogIsRefreshedOnlyAfterSevenDays() {
        val fetchedAt = 1_000_000L

        assertFalse(ArtistAlbumCatalogPolicy.shouldRefresh(fetchedAt, fetchedAt + SIX_DAYS))
        assertTrue(ArtistAlbumCatalogPolicy.shouldRefresh(fetchedAt, fetchedAt + SEVEN_DAYS))
        assertTrue(ArtistAlbumCatalogPolicy.shouldRefresh(fetchedAt, fetchedAt + SIX_DAYS, force = true))
    }

    @Test
    fun artistPageOnlyShowsAlbumsNotAlreadyInTheDownloadedLibrary() {
        val albums = listOf(
            album("full", "Already Downloaded"),
            album("new", "New Album")
        )

        assertEquals(
            listOf("New Album"),
            ArtistAlbumCatalogPolicy.notDownloaded(albums, setOf("already downloaded")).map { it.title }
        )
    }

    @Test
    fun artistPageShowsFiveByDefaultAndCanShowTheFullCatalog() {
        val albums = (1..12).map { album("album-$it", "Album $it") }

        assertEquals(
            (1..5).map { "Album $it" },
            ArtistAlbumCatalogPolicy.notDownloaded(albums, emptySet()).map { it.title }
        )
        assertEquals(
            (1..12).map { "Album $it" },
            ArtistAlbumCatalogPolicy.notDownloaded(albums, emptySet(), limit = Int.MAX_VALUE).map { it.title }
        )
    }

    @Test
    fun artistChannelMatchingRejectsSimilarButDifferentArtists() {
        assertTrue(ArtistAlbumCatalogPolicy.matchesArtistChannel("Rumatera", "Rumatera"))
        assertTrue(ArtistAlbumCatalogPolicy.matchesArtistChannel("Rumatera", "Rumatera - Topic"))
        assertFalse(ArtistAlbumCatalogPolicy.matchesArtistChannel("Rumatera", "Rumatera Covers"))
        assertFalse(ArtistAlbumCatalogPolicy.matchesArtistChannel("Rumatera", "Rumatera Tribute"))
    }

    @Test
    fun albumTitleMatchingIgnoresCaseAndWhitespaceOnly() {
        assertTrue(ArtistAlbumCatalogPolicy.sameAlbumTitle("71 Gradi", " 71   GRADI "))
        assertFalse(ArtistAlbumCatalogPolicy.sameAlbumTitle("71 Gradi", "71 Gradi Live"))
    }

    @Test
    fun artistCatalogIncludesEveryExactArtistChannelNotOnlyTheVerifiedChannel() {
        val channels = listOf(
            ArtistChannel("verified", "Rumatera", verified = true),
            ArtistChannel("topic", "Rumatera - Topic", verified = false),
            ArtistChannel("cover", "Rumatera Covers", verified = false)
        )

        assertEquals(
            listOf("verified", "topic"),
            ArtistAlbumCatalogPolicy.matchingArtistChannels("Rumatera", channels) { it.name }.map { it.id }
        )
    }

    @Test
    fun artistCatalogKeepsOnlyAlbumsCreditedToThatArtist() {
        val albums = listOf(
            album("actual", "Album by Rumatera", "Rumatera - Topic"),
            album("noise", "Similar band album", "Rumatera Covers"),
            album("missing-credit", "Album listed under artist tab", "")
        )

        assertEquals(
            listOf("Album by Rumatera", "Album listed under artist tab"),
            ArtistAlbumCatalogPolicy.forArtist("Rumatera", albums).map { it.title }
        )
    }

    @Test
    fun artistAlbumSearchRequiresAnExactArtistCredit() {
        val albums = listOf(
            album("match", "A real album", "Album • Rumatera - Topic • 2024"),
            album("noise", "Similar band album", "Album • Rumatera Covers • 2024"),
            album("no-credit", "Uncredited album", "")
        )

        assertEquals(
            listOf("A real album"),
            ArtistAlbumCatalogPolicy.creditedSearchAlbums("Rumatera", albums).map { it.title }
        )
    }

    private fun album(id: String, title: String) = SearchCollection(
        id = id,
        title = title,
        subtitle = "Artist",
        kind = CollectionKind.ALBUM
    )

    private fun album(id: String, title: String, subtitle: String) = SearchCollection(
        id = id,
        title = title,
        subtitle = subtitle,
        kind = CollectionKind.ALBUM
    )

    private data class ArtistChannel(val id: String, val name: String, val verified: Boolean)

    private companion object {
        const val SIX_DAYS = 6 * 24 * 60 * 60 * 1000L
        const val SEVEN_DAYS = 7 * 24 * 60 * 60 * 1000L
    }
}
