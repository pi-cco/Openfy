package com.openspotify.app.player

import com.openspotify.app.data.model.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackModePolicyTest {
    @Test
    fun manualNextAdvancesTheQueueBeforeRequestingRecommendations() {
        assertEquals(
            PlaybackModePolicy.NextAction.QUEUE,
            PlaybackModePolicy.nextAction(
                hasHistoryTarget = false,
                hasNextMediaItem = true,
                hasRecommendation = true
            )
        )
    }

    @Test
    fun endingARemoteContainerAdvancesItsQueueBeforeRequestingRecommendations() {
        assertEquals(
            PlaybackModePolicy.NextAction.QUEUE,
            PlaybackModePolicy.playbackEndAction(
                hasNextMediaItem = true,
                repeatEnabled = false,
                hasRecommendation = true
            )
        )
    }

    @Test
    fun manualNextRequestsARecommendationWhenTheQueueIsExhausted() {
        assertEquals(
            PlaybackModePolicy.NextAction.SMART,
            PlaybackModePolicy.nextAction(
                hasHistoryTarget = false,
                hasNextMediaItem = false,
                hasRecommendation = true
            )
        )
    }

    @Test
    fun historyNavigationStillTakesPrecedenceOverQueueAdvancement() {
        assertEquals(
            PlaybackModePolicy.NextAction.HISTORY,
            PlaybackModePolicy.nextAction(
                hasHistoryTarget = true,
                hasNextMediaItem = true,
                hasRecommendation = true
            )
        )
    }

    @Test
    fun globalShuffleOwnsOrderingWhenBothShuffleModesAreEnabled() {
        assertFalse(PlaybackModePolicy.playerShuffleEnabled(shuffle = true, globalShuffle = true))
        assertTrue(PlaybackModePolicy.playerShuffleEnabled(shuffle = true, globalShuffle = false))
        assertFalse(PlaybackModePolicy.playerShuffleEnabled(shuffle = false, globalShuffle = true))
        assertFalse(PlaybackModePolicy.playerShuffleEnabled(shuffle = false, globalShuffle = false))
    }

    @Test
    fun manualNextDoesNothingWhenTheQueueAndRecommendationsAreExhausted() {
        assertEquals(
            PlaybackModePolicy.NextAction.NONE,
            PlaybackModePolicy.nextAction(
                hasHistoryTarget = false,
                hasNextMediaItem = false,
                hasRecommendation = false
            )
        )
    }

    @Test
    fun repeatAtTheQueueBoundaryCyclesTheExistingQueue() {
        assertEquals(
            PlaybackModePolicy.NextAction.QUEUE,
            PlaybackModePolicy.nextAction(
                hasHistoryTarget = false,
                hasNextMediaItem = false,
                repeatEnabled = true,
                hasRecommendation = true
            )
        )
    }

    @Test
    fun remoteQueueResolutionKeepsEveryPlaylistTrackPlayable() = runBlocking {
        val tracks = listOf(
            Track(id = "one", title = "One"),
            Track(id = "two", title = "Two"),
            Track(id = "three", title = "Three")
        )
        val resolved = PlaybackModePolicy.resolveUris(
            tracks = tracks,
            localUris = emptyMap(),
            offlineOnly = false
        ) { track -> "https://audio.test/${track.id}" }

        assertEquals(
            mapOf(
                "one" to "https://audio.test/one",
                "two" to "https://audio.test/two",
                "three" to "https://audio.test/three"
            ),
            resolved
        )
    }

    @Test
    fun offlineQueueResolutionRejectsAPlaylistWithMissingTracks() = runBlocking {
        val tracks = listOf(
            Track(id = "one", title = "One"),
            Track(id = "two", title = "Two")
        )

        val resolved = PlaybackModePolicy.resolveUris(
            tracks = tracks,
            localUris = mapOf("one" to "/music/one.mp3"),
            offlineOnly = true
        ) { error("Offline playback must not resolve a remote stream") }

        assertEquals(null, resolved)
    }

    @Test
    fun onlineQueueResolutionCombinesLocalAndRemoteTracks() = runBlocking {
        val tracks = listOf(
            Track(id = "one", title = "One"),
            Track(id = "two", title = "Two"),
            Track(id = "three", title = "Three")
        )
        val resolved = PlaybackModePolicy.resolveUris(
            tracks = tracks,
            localUris = mapOf("two" to "/music/two.mp3"),
            offlineOnly = false
        ) { track -> "https://audio.test/${track.id}" }

        assertEquals(
            mapOf(
                "one" to "https://audio.test/one",
                "two" to "/music/two.mp3",
                "three" to "https://audio.test/three"
            ),
            resolved
        )
    }

    @Test
    fun offlineQueueResolutionKeepsACompleteDownloadedPlaylist() = runBlocking {
        val tracks = listOf(
            Track(id = "one", title = "One"),
            Track(id = "two", title = "Two")
        )

        val resolved = PlaybackModePolicy.resolveUris(
            tracks = tracks,
            localUris = mapOf("one" to "/music/one.mp3", "two" to "/music/two.mp3"),
            offlineOnly = true
        ) { error("Downloaded tracks must not resolve a remote stream") }

        assertEquals(
            mapOf("one" to "/music/one.mp3", "two" to "/music/two.mp3"),
            resolved
        )
    }
}
