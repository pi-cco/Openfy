package com.openspotify.app.data.artist

import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.model.Track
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
    fun fallsBackToTitleMatchEvenWhenCatalogArtistDiffers() {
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
    fun albumKeyNormalizesDiacriticsPunctuationAndCase() {
        val first = AlbumTrackMergePolicy.albumKey("Beyoncé", "Café-Rock")
        val second = AlbumTrackMergePolicy.albumKey("beyonce", "cafe rock")
        assertEquals(first, second)
        assertFalse(first.isEmpty())
    }
}
