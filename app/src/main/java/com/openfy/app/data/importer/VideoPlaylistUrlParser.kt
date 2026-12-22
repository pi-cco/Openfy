package com.openfy.app.data.importer

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

sealed class YouTubeUrlParseResult {
    data class Playlist(
        val playlistId: String,
        val browseId: String,
        val source: ImportSource,
        val canonicalUrl: String
    ) : YouTubeUrlParseResult()

    data class Error(val error: ImportError) : YouTubeUrlParseResult()
    data object NotVideoPlaylist : YouTubeUrlParseResult()
}

/**
 * Pure JVM parser for YouTube and YouTube Music playlist URLs.
 */
object VideoPlaylistUrlParser {

    private val URL_EXTRACT_REGEX = Regex("""https?://[^\s<>"')\]}]+""", RegexOption.IGNORE_CASE)
    private val PLAYLIST_ID_REGEX = Regex("^[A-Za-z0-9_-]{8,128}$")
    private val PRIVATE_LIST_IDS = setOf("WL", "LM", "LL")
    private val VIDEO_HOSTS = setOf(
        "youtube.com",
        "www.youtube.com",
        "m.youtube.com",
        "music.youtube.com",
        "youtu.be",
        "www.youtu.be"
    )

    fun parse(rawInput: String): YouTubeUrlParseResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return YouTubeUrlParseResult.NotVideoPlaylist

        val extracted = URL_EXTRACT_REGEX.findAll(trimmed)
            .map { it.value.trimEnd('.', ',', ';', '!', '?') }
            .toList()

        val candidates = if (extracted.isNotEmpty()) {
            extracted
        } else if (trimmed.contains("youtube.com", ignoreCase = true) ||
            trimmed.contains("youtu.be", ignoreCase = true)
        ) {
            listOf("https://${trimmed.removePrefix("https://").removePrefix("http://")}")
        } else {
            emptyList()
        }

        for (candidate in candidates) {
            val result = parseSingleUrl(candidate)
            if (result != YouTubeUrlParseResult.NotVideoPlaylist) return result
        }

        return YouTubeUrlParseResult.NotVideoPlaylist
    }

    private fun parseSingleUrl(rawUrl: String): YouTubeUrlParseResult {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return YouTubeUrlParseResult.NotVideoPlaylist
        val host = uri.host?.lowercase(Locale.ROOT) ?: return YouTubeUrlParseResult.NotVideoPlaylist
        if (host !in VIDEO_HOSTS) return YouTubeUrlParseResult.NotVideoPlaylist

        val source = if (host == "music.youtube.com") ImportSource.VIDEO_MUSIC_PLAYLIST else ImportSource.VIDEO_PLAYLIST
        val queryParams = parseQueryParams(uri.rawQuery)
        val segments = uri.rawPath.orEmpty().split('/').filter { it.isNotBlank() }

        // 1. Check ?list=... parameter (works for /playlist, /watch, youtu.be)
        val listParam = queryParams["list"]?.trim()
        if (!listParam.isNullOrEmpty()) {
            return evaluatePlaylistId(listParam, source)
        }

        // 2. Check music.youtube.com/browse/VL{playlistId}
        if (segments.size >= 2 && segments[0].equals("browse", ignoreCase = true)) {
            val browseId = segments[1].trim()
            if (browseId.startsWith("VL") && browseId.length > 2) {
                return evaluatePlaylistId(browseId.removePrefix("VL"), source)
            }
            return YouTubeUrlParseResult.Error(
                ImportError.UnsupportedUrlType("That YouTube Music link is not a playlist.")
            )
        }

        // 3. Recognized YouTube video/channel/shorts URL without list=
        val firstSegment = segments.firstOrNull()?.lowercase(Locale.ROOT).orEmpty()
        val isSingleItem = host.endsWith("youtu.be") ||
            firstSegment in setOf("watch", "shorts", "channel", "c", "user", "live") ||
            firstSegment.startsWith("@")
        if (isSingleItem) {
            return YouTubeUrlParseResult.Error(
                ImportError.UnsupportedUrlType("That's a YouTube video or channel link. Paste a playlist link instead.")
            )
        }

        return YouTubeUrlParseResult.Error(
            ImportError.InvalidUrl("Paste a valid YouTube or YouTube Music playlist link.")
        )
    }

    private fun evaluatePlaylistId(rawId: String, source: ImportSource): YouTubeUrlParseResult {
        val cleanId = rawId.trim()
        val upper = cleanId.uppercase(Locale.ROOT)
        if (upper in PRIVATE_LIST_IDS) {
            return YouTubeUrlParseResult.Error(
                ImportError.PrivatePlaylist(
                    "Private YouTube playlists (Watch Later / Liked Music) cannot be imported by link."
                )
            )
        }

        // Reject auto-generated Mix / Radio playlists (RD...), except YouTube Music editorial playlists (RDCLAK5uy_*)
        if (cleanId.startsWith("RD") && !cleanId.startsWith("RDCLAK5uy_")) {
            return YouTubeUrlParseResult.Error(
                ImportError.UnsupportedUrlType(
                    "Auto-generated YouTube Mix and Radio playlists cannot be imported."
                )
            )
        }

        if (!PLAYLIST_ID_REGEX.matches(cleanId)) {
            return YouTubeUrlParseResult.Error(
                ImportError.InvalidUrl("Invalid YouTube playlist ID.")
            )
        }

        val browseId = if (cleanId.startsWith("VL")) cleanId else "VL$cleanId"
        val canonicalUrl = if (source == ImportSource.VIDEO_MUSIC_PLAYLIST) {
            "https://music.youtube.com/playlist?list=$cleanId"
        } else {
            "https://www.youtube.com/playlist?list=$cleanId"
        }
        return YouTubeUrlParseResult.Playlist(
            playlistId = cleanId,
            browseId = browseId,
            source = source,
            canonicalUrl = canonicalUrl
        )
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            val decodedKey = runCatching { URLDecoder.decode(key, "UTF-8") }.getOrDefault(key)
            val decodedVal = runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)
            if (decodedKey.isNotEmpty() && decodedKey !in map) {
                map[decodedKey] = decodedVal
            }
        }
        return map
    }
}
