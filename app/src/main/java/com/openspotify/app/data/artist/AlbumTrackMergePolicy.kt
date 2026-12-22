package com.openspotify.app.data.artist

import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.model.Track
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
        "${normalize(artistName)}|${normalize(albumTitle)}"

    /**
     * Merges downloaded tracks with online catalog tracks for an album.
     * Downloaded tracks keep priority when matched by ID or normalized title
     * (preferring the same normalized artist), duplicates in the downloaded
     * library are collapsed, and the online catalog order is preserved. Any
     * downloaded track absent from the online catalog is appended so nothing in
     * the user's library is ever hidden.
     */
    fun merge(
        downloaded: List<DownloadedTrackEntity>,
        online: List<Track>
    ): List<AlbumSheetTrack> {
        val uniqueDownloaded = dedupeDownloaded(downloaded)
        if (online.isEmpty()) return uniqueDownloaded.map { AlbumSheetTrack.Downloaded(it) }

        val remainingDownloaded = uniqueDownloaded.toMutableList()
        val result = mutableListOf<AlbumSheetTrack>()

        online.forEach { catalogTrack ->
            val matchIndex = findMatchIndex(remainingDownloaded, catalogTrack)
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

    /**
     * Only downloaded tracks belong in the automatic album playback queue;
     * online-only tracks are streamed only when pressed directly by the user.
     * Duplicate library entries for the same song are collapsed, keeping the
     * first occurrence so queue order stays stable.
     */
    fun queueableTracks(downloaded: List<DownloadedTrackEntity>): List<DownloadedTrackEntity> =
        dedupeDownloaded(downloaded)

    private fun findMatchIndex(
        downloaded: List<DownloadedTrackEntity>,
        catalogTrack: Track
    ): Int {
        val exactIdIndex = downloaded.indexOfFirst { it.id == catalogTrack.id }
        if (exactIdIndex >= 0) return exactIdIndex

        val catalogTitle = normalize(catalogTrack.title)
        if (catalogTitle.isEmpty()) return -1
        val catalogArtist = normalize(catalogTrack.artist)
        var firstTitleMatch = -1
        var sameArtistMatch = -1
        downloaded.forEachIndexed { index, dl ->
            if (normalize(dl.title) != catalogTitle) return@forEachIndexed
            if (firstTitleMatch < 0) firstTitleMatch = index
            if (sameArtistMatch < 0 && normalize(dl.artist) == catalogArtist) {
                sameArtistMatch = index
            }
        }
        return if (sameArtistMatch >= 0) sameArtistMatch else firstTitleMatch
    }

    private fun dedupeDownloaded(
        downloaded: List<DownloadedTrackEntity>
    ): List<DownloadedTrackEntity> {
        val seenIds = mutableSetOf<String>()
        val seenSongs = mutableSetOf<String>()
        val result = mutableListOf<DownloadedTrackEntity>()
        downloaded.forEach { track ->
            val songKey = "${normalize(track.title)}|${normalize(track.artist)}"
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
    }
}
