package com.openspotify.app.ui

import com.openspotify.app.data.db.DownloadedTrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFeedPolicyTest {
    private fun entity(
        id: String,
        title: String = "Track $id",
        artist: String = "Artist",
        album: String = "Album",
        genre: String = "Rock",
        playCount: Int = 0,
        lastPlayedAt: Long = 0L,
        addedAt: Long = 100L
    ) = DownloadedTrackEntity(
        id = id,
        title = title,
        artist = artist,
        durationSeconds = 180L,
        thumbnailUrl = null,
        localPath = "/tmp/$id.mp3",
        album = album,
        genre = genre,
        playCount = playCount,
        lastPlayedAt = lastPlayedAt,
        addedAt = addedAt
    )

    @Test
    fun filterNamedExcludesUncategorizedWhenNamedEntriesExist() {
        val albums = listOf("Uncategorized", "Dark Side of the Moon", "Unknown album", "   ", "Kind of Blue")
        val filtered = HomeFeedPolicy.filterNamed(albums) { it }
        assertEquals(listOf("Dark Side of the Moon", "Kind of Blue"), filtered)
    }

    @Test
    fun filterNamedKeepsPlaceholdersWhenNoNamedEntriesExist() {
        val onlyPlaceholders = listOf("Uncategorized", "Unknown artist")
        val filtered = HomeFeedPolicy.filterNamed(onlyPlaceholders) { it }
        assertEquals(onlyPlaceholders, filtered)
    }

    @Test
    fun filterNamedGroupsFiltersLibraryGroups() {
        val groups = listOf(
            AppViewModel.LibraryGroup("Uncategorized", null, listOf(entity("1"))),
            AppViewModel.LibraryGroup("Lo-fi", null, listOf(entity("2")))
        )
        val filtered = HomeFeedPolicy.filterNamedGroups(groups)
        assertEquals(listOf("Lo-fi"), filtered.map { it.name })
    }

    @Test
    fun topPlayedRanksAndLimitsWithDeterministicTies() {
        val tracks = listOf(
            entity("zero", title = "Never Played", playCount = 0),
            entity("a", title = "Beta", playCount = 5, lastPlayedAt = 200L),
            entity("b", title = "Alpha", playCount = 5, lastPlayedAt = 200L),
            entity("c", title = "Recent Tie", playCount = 5, lastPlayedAt = 300L),
            entity("d", title = "Top Hit", playCount = 12, lastPlayedAt = 100L)
        )
        val top = HomeFeedPolicy.topPlayed(tracks, limit = 3)
        assertEquals(listOf("d", "c", "b"), top.map { it.id })
    }

    @Test
    fun hasPlayableTargetHandlesPlaylistAndLikedWithoutDownloadedTracks() {
        assertTrue(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.PLAYLIST, emptyList(), playlistId = "pl-1"))
        assertFalse(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.PLAYLIST, emptyList(), playlistId = null))
        assertTrue(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.LIKED, emptyList()))
        assertFalse(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.ALBUM, emptyList()))
        assertTrue(HomeFeedPolicy.hasPlayableTarget(HomeFeedKind.ALBUM, listOf(entity("1"))))
    }
}
