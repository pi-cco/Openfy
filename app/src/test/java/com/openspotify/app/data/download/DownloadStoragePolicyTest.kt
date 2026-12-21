package com.openspotify.app.data.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DownloadStoragePolicyTest {
    private val internal = StorageOption(
        kind = DownloadStorageKind.INTERNAL,
        id = "internal",
        label = "Internal storage",
        directory = File("/storage/emulated/0/Android/data/com.openspotify.app/files/Music/OpenSpotify"),
        freeBytes = 10_000_000_000L
    )
    private val sdCard = StorageOption(
        kind = DownloadStorageKind.SD_CARD,
        id = "sd:/storage/1234-5678",
        label = "SD card",
        directory = File("/storage/1234-5678/Android/data/com.openspotify.app/files/Music/OpenSpotify"),
        freeBytes = 50_000_000_000L
    )

    @Test
    fun resolvesInternalWhenPreferred() {
        val resolved = DownloadStoragePolicy.resolveTarget(
            options = listOf(internal, sdCard),
            preferredId = internal.id,
            preferredKind = DownloadStorageKind.INTERNAL
        )
        assertEquals(internal.directory, resolved.directory)
        assertFalse(resolved.usedFallback)
        assertNull(resolved.warningMessage)
    }

    @Test
    fun resolvesSdCardWhenAvailable() {
        val resolved = DownloadStoragePolicy.resolveTarget(
            options = listOf(internal, sdCard),
            preferredId = sdCard.id,
            preferredKind = DownloadStorageKind.SD_CARD
        )
        assertEquals(sdCard.directory, resolved.directory)
        assertFalse(resolved.usedFallback)
        assertNull(resolved.warningMessage)
    }

    @Test
    fun fallsBackToInternalWithWarningWhenSdCardUnavailable() {
        val resolved = DownloadStoragePolicy.resolveTarget(
            options = listOf(internal),
            preferredId = sdCard.id,
            preferredKind = DownloadStorageKind.SD_CARD
        )
        assertEquals(internal.directory, resolved.directory)
        assertTrue(resolved.usedFallback)
        assertNotNull(resolved.warningMessage)
    }

    @Test
    fun countsTracksSittingOutsideSdCardWhenSdReturns() {
        val paths = listOf(
            File(internal.directory, "a.m4a").path,
            File(internal.directory, "b.m4a").path,
            File(sdCard.directory, "c.m4a").path
        )
        assertEquals(
            2,
            DownloadStoragePolicy.countTracksOutsideTarget(
                preferredKind = DownloadStorageKind.SD_CARD,
                sdOption = sdCard,
                localPaths = paths
            )
        )
        assertEquals(
            0,
            DownloadStoragePolicy.countTracksOutsideTarget(
                preferredKind = DownloadStorageKind.INTERNAL,
                sdOption = sdCard,
                localPaths = paths
            )
        )
        assertEquals(
            0,
            DownloadStoragePolicy.countTracksOutsideTarget(
                preferredKind = DownloadStorageKind.SD_CARD,
                sdOption = null,
                localPaths = paths
            )
        )
    }
}
