package com.openfy.app.data.library

import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.importer.ImportedTrackMatchPolicy
import com.openfy.app.data.model.Track
import com.openfy.app.data.search.SourceCredits
import java.util.Locale
import kotlin.math.abs

internal class LocalTrackMatchPolicy(tracks: List<DownloadedTrackEntity>) {
    private val byId = tracks.associateBy { it.id }
    private val bySource = tracks.groupBy { SourceCredits.sourceIdFor(it.id) }
    private val byCredits = tracks.groupBy { ImportedTrackMatchPolicy.normalizeKey(it.artist, it.title) }

    fun match(track: Track): DownloadedTrackEntity? {
        byId[track.id]?.let { return it }
        SourceCredits.sourceIdFor(track.id)?.let { source ->
            // Known recording IDs outrank metadata. A kept copy has the same source.
            return byId[source] ?: bySource[source]?.singleOrNull()
        }

        val key = ImportedTrackMatchPolicy.normalizeKey(track.artist, track.title)
        if (key.isEmpty()) return null
        val album = knownAlbum(track.album)
        return byCredits[key].orEmpty().filter { candidate ->
            val localAlbum = knownAlbum(candidate.album)
            if (album != null && localAlbum != null && album != localAlbum) return@filter false
            val haveBothDurations = track.durationSeconds > 0L && candidate.durationSeconds > 0L
            if (haveBothDurations) abs(track.durationSeconds - candidate.durationSeconds) <= 10
            else album != null && album == localAlbum
        }.singleOrNull()
    }

    private fun knownAlbum(album: String?): String? = LibraryGroupingPolicy.albumName(album)
        .takeUnless { it.equals("Uncategorized", ignoreCase = true) }
        ?.lowercase(Locale.ROOT)
}
