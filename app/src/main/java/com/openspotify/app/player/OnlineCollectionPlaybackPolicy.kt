package com.openspotify.app.player

import com.openspotify.app.data.model.Track

internal object OnlineCollectionPlaybackPolicy {
    fun nextSequentialTrack(
        tracks: List<Track>,
        currentTrackId: String,
        repeatEnabled: Boolean
    ): Track? {
        val currentIndex = tracks.indexOfFirst { it.id == currentTrackId }
        if (currentIndex < 0) return null

        val nextIndex = currentIndex + 1
        if (nextIndex < tracks.size) return tracks[nextIndex]
        if (repeatEnabled && tracks.size > 1) return tracks.firstOrNull { it.id != currentTrackId }
        return null
    }
}
