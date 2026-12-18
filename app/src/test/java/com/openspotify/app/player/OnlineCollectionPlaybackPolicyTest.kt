package com.openspotify.app.player

import com.openspotify.app.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnlineCollectionPlaybackPolicyTest {
    private val album = listOf(
        Track(id = "one", title = "One"),
        Track(id = "two", title = "Two"),
        Track(id = "three", title = "Three")
    )

    @Test
    fun selectedOnlineAlbumTrackAdvancesToTheFollowingTrack() {
        assertEquals(
            "two",
            OnlineCollectionPlaybackPolicy.nextSequentialTrack(
                tracks = album,
                currentTrackId = "one",
                repeatEnabled = false
            )?.id
        )
    }

    @Test
    fun albumWrapsOnlyWhenRepeatIsEnabled() {
        assertNull(
            OnlineCollectionPlaybackPolicy.nextSequentialTrack(
                tracks = album,
                currentTrackId = "three",
                repeatEnabled = false
            )
        )
        assertEquals(
            "one",
            OnlineCollectionPlaybackPolicy.nextSequentialTrack(
                tracks = album,
                currentTrackId = "three",
                repeatEnabled = true
            )?.id
        )
    }

    @Test
    fun singleTrackCollectionDoesNotSelectItselfAsNext() {
        assertNull(
            OnlineCollectionPlaybackPolicy.nextSequentialTrack(
                tracks = album.take(1),
                currentTrackId = "one",
                repeatEnabled = true
            )
        )
    }
}
