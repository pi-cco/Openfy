package com.openspotify.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackResumePolicyTest {
    @Test
    fun restoresPositionOnlyForTheSavedTrack() {
        assertEquals(
            42_000L,
            PlaybackResumePolicy.positionToRestore(
                savedTrackId = "track-a",
                trackId = "track-a",
                savedPositionMs = 42_000L,
                durationMs = 180_000L
            )
        )
        assertEquals(
            0L,
            PlaybackResumePolicy.positionToRestore(
                savedTrackId = "track-a",
                trackId = "track-b",
                savedPositionMs = 42_000L,
                durationMs = 180_000L
            )
        )
    }

    @Test
    fun clampsInvalidAndOutOfRangeSavedPositions() {
        assertEquals(
            0L,
            PlaybackResumePolicy.positionToRestore(
                savedTrackId = "track-a",
                trackId = "track-a",
                savedPositionMs = -1L,
                durationMs = 180_000L
            )
        )
        assertEquals(
            180_000L,
            PlaybackResumePolicy.positionToRestore(
                savedTrackId = "track-a",
                trackId = "track-a",
                savedPositionMs = 200_000L,
                durationMs = 180_000L
            )
        )
    }
}
