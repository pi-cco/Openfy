package com.openspotify.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackUrlPolicyTest {
    @Test
    fun isHlsUrlDetectsMimeTypesAndPlaylistUrls() {
        assertTrue(
            PlaybackUrlPolicy.isHlsUrl(
                url = "https://cdn.example.com/stream/123",
                mimeType = "application/x-mpegURL"
            )
        )
        assertTrue(
            PlaybackUrlPolicy.isHlsUrl(
                url = "https://cdn.example.com/stream/123",
                mimeType = "APPLICATION/X-MPEGURL"
            )
        )
        assertTrue(
            PlaybackUrlPolicy.isHlsUrl(
                url = "https://cdn.example.com/stream/123",
                mimeType = "application/vnd.apple.mpegurl"
            )
        )
        assertTrue(
            PlaybackUrlPolicy.isHlsUrl(
                "https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/1760000000/itag/234/index.m3u8"
            )
        )
        assertTrue(
            PlaybackUrlPolicy.isHlsUrl(
                "https://manifest.googlevideo.com/api/manifest/hls_variant/expire/1760000000/itag/234"
            )
        )
        assertTrue(
            PlaybackUrlPolicy.isHlsUrl("https://audio.example.com/live/hls_playlist?id=42")
        )
        assertFalse(
            PlaybackUrlPolicy.isHlsUrl(
                "https://rr1---sn-4g5e6nzz.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4"
            )
        )
        assertFalse(PlaybackUrlPolicy.isHlsUrl("/storage/emulated/0/Music/track.mp3"))
        assertFalse(PlaybackUrlPolicy.isHlsUrl(""))
    }

    @Test
    fun isLocalPathMatchesFilesystemFileAndContentUris() {
        assertTrue(PlaybackUrlPolicy.isLocalPath("/data/user/0/com.openspotify.app/files/song #1.m4a"))
        assertTrue(PlaybackUrlPolicy.isLocalPath("file:///storage/emulated/0/Music/track.mp3"))
        assertTrue(PlaybackUrlPolicy.isLocalPath("content://media/external/audio/media/42"))
        assertFalse(PlaybackUrlPolicy.isLocalPath("https://rr1.googlevideo.com/videoplayback?itag=140"))
        assertFalse(PlaybackUrlPolicy.isLocalPath("http://example.com/audio.mp3"))
        assertFalse(PlaybackUrlPolicy.isLocalPath(""))
    }

    @Test
    fun isAllowedRemoteStreamUrlRequiresHttpsAndRejectsCleartext() {
        assertTrue(
            PlaybackUrlPolicy.isAllowedRemoteStreamUrl(
                "https://rr1.googlevideo.com/videoplayback?itag=140"
            )
        )
        assertTrue(
            PlaybackUrlPolicy.isAllowedRemoteStreamUrl(
                "HTTPS://manifest.googlevideo.com/api/manifest/hls_playlist/index.m3u8"
            )
        )
        assertFalse(PlaybackUrlPolicy.isAllowedRemoteStreamUrl("http://example.com/stream.mp3"))
        assertFalse(PlaybackUrlPolicy.isAllowedRemoteStreamUrl("file:///music/song.mp3"))
        assertFalse(PlaybackUrlPolicy.isAllowedRemoteStreamUrl("/music/song.mp3"))
        assertFalse(PlaybackUrlPolicy.isAllowedRemoteStreamUrl("https://"))
        assertFalse(PlaybackUrlPolicy.isAllowedRemoteStreamUrl(""))
    }

    @Test
    fun canByteRangePrefetchAllowsHttpsProgressiveOnly() {
        val progressiveHttps = "https://rr1.googlevideo.com/videoplayback?itag=140&mime=audio%2Fmp4"
        val hlsHttps = "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/234/index.m3u8"

        assertTrue(PlaybackUrlPolicy.canByteRangePrefetch(progressiveHttps))
        assertFalse(PlaybackUrlPolicy.canByteRangePrefetch(progressiveHttps, isHls = true))
        assertFalse(PlaybackUrlPolicy.canByteRangePrefetch(hlsHttps))
        assertFalse(PlaybackUrlPolicy.canByteRangePrefetch("http://example.com/song.mp3"))
        assertFalse(PlaybackUrlPolicy.canByteRangePrefetch("/storage/emulated/0/song.mp3"))
    }

    @Test
    fun mimeTypeForPlaybackPrefersExplicitMimeTypeThenInfersHls() {
        assertEquals(
            "audio/mp4",
            PlaybackUrlPolicy.mimeTypeForPlayback(
                url = "https://rr1.googlevideo.com/videoplayback?itag=140",
                explicitMimeType = "audio/mp4"
            )
        )
        assertEquals(
            "application/x-mpegURL",
            PlaybackUrlPolicy.mimeTypeForPlayback(
                url = "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/234/index.m3u8",
                explicitMimeType = null
            )
        )
        assertEquals(
            "application/x-mpegURL",
            PlaybackUrlPolicy.mimeTypeForPlayback(
                url = "https://cdn.example.com/audio.m3u8",
                explicitMimeType = "   "
            )
        )
        assertNull(
            PlaybackUrlPolicy.mimeTypeForPlayback(
                url = "https://rr1.googlevideo.com/videoplayback?itag=140",
                explicitMimeType = null
            )
        )
        assertNull(
            PlaybackUrlPolicy.mimeTypeForPlayback(
                url = "/data/user/0/com.openspotify.app/files/song.mp3",
                explicitMimeType = null
            )
        )
    }
}
