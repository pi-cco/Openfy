package com.openspotify.app.data.importer

import com.openspotify.app.data.model.Track

/**
 * Policy identifying tracks whose metadata was imported or fetched from a non-YouTube catalog
 * and must be resolved to a playable YouTube track before streaming or downloading.
 */
object DeferredTrackResolutionPolicy {
    const val PREFIX_DEEZER_TRACK = "deezer-track:"
    const val PREFIX_SPOTIFY_TRACK = "sp:"
    const val PREFIX_IMPORTED_TRACK = "imp:"

    const val SOURCE_DEEZER_ALBUM = "https://api.deezer.com/album/"
    const val SOURCE_SPOTIFY_TRACK = "https://open.spotify.com/track/"
    const val SOURCE_OPENFY_RESOLVE = "openfy://resolve"

    fun requiresResolution(track: Track): Boolean =
        track.id.startsWith(PREFIX_DEEZER_TRACK) ||
            track.sourceUrl?.startsWith(SOURCE_DEEZER_ALBUM) == true ||
            isImportedTrack(track)

    fun isImportedTrack(track: Track): Boolean =
        track.id.startsWith(PREFIX_SPOTIFY_TRACK) ||
            track.id.startsWith(PREFIX_IMPORTED_TRACK) ||
            track.sourceUrl?.startsWith(SOURCE_SPOTIFY_TRACK) == true ||
            track.sourceUrl?.startsWith(SOURCE_OPENFY_RESOLVE) == true
}
