package com.openspotify.app.data.search

import com.openspotify.app.data.db.DownloadedTrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiscoveryPolicyTest {
    @Test
    fun refreshRespectsSevenDayCache() {
        val now = 10L * 24 * 60 * 60 * 1000
        assertTrue(DiscoveryPolicy.shouldRefresh(null, now))
        assertTrue(DiscoveryPolicy.shouldRefresh(0L, now))
        assertFalse(DiscoveryPolicy.shouldRefresh(now - (6L * 24 * 60 * 60 * 1000), now))
        assertTrue(DiscoveryPolicy.shouldRefresh(now - (7L * 24 * 60 * 60 * 1000), now))
    }

    @Test
    fun personalizedCardsPreferMostPlayedAndFavoriteArtistsAndGenres() {
        val now = 10L * 24 * 60 * 60 * 1000
        val tracks = listOf(
            DownloadedTrackEntity(
                id = "1",
                title = "Track A",
                artist = "AC/DC",
                durationSeconds = 200,
                thumbnailUrl = null,
                localPath = "/a.m4a",
                album = "Back In Black",
                genre = "Rock",
                favorite = true,
                playCount = 12,
                lastPlayedAt = now - 1_000L,
                addedAt = now
            ),
            DownloadedTrackEntity(
                id = "2",
                title = "Track B",
                artist = "Unknown artist",
                durationSeconds = 180,
                thumbnailUrl = null,
                localPath = "/b.m4a",
                album = "Uncategorized",
                genre = "Uncategorized",
                favorite = false,
                playCount = 20,
                lastPlayedAt = now - 1_000L,
                addedAt = now
            ),
            DownloadedTrackEntity(
                id = "3",
                title = "Track C",
                artist = "Miles Davis",
                durationSeconds = 240,
                thumbnailUrl = null,
                localPath = "/c.m4a",
                album = "Kind of Blue",
                genre = "Jazz",
                favorite = false,
                playCount = 2,
                lastPlayedAt = 0L,
                addedAt = now
            )
        )

        val cards = DiscoveryPolicy.buildPersonalizedCards(tracks, nowMillis = now, maxCards = 4)
        assertEquals("AC/DC", cards.first().title)
        assertEquals("AC/DC mix", cards.first().query)
        assertTrue(cards.any { it.title == "Rock picks" && it.query == "Rock discovery" })
        assertFalse(cards.any { it.title.contains("Unknown", ignoreCase = true) })
        assertFalse(cards.any { it.title.contains("Uncategorized", ignoreCase = true) })
    }

    @Test
    fun resolveGenresFallsBackAndFiltersAllAndDuplicates() {
        assertEquals(DiscoveryPolicy.DEFAULT_GENRES, DiscoveryPolicy.resolveGenres(emptyList()))
        assertEquals(
            listOf("rock", "Jazz"),
            DiscoveryPolicy.resolveGenres(listOf("All", " rock ", "Rock", "Jazz", ""))
        )
    }
}
