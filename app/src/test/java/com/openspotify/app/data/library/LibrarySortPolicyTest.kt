package com.openspotify.app.data.library

import com.openspotify.app.data.db.DownloadedTrackEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortPolicyTest {
    private val trackA = DownloadedTrackEntity(
        id = "id_a",
        title = "Alpha",
        artist = "Zed",
        durationSeconds = 180,
        thumbnailUrl = null,
        localPath = "/a.mp3",
        playCount = 5,
        lastPlayedAt = 200L,
        addedAt = 100L
    )
    private val trackB = DownloadedTrackEntity(
        id = "id_b",
        title = "beta",
        artist = "Aaron",
        durationSeconds = 320,
        thumbnailUrl = null,
        localPath = "/b.mp3",
        playCount = 5,
        lastPlayedAt = 500L,
        addedAt = 300L
    )
    private val trackC = DownloadedTrackEntity(
        id = "id_c",
        title = "Alpha",
        artist = "Aaron",
        durationSeconds = 320,
        thumbnailUrl = null,
        localPath = "/c.mp3",
        playCount = 12,
        lastPlayedAt = 100L,
        addedAt = 200L
    )

    private val all = listOf(trackA, trackB, trackC)

    @Test
    fun sortsByRecentlyAddedDescending() {
        val sorted = LibrarySortPolicy.sort(all, LibrarySortOrder.RECENTLY_ADDED)
        assertEquals(listOf("id_b", "id_c", "id_a"), sorted.map { it.id })
    }

    @Test
    fun sortsByTitleAscendingWithArtistTieBreaker() {
        val sorted = LibrarySortPolicy.sort(all, LibrarySortOrder.TITLE_ASC)
        assertEquals(listOf("id_c", "id_a", "id_b"), sorted.map { it.id })
    }

    @Test
    fun sortsByArtistAscendingWithTitleTieBreaker() {
        val sorted = LibrarySortPolicy.sort(all, LibrarySortOrder.ARTIST_ASC)
        assertEquals(listOf("id_c", "id_b", "id_a"), sorted.map { it.id })
    }

    @Test
    fun sortsByMostPlayedWithLastPlayedTieBreaker() {
        val sorted = LibrarySortPolicy.sort(all, LibrarySortOrder.MOST_PLAYED)
        assertEquals(listOf("id_c", "id_b", "id_a"), sorted.map { it.id })
    }

    @Test
    fun sortsByDurationDescendingWithTitleAndArtistTieBreaker() {
        val sorted = LibrarySortPolicy.sort(all, LibrarySortOrder.DURATION_DESC)
        assertEquals(listOf("id_c", "id_b", "id_a"), sorted.map { it.id })
    }
}
