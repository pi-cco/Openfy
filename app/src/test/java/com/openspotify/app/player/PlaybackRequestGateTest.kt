package com.openspotify.app.player

import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackRequestGateTest {
    @Test
    fun aSlowEarlierTapCannotReplaceTheSongFromTheLatestTap() = runBlocking {
        val gate = PlaybackRequestGate()
        val startedTracks = mutableListOf<String>()
        val firstTap = gate.begin()

        val slowResolution = async {
            delay(40)
            gate.runIfLatest(firstTap) { startedTracks += "first" }
        }

        val secondTap = gate.begin()
        gate.runIfLatest(secondTap) { startedTracks += "second" }
        slowResolution.await()

        assertEquals(listOf("second"), startedTracks)
    }
}
