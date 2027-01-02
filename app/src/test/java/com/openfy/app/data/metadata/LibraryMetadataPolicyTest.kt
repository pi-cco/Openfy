package com.openfy.app.data.metadata

import com.openfy.app.data.db.LibraryMetadataCheckEntity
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

    private val canonical = CatalogRecording("recording-id", "Home", "Nova", listOf("Nova"), 223_400, false, setOf("Night"))
    private val check = LibraryMetadataCheckEntity(
        "video000001", 0, canonical.id, canonical.title, canonical.artist, "Nova", canonical.durationMillis, "Night"
    )

    @Test
    fun corroborationRequiresIndependentCreditsAndUniqueCompatibleRecording() {
        assertEquals(canonical, LibraryMetadataPolicy.corroborate(saved, setOf(223L), listOf(canonical)))
        val otherRecording = canonical.copy(id = "other", durationMillis = 200_000)
        assertEquals(canonical, LibraryMetadataPolicy.corroborate(saved, setOf(223L), listOf(canonical, otherRecording)))
        assertNull(LibraryMetadataPolicy.corroborate(saved, setOf(223L), listOf(canonical, otherRecording.copy(durationMillis = null))))
        assertNull(LibraryMetadataPolicy.corroborate(saved, setOf(223L), listOf(canonical, canonical.copy(id = "alternate"))))
        assertNull(LibraryMetadataPolicy.corroborate(saved, emptySet(), listOf(canonical)))
        assertNull(LibraryMetadataPolicy.corroborate(saved, setOf(223L), listOf(canonical.copy(video = true))))
        val differentArtist = canonical.copy(artist = "Other", artistNames = listOf("Other"))
        assertNull(LibraryMetadataPolicy.corroborate(saved, setOf(223L), listOf(differentArtist)))
        assertNull(LibraryMetadataPolicy.corroborate(saved, setOf(223L), listOf(canonical.copy(title = "Home (Live)"))))
    }

    @Test
    fun fixesKnownSwapsAcrossCopiesAndPreservesAlbumWithoutReleaseEvidence() {
        val swapped = saved.copy(title = "Nova", artist = "Home", album = "Day")
        val change = LibraryMetadataPolicy.correction(listOf(saved, swapped), check)
        assertEquals(VerifiedCreditChange(saved.copy(album = null), changeCredits = true, changeAlbum = false), change)
        assertEquals(
            VerifiedCreditChange(saved.copy(album = null), changeCredits = false, changeAlbum = false),
            LibraryMetadataPolicy.correction(listOf(saved), check)
        )
        assertNull(LibraryMetadataPolicy.correction(listOf(swapped, saved.copy(title = "Custom label")), check))
        assertNull(LibraryMetadataPolicy.correction(listOf(swapped.copy(durationSeconds = 240)), check))
    }

    @Test
    fun missingAlbumRequiresAgreementWithTheSourceRelease() {
        assertEquals("Night", LibraryMetadataPolicy.verifiedAlbum("night", canonical))
        assertNull(LibraryMetadataPolicy.verifiedAlbum("Another album", canonical))
        assertNull(LibraryMetadataPolicy.verifiedAlbum(null, canonical))
        val missing = saved.copy(album = "Unknown album")
        assertEquals(
            VerifiedCreditChange(saved.copy(album = null), changeCredits = false, changeAlbum = false),
            LibraryMetadataPolicy.correction(listOf(saved, missing), check.copy(album = null))
        )
        assertEquals(
            VerifiedCreditChange(saved, changeCredits = false, changeAlbum = true),
            LibraryMetadataPolicy.correction(listOf(saved, missing), check)
        )
    }

    @Test
    fun keepsNumberedCopyTitleWhenFixingSwappedCredits() {
        val copy = saved.copy(id = "video000001#dup_1", title = "Nova (2)", artist = "Home")
        assertEquals("Home (2)", LibraryMetadataPolicy.correction(listOf(copy), check)?.track?.title)
    }
}
