package com.openspotify.app.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyUrlParserTest {

    private val sampleId = "37i9dQZF1DXcBWIGoYBM5M"

    @Test
    fun parsesStandardWebPlaylistUrlWithQueryParams() {
        val result = SpotifyUrlParser.parse(
            "https://open.spotify.com/playlist/$sampleId?si=9a8b7c6d5e4f"
        )
        assertTrue(result is SpotifyUrlParseResult.Playlist)
        val playlist = result as SpotifyUrlParseResult.Playlist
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
            val parsed = SpotifyUrlParser.parse(url)
            assertTrue("Expected playlist for $url, got $parsed", parsed is SpotifyUrlParseResult.Playlist)
            assertEquals(sampleId, (parsed as SpotifyUrlParseResult.Playlist).playlistId)
        }
    }

    @Test
    fun parsesSpotifyUrisAndShareText() {
        val uriResult = SpotifyUrlParser.parse("spotify:playlist:$sampleId")
        assertEquals(sampleId, (uriResult as SpotifyUrlParseResult.Playlist).playlistId)

        val userUriResult = SpotifyUrlParser.parse("spotify:user:demo_user:playlist:$sampleId")
        assertEquals(sampleId, (userUriResult as SpotifyUrlParseResult.Playlist).playlistId)

        val shareText = SpotifyUrlParser.parse(
            "Listen to my workout mix! https://open.spotify.com/playlist/$sampleId?si=xyz123."
        )
        assertEquals(sampleId, (shareText as SpotifyUrlParseResult.Playlist).playlistId)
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
            val parsed = SpotifyUrlParser.parse(input)
            assertTrue("Expected ShortLink for $input, got $parsed", parsed is SpotifyUrlParseResult.ShortLink)
        }
    }

    @Test
    fun rejectsNonPlaylistSpotifyEntityTypesWithUnsupportedUrlType() {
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
            val parsed = SpotifyUrlParser.parse(url)
            assertTrue("Expected Error for $url, got $parsed", parsed is SpotifyUrlParseResult.Error)
            assertTrue(
                "Expected UnsupportedUrlType for $url",
                (parsed as SpotifyUrlParseResult.Error).error is ImportError.UnsupportedUrlType
            )
        }
    }

    @Test
    fun rejectsMalformedPlaylistIdAndIgnoresNonSpotifyText() {
        val truncated = SpotifyUrlParser.parse("https://open.spotify.com/playlist/short123")
        assertTrue(truncated is SpotifyUrlParseResult.Error)
        assertTrue((truncated as SpotifyUrlParseResult.Error).error is ImportError.InvalidUrl)

        assertEquals(
            SpotifyUrlParseResult.NotSpotify,
            SpotifyUrlParser.parse("https://www.youtube.com/playlist?list=PL1234567890abcdef")
        )
        assertEquals(SpotifyUrlParseResult.NotSpotify, SpotifyUrlParser.parse("just some text"))
    }
}
