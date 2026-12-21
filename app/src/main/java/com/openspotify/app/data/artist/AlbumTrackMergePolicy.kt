package com.openspotify.app.data.artist

import com.openspotify.app.data.db.DownloadedTrackEntity
import com.openspotify.app.data.model.Track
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
     * Downloaded tracks keep priority when matched by ID or normalized title,
     * and any downloaded track absent from the online catalog is appended so
     * nothing in the user's library is ever hidden.
     */
    fun merge(
        downloaded: List<DownloadedTrackEntity>,
        online: List<Track>
    ): List<AlbumSheetTrack> {
        if (online.isEmpty()) return downloaded.map { AlbumSheetTrack.Downloaded(it) }

        val remainingDownloaded = downloaded.toMutableList()
        val result = mutableListOf<AlbumSheetTrack>()

        online.forEach { catalogTrack ->
            val matchIndex = remainingDownloaded.indexOfFirst { dl ->
                dl.id == catalogTrack.id ||
                    ArtistAlbumCatalogPolicy.sameAlbumTitle(dl.title, catalogTrack.title)
            }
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
     */
    fun queueableTracks(downloaded: List<DownloadedTrackEntity>): List<DownloadedTrackEntity> = downloaded

    private fun normalize(value: String): String =
        value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)
}
