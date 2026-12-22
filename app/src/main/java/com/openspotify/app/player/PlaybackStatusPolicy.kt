package com.openspotify.app.player

/**
 * Pure playback-status decisions shared between the player controller and UI.
 *
 * Errors are only meaningful when playback is stopped/paused and no recovery or
 * buffering is in progress. Once playback is actually running again, any stale
 * error message should be cleared.
 */
object PlaybackStatusPolicy {
    fun shouldClearErrorOnPlaying(isPlaying: Boolean, isResolving: Boolean = false): Boolean =
        isPlaying && !isResolving

    fun shouldShowError(
        error: String?,
        isPlaying: Boolean,
        isBuffering: Boolean,
        isResolving: Boolean
    ): Boolean {
        if (error.isNullOrBlank()) return false
        return !isPlaying && !isBuffering && !isResolving
    }
}
