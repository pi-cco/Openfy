package com.openfy.app.data.metadata

import com.openfy.app.data.db.LibraryMetadataCheckEntity
import com.openfy.app.data.model.Track
import com.openfy.app.data.search.SourceCredits
import com.openfy.app.data.search.TrackTitleParser
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

internal data class CatalogRecording(
    val id: String,
    val title: String,
    val artist: String,
    val artistNames: List<String>,
    val durationMillis: Long?,
    val video: Boolean,
    val officialAlbums: Set<String>
)

internal data class VerifiedCreditChange(
    val track: Track,
    val changeCredits: Boolean,
    val changeAlbum: Boolean
)

object LibraryMetadataPolicy {
    private val keptTitleSuffix = Regex(""" \([0-9]+\)$""")
    private val whitespace = Regex("\\s+")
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

    internal fun corroborate(
        source: Track,
        durations: Set<Long>,
        recordings: List<CatalogRecording>
    ): CatalogRecording? {
        if (!source.hasCredits() || durations.isEmpty()) return null
        return recordings.filter { recording ->
            !recording.video && normalize(source.title) == normalize(recording.title) &&
                listOf(recording.artist, recording.artistNames.joinToString(", ")).any {
                    normalize(it) == normalize(source.artist)
                }
        }.filter { recording ->
            // A plausible recording with no length still makes the result ambiguous.
            recording.durationMillis == null || compatibleDuration(recording.durationMillis, durations)
        }.singleOrNull()?.takeIf { it.durationMillis != null }
    }

    internal fun compatibleDuration(durationMillis: Long, durations: Set<Long>): Boolean =
        durations.all { seconds -> abs(seconds - durationMillis / 1000L) <= 3 }

    internal fun verifiedAlbum(sourceAlbum: String?, recording: CatalogRecording): String? =
        sourceAlbum?.let(::normalize)?.takeIf { it.isNotBlank() }?.let { album ->
            recording.officialAlbums.singleOrNull { normalize(it) == album }
        }

    internal fun correction(copies: List<Track>, check: LibraryMetadataCheckEntity): VerifiedCreditChange? {
        val saved = copies.first()
        val title = check.title ?: return null
        val artist = check.artist ?: return null
        val durations = copies.map { it.durationSeconds }.filter { it > 0 }.toSet()
        if (check.durationMillis != null && !compatibleDuration(check.durationMillis, durations)) return null
        val knownArtists = setOfNotNull(artist, check.sourceArtist).map(::normalize).toSet()
        val knownTitle = normalize(title)
        val isDuplicate = SourceCredits.sourceIdFor(saved.id)?.let { it != saved.id } == true
        fun titleWithoutCopyNumber(value: String): String {
            if (!isDuplicate || normalize(value) == knownTitle) return value
            return keptTitleSuffix.replace(value.trim(), "")
        }
        if (copies.any { copy ->
                val cleaned = clean(copy.copy(title = titleWithoutCopyNumber(copy.title)))
                val savedTitle = normalize(cleaned.title)
                val savedArtist = normalize(cleaned.artist)
                val titleMissing = savedTitle.isBlank() || savedTitle == "untitled"
                val artistMissing = savedArtist.isBlank() || savedArtist == "unknown artist"
                val inOrder = (titleMissing || savedTitle == knownTitle) &&
                    (artistMissing || savedArtist in knownArtists)
                val swapped = savedTitle in knownArtists && savedArtist == knownTitle
                !inOrder && !swapped
            }) return null

        val copyNumbers = copies.mapNotNull { copy ->
            val label = copy.title.trim()
            keptTitleSuffix.find(label)?.value?.takeIf { label != titleWithoutCopyNumber(label) }
        }.distinct()
        if (copyNumbers.size > 1) return null
        val newTitle = title + copyNumbers.singleOrNull().orEmpty()
        val changeCredits = copies.any { it.title != newTitle || it.artist != artist }
        val album = check.album?.takeIf { verified ->
            copies.all { it.album.isMissingAlbum() || it.album == verified } &&
                copies.any { it.album.isMissingAlbum() }
        }
        return VerifiedCreditChange(saved.copy(title = newTitle, artist = artist, album = album), changeCredits, album != null)
    }

    private fun String?.isMissingAlbum() = normalize(orEmpty()) in setOf("", "uncategorized", "unknown album")

    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFKC)
        .lowercase(Locale.ROOT)
        .replace('’', '\'')
        .replace(whitespace, " ")
        .trim()

    private fun Track.hasCredits() = title.isNotBlank() && !title.trim().equals("Untitled", true) &&
        artist.isNotBlank() && !artist.trim().equals("Unknown artist", true)
}
