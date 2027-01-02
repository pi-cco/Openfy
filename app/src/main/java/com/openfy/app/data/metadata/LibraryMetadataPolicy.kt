package com.openfy.app.data.metadata

import com.openfy.app.data.model.Track
import com.openfy.app.data.search.SourceCredits
import com.openfy.app.data.search.TrackTitleParser

object LibraryMetadataPolicy {
    private val keptTitleSuffix = Regex(""" \([0-9]+\)$""")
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
        val source = SourceCredits.sourceIdFor(saved.id) ?: saved.id
        val keptSuffix = if (source != saved.id) keptTitleSuffix.find(saved.title.trim())?.value else null
        val albums = copies.mapNotNull { it.album?.takeUnless { name ->
            name.isBlank() || name.equals("Uncategorized", true)
        } }.distinct()
        return results
            .filter { it.id == source && it.hasCredits() }
            .map {
                val album = it.album?.trim()?.takeUnless { name ->
                    name.isEmpty() || name.equals("Uncategorized", true)
                }
                saved.copy(
                    title = it.title.trim().let { title ->
                        if (keptSuffix == null || title.endsWith(keptSuffix)) title else title + keptSuffix
                    },
                    artist = it.artist.trim(),
                    album = album ?: albums.singleOrNull() ?: saved.album.takeIf { albums.isEmpty() }
                )
            }
            .distinct().singleOrNull()?.takeIf { proposed ->
                copies.any {
                    it.title != proposed.title || it.artist != proposed.artist ||
                        (proposed.album != null && it.album != proposed.album)
                }
            }
    }

    private fun Track.hasCredits() = title.isNotBlank() && !title.trim().equals("Untitled", true) &&
        artist.isNotBlank() && !artist.trim().equals("Unknown artist", true)
}
