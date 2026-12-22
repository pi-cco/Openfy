package com.openfy.app.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalPlaylistUrlParserTest {

    private val sampleId = "37i9dQZF1DXcBWIGoYBM5M"

    @Test
    fun parsesStandardWebPlaylistUrlWithQueryParams() {
        val result = ExternalPlaylistUrlParser.parse(
            "https://open.spotify.com/playlist/$sampleId?si=9a8b7c6d5e4f"
        )
        assertTrue(result is ExternalPlaylistUrlParseResult.Playlist)
        val playlist = result as ExternalPlaylistUrlParseResult.Playlist
        assertEquals(sampleId, playlist.playlistId)
        assertEquals("https://open.spotify.com/playlist/$sampleId", playlist.canonicalUrl)
    }

    @Test
    fun parsesInternationalizedUserAndEmbedPlaylistUrls() {
        val urls = listOf(
            "https://open.spotify.com/intl-it/playlist/$sampleId?si=abc",
            "https://open.spotify.com/intl-pt-br/playlist/$sampleId",
            "https://open.spotify.com/user/spotify/playlist/$sampleId",
            "https://open.spotify.com/intl-en/user/alice/playlist/$sampleId?si=123",
            "https://open.spotify.com/embed/playlist/$sampleId",
            "https://play.spotify.com/playlist/$sampleId"
        )
        for (url in urls) {
            val parsed = ExternalPlaylistUrlParser.parse(url)
            assertTrue("Expected playlist for $url, got $parsed", parsed is ExternalPlaylistUrlParseResult.Playlist)
            assertEquals(sampleId, (parsed as ExternalPlaylistUrlParseResult.Playlist).playlistId)
        }
    }

    @Test
    fun parsesExternalUrisAndShareText() {
        val uriResult = ExternalPlaylistUrlParser.parse("spotify:playlist:$sampleId")
        assertEquals(sampleId, (uriResult as ExternalPlaylistUrlParseResult.Playlist).playlistId)

        val userUriResult = ExternalPlaylistUrlParser.parse("spotify:user:demo_user:playlist:$sampleId")
        assertEquals(sampleId, (userUriResult as ExternalPlaylistUrlParseResult.Playlist).playlistId)

        val shareText = ExternalPlaylistUrlParser.parse(
            "Listen to my workout mix! https://open.spotify.com/playlist/$sampleId?si=xyz123."
        )
        assertEquals(sampleId, (shareText as ExternalPlaylistUrlParseResult.Playlist).playlistId)
    }

    @Test
    fun detectsShortLinksForRedirectResolution() {
        val shortLinks = listOf(
            "https://spotify.link/abc123XYZ",
            "https://spoti.fi/3AbCdEf",
            "https://spotify.app.link/playlistShare99",
            "Check this out https://spotify.link/abc123XYZ!"
        )
        for (input in shortLinks) {
            val parsed = ExternalPlaylistUrlParser.parse(input)
            assertTrue("Expected ShortLink for $input, got $parsed", parsed is ExternalPlaylistUrlParseResult.ShortLink)
        }
    }

    @Test
    fun rejectsNonPlaylistExternalEntityTypesWithUnsupportedUrlType() {
        val unsupported = listOf(
            "https://open.spotify.com/track/4cOdK2wGLETKBW3PvgPWqT",
            "https://open.spotify.com/intl-en/album/1DFixLWuPkv3KT3TnV35m3",
            "https://open.spotify.com/artist/1Xyo4u8uXC1ZmMpatF05PJ",
            "https://open.spotify.com/episode/512ojhOuo1ktJprKbVcKyQ",
            "https://open.spotify.com/show/4rOoJ6Egrf8K2IrywzwOMk",
            "spotify:track:4cOdK2wGLETKBW3PvgPWqT",
            "spotify:album:1DFixLWuPkv3KT3TnV35m3",
            "spotify:episode:512ojhOuo1ktJprKbVcKyQ"
        )
        for (url in unsupported) {
            val parsed = ExternalPlaylistUrlParser.parse(url)
            assertTrue("Expected Error for $url, got $parsed", parsed is ExternalPlaylistUrlParseResult.Error)
            assertTrue(
                "Expected UnsupportedUrlType for $url",
                (parsed as ExternalPlaylistUrlParseResult.Error).error is ImportError.UnsupportedUrlType
            )
        }
    }

    @Test
    fun rejectsMalformedPlaylistIdAndIgnoresNonExternalText() {
        val truncated = ExternalPlaylistUrlParser.parse("https://open.spotify.com/playlist/short123")
        assertTrue(truncated is ExternalPlaylistUrlParseResult.Error)
        assertTrue((truncated as ExternalPlaylistUrlParseResult.Error).error is ImportError.InvalidUrl)

        assertEquals(
            ExternalPlaylistUrlParseResult.NotExternalPlaylist,
            ExternalPlaylistUrlParser.parse("https://www.youtube.com/playlist?list=PL1234567890abcdef")
        )
        assertEquals(ExternalPlaylistUrlParseResult.NotExternalPlaylist, ExternalPlaylistUrlParser.parse("just some text"))
    }
}
