package com.openspotify.app.data.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeAudioSelectionPolicyTest {
    @Test
    fun effectiveBitrateUsesAverageKbpsBeforeFallingBackToBitrateBps() {
        // NewPipe ItagItem reports averageBitrate in kbps (e.g. itag 140 -> 128) and bitrate in bps.
        assertEquals(128, YouTubeAudioSelectionPolicy.effectiveBitrateKbps(128, 129_472))
        assertEquals(160, YouTubeAudioSelectionPolicy.effectiveBitrateKbps(160, 145_200))
        // Unknown averageBitrate (-1) falls back to bitrateBps / 1000.
        assertEquals(130, YouTubeAudioSelectionPolicy.effectiveBitrateKbps(-1, 130_456))
        assertEquals(64, YouTubeAudioSelectionPolicy.effectiveBitrateKbps(0, 64_512))
        assertEquals(0, YouTubeAudioSelectionPolicy.effectiveBitrateKbps(-1, -1))
        assertEquals(0, YouTubeAudioSelectionPolicy.effectiveBitrateKbps(0, 0))
    }

    @Test
    fun selectDirectCandidateRespectsBitrateCapAndUncappedHighestQuality() {
        val candidates = listOf(
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=249",
                averageBitrateKbps = 50,
                bitrateBps = 51_200,
                isOriginalTrack = true,
                mimeType = "audio/webm"
            ),
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=250",
                averageBitrateKbps = 70,
                bitrateBps = 71_400,
                isOriginalTrack = true,
                mimeType = "audio/webm"
            ),
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=140",
                averageBitrateKbps = 128,
                bitrateBps = 129_472,
                isOriginalTrack = true,
                mimeType = "audio/mp4"
            ),
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=251",
                averageBitrateKbps = 160,
                bitrateBps = 148_320,
                isOriginalTrack = true,
                mimeType = "audio/webm"
            )
        )

        val uncapped = YouTubeAudioSelectionPolicy.selectDirectCandidate(candidates, maxBitrateKbps = null)
        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=251", uncapped?.url)

        val capped96 = YouTubeAudioSelectionPolicy.selectDirectCandidate(candidates, maxBitrateKbps = 96)
        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=250", capped96?.url)

        val capped128 = YouTubeAudioSelectionPolicy.selectDirectCandidate(candidates, maxBitrateKbps = 128)
        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=140", capped128?.url)
    }

    @Test
    fun selectDirectCandidateFallsBackToLowestKnownBitrateWhenAllExceedCap() {
        val candidates = listOf(
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=unknown",
                averageBitrateKbps = -1,
                bitrateBps = -1,
                isOriginalTrack = true,
                mimeType = "audio/mp4"
            ),
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=140",
                averageBitrateKbps = 128,
                bitrateBps = 129_472,
                isOriginalTrack = true,
                mimeType = "audio/mp4"
            ),
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=251",
                averageBitrateKbps = 160,
                bitrateBps = 152_000,
                isOriginalTrack = true,
                mimeType = "audio/webm"
            )
        )

        val selected = YouTubeAudioSelectionPolicy.selectDirectCandidate(candidates, maxBitrateKbps = 48)
        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=140", selected?.url)
    }

    @Test
    fun selectDirectCandidatePrefersOriginalTrackOverHigherBitrateDubbedTrack() {
        val candidates = listOf(
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=140&lang=en",
                averageBitrateKbps = 128,
                bitrateBps = 129_472,
                isOriginalTrack = true,
                mimeType = "audio/mp4"
            ),
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=251&lang=es",
                averageBitrateKbps = 160,
                bitrateBps = 162_000,
                isOriginalTrack = false,
                mimeType = "audio/webm"
            )
        )

        val selected = YouTubeAudioSelectionPolicy.selectDirectCandidate(candidates, maxBitrateKbps = null)
        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=140&lang=en", selected?.url)
    }

    @Test
    fun selectDirectCandidateFallsBackWhenNoOriginalTrackOrUsesBitrateBps() {
        val dubbedOnly = listOf(
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=139",
                averageBitrateKbps = -1,
                bitrateBps = 48_800,
                isOriginalTrack = false,
                mimeType = "audio/mp4"
            ),
            YouTubeAudioSelectionPolicy.AudioCandidate(
                url = "https://rr1.googlevideo.com/videoplayback?itag=140",
                averageBitrateKbps = -1,
                bitrateBps = 128_900,
                isOriginalTrack = false,
                mimeType = "audio/mp4"
            )
        )

        val selected = YouTubeAudioSelectionPolicy.selectDirectCandidate(dubbedOnly, maxBitrateKbps = null)
        assertEquals("https://rr1.googlevideo.com/videoplayback?itag=140", selected?.url)
        assertNull(YouTubeAudioSelectionPolicy.selectDirectCandidate(emptyList(), maxBitrateKbps = 128))
    }

    @Test
    fun parseHlsAudioTracksParsesRealisticYouTubeMasterManifest() {
        val baseUrl = "https://manifest.googlevideo.com/api/manifest/hls_variant/expire/1760000000/source/youtube/file/index.m3u8"
        val manifest = """
            #EXTM3U
            #EXT-X-INDEPENDENT-SEGMENTS
            #EXT-X-MEDIA:URI="https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/1760000000/itag/233/source/youtube/index.m3u8",TYPE=AUDIO,GROUP-ID="233",LANGUAGE="en",NAME="English, Original",DEFAULT=YES,AUTOSELECT=YES
            #EXT-X-MEDIA:URI="https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/1760000000/itag/234/source/youtube/index.m3u8",TYPE=AUDIO,GROUP-ID="234",LANGUAGE="en",NAME="English, Original",DEFAULT=YES,AUTOSELECT=YES
            #EXT-X-MEDIA:URI="https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/1760000000/itag/234/source/youtube/es/index.m3u8",TYPE=AUDIO,GROUP-ID="234",LANGUAGE="es",NAME="Spanish",DEFAULT=NO,AUTOSELECT=NO
            #EXT-X-MEDIA:URI="audio/itag/251/index.m3u8",TYPE=AUDIO,GROUP-ID="251",LANGUAGE="en",NAME="English (descriptive)",DEFAULT=NO,AUTOSELECT=NO
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="muxed",NAME="No Uri Audio",DEFAULT=NO,AUTOSELECT=NO
            #EXT-X-MEDIA:URI="https://manifest.googlevideo.com/captions/en.vtt",TYPE=SUBTITLES,GROUP-ID="subs",LANGUAGE="en",NAME="English"
            #EXT-X-STREAM-INF:BANDWIDTH=650000,CODECS="avc1.4d401e,mp4a.40.2",AUDIO="234"
            https://manifest.googlevideo.com/api/manifest/hls_playlist/expire/1760000000/itag/93/index.m3u8
        """.trimIndent()

        val tracks = YouTubeAudioSelectionPolicy.parseHlsAudioTracks(manifest, baseUrl)

        assertEquals(4, tracks.size)

        assertEquals(48, tracks[0].estimatedBitrateKbps)
        assertEquals("233", tracks[0].groupId)
        assertEquals("English, Original", tracks[0].name)
        assertEquals("en", tracks[0].language)
        assertTrue(tracks[0].isDefault)
        assertTrue(tracks[0].autoSelect)

        assertEquals(128, tracks[1].estimatedBitrateKbps)
        assertEquals("234", tracks[1].groupId)
        assertTrue(tracks[1].isDefault)

        assertEquals("es", tracks[2].language)
        assertFalse(tracks[2].isDefault)
        assertFalse(tracks[2].autoSelect)

        // Relative URI resolved against baseUrl and itag/251 estimated as 160 kbps.
        assertEquals(
            "https://manifest.googlevideo.com/api/manifest/hls_variant/expire/1760000000/source/youtube/file/audio/itag/251/index.m3u8",
            tracks[3].uri
        )
        assertEquals(160, tracks[3].estimatedBitrateKbps)
    }

    @Test
    fun parseHlsAudioTracksEstimatesBitrateFromItagsAndGroupIdHints() {
        val baseUrl = "https://cdn.example.com/hls/master.m3u8"
        val manifest = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="140",NAME="AAC",URI="/streams/itag/140/audio.m3u8",DEFAULT=YES
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio-low",NAME="Low",URI="low.m3u8",AUTOSELECT=YES
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="audio-high",NAME="High",URI="high.m3u8"
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="generic",NAME="Default",URI="default.m3u8"
        """.trimIndent()

        val tracks = YouTubeAudioSelectionPolicy.parseHlsAudioTracks(manifest, baseUrl)
        assertEquals(4, tracks.size)
        assertEquals("https://cdn.example.com/streams/itag/140/audio.m3u8", tracks[0].uri)
        assertEquals(128, tracks[0].estimatedBitrateKbps)
        assertEquals("https://cdn.example.com/hls/low.m3u8", tracks[1].uri)
        assertEquals(48, tracks[1].estimatedBitrateKbps)
        assertEquals(160, tracks[2].estimatedBitrateKbps)
        assertEquals(128, tracks[3].estimatedBitrateKbps)
    }

    @Test
    fun selectHlsAudioTrackPrefersDefaultOriginalAndHonorsMaxBitrate() {
        val tracks = listOf(
            YouTubeAudioSelectionPolicy.HlsAudioTrack(
                uri = "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/233/en/index.m3u8",
                groupId = "233",
                name = "English original",
                language = "en",
                isDefault = true,
                autoSelect = true,
                estimatedBitrateKbps = 48
            ),
            YouTubeAudioSelectionPolicy.HlsAudioTrack(
                uri = "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/234/en/index.m3u8",
                groupId = "234",
                name = "English original",
                language = "en",
                isDefault = true,
                autoSelect = true,
                estimatedBitrateKbps = 128
            ),
            YouTubeAudioSelectionPolicy.HlsAudioTrack(
                uri = "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/251/es/index.m3u8",
                groupId = "251",
                name = "Spanish",
                language = "es",
                isDefault = false,
                autoSelect = false,
                estimatedBitrateKbps = 160
            ),
            YouTubeAudioSelectionPolicy.HlsAudioTrack(
                uri = "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/251/desc/index.m3u8",
                groupId = "251",
                name = "English (descriptive)",
                language = "en",
                isDefault = true,
                autoSelect = true,
                estimatedBitrateKbps = 160
            )
        )

        val uncapped = YouTubeAudioSelectionPolicy.selectHlsAudioTrack(tracks, maxBitrateKbps = null)
        assertEquals(
            "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/234/en/index.m3u8",
            uncapped?.uri
        )

        val dataSaver = YouTubeAudioSelectionPolicy.selectHlsAudioTrack(tracks, maxBitrateKbps = 64)
        assertEquals(
            "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/233/en/index.m3u8",
            dataSaver?.uri
        )

        val belowAll = YouTubeAudioSelectionPolicy.selectHlsAudioTrack(tracks, maxBitrateKbps = 32)
        assertEquals(
            "https://manifest.googlevideo.com/api/manifest/hls_playlist/itag/233/en/index.m3u8",
            belowAll?.uri
        )
    }

    @Test
    fun selectHlsAudioTrackFallsBackToAutoSelectWhenNoDefaultIsMarked() {
        val tracks = listOf(
            YouTubeAudioSelectionPolicy.HlsAudioTrack(
                uri = "https://cdn.example.com/auto.m3u8",
                groupId = "234",
                name = "English",
                language = "en",
                isDefault = false,
                autoSelect = true,
                estimatedBitrateKbps = 128
            ),
            YouTubeAudioSelectionPolicy.HlsAudioTrack(
                uri = "https://cdn.example.com/other.m3u8",
                groupId = "251",
                name = "French",
                language = "fr",
                isDefault = false,
                autoSelect = false,
                estimatedBitrateKbps = 160
            )
        )

        val selected = YouTubeAudioSelectionPolicy.selectHlsAudioTrack(tracks, maxBitrateKbps = null)
        assertEquals("https://cdn.example.com/auto.m3u8", selected?.uri)
        assertNull(YouTubeAudioSelectionPolicy.selectHlsAudioTrack(emptyList(), maxBitrateKbps = null))
    }
}
