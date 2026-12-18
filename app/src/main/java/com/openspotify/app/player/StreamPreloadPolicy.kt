package com.openspotify.app.player

internal object StreamPreloadPolicy {
    private const val PREFETCH_DURATION_SECONDS = 5L
    private const val MIN_BITRATE_KBPS = 32
    private const val MAX_BITRATE_KBPS = 320

    fun shouldPreload(dataSaverActive: Boolean, offlineOnly: Boolean, downloaded: Boolean): Boolean =
        !dataSaverActive && !offlineOnly && !downloaded

    fun bytesForFiveSeconds(bitrateKbps: Int): Long {
        val boundedBitrate = bitrateKbps.coerceIn(MIN_BITRATE_KBPS, MAX_BITRATE_KBPS)
        return (boundedBitrate * 1_000L * PREFETCH_DURATION_SECONDS + 7) / 8
    }
}
