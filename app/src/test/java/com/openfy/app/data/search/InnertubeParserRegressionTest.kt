package com.openfy.app.data.search

import com.openfy.app.data.model.CollectionKind
import com.openfy.app.data.model.SearchCollection
import com.openfy.app.data.model.SearchItemKind
import com.openfy.app.data.model.Track
import com.openfy.app.data.model.inCollection
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class InnertubeParserRegressionTest {
    private val provider = InnertubeSearchProvider()

    @Test
    fun onlyAlbumCollectionsFillMissingAlbums() {
        val song = Track("id", "Home", "Sunset")
        val album = SearchCollection("id", "Nightfall", "Sunset", CollectionKind.ALBUM)
        assertEquals("Nightfall", song.inCollection(album).album)
        assertNull(song.inCollection(album.copy(kind = CollectionKind.PLAYLIST)).album)
        assertNull(song.inCollection(album.copy(kind = CollectionKind.ARTIST)).album)
        assertEquals("Original", song.copy(album = "Original").inCollection(album).album)
    }

    @Test
    fun usesTypedArtistAndAlbumRunsEvenWhenTheAlbumLooksLikeAYear() {
        fun run(label: String, kind: String) = JSONObject(
            """{"text":"$label","navigationEndpoint":{"browseEndpoint":{
                "browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{
                    "pageType":"MUSIC_PAGE_TYPE_$kind"
                }}
            }}}"""
        )
        val runs = JSONArray()
            .put(run("North", "ARTIST"))
            .put(JSONObject().put("text", " & "))
            .put(run("South", "ARTIST"))
            .put(JSONObject().put("text", " • "))
            .put(run("1995", "ALBUM"))
        val credits = flexColumn("")
        credits.getJSONObject("musicResponsiveListItemFlexColumnRenderer")
            .getJSONObject("text").put("runs", runs)
        val item = JSONObject()
            .put("playlistItemData", JSONObject().put("videoId", "songVid1234"))
            .put("flexColumns", JSONArray().put(flexColumn("Home")).put(credits))
        val track = provider.parseMusicItem(item, SearchItemKind.SONG)?.track
        assertEquals("North, South", track?.artist)
        assertEquals("1995", track?.album)
        val panel = JSONObject().put("videoId", "songVid1234")
            .put("title", JSONObject().put("runs", JSONArray().put(JSONObject().put("text", "Home"))))
            .put("longBylineText", JSONObject().put("runs", runs))
        val queue = JSONObject().put("queueDatas", JSONArray().put(JSONObject.NULL).put(JSONObject()
            .put("content", JSONObject().put("playlistPanelVideoRenderer", panel))))
        val requested = setOf("songVid1234")
        val direct = InnertubeMusicSearchParser.sourceCredits(queue, requested)
        assertEquals(listOf(Track("songVid1234", "Home", "North, South", album = "1995")), direct)
        assertEquals(emptyList<Track>(), InnertubeMusicSearchParser.sourceCredits(queue, setOf("other")))
        runs.put(1, JSONObject().put("text", " • "))
        runs.remove(4)
        val withoutAlbum = provider.parseMusicItem(item, SearchItemKind.SONG)?.track
        assertEquals("North, South", withoutAlbum?.artist)
        assertNull(withoutAlbum?.album)
        runs.put(0, run("Uploader", "USER_CHANNEL"))
        runs.remove(2)
        assertEquals(emptyList<Track>(), InnertubeMusicSearchParser.sourceCredits(queue, requested))
    }

    @Test
    fun sourceCreditsRepairGenericUploadersByIdPreservingOrderAndCollectionAlbum() {
        val (title, artist) = TrackTitleParser.parseVideo("Home", "Release - Topic")
        assertEquals("", artist)
        val first = Track("first", title, artist, album = "In concert")
        val second = Track("second", title, artist)
        val third = Track("other", title, "Another artist")
        val credits = listOf(Track("second", "Home", "River", album = "Dawn"), Track("first", "Home", "Nova", album = "Singles"))
        assertEquals(
            listOf(first.copy(artist = "Nova"), second.copy(artist = "River", album = "Dawn"), third),
            SourceCredits.merge(listOf(first, second, third), credits)
        )
    }

    @Test
    fun missingCreditsAndNonAlbumFieldsAreNotStoredAsArtistOrAlbum() {
        fun parse(subtitle: String) = provider.parseMusicItem(
            JSONObject()
                .put("playlistItemData", JSONObject().put("videoId", "songVid1234"))
                .put("flexColumns", JSONArray().put(flexColumn("Home")).put(flexColumn(subtitle))),
            SearchItemKind.SONG
        )?.track

        assertEquals("", parse("Song • 3:21")?.artist)
        assertNull(parse("Artist • 1.2M views • 2 years ago • 3:21")?.album)
        assertNull(parse("Artist • 2020 • 3:21")?.album)
        assertEquals("Artist", parse("Song · Artist · Autumn · 3:21")?.artist)
        assertEquals("Autumn", parse("Song · Artist · Autumn · 3:21")?.album)
    }

    @Test
    fun creditedSongKeepsSubtitleInTitleAndOutOfArtist() {
        val song = JSONObject()
            .put("playlistItemData", JSONObject().put("videoId", "songVid1234"))
            .put("flexColumns", JSONArray()
                .put(flexColumn("First Light - Live"))
                .put(flexColumn("Northern Stars • Midnight • 3:45")))

        val track = provider.parseMusicItem(song, SearchItemKind.SONG)?.track

        assertEquals("Northern Stars", track?.artist)
        assertEquals("First Light - Live", track?.title)
        assertEquals("Midnight", track?.album)
    }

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
