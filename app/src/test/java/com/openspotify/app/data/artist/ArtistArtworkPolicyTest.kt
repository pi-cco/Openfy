package com.openspotify.app.data.artist

import com.openspotify.app.data.model.CollectionKind
import com.openspotify.app.data.model.SearchCollection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtistArtworkPolicyTest {
    @Test
    fun exactArtistChannelIsPreferredOverAnEarlierUnrelatedChannel() {
        val collections = listOf(
            SearchCollection("other", "Other Artist", "", CollectionKind.ARTIST, "https://img/other.jpg"),
            SearchCollection("artist", "The Artist", "", CollectionKind.ARTIST, "https://img/artist.jpg")
        )

        assertEquals(
            "https://img/artist.jpg",
            ArtistArtworkPolicy.selectImageUrl("The Artist", collections)
        )
    }

    @Test
    fun artistLookupDoesNotUseAlbumOrPlaylistArtwork() {
        val collections = listOf(
            SearchCollection("album", "Artist Album", "", CollectionKind.ALBUM, "https://img/album.jpg"),
            SearchCollection("playlist", "Artist Mix", "", CollectionKind.PLAYLIST, "https://img/playlist.jpg")
        )

        assertNull(ArtistArtworkPolicy.selectImageUrl("Artist", collections))
    }
}
