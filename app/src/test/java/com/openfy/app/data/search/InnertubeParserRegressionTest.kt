package com.openfy.app.data.search

import com.openfy.app.data.model.SearchItemKind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InnertubeParserRegressionTest {
    private val provider = InnertubeSearchProvider()

    @Test
    fun parseDurationSupportsHoursMinutesSecondsAndMinutesSeconds() {
        assertEquals(225L, provider.parseDuration("Artist • Album • 3:45"))
        assertEquals(725L, provider.parseDuration("Artist • 12:05"))
        assertEquals(3755L, provider.parseDuration("Artist • Live Set • 1:02:35"))
        assertEquals(36001L, provider.parseDuration("Long Mix • 10:00:01"))
        assertEquals(0L, provider.parseDuration("Artist • Album"))

        val longSong = JSONObject()
            .put("playlistItemData", JSONObject().put("videoId", "longVid1234"))
            .put(
                "flexColumns",
                JSONArray()
                    .put(flexColumn("Symphony No. 9"))
                    .put(flexColumn("Orchestra • 1:08:15"))
            )
        val parsed = provider.parseMusicItem(longSong, SearchItemKind.SONG)
        assertEquals(4095L, parsed?.durationSeconds)
        assertEquals(4095L, parsed?.track?.durationSeconds)
    }

    @Test
    fun parseArtistRejectsBlankTitleAndNormalizesProtocolRelativeThumbnail() {
        val blankTitleArtist = JSONObject().put(
            "channelRenderer",
            JSONObject()
                .put("channelId", "UC1234567890")
                .put("title", JSONObject().put("simpleText", "   "))
        )
        assertNull(provider.parseArtist(blankTitleArtist))

        val validArtist = JSONObject().put(
            "channelRenderer",
            JSONObject()
                .put("channelId", "UC1234567890")
                .put("title", JSONObject().put("simpleText", "Daft Punk"))
                .put("videoCountText", JSONObject().put("simpleText", "42 videos"))
                .put(
                    "thumbnail",
                    JSONObject().put(
                        "thumbnails",
                        JSONArray().put(JSONObject().put("url", "//yt3.ggpht.com/artist=s88-c-k-c0x00ffffff-no-rj"))
                    )
                )
        )
        val parsed = provider.parseArtist(validArtist)
        assertNotNull(parsed)
        assertEquals("Daft Punk", parsed?.title)
        assertEquals(
            "https://yt3.ggpht.com/artist=s512-c-k-c0x00ffffff-no-rj",
            parsed?.thumbnailUrl
        )
    }

    @Test
    fun artistChannelThumbnailParserNormalizesProtocolRelativeUrls() {
        val renderer = JSONObject(
            """{"thumbnail":{"thumbnails":[{"url":"//yt3.ggpht.com/abc123=s88"}]}}"""
        )
        assertEquals(
            "https://yt3.ggpht.com/abc123=s512",
            ArtistChannelThumbnailParser.thumbnailUrl(renderer)
        )
    }

    @Test
    fun albumParsingSkipsBrowseOnlyMprebIdsAndAcceptsRealPlaylistIds() {
        val browseOnlyAlbum = JSONObject()
            .put(
                "flexColumns",
                JSONArray()
                    .put(flexColumn("Discovery"))
                    .put(flexColumn("Album • Daft Punk • 2001"))
            )
            .put(
                "navigationEndpoint",
                JSONObject().put("browseEndpoint", JSONObject().put("browseId", "MPREb_broken123"))
            )
        assertNull(provider.parseMusicItem(browseOnlyAlbum, SearchItemKind.ALBUM))

        val validAlbum = JSONObject()
            .put(
                "flexColumns",
                JSONArray()
                    .put(flexColumn("Discovery"))
                    .put(flexColumn("Album • Daft Punk • 2001"))
            )
            .put(
                "overlay",
                JSONObject().put(
                    "musicItemThumbnailOverlayRenderer",
                    JSONObject().put(
                        "content",
                        JSONObject().put(
                            "musicPlayButtonRenderer",
                            JSONObject().put(
                                "playNavigationEndpoint",
                                JSONObject().put(
                                    "watchPlaylistEndpoint",
                                    JSONObject().put("playlistId", "OLAK5uy_validAlbum123")
                                )
                            )
                        )
                    )
                )
            )
        val parsed = provider.parseMusicItem(validAlbum, SearchItemKind.ALBUM)
        assertNotNull(parsed)
        assertEquals("OLAK5uy_validAlbum123", parsed?.id)
        assertEquals(
            "https://www.youtube.com/playlist?list=OLAK5uy_validAlbum123",
            parsed?.collection?.sourceUrl
        )
    }

    @Test
    fun videoCatalogSearchProviderPreservesChannelHandleAtPrefix() {
        assertEquals(
            "@Radiohead",
            VideoCatalogSearchProvider.extractChannelId("https://www.youtube.com/@Radiohead")
        )
        assertEquals(
            "@Radiohead",
            VideoCatalogSearchProvider.extractChannelId("https://www.youtube.com/@Radiohead/videos?si=abc")
        )
        assertEquals(
            "UCq19-LtwG35r-30oyIdKuus",
            VideoCatalogSearchProvider.extractChannelId("https://www.youtube.com/channel/UCq19-LtwG35r-30oyIdKuus")
        )
    }

    private fun flexColumn(text: String): JSONObject = JSONObject().put(
        "musicResponsiveListItemFlexColumnRenderer",
        JSONObject().put("text", JSONObject().put("simpleText", text))
    )
}
