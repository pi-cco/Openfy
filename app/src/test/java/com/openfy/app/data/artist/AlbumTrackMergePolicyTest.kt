package com.openfy.app.data.artist

import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlbumTrackMergePolicyTest {
    private fun downloaded(id: String, title: String, artist: String = "AC/DC") =
        DownloadedTrackEntity(
            id = id,
            title = title,
            artist = artist,
            durationSeconds = 200,
            thumbnailUrl = null,
            localPath = "/music/$id.m4a",
            album = "Back In Black",
            genre = "Rock",
            favorite = false,
            playCount = 0,
            lastPlayedAt = 0L,
            addedAt = 0L
        )

    private fun online(id: String, title: String, artist: String = "AC/DC") =
        Track(
            id = id,
            title = title,
            artist = artist,
            durationSeconds = 205,
            thumbnailUrl = null,
            sourceUrl = "https://api.deezer.com/album/123",
            album = "Back In Black"
        )

    @Test
    fun returnsOnlyDownloadedTracksWhenNoOnlineCatalogExists() {
        val dl = listOf(downloaded("1", "Hells Bells"), downloaded("2", "Shoot to Thrill"))
        val merged = AlbumTrackMergePolicy.merge(dl, emptyList())
        assertEquals(2, merged.size)
        assertTrue(merged.all { it is AlbumSheetTrack.Downloaded })
    }

    @Test
    fun preservesOnlineOrderAndMarksMissingTracksAsOnlineOnly() {
        val dl = listOf(downloaded("yt-2", "Shoot to Thrill"))
        val catalog = listOf(
            online("deezer-track:123:0", "Hells Bells"),
            online("deezer-track:123:1", "Shoot to Thrill"),
            online("deezer-track:123:2", "Back in Black")
        )
        val merged = AlbumTrackMergePolicy.merge(dl, catalog)
        assertEquals(3, merged.size)
        assertTrue(merged[0] is AlbumSheetTrack.OnlineOnly)
        assertEquals("Hells Bells", merged[0].title)
        assertTrue(merged[1] is AlbumSheetTrack.Downloaded)
        assertEquals("yt-2", (merged[1] as AlbumSheetTrack.Downloaded).entity.id)
        assertTrue(merged[2] is AlbumSheetTrack.OnlineOnly)
        assertEquals("Back in Black", merged[2].title)
    }

    @Test
    fun appendsUnmatchedDownloadedTracksSoNothingInLibraryIsHidden() {
        val dl = listOf(downloaded("yt-99", "Bonus Track"))
        val catalog = listOf(online("deezer-track:123:0", "Hells Bells"))
        val merged = AlbumTrackMergePolicy.merge(dl, catalog)
        assertEquals(2, merged.size)
        assertTrue(merged[0] is AlbumSheetTrack.OnlineOnly)
        assertTrue(merged[1] is AlbumSheetTrack.Downloaded)
        assertEquals("Bonus Track", merged[1].title)
    }

    @Test
    fun matchesDownloadedTrackByIdBeforeTitle() {
        val dl = listOf(downloaded("shared-id", "Different Local Title"))
        val catalog = listOf(
            online("deezer-track:123:0", "Hells Bells"),
            online("shared-id", "Hells Bells")
        )
        val merged = AlbumTrackMergePolicy.merge(dl, catalog)
        assertEquals(2, merged.size)
        assertTrue(merged[0] is AlbumSheetTrack.OnlineOnly)
        assertTrue(merged[1] is AlbumSheetTrack.Downloaded)
        assertEquals("shared-id", (merged[1] as AlbumSheetTrack.Downloaded).entity.id)
    }

    @Test
    fun matchesTitleIgnoringCaseDiacriticsPunctuationAndApostrophes() {
        val dl = listOf(
            downloaded("yt-1", "Don't Stop Café-Rock", "AC/DC"),
            downloaded("yt-2", "Highway to Hell", "AC/DC")
        )
        val catalog = listOf(
            online("deezer-track:123:0", "Dont Stop Cafe Rock", "ACDC"),
            online("deezer-track:123:1", "Highway To Hell", "AC/DC")
        )
        val merged = AlbumTrackMergePolicy.merge(dl, catalog)
        assertEquals(2, merged.size)
        assertTrue(merged[0] is AlbumSheetTrack.Downloaded)
        assertEquals("yt-1", (merged[0] as AlbumSheetTrack.Downloaded).entity.id)
        assertTrue(merged[1] is AlbumSheetTrack.Downloaded)
        assertEquals("yt-2", (merged[1] as AlbumSheetTrack.Downloaded).entity.id)
    }

    @Test
    fun prefersDownloadedTrackWithMatchingArtistWhenTitlesRepeat() {
        val dl = listOf(
            downloaded("yt-other", "Home", "Edward Sharpe"),
            downloaded("yt-acdc", "Home", "AC/DC")
        )
        val catalog = listOf(online("deezer-track:123:0", "Home", "AC/DC"))
        val merged = AlbumTrackMergePolicy.merge(dl, catalog)
        assertEquals(2, merged.size)
        assertTrue(merged[0] is AlbumSheetTrack.Downloaded)
        assertEquals("yt-acdc", (merged[0] as AlbumSheetTrack.Downloaded).entity.id)
        assertTrue(merged[1] is AlbumSheetTrack.Downloaded)
        assertEquals("yt-other", (merged[1] as AlbumSheetTrack.Downloaded).entity.id)
    }

    @Test
    fun keepsSameTitleByDifferentArtistsSeparate() {
        val dl = listOf(downloaded("local", "Home", "Nova"))
        val catalog = listOf(online("catalog", "Home", "River"))

        val merged = AlbumTrackMergePolicy.merge(dl, catalog)

        assertEquals(listOf("on:catalog", "dl:local"), merged.map { it.key })
    }

    @Test
    fun keepsExactIdForItsCatalogRowWhenAnEarlierRowHasTheSameMetadata() {
        val dl = listOf(downloaded("live", "Home", "Nova"))
        val catalog = listOf(online("studio", "Home", "Nova"), online("live", "Home", "Nova"))

        assertEquals(
            listOf("on:studio", "dl:live"),
            AlbumTrackMergePolicy.merge(dl, catalog).map { it.key }
        )
    }

    @Test
    fun keepsConflictingGuestCreditsDistinctEvenWhenTheLeadIsShared() {
        val dl = listOf(downloaded("river", "Home", "Nova feat. River"))
        val catalog = listOf(online("dawn", "Home", "Nova feat. Dawn"))

        assertEquals(
            listOf("on:dawn", "dl:river"),
            AlbumTrackMergePolicy.merge(dl, catalog).map { it.key }
        )
    }

    @Test
    fun symbolTitlesRemainDistinctInTheQueueAndCatalog() {
        val dl = listOf(downloaded("plus", "+"), downloaded("minus", "-"))
        val catalog = listOf(online("1", "-"), online("2", "+"))

        assertEquals(listOf("dl:minus", "dl:plus"), AlbumTrackMergePolicy.merge(dl, catalog).map { it.key })
        assertFalse(AlbumTrackMergePolicy.albumKey("Nova", "+") == AlbumTrackMergePolicy.albumKey("Nova", "-"))
    }

    @Test
    fun matchesEquivalentArtistSpellingsAcrossPunctuation() {
        val dl = listOf(downloaded("yt-1", "Back in Black", "ACDC"))
        val catalog = listOf(online("deezer-track:123:0", "Back In Black", "AC/DC"))
        val merged = AlbumTrackMergePolicy.merge(dl, catalog)
        assertEquals(1, merged.size)
        assertTrue(merged[0] is AlbumSheetTrack.Downloaded)
        assertEquals("yt-1", (merged[0] as AlbumSheetTrack.Downloaded).entity.id)
    }

    @Test
    fun deduplicatesDownloadedEntriesByIdAndNormalizedSong() {
        val dl = listOf(
            downloaded("1", "Hells Bells"),
            downloaded("1", "Hells Bells"),
            downloaded("2", "Hells Bells", "AC/DC"),
            downloaded("3", "Shoot to Thrill")
        )
        val dueToIdOnly = AlbumTrackMergePolicy.merge(
            listOf(downloaded("1", "Hells Bells"), downloaded("1", "Duplicate Id Title")),
            emptyList()
        )
        assertEquals(1, dueToIdOnly.size)
        assertEquals("Hells Bells", dueToIdOnly[0].title)

        val merged = AlbumTrackMergePolicy.merge(dl, emptyList())
        assertEquals(2, merged.size)
        assertEquals("Hells Bells", merged[0].title)
        assertEquals("Shoot to Thrill", merged[1].title)
    }

    @Test
    fun deduplicatesMatchedDownloadedEntriesSoAlbumCountIsCorrect() {
        val dl = listOf(
            downloaded("1", "Hells Bells"),
            downloaded("2", "Hells Bells"),
            downloaded("3", "Shoot to Thrill")
        )
        val catalog = listOf(
            online("deezer-track:123:0", "Hells Bells"),
            online("deezer-track:123:1", "Shoot to Thrill")
        )
        val merged = AlbumTrackMergePolicy.merge(dl, catalog)
        assertEquals(2, merged.size)
        assertTrue(merged.all { it is AlbumSheetTrack.Downloaded })
        assertEquals(listOf("1", "3"), merged.map { (it as AlbumSheetTrack.Downloaded).entity.id })
    }

    @Test
    fun queueableTracksOnlyContainsDownloadedTracksAndDeduplicates() {
        val dl = listOf(
            downloaded("1", "Hells Bells"),
            downloaded("2", "hells bells", "ac/dc"),
            downloaded("1", "Hells Bells"),
            downloaded("3", "Shoot to Thrill")
        )
        val queue = AlbumTrackMergePolicy.queueableTracks(dl)
        assertEquals(listOf("1", "3"), queue.map { it.id })
    }

    @Test
    fun downloadedQueueMatchesDisplayedRowsAfterDeduplicationAndCatalogOrdering() {
        val dl = listOf(
            downloaded("1", "A"), downloaded("2", "A"), downloaded("3", "B"), downloaded("4", "C")
        )
        val catalog = listOf(online("c", "C"), online("d", "D"), online("b", "B"))
        val sheet = AlbumTrackMergePolicy.merge(dl, catalog)

        assertEquals(listOf("dl:4", "on:d", "dl:3", "dl:1"), sheet.map { it.key })
        assertEquals(listOf("4", "3", "1"), AlbumTrackMergePolicy.downloadedQueue(sheet).map { it.id })
    }

    @Test
    fun albumCatalogUsesTheSameIdentityAsLibraryGroups() {
        val first = AlbumTrackMergePolicy.albumKey("Beyoncé", "Café-Rock")
        assertEquals(first, AlbumTrackMergePolicy.albumKey("  BEYONCÉ", "CAFÉ-ROCK "))
        assertFalse(first == AlbumTrackMergePolicy.albumKey("Beyonce", "Café-Rock"))
        assertFalse(first == AlbumTrackMergePolicy.albumKey("Beyoncé", "Cafe Rock"))
        assertFalse(AlbumTrackMergePolicy.albumKey("|", "A") == AlbumTrackMergePolicy.albumKey("A", "|"))
    }
}
