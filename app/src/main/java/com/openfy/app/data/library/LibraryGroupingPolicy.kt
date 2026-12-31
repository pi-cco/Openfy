package com.openfy.app.data.library

import com.openfy.app.data.db.DownloadedTrackEntity
import java.util.Locale

internal object LibraryGroupingPolicy {
    private val spaces = Regex("""\s+""")
    private val guestCredit = Regex("""\s+[(\[]?(?:feat\.?|ft\.?|featuring)\s+""", RegexOption.IGNORE_CASE)

    // Keep the full credit on the song. Only explicit guest credits identify a lead
    // artist reliably enough for grouping. Commas and ampersands can be band names.
    fun artistName(credit: String): String {
        val name = credit.trim().replace(spaces, " ")
        return guestCredit.find(name)?.let { name.substring(0, it.range.first) }
            ?: name.ifBlank { "Unknown artist" }
    }

    fun artistKey(credit: String): String = artistName(credit).lowercase(Locale.ROOT)

    fun albumName(album: String?): String =
        album.orEmpty().trim().replace(spaces, " ")
            .takeUnless { it.isBlank() || it.equals("Unknown album", ignoreCase = true) }
            ?: "Uncategorized"

    fun albumArtist(track: DownloadedTrackEntity): String =
        if (albumName(track.album).equals("Uncategorized", ignoreCase = true)) ""
        else artistName(track.artist)

    fun albumKey(track: DownloadedTrackEntity): String = albumKey(track.artist, track.album)

    fun albumKey(credit: String, album: String?): String {
        val title = albumName(album).lowercase(Locale.ROOT)
        if (title == "uncategorized") return title
        val artist = artistKey(credit)
        // A length prefix keeps the key unambiguous even if artist or title contains a separator.
        return "${artist.length}:$artist$title"
    }
}
