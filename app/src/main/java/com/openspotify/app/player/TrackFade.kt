package com.openspotify.app.player

internal object PlaybackSettings {
    const val KEY_CROSSFADE_SECONDS = "crossfade_seconds"
    const val DEFAULT_CROSSFADE_SECONDS = 0
    const val MAX_CROSSFADE_SECONDS = 12
}

internal object TrackFade {
    fun fadeOutGain(
        positionMs: Long,
        durationMs: Long,
        fadeMs: Long,
        hasNextTrack: Boolean
    ): Float {
        if (!hasNextTrack || durationMs <= 0 || fadeMs <= 0) return 1f
        val effectiveFadeMs = minOf(fadeMs, durationMs / 2)
        if (effectiveFadeMs <= 0) return 1f
        val fadeStartMs = durationMs - effectiveFadeMs
        return (1f - (positionMs - fadeStartMs).toFloat() / effectiveFadeMs)
            .coerceIn(0f, 1f)
    }

    fun fadeInGain(positionMs: Long, fadeStartPositionMs: Long, fadeMs: Long): Float {
        if (fadeMs <= 0 || positionMs < fadeStartPositionMs) return 1f
        return ((positionMs - fadeStartPositionMs).toFloat() / fadeMs).coerceIn(0f, 1f)
    }
}
