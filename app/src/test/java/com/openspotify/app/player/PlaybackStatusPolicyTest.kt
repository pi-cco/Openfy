package com.openspotify.app.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackStatusPolicyTest {
    @Test
    fun errorIsVisibleWhenPausedAndNotBusy() {
        assertTrue(
            PlaybackStatusPolicy.shouldShowError(
                error = "Network connection failed.",
                isPlaying = false,
                isBuffering = false,
                isResolving = false
            )
        )
        assertFalse(
            PlaybackStatusPolicy.shouldShowError(
                error = null,
                isPlaying = false,
                isBuffering = false,
                isResolving = false
            )
        )
        assertFalse(
            PlaybackStatusPolicy.shouldShowError(
                error = "   ",
                isPlaying = false,
                isBuffering = false,
                isResolving = false
            )
        )
    }

    @Test
    fun errorIsHiddenWhilePlayingBufferingOrResolving() {
        val error = "Stream expired. Tap play to retry."
        assertFalse(
            PlaybackStatusPolicy.shouldShowError(
                error = error,
                isPlaying = true,
                isBuffering = false,
                isResolving = false
            )
        )
        assertFalse(
            PlaybackStatusPolicy.shouldShowError(
                error = error,
                isPlaying = false,
                isBuffering = true,
                isResolving = false
            )
        )
        assertFalse(
            PlaybackStatusPolicy.shouldShowError(
                error = error,
                isPlaying = false,
                isBuffering = false,
                isResolving = true
            )
        )
    }

    @Test
    fun errorClearsWhenPlaybackStarts() {
        assertTrue(PlaybackStatusPolicy.shouldClearErrorOnPlaying(isPlaying = true))
        assertFalse(PlaybackStatusPolicy.shouldClearErrorOnPlaying(isPlaying = false))
        assertTrue(
            PlaybackStatusPolicy.shouldClearErrorOnPlaying(
                isPlaying = true,
                isResolving = false
            )
        )
        assertFalse(
            PlaybackStatusPolicy.shouldClearErrorOnPlaying(
                isPlaying = true,
                isResolving = true
            )
        )
    }
}
