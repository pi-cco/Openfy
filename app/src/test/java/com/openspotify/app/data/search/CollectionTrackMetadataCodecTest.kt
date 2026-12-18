package com.openspotify.app.data.search

import com.openspotify.app.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CollectionTrackMetadataCodecTest {
    @Test
    fun cachedTracksKeepMetadataButNeverPersistLocalAudioPaths() {
        val source = CollectionTrackSnapshot(
            updatedAtMillis = 1234L,
            tracks = listOf(
                Track(
                    id = "youtube-id",
                    title = "Song",
                    artist = "Artist",
                    durationSeconds = 210L,
                    thumbnailUrl = "https://images.example/song.jpg",
                    sourceUrl = "https://www.youtube.com/watch?v=youtube-id",
                    localPath = "private/audio/song.m4a",
                    album = "Album"
                )
            )
        )

        val encoded = CollectionTrackMetadataCodec.encode(source)
        val decoded = CollectionTrackMetadataCodec.decode(encoded)

        assertNotNull(decoded)
        assertEquals(1234L, decoded?.updatedAtMillis)
        assertEquals("youtube-id", decoded?.tracks?.single()?.id)
        assertEquals("Song", decoded?.tracks?.single()?.title)
        assertEquals("Artist", decoded?.tracks?.single()?.artist)
        assertEquals(210L, decoded?.tracks?.single()?.durationSeconds)
        assertEquals("Album", decoded?.tracks?.single()?.album)
        assertNull(decoded?.tracks?.single()?.localPath)
        assertFalse(encoded.contains("private/audio/song.m4a"))
        assertFalse(encoded.contains("localPath"))
    }
}
