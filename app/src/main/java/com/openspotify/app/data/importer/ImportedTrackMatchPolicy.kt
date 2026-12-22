package com.openspotify.app.data.importer

import com.openspotify.app.data.model.Track
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/**
 * Normalization, deduplication, query formatting, and YouTube match scoring for imported tracks.
 */
object ImportedTrackMatchPolicy {

    private val COMBINING_MARKS = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val PAREN_OR_BRACKET = Regex("""\s*([(\[])([^()\[\]]*)[)\]]""")
    private val DASH_TRAILING_NOISE = Regex(
        """\s*[-–—]\s*(?:(?:\d{4}\s+)?(?:digital\s+)?remaster(?:ed)?(?:\s+\d{4})?(?:\s+version)?|""" +
            """deluxe(?:\s+edition)?|super\s+deluxe(?:\s+edition)?|bonus\s+track(?:\s+version)?|""" +
            """explicit(?:\s+version)?|clean(?:\s+version)?|album\s+version|single\s+version|""" +
            """mono(?:\s+version)?|stereo(?:\s+version)?|original\s+(?:mix|version|soundtrack)|""" +
            """from\s+["“].*|official\s+(?:music\s+)?(?:video|audio)|lyrics?(?:\s+video)?)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val FEAT_SUFFIX = Regex(
        """\s*(?:feat\.?|ft\.?|featuring|with)\s+.+$""",
        RegexOption.IGNORE_CASE
    )
    private val ARTIST_SPLIT = Regex(
        """\s*(?:,|;|&|\bx\b|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b|•|·|\||/)\s*""",
        RegexOption.IGNORE_CASE
    )
    private val ARTIST_NOISE_SUFFIX = Regex(
        """\s*(?:-\s*topic|topic|vevo|official(?:\s+music)?(?:\s+channel)?)\s*$""",
        RegexOption.IGNORE_CASE
    )
    private val NON_ALNUM = Regex("[^a-z0-9\\s]+")
    private val MULTI_SPACE = Regex("\\s+")

    /** Meaningful musical version qualifiers that must distinguish distinct versions of a track. */
    private val PRESERVED_QUALIFIERS = listOf(
        "remix",
        "acoustic",
        "live",
        "unplugged",
        "extended",
        "radio edit",
        "dub",
        "vip",
        "demo",
        "orchestral",
        "symphonic",
        "instrumental",
        "karaoke",
        "cover",
        "nightcore",
        "slowed",
        "sped up",
        "speed up",
        "8d",
        "rework",
        "bootleg",
        "session",
        "sessions",
        "stripped",
        "a cappella",
        "acapella",
        "mix",
        "edit"
    )

    /** Release/packaging metadata noise stripped from titles for matching and deduplication. */
    private val NOISE_GROUP_MARKERS = listOf(
        "remaster",
        "deluxe",
        "bonus",
        "explicit",
        "clean",
        "album version",
        "single version",
        "mono",
        "stereo",
        "official",
        "audio",
        "video",
        "lyric",
        "hd",
        "hq",
        "4k",
        "soundtrack",
        "motion picture",
        "anniversary",
        "reissue",
        "edition",
        "feat.",
        "feat ",
        "ft.",
        "ft ",
        "featuring",
        "with ",
        "from \""
    )

    private val UNWANTED_VARIANT_KEYWORDS = listOf(
        "karaoke",
        "nightcore",
        "slowed",
        "sped up",
        "speed up",
        "8d",
        "cover",
        "instrumental",
        "tribute",
        "pitched",
        "bass boosted",
        "chipmunk",
        "tutorial",
        "reaction",
        "1 hour",
        "10 hours",
        "reverb"
    )

    private val DISTINCT_VERSION_QUALIFIERS = listOf(
        "remix",
        "acoustic",
        "live",
        "unplugged",
        "instrumental",
        "karaoke",
        "cover",
        "nightcore",
        "slowed",
        "sped up",
        "speed up",
        "8d"
    )

    fun normalizeKey(artist: String, title: String): String {
        val normArtist = normalizeArtistForKey(artist)
        val normTitle = normalizeTitleForKey(title)
        if (normArtist.isEmpty() && normTitle.isEmpty()) return ""
        return "$normArtist::$normTitle"
    }

    fun cleanSearchQuery(track: Track): String {
        val cleanedTitle = cleanTitleDisplay(track.title)
        val rawArtist = normalizeSpaces(track.artist)
        val usableArtist = if (rawArtist.equals("Unknown artist", ignoreCase = true)) {
            ""
        } else {
            splitArtists(rawArtist).take(2).joinToString(" ")
        }
        if (usableArtist.isBlank()) return cleanedTitle.ifBlank { track.displayTitle }
        if (cleanedTitle.isBlank()) return usableArtist
        val normTitle = fold(cleanedTitle)
        val normArtist = fold(usableArtist)
        return if (normArtist.isNotEmpty() && normTitle.startsWith(normArtist)) {
            cleanedTitle
        } else {
            "$usableArtist $cleanedTitle".trim()
        }
    }

    fun selectBestMatch(source: Track, candidates: List<Track>): Track? {
        if (candidates.isEmpty()) return null
        var bestTrack: Track? = null
        var bestScore = Int.MIN_VALUE
        for (candidate in candidates) {
            val score = scoreCandidate(source, candidate)
            if (score > bestScore) {
                bestScore = score
                bestTrack = candidate
            }
        }
        return if (bestScore >= MIN_ACCEPTANCE_SCORE) bestTrack else null
    }

    fun scoreCandidate(source: Track, candidate: Track): Int {
        val sourceTitleFull = normalizeTitleForKey(source.title)
        val candidateTitleFull = normalizeTitleForKey(candidate.title)
        val sourceTitleBase = stripQualifiers(sourceTitleFull)
        val candidateTitleBase = stripQualifiers(candidateTitleFull)

        if (candidateTitleFull.isEmpty()) return Int.MIN_VALUE / 2

        var score = 0

        // 1. Title similarity
        val titleOverlap = tokenOverlap(sourceTitleBase, candidateTitleBase)
        score += when {
            sourceTitleFull.isNotEmpty() && sourceTitleFull == candidateTitleFull -> 52
            sourceTitleBase.isNotEmpty() && sourceTitleBase == candidateTitleBase -> 40
            sourceTitleBase.isNotEmpty() && (
                candidateTitleBase.contains(sourceTitleBase) ||
                    sourceTitleBase.contains(candidateTitleBase)
                ) -> 30
            else -> (titleOverlap * 34.0).toInt()
        }
        if (titleOverlap == 0.0 && sourceTitleFull != candidateTitleFull && sourceTitleBase != candidateTitleBase) {
            score -= 30
        }

        // 2. Artist matching (multi-artist aware)
        val sourceArtists = splitArtists(source.artist)
            .map(::normalizeSingleArtist)
            .filter { it.isNotEmpty() && it != "unknown artist" }
        val candidateArtists = splitArtists(candidate.artist)
            .map(::normalizeSingleArtist)
            .filter { it.isNotEmpty() && it != "unknown artist" }
        val candidateFullText = fold("${candidate.artist} ${candidate.title}")

        if (sourceArtists.isNotEmpty()) {
            val primarySource = sourceArtists.first()
            val primaryExact = candidateArtists.any { it == primarySource }
            val anyExact = sourceArtists.any { sa -> candidateArtists.any { ca -> ca == sa } }
            val primaryContained = candidateArtists.any { ca ->
                ca.contains(primarySource) || primarySource.contains(ca)
            } || candidateFullText.contains(primarySource)
            val bestArtistTokenOverlap = sourceArtists.maxOfOrNull { sa ->
                candidateArtists.maxOfOrNull { ca -> tokenOverlap(sa, ca) } ?: 0.0
            } ?: 0.0

            score += when {
                primaryExact -> 36
                anyExact -> 28
                primaryContained -> 22
                bestArtistTokenOverlap >= 0.5 -> (bestArtistTokenOverlap * 22.0).toInt()
                else -> -28
            }
        }

        // 3. Duration proximity
        if (source.durationSeconds > 0L && candidate.durationSeconds > 0L) {
            val diff = abs(source.durationSeconds - candidate.durationSeconds)
            score += when {
                diff <= 3L -> 18
                diff <= 8L -> 13
                diff <= 15L -> 7
                diff <= 30L -> 2
                diff <= 60L -> -6
                diff <= 180L -> -18
                else -> -35
            }
        }

        // 4. Version qualifier alignment & unwanted variant penalties
        val sourceContext = fold("${source.title} ${source.artist}")
        val candidateContext = fold("${candidate.title} ${candidate.artist}")

        for (keyword in UNWANTED_VARIANT_KEYWORDS) {
            val inSource = containsWordOrPhrase(sourceContext, keyword)
            val inCandidate = containsWordOrPhrase(candidateContext, keyword)
            when {
                inCandidate && !inSource -> score -= 36
                inCandidate && inSource -> score += 12
                inSource && !inCandidate -> score -= 22
            }
        }

        for (qualifier in DISTINCT_VERSION_QUALIFIERS) {
            if (qualifier in UNWANTED_VARIANT_KEYWORDS) continue
            val inSource = containsWordOrPhrase(sourceContext, qualifier)
            val inCandidate = containsWordOrPhrase(candidateContext, qualifier)
            when {
                inSource && inCandidate -> score += 12
                inSource && !inCandidate -> score -= 22
                !inSource && inCandidate -> score -= 22
            }
        }

        // 5. Small tie-breaker favoring clean YouTube Music topic/official uploads
        val rawCandArtist = candidate.artist.lowercase(Locale.ROOT)
        if (rawCandArtist.endsWith("- topic") || rawCandArtist.endsWith(" topic")) {
            score += 4
        }

        return score
    }

    fun deduplicateTracks(tracks: List<ImportedTrack>): Pair<List<ImportedTrack>, Int> {
        if (tracks.isEmpty()) return emptyList<ImportedTrack>() to 0
        val result = ArrayList<ImportedTrack>(tracks.size)
        val seenExternalIds = HashSet<String>()
        val seenNormalizedKeys = HashSet<String>()
        var duplicates = 0

        for (track in tracks) {
            val externalKey = track.externalId
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?.let { "${track.source.name}:$it" }
            val normalizedKey = normalizeKey(track.artist, track.title)
                .takeIf { it.isNotEmpty() }

            val isDuplicate = (externalKey != null && externalKey in seenExternalIds) ||
                (normalizedKey != null && normalizedKey in seenNormalizedKeys)

            if (isDuplicate) {
                duplicates++
            } else {
                if (externalKey != null) seenExternalIds += externalKey
                if (normalizedKey != null) seenNormalizedKeys += normalizedKey
                result += track
            }
        }
        return result to duplicates
    }

    internal fun primaryArtistNormalized(artist: String): String =
        splitArtists(artist).firstOrNull()?.let(::normalizeSingleArtist).orEmpty()

    internal fun normalizeTitleForKey(title: String): String {
        val cleaned = cleanTitleDisplay(title)
        return fold(cleaned)
    }

    private fun cleanTitleDisplay(rawTitle: String): String {
        var text = normalizeSpaces(rawTitle)
        if (text.isEmpty()) return ""

        // Inspect parenthetical and bracketed annotations selectively
        text = PAREN_OR_BRACKET.replace(text) { match ->
            val inner = normalizeSpaces(match.groupValues[2])
            val innerLower = inner.lowercase(Locale.ROOT)
            when {
                inner.isEmpty() -> ""
                isPreservedQualifierGroup(innerLower) -> " $inner"
                isNoiseGroup(innerLower) -> ""
                else -> " $inner"
            }
        }

        // Strip trailing dash remaster / packaging suffixes (loop in case of stacked suffixes)
        var previous: String
        do {
            previous = text
            text = DASH_TRAILING_NOISE.replace(text, "").trim()
        } while (text != previous)

        // Strip inline featuring suffixes from title
        text = FEAT_SUFFIX.replace(text, "").trim()

        return normalizeSpaces(text)
    }

    private fun isPreservedQualifierGroup(innerLower: String): Boolean =
        PRESERVED_QUALIFIERS.any { qualifier -> containsWordOrPhrase(innerLower, qualifier) }

    private fun isNoiseGroup(innerLower: String): Boolean {
        if (innerLower.matches(Regex("\\d{4}"))) return true
        return NOISE_GROUP_MARKERS.any { marker -> innerLower.contains(marker) }
    }

    private fun normalizeArtistForKey(artist: String): String {
        val cleaned = normalizeSpaces(artist)
        if (cleaned.equals("Unknown artist", ignoreCase = true)) return ""
        val parts = splitArtists(cleaned)
            .map(::normalizeSingleArtist)
            .filter { it.isNotEmpty() }
            .distinct()
        return parts.joinToString(" ")
    }

    private fun normalizeSingleArtist(artist: String): String {
        val stripped = ARTIST_NOISE_SUFFIX.replace(normalizeSpaces(artist), "")
        return fold(stripped)
    }

    private fun splitArtists(raw: String): List<String> {
        val normalized = normalizeSpaces(raw)
        if (normalized.isEmpty()) return emptyList()
        return ARTIST_SPLIT.split(normalized).map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun stripQualifiers(normalizedTitle: String): String {
        var result = normalizedTitle
        for (qualifier in DISTINCT_VERSION_QUALIFIERS) {
            result = result.replace(Regex("\\b${Regex.escape(qualifier)}\\b"), " ")
        }
        return MULTI_SPACE.replace(result, " ").trim()
    }

    private fun tokenOverlap(a: String, b: String): Double {
        val tokensA = a.split(' ').filter { it.length > 1 || it.all(Char::isDigit) }.toSet()
        val tokensB = b.split(' ').filter { it.length > 1 || it.all(Char::isDigit) }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0.0
        val intersection = tokensA.count { it in tokensB }.toDouble()
        val union = (tokensA.size + tokensB.size - intersection).coerceAtLeast(1.0)
        return intersection / union
    }

    private fun containsWordOrPhrase(haystack: String, needle: String): Boolean {
        if (haystack.isEmpty() || needle.isEmpty()) return false
        return Regex("(?<![a-z0-9])${Regex.escape(needle)}(?![a-z0-9])").containsMatchIn(haystack)
    }

    private fun fold(raw: String): String {
        val decomposed = Normalizer.normalize(normalizeSpaces(raw), Normalizer.Form.NFD)
        val ascii = COMBINING_MARKS.replace(decomposed, "")
            .lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace("'", "")
            .replace("’", "")
        return MULTI_SPACE.replace(NON_ALNUM.replace(ascii, " "), " ").trim()
    }

    private const val MIN_ACCEPTANCE_SCORE = 25
}
