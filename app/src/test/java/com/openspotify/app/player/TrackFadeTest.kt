package com.openspotify.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackFadeTest {
    @Test
    fun fadeOutReachesZeroAtTheEndOfAQueuedTrack() {
        assertEquals(
            0f,
            TrackFade.fadeOutGain(
                positionMs = 10_000,
                durationMs = 10_000,
                fadeMs = 2_000,
                hasNextTrack = true
            ),
            0.001f
        )
    }

    @Test
    fun fadeOutStartsAtFullVolumeAtTheConfiguredWindow() {
        assertEquals(
            1f,
            TrackFade.fadeOutGain(
                positionMs = 8_000,
                durationMs = 10_000,
                fadeMs = 2_000,
                hasNextTrack = true
            ),
            0.001f
        )
    }

    @Test
    fun lastTrackDoesNotFadeOutWithoutARepeatOrQueuedSuccessor() {
        assertEquals(
            1f,
            TrackFade.fadeOutGain(
                positionMs = 9_500,
                durationMs = 10_000,
                fadeMs = 2_000,
                hasNextTrack = false
            ),
            0.001f
        )
    }

    @Test
    fun fadeInRisesFromSilenceToFullVolume() {
        assertEquals(0f, TrackFade.fadeInGain(0, 0, 2_000), 0.001f)
        assertEquals(0.5f, TrackFade.fadeInGain(1_000, 0, 2_000), 0.001f)
        assertEquals(1f, TrackFade.fadeInGain(2_000, 0, 2_000), 0.001f)
    }

    @Test
    fun shortTracksUseAClampedFadeWindow() {
        assertEquals(
            0f,
            TrackFade.fadeOutGain(
                positionMs = 4_000,
                durationMs = 4_000,
                fadeMs = 10_000,
                hasNextTrack = true
            ),
            0.001f
        )
    }

    @Test
    fun fadeInGainNeverMutesWhenPositionIsBeforeFadeStart() {
        assertEquals(
            1f,
            TrackFade.fadeInGain(
                positionMs = 500,
                fadeStartPositionMs = 180_000,
                fadeMs = 2_000
            ),
            0.001f
        )
        assertEquals(
            1f,
            TrackFade.fadeInGain(
                positionMs = 1_500,
                fadeStartPositionMs = 2_000,
                fadeMs = 2_000
            ),
            0.001f
        )
    }

    @Test
    fun zeroFadeDurationAlwaysReturnsFullVolume() {
        assertEquals(1f, TrackFade.fadeInGain(0, 0, 0), 0.001f)
        assertEquals(1f, TrackFade.fadeOutGain(9_500, 10_000, 0, hasNextTrack = true), 0.001f)
    }
}
