package com.openspotify.app.player

import com.openspotify.app.data.model.Track

internal object PlaybackModePolicy {
    enum class NextAction {
        HISTORY,
        QUEUE,
        SMART,
        NONE
    }

    fun nextAction(
        hasHistoryTarget: Boolean,
        hasNextMediaItem: Boolean,
        repeatEnabled: Boolean = false,
        hasRecommendation: Boolean
    ): NextAction = when {
        hasHistoryTarget -> NextAction.HISTORY
        hasNextMediaItem || repeatEnabled -> NextAction.QUEUE
        hasRecommendation -> NextAction.SMART
        else -> NextAction.NONE
    }

    fun playbackEndAction(
        hasNextMediaItem: Boolean,
        repeatEnabled: Boolean,
        hasRecommendation: Boolean
    ): NextAction = nextAction(
        hasHistoryTarget = false,
        hasNextMediaItem = hasNextMediaItem,
        repeatEnabled = repeatEnabled,
        hasRecommendation = hasRecommendation
    )

    fun playerShuffleEnabled(shuffle: Boolean, globalShuffle: Boolean): Boolean =
        shuffle && !globalShuffle

    suspend fun resolveUris(
        tracks: List<Track>,
        localUris: Map<String, String>,
        offlineOnly: Boolean,
        resolveRemote: suspend (Track) -> String
    ): Map<String, String>? {
        val result = mutableMapOf<String, String>()
        for (track in tracks) {
            val localUri = localUris[track.id]?.takeIf { it.isNotBlank() }
            if (localUri != null) {
                result[track.id] = localUri
            } else {
                if (offlineOnly) return null
                result[track.id] = resolveRemote(track)
            }
        }
        return result
    }
}
