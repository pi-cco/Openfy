package com.openfy.app.data.importer

import java.net.URI
import java.util.Locale

sealed class ExternalPlaylistUrlParseResult {
    data class Playlist(
        val playlistId: String,
        val canonicalUrl: String
    ) : ExternalPlaylistUrlParseResult()

    data class ShortLink(val url: String) : ExternalPlaylistUrlParseResult()
    data class Error(val error: ImportError) : ExternalPlaylistUrlParseResult()
    data object NotExternalPlaylist : ExternalPlaylistUrlParseResult()
}

/**
 * Pure JVM parser for Spotify playlist links, embed links, URIs, and short links embedded
 * inside arbitrary pasted share text.
 */
object ExternalPlaylistUrlParser {

    private val EXTERNAL_ID_REGEX = Regex("^[A-Za-z0-9]{22}$")
    private val EXTERNAL_URI_REGEX = Regex(
        """spotify:(?:user:[^:\s]+:)?(playlist|track|album|artist|episode|show):([A-Za-z0-9]+)""",
        RegexOption.IGNORE_CASE
    )
    private val URL_EXTRACT_REGEX = Regex("""https?://[^\s<>"')\]}]+""", RegexOption.IGNORE_CASE)
    private val SHORT_HOSTS = setOf(
        "spotify.link",
        "spoti.fi",
        "spotify.app.link",
        "spotify.onelink.me"
    )
    private val WEB_HOSTS = setOf(
        "open.spotify.com",
        "play.spotify.com",
        "spotify.com",
        "www.spotify.com"
    )
    private val UNSUPPORTED_TYPES = mapOf(
        "track" to "That's a Spotify track link. Paste a playlist link instead.",
        "album" to "That's a Spotify album link. Paste a playlist link instead.",
        "artist" to "That's a Spotify artist link. Paste a playlist link instead.",
        "episode" to "Podcast episodes cannot be imported as playlists.",
        "show" to "Podcast shows cannot be imported as playlists."
    )

    fun parse(rawInput: String): ExternalPlaylistUrlParseResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return ExternalPlaylistUrlParseResult.NotExternalPlaylist

        // 1. Check Spotify URI syntax (spotify:playlist:{id} or spotify:user:{u}:playlist:{id})
        EXTERNAL_URI_REGEX.find(trimmed)?.let { match ->
            val type = match.groupValues[1].lowercase(Locale.ROOT)
            val id = match.groupValues[2]
            return evaluateTypedId(type, id)
        }

        // 2. Extract any HTTP(S) URLs from pasted share text
        val urls = URL_EXTRACT_REGEX.findAll(trimmed)
            .map { it.value.trimEnd('.', ',', ';', '!', '?') }
            .toList()

        val candidates = if (urls.isNotEmpty()) {
            urls
        } else if (trimmed.contains("spotify.com", ignoreCase = true) ||
            trimmed.contains("spotify.link", ignoreCase = true) ||
            trimmed.contains("spoti.fi", ignoreCase = true)
        ) {
            listOf("https://${trimmed.removePrefix("https://").removePrefix("http://")}")
        } else {
            emptyList()
        }

        for (candidate in candidates) {
            val result = parseSingleUrl(candidate)
            if (result != ExternalPlaylistUrlParseResult.NotExternalPlaylist) return result
        }

        return ExternalPlaylistUrlParseResult.NotExternalPlaylist
    }

    private fun parseSingleUrl(rawUrl: String): ExternalPlaylistUrlParseResult {
        val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return ExternalPlaylistUrlParseResult.NotExternalPlaylist
        val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("m.") ?: return ExternalPlaylistUrlParseResult.NotExternalPlaylist

        if (host in SHORT_HOSTS) {
            val path = uri.rawPath.orEmpty().trim('/')
            if (path.isEmpty()) {
                return ExternalPlaylistUrlParseResult.Error(ImportError.InvalidUrl("Incomplete Spotify short link."))
            }
            val normalized = rawUrl.replaceFirst(Regex("^http://", RegexOption.IGNORE_CASE), "https://")
            return ExternalPlaylistUrlParseResult.ShortLink(normalized)
        }

        if (host !in WEB_HOSTS) return ExternalPlaylistUrlParseResult.NotExternalPlaylist

        val segments = uri.rawPath
            .orEmpty()
            .split('/')
            .filter { it.isNotBlank() }
            .toMutableList()

        // Strip leading locale segment (e.g. intl-en, intl-pt-br) and embed prefix
        while (segments.isNotEmpty()) {
            val head = segments.first().lowercase(Locale.ROOT)
            if (head.startsWith("intl-") || head == "embed" || head == "embed-legacy") {
                segments.removeAt(0)
            } else {
                break
            }
        }

        // Handle legacy /user/{username}/playlist/{id}
        if (segments.size >= 4 && segments[0].equals("user", ignoreCase = true)) {
            return evaluateTypedId(segments[2].lowercase(Locale.ROOT), segments[3])
        }

        if (segments.size >= 2) {
            val type = segments[0].lowercase(Locale.ROOT)
            val id = segments[1]
            return evaluateTypedId(type, id)
        }

        return ExternalPlaylistUrlParseResult.Error(
            ImportError.InvalidUrl("Enter a full Spotify playlist link (for example, open.spotify.com/playlist/...).")
        )
    }

    private fun evaluateTypedId(type: String, rawId: String): ExternalPlaylistUrlParseResult {
        val cleanId = rawId.substringBefore('?').substringBefore('#').trim()
        UNSUPPORTED_TYPES[type]?.let { message ->
            return ExternalPlaylistUrlParseResult.Error(ImportError.UnsupportedUrlType(message))
        }
        if (type != "playlist") {
            return ExternalPlaylistUrlParseResult.Error(
                ImportError.UnsupportedUrlType("Only Spotify playlists can be imported.")
            )
        }
        if (!EXTERNAL_ID_REGEX.matches(cleanId)) {
            return ExternalPlaylistUrlParseResult.Error(
                ImportError.InvalidUrl("Invalid Spotify playlist ID.")
            )
        }
        return ExternalPlaylistUrlParseResult.Playlist(
            playlistId = cleanId,
            canonicalUrl = "https://open.spotify.com/playlist/$cleanId"
        )
    }
}
