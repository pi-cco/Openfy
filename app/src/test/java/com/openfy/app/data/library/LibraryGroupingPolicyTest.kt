package com.openfy.app.data.library

import com.openfy.app.data.db.DownloadedTrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LibraryGroupingPolicyTest {
    private fun song(id: String, artist: String, album: String) =
        DownloadedTrackEntity(id, "Home", artist, 200, null, "/music/$id", album)

    @Test
    fun namesakeAlbumsStaySeparateWhileEquivalentCreditsAndTitlesGroupTogether() {
        val songs = listOf(
            song("1", "Nova", "Greatest Hits"),
            song("2", "River", "Greatest Hits"),
            song("3", " NOVA  ", " greatest  HITS "),
            song("4", "Nova (feat. River)", "Greatest Hits")
        )
        val groups = songs.groupBy(LibraryGroupingPolicy::albumKey)
        assertEquals(listOf(listOf("1", "3", "4"), listOf("2")), groups.values.map { group -> group.map { it.id } })
        assertEquals("Nova", LibraryGroupingPolicy.albumArtist(songs.last()))
        assertEquals("Nova (feat. River)", songs.last().artist)
    }

    @Test
    fun leadArtistGroupingPreservesBandNamesAndDistinctPunctuation() {
        assertEquals("Nova & River", LibraryGroupingPolicy.artistName("Nova & River ft. Dawn"))
        assertEquals("Nova, River", LibraryGroupingPolicy.artistName("Nova, River"))
        assertNotEquals(LibraryGroupingPolicy.albumKey("Nova", "+"), LibraryGroupingPolicy.albumKey("Nova", "-"))
        assertNotEquals(LibraryGroupingPolicy.albumKey("A|B", "C"), LibraryGroupingPolicy.albumKey("A", "B|C"))
    }

    @Test
    fun unclassifiedTracksShareOneBucketWithoutBorrowingTheFirstArtist() {
        val songs = listOf(song("1", "Nova", ""), song("2", "River", "Uncategorized"))
        assertEquals(1, songs.groupBy(LibraryGroupingPolicy::albumKey).size)
        assertEquals("", LibraryGroupingPolicy.albumArtist(songs.first()))
    }
}
