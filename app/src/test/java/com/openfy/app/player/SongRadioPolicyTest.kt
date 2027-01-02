package com.openfy.app.player

import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SongRadioPolicyTest {
    private val seed = Track("seed", "Dawn", "Nova", album = "Night", genre = "Electronic; Ambient")

    @Test
    fun ranksRelatedSongsAndVariesArtistsWithoutIncludingTheSeedOrDuplicates() {
        val sameAlbum = Track("album", "Home", "Nova", album = "Night", genre = "Electronic")
        val sameArtist = Track("artist", "Stars", "Nova")
        val peer = Track("peer", "Wave", "River", genre = "Ambient")
        val sameAlbumName = Track("namesake", "Home", "Unrelated", album = "Night", genre = "Rock")
        val playlistOnly = Track("playlist", "Anchor", "Sol")
        val candidates = listOf(
            SongRadioCandidate(seed),
            SongRadioCandidate(seed.copy(id = "another-upload")),
            SongRadioCandidate(sameAlbum),
            SongRadioCandidate(sameArtist),
            SongRadioCandidate(peer, sharedPlaylists = 1),
            SongRadioCandidate(sameAlbumName),
            SongRadioCandidate(playlistOnly, sharedPlaylists = 1)
        )
        val ids = SongRadioPolicy.rank(seed, candidates).map { it.id }
        assertEquals(listOf("album", "peer", "artist", "playlist").toSet(), ids.toSet())
        assertEquals(4, ids.size)
        assertTrue(ids.zipWithNext().none { (first, second) ->
            first in setOf("album", "artist") && second in setOf("album", "artist")
        })
    }

    @Test
    fun lowersRecentlyHeardSongsAndAppliesTheLimit() {
        val heard = SongRadioCandidate(Track("first", "Winds", "River", genre = "Ambient"))
        val fresh = SongRadioCandidate(Track("second", "Lake", "Sol", genre = "Ambient"))
        assertEquals(listOf(fresh.track), SongRadioPolicy.rank(seed, listOf(heard, fresh), setOf("first"), limit = 1))
    }

    @Test
    fun placeholderCreditsAndGenresDoNotMakeTwoTracksRelated() {
        val unknown = Track("unknown", "Home", "Unknown artist", album = "Uncategorized", genre = "Uncategorized")
        val other = unknown.copy(id = "other", title = "Wave")
        assertTrue(SongRadioPolicy.rank(unknown, listOf(SongRadioCandidate(other))).isEmpty())
    }

    @Test
    fun keptCopyOfTheSeedIsExcludedEvenIfItsTitleWasRenamed() {
        val chosen = seed.copy(id = "jpf2DRFndaw")
        val copy = chosen.copy(id = "${chosen.id}#dup_1", title = "Dawn (2)")
        assertTrue(SongRadioPolicy.rank(chosen, listOf(SongRadioCandidate(copy))).isEmpty())
    }

    @Test
    fun homeRecommendationsPrioritizeFavouritesAndListeningHistoryAcrossArtists() {
        fun song(id: String, artist: String, lastPlayedAt: Long = 0L) =
            DownloadedTrackEntity(id, id, artist, 210, null, "/songs/$id", lastPlayedAt = lastPlayedAt)
        val favourite = song("favourite", "Nova")
        val duplicateArtist = song("repeat", " nova ", 70)
        val recent = song("recent", "River", 100)
        val new = song("new", "Sol")
        val unknown = song("unknown", "Unknown artist", 500L)
        assertEquals(
            listOf(favourite, recent, new),
            SongRadioPolicy.recommendedSeeds(listOf(unknown, recent, new, duplicateArtist, favourite), setOf(favourite.id))
        )
    }
}
