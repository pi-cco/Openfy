package com.openfy.app.data.metadata

import com.openfy.app.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryMetadataPolicyTest {
    private val saved = Track("source-id", "Home", "Nova", 223, localPath = "/music/song.mp3", album = "Night")

    @Test
    fun localRepairRemovesRepeatedCreditsInEitherFieldWithoutGuessingAtSwaps() {
        assertEquals(saved, LibraryMetadataPolicy.clean(saved.copy(title = "Home — Nova")))
        assertEquals(saved, LibraryMetadataPolicy.clean(saved.copy(artist = "Nova - Home")))
        assertEquals(saved, LibraryMetadataPolicy.clean(saved.copy(artist = "Home | Nova - Topic")))
        val ambiguous = saved.copy(title = "Live", artist = "First Light")
        assertEquals(ambiguous, LibraryMetadataPolicy.clean(ambiguous))
        val unknown = saved.copy(title = "North - South", artist = "Unknown artist")
        assertEquals(unknown, LibraryMetadataPolicy.clean(unknown))
        val selfTitled = saved.copy(title = "Nova")
        assertEquals(selfTitled, LibraryMetadataPolicy.clean(selfTitled))
        assertEquals("Unknown artist", LibraryMetadataPolicy.clean(saved.copy(artist = "Release - Topic")).artist)
    }

    @Test
    fun onlineReviewRequiresSameSourceAndPreservesPlaybackFieldsAndMissingAlbum() {
        val swapped = saved.copy(title = "Nova", artist = "Home")
        val credit = Track(saved.id, "Home", "Nova")
        assertNull(LibraryMetadataPolicy.suggest(swapped, listOf(credit.copy(id = "different"))))
        assertNull(LibraryMetadataPolicy.suggest(swapped, listOf(credit.copy(artist = "Unknown artist"))))
        assertNull(LibraryMetadataPolicy.suggest(swapped, listOf(credit, credit.copy(artist = "Other"))))
        assertEquals(saved, LibraryMetadataPolicy.suggest(swapped, listOf(credit)))
        assertNull(LibraryMetadataPolicy.suggest(saved, listOf(credit)))
        val otherAlbum = saved.copy(album = "Day")
        assertEquals(saved, LibraryMetadataPolicy.suggest(saved, listOf(credit), listOf(saved, swapped)))
        assertNull(LibraryMetadataPolicy.suggest(saved, listOf(credit), listOf(saved, otherAlbum)))
        assertEquals(
            saved.copy(album = null),
            LibraryMetadataPolicy.suggest(swapped, listOf(credit), listOf(swapped, otherAlbum))
        )
        assertEquals(otherAlbum, LibraryMetadataPolicy.suggest(saved, listOf(credit.copy(album = "Day"))))
    }

    @Test
    fun keptCopiesUseOriginalSourceCreditsWithoutLosingTheirStorageIdOrNumber() {
        val copy = saved.copy(id = "video000001#dup_1", title = "Home (2)", artist = "Unknown artist")
        val verified = Track("video000001", "Home", "Nova", album = "Night")
        assertEquals(copy.copy(artist = "Nova"), LibraryMetadataPolicy.suggest(copy, listOf(verified)))
        assertNull(LibraryMetadataPolicy.suggest(copy, listOf(verified.copy(id = "video000002"))))
        val full = verified.copy(title = "Home (2)")
        assertEquals(copy.copy(artist = "Nova"), LibraryMetadataPolicy.suggest(copy, listOf(full)))
    }
}
