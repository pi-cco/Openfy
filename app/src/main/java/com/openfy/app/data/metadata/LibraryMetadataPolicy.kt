package com.openfy.app.data.metadata

import com.openfy.app.data.model.Track
import com.openfy.app.data.search.TrackTitleParser

object LibraryMetadataPolicy {
    // Older versions sometimes saved the full label in one field and a credit in the other.
    // A standalone title/artist pair contains no evidence of which way round it belongs.
    fun clean(track: Track): Track {
        if (!track.hasCredits()) return track
        val title = track.title.trim()
        val artist = TrackTitleParser.cleanCredit(track.artist)
        if (artist.isBlank()) return track.copy(artist = "Unknown artist")
        val cleanTitle = TrackTitleParser.withoutRepeat(title, artist)
        val cleanArtist = if (cleanTitle == title) TrackTitleParser.withoutRepeat(artist, title) else artist
        if (cleanArtist.isBlank() || cleanTitle.isBlank()) return track
        return track.copy(title = cleanTitle, artist = cleanArtist)
    }

    fun suggest(saved: Track, results: List<Track>, copies: List<Track> = listOf(saved)): Track? {
        if (saved.id.isBlank()) return null
        val albums = copies.mapNotNull { it.album?.takeUnless { name ->
            name.isBlank() || name.equals("Uncategorized", true)
        } }.distinct()
        return results
            .filter { it.id == saved.id && it.hasCredits() }
            .map {
                val album = it.album?.trim()?.takeUnless { name ->
                    name.isEmpty() || name.equals("Uncategorized", true)
                }
                if (album == null && albums.size > 1) return null
                saved.copy(
                    title = it.title.trim(),
                    artist = it.artist.trim(),
                    album = album ?: albums.singleOrNull() ?: saved.album
                )
            }
            .distinct().singleOrNull()?.takeIf { proposed ->
                copies.any { it.title != proposed.title || it.artist != proposed.artist || it.album != proposed.album }
            }
    }

    private fun Track.hasCredits() = title.isNotBlank() && !title.trim().equals("Untitled", true) &&
        artist.isNotBlank() && !artist.trim().equals("Unknown artist", true)
}
