package com.openfy.app.player

import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.importer.ImportedTrackMatchPolicy
import com.openfy.app.data.library.LibraryGroupingPolicy
import com.openfy.app.data.model.Track
import com.openfy.app.data.search.SourceCredits
import java.util.Locale

internal data class SongRadioCandidate(
    val track: Track,
    val sharedPlaylists: Int = 0
)

internal object SongRadioPolicy {
    const val MAX_TRACKS = 24

    fun rank(
        seed: Track,
        candidates: List<SongRadioCandidate>,
        recentlyHeard: Set<String> = emptySet(),
        limit: Int = MAX_TRACKS
    ): List<Track> {
        val seedArtist = knownArtist(seed.artist)
        val seedAlbum = knownLabel(seed.album)
        val seedGenre = genres(seed.genre)
        val seenIds = mutableSetOf(recordingId(seed))
        val seenCredits = mutableSetOf<String>()
        creditKey(seed)?.let(seenCredits::add)
        val remaining = candidates.mapNotNull { candidate ->
            val track = candidate.track
            if (track.id.isBlank() || track.id == seed.id || track.title.isBlank()) return@mapNotNull null
            val artist = knownArtist(track.artist)
            val sameArtist = seedArtist != null && seedArtist == artist
            val sameAlbum = sameArtist && seedAlbum != null && seedAlbum == knownLabel(track.album)
            val sameGenre = seedGenre.intersect(genres(track.genre)).isNotEmpty()
            val playlistScore = if (candidate.sharedPlaylists > 0) 4 + candidate.sharedPlaylists.coerceAtMost(3) else 0
            val relevance = playlistScore + (if (sameArtist) 6 else 0) +
                (if (sameAlbum) 2 else 0) + (if (sameGenre) 4 else 0)
            if (relevance == 0) return@mapNotNull null
            val score = relevance + (if (track.localPath != null) 1 else 0) -
                (if (track.id in recentlyHeard) 5 else 0)
            Ranked(track, artist, score)
        }.sortedWith(compareByDescending<Ranked> { it.score }.thenBy { it.track.id }).toMutableList()

        var previousArtist = seedArtist
        val result = mutableListOf<Track>()
        while (result.size < limit && remaining.isNotEmpty()) {
            val alternative = if (previousArtist != null && remaining.first().artist == previousArtist) {
                remaining.indexOfFirst { it.artist != null && it.artist != previousArtist }
            } else -1
            val pick = remaining.removeAt(alternative.coerceAtLeast(0))
            val id = recordingId(pick.track)
            val key = creditKey(pick.track)
            if (id in seenIds || (key != null && key in seenCredits)) continue
            seenIds += id
            if (key != null) seenCredits += key
            result += pick.track
            previousArtist = pick.artist
        }
        return result
    }

    fun recommendedSeeds(
        library: List<DownloadedTrackEntity>,
        favoriteIds: Set<String>,
        limit: Int = 6
    ): List<DownloadedTrackEntity> {
        val ordered = library.filter { it.title.isNotBlank() && knownArtist(it.artist) != null }
            .sortedWith(
                compareByDescending<DownloadedTrackEntity> { it.lastPlayedAt > 0L || it.id in favoriteIds }
                    .thenByDescending { it.id in favoriteIds }
                    .thenByDescending { it.lastPlayedAt }
                    .thenByDescending { it.playCount }
                    .thenByDescending { it.addedAt }
                    .thenBy { it.id }
            )
        return ordered.distinctBy { knownArtist(it.artist) }.take(limit)
    }

    private fun knownArtist(credit: String): String? = knownLabel(LibraryGroupingPolicy.artistName(credit))

    private fun knownLabel(raw: String?): String? = raw?.trim()?.lowercase(Locale.ROOT)?.takeUnless {
        it.isBlank() || it in setOf("uncategorized", "unknown", "unknown artist", "unknown album", "unknown genre")
    }

    private fun genres(raw: String?): Set<String> =
        raw.orEmpty().split(',', ';').mapNotNull(::knownLabel).toSet()

    private fun creditKey(track: Track): String? =
        ImportedTrackMatchPolicy.normalizeKey(track.artist, track.title).takeIf { it.isNotBlank() }

    private fun recordingId(track: Track): String = SourceCredits.sourceIdFor(track.id) ?: track.id

    private data class Ranked(val track: Track, val artist: String?, val score: Int)
}
