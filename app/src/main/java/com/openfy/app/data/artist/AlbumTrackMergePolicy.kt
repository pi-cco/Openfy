package com.openfy.app.data.artist

import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.library.LibraryGroupingPolicy
import com.openfy.app.data.model.Track
import java.text.Normalizer
import java.util.Locale

sealed interface AlbumSheetTrack {
    val key: String
    val title: String
    val artist: String
    val durationSeconds: Long
    val thumbnailUrl: String?

    data class Downloaded(val entity: DownloadedTrackEntity) : AlbumSheetTrack {
        override val key: String = "dl:${entity.id}"
        override val title: String = entity.title
        override val artist: String = entity.artist
        override val durationSeconds: Long = entity.durationSeconds
        override val thumbnailUrl: String? = entity.thumbnailUrl
    }

    data class OnlineOnly(val track: Track) : AlbumSheetTrack {
        override val key: String = "on:${track.id}"
        override val title: String = track.displayTitle
        override val artist: String = track.displayArtist
        override val durationSeconds: Long = track.durationSeconds
        override val thumbnailUrl: String? = track.thumbnailUrl
    }
}

internal object AlbumTrackMergePolicy {
    fun albumKey(artistName: String, albumTitle: String): String =
        LibraryGroupingPolicy.albumKey(artistName, albumTitle)

    /**
     * Merges downloaded tracks with online catalog tracks for an album.
     * Downloaded tracks keep priority when matched by ID or normalized title
     * and artist. Duplicate library entries are collapsed in catalog order. Any
     * downloaded track absent from the online catalog is appended so nothing in
     * the user's library is ever hidden.
     */
    fun merge(
        downloaded: List<DownloadedTrackEntity>,
        online: List<Track>
    ): List<AlbumSheetTrack> {
        val uniqueDownloaded = queueableTracks(downloaded)
        if (online.isEmpty()) return uniqueDownloaded.map { AlbumSheetTrack.Downloaded(it) }

        val remainingDownloaded = uniqueDownloaded.toMutableList()
        val catalogIds = online.mapTo(mutableSetOf()) { it.id }
        val result = mutableListOf<AlbumSheetTrack>()

        online.forEach { catalogTrack ->
            val matchIndex = findMatchIndex(remainingDownloaded, catalogTrack, catalogIds)
            if (matchIndex >= 0) {
                result += AlbumSheetTrack.Downloaded(remainingDownloaded.removeAt(matchIndex))
            } else {
                result += AlbumSheetTrack.OnlineOnly(catalogTrack)
            }
        }

        remainingDownloaded.forEach { leftover ->
            result += AlbumSheetTrack.Downloaded(leftover)
        }
        return result
    }

    /** Derive playback from the displayed order after merging and removing duplicates. */
    fun downloadedQueue(sheet: List<AlbumSheetTrack>): List<DownloadedTrackEntity> =
        sheet.mapNotNull { (it as? AlbumSheetTrack.Downloaded)?.entity }

    private fun findMatchIndex(
        downloaded: List<DownloadedTrackEntity>,
        catalogTrack: Track,
        catalogIds: Set<String>
    ): Int {
        val exactIdIndex = downloaded.indexOfFirst { it.id == catalogTrack.id }
        if (exactIdIndex >= 0) return exactIdIndex

        val catalogTitle = normalize(catalogTrack.title)
        if (catalogTitle.isEmpty()) return -1
        val catalogArtist = normalizedCredit(catalogTrack.artist)
        if (catalogArtist.isBlank() || catalogArtist == "unknown artist") return -1
        val lead = normalizedCredit(LibraryGroupingPolicy.artistName(catalogTrack.artist))
        var leadMatch = -1
        var ambiguous = false
        downloaded.forEachIndexed { index, dl ->
            if (dl.id in catalogIds || normalize(dl.title) != catalogTitle) return@forEachIndexed
            val credit = normalizedCredit(dl.artist)
            if (credit == catalogArtist) return index
            // Some listings omit guest credits. Never substitute conflicting guests.
            if (credit == lead || normalizedCredit(LibraryGroupingPolicy.artistName(dl.artist)) == catalogArtist) {
                if (leadMatch >= 0) ambiguous = true
                leadMatch = index
            }
        }
        return if (ambiguous) -1 else leadMatch
    }

    private fun normalizedCredit(credit: String): String = normalize(credit.replace("/", ""))

    fun queueableTracks(
        downloaded: List<DownloadedTrackEntity>
    ): List<DownloadedTrackEntity> {
        val seenIds = mutableSetOf<String>()
        val seenSongs = mutableSetOf<Pair<String, String>>()
        val result = mutableListOf<DownloadedTrackEntity>()
        downloaded.forEach { track ->
            val songKey = normalize(track.title) to normalize(track.artist)
            if (track.id in seenIds || songKey in seenSongs) return@forEach
            seenIds += track.id
            seenSongs += songKey
            result += track
        }
        return result
    }

    private fun normalize(value: String): String {
        val withoutDiacritics = Normalizer.normalize(value, Normalizer.Form.NFKD)
            .replace(Regex("\\p{M}+"), "")
        val lower = withoutDiacritics.lowercase(Locale.ROOT)
        val withoutApostrophes = lower.replace(Regex("['’`ʼ]"), "")
        return withoutApostrophes
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
            .ifBlank { lower.trim() }
    }
}
