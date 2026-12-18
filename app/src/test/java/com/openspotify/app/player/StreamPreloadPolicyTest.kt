package com.openspotify.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamPreloadPolicyTest {
    @Test
    fun fiveSecondsAtLowAudioBitrateNeedsAboutSixtyKilobytes() {
        assertEquals(60_000L, StreamPreloadPolicy.bytesForFiveSeconds(96))
    }

    @Test
    fun preloadingIsDisabledForDataSaverOfflineAndDownloadedTracks() {
        assertFalse(StreamPreloadPolicy.shouldPreload(dataSaverActive = true, offlineOnly = false, downloaded = false))
        assertFalse(StreamPreloadPolicy.shouldPreload(dataSaverActive = false, offlineOnly = true, downloaded = false))
        assertFalse(StreamPreloadPolicy.shouldPreload(dataSaverActive = false, offlineOnly = false, downloaded = true))
        assertTrue(StreamPreloadPolicy.shouldPreload(dataSaverActive = false, offlineOnly = false, downloaded = false))
    }
}
