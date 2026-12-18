package com.openspotify.app.data.download

import com.openspotify.app.data.model.DownloadQueueItem
import com.openspotify.app.data.model.DownloadState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadQueueCodecTest {
    @Test
    fun roundTripPreservesTrackMetadataFields() {
        val items = listOf(
            DownloadQueueItem(
                id = "t1_100",
                trackId = "t1",
                title = "Midnight City",
                artist = "M83",
                state = DownloadState.DOWNLOADING,
                sourceUrl = "https://www.youtube.com/watch?v=t1",
                durationSeconds = 243L,
                thumbnailUrl = "https://i.ytimg.com/vi/t1/hqdefault.jpg",
                album = "Hurry Up, We're Dreaming",
                genre = "Electronic"
            ),
            DownloadQueueItem(
                id = "t2_200",
                trackId = "t2",
                title = "Outro",
                artist = "M83",
                state = DownloadState.QUEUED,
                sourceUrl = null,
                durationSeconds = 0L,
                thumbnailUrl = null,
                album = null,
                genre = null
            )
        )

        val encoded = DownloadQueueCodec.encode(items)
        val decoded = DownloadQueueCodec.decode(encoded)

        assertEquals(2, decoded.size)

        val first = decoded[0]
        assertEquals("t1_100", first.id)
        assertEquals("t1", first.trackId)
        assertEquals("Midnight City", first.title)
        assertEquals("M83", first.artist)
        assertEquals(DownloadState.QUEUED, first.state)
        assertEquals("https://www.youtube.com/watch?v=t1", first.sourceUrl)
        assertEquals(243L, first.durationSeconds)
        assertEquals("https://i.ytimg.com/vi/t1/hqdefault.jpg", first.thumbnailUrl)
        assertEquals("Hurry Up, We're Dreaming", first.album)
        assertEquals("Electronic", first.genre)

        val second = decoded[1]
        assertEquals("t2_200", second.id)
        assertEquals("t2", second.trackId)
        assertEquals(DownloadState.QUEUED, second.state)
        assertNull(second.sourceUrl)
        assertEquals(0L, second.durationSeconds)
        assertNull(second.thumbnailUrl)
        assertNull(second.album)
        assertNull(second.genre)
    }

    @Test
    fun decodeHandlesInvalidJsonGracefully() {
        assertTrue(DownloadQueueCodec.decode("not-json").isEmpty())
        assertTrue(DownloadQueueCodec.decode("[{\"id\":\"\",\"trackId\":\"t1\"}]").isEmpty())
    }
}
