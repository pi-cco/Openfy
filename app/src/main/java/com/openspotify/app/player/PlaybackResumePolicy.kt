package com.openspotify.app.player

internal object PlaybackResumePolicy {
    fun positionToRestore(
        savedTrackId: String?,
        trackId: String,
        savedPositionMs: Long,
        durationMs: Long
    ): Long {
        if (savedTrackId != trackId || savedPositionMs <= 0L) return 0L
        return if (durationMs > 0L) savedPositionMs.coerceAtMost(durationMs) else savedPositionMs
    }
}
