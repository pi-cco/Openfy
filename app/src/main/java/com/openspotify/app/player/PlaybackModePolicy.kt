package com.openspotify.app.player

import com.openspotify.app.data.model.Track
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal object PlaybackModePolicy {
    enum class NextAction {
        HISTORY,
        QUEUE,
        SMART,
        NONE
    }

    enum class ShuffleOwner {
        NONE,
        LOCAL,
        GLOBAL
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

    fun shuffleOwner(shuffle: Boolean, globalShuffle: Boolean): ShuffleOwner = when {
        globalShuffle -> ShuffleOwner.GLOBAL
        shuffle -> ShuffleOwner.LOCAL
        else -> ShuffleOwner.NONE
    }

    fun playerShuffleEnabled(shuffle: Boolean, globalShuffle: Boolean): Boolean =
        shuffleOwner(shuffle, globalShuffle) == ShuffleOwner.LOCAL

    /** Only global shuffle replaces an exhausted queue with cross-collection recommendations. */
    fun usesGlobalRecommendation(globalShuffle: Boolean, localShuffle: Boolean): Boolean =
        shuffleOwner(localShuffle, globalShuffle) == ShuffleOwner.GLOBAL

    suspend fun resolveUris(
        tracks: List<Track>,
        localUris: Map<String, String>,
        offlineOnly: Boolean,
        maxConcurrency: Int = 4,
        resolveRemote: suspend (Track) -> String
    ): Map<String, String>? {
        if (tracks.isEmpty()) return emptyMap()
        if (offlineOnly && tracks.any { localUris[it.id].isNullOrBlank() }) {
            return null
        }
        val remoteTracks = tracks
            .filter { localUris[it.id].isNullOrBlank() }
            .distinctBy { it.id }
        val remoteUris = if (remoteTracks.isEmpty()) {
            emptyMap()
        } else {
            val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
            coroutineScope {
                remoteTracks.map { track ->
                    async {
                        semaphore.withPermit {
                            track.id to resolveRemote(track)
                        }
                    }
                }.awaitAll().toMap()
            }
        }
        val ordered = LinkedHashMap<String, String>(tracks.size)
        for (track in tracks) {
            val localUri = localUris[track.id]?.takeIf { it.isNotBlank() }
            ordered[track.id] = localUri ?: remoteUris.getValue(track.id)
        }
        return ordered
    }
}
