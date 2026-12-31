package com.openfy.app.data.importer

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubePlaylistParserTest {

    @Test
    fun urlParserHandlesMusicYouTubeBrowseWatchAndShortUrls() {
        val music = VideoPlaylistUrlParser.parse(
            "https://music.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI"
        ) as YouTubeUrlParseResult.Playlist
        assertEquals("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", music.playlistId)
        assertEquals("VLPLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", music.browseId)
        assertEquals(ImportSource.VIDEO_MUSIC_PLAYLIST, music.source)

        val browse = VideoPlaylistUrlParser.parse(
            "https://music.youtube.com/browse/VLPLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI"
        ) as YouTubeUrlParseResult.Playlist
        assertEquals("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", browse.playlistId)
        assertEquals(ImportSource.VIDEO_MUSIC_PLAYLIST, browse.source)

        val watch = VideoPlaylistUrlParser.parse(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI"
        ) as YouTubeUrlParseResult.Playlist
        assertEquals(ImportSource.VIDEO_PLAYLIST, watch.source)

        val short = VideoPlaylistUrlParser.parse(
            "https://youtu.be/dQw4w9WgXcQ?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI"
        ) as YouTubeUrlParseResult.Playlist
        assertEquals("PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI", short.playlistId)

        val editorial = VideoPlaylistUrlParser.parse(
            "https://music.youtube.com/playlist?list=RDCLAK5uy_kmPRjHDECIcuVwnKsx2Ng7fyNgFKWNJFs"
        )
        assertTrue(editorial is YouTubeUrlParseResult.Playlist)
    }

    @Test
    fun urlParserRejectsPrivateListsAndAutoMixRadioLists() {
        for (privateUrl in listOf(
            "https://www.youtube.com/playlist?list=WL",
            "https://music.youtube.com/playlist?list=LM"
        )) {
            val res = VideoPlaylistUrlParser.parse(privateUrl)
            assertTrue(res is YouTubeUrlParseResult.Error)
            assertTrue((res as YouTubeUrlParseResult.Error).error is ImportError.PrivatePlaylist)
        }

        val autoMix = VideoPlaylistUrlParser.parse(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ"
        )
        assertTrue(autoMix is YouTubeUrlParseResult.Error)
        assertTrue((autoMix as YouTubeUrlParseResult.Error).error is ImportError.UnsupportedUrlType)

        val plainVideo = VideoPlaylistUrlParser.parse("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertTrue(plainVideo is YouTubeUrlParseResult.Error)
        assertTrue((plainVideo as YouTubeUrlParseResult.Error).error is ImportError.UnsupportedUrlType)
    }

    @Test
    fun initialParserScopesStrictlyToMusicPlaylistShelfRendererAndIgnoresRelatedShelves() {
        val response = JSONObject()
            .put(
                "header",
                JSONObject().put(
                    "musicDetailHeaderRenderer",
                    JSONObject()
                        .put("title", runs("Indie Roadtrip"))
                        .put("subtitle", runs("Playlist • Alex"))
                )
            )
            .put(
                "contents",
                JSONObject().put(
                    "singleColumnBrowseResultsRenderer",
                    JSONObject().put(
                        "tabs",
                        JSONArray().put(
                            JSONObject().put(
                                "tabRenderer",
                                JSONObject().put(
                                    "content",
                                    JSONObject().put(
                                        "sectionListRenderer",
                                        JSONObject().put(
                                            "contents",
                                            JSONArray()
                                                .put(
                                                    JSONObject().put(
                                                        "musicPlaylistShelfRenderer",
                                                        JSONObject()
                                                            .put(
                                                                "contents",
                                                                JSONArray()
                                                                    .put(trackItem("vid11111111", "Electric Feel", "MGMT", "Oracular Spectacular", "3:49"))
                                                                    .put(deletedTrackItem())
                                                                    .put(trackItem("vid22222222", "Midnight City", "M83", "Hurry Up", "4:03"))
                                                            )
                                                            .put(
                                                                "continuations",
                                                                JSONArray().put(
                                                                    JSONObject().put(
                                                                        "nextContinuationData",
                                                                        JSONObject().put("continuation", "page-2-token")
                                                                    )
                                                                )
                                                            )
                                                    )
                                                )
                                                .put(
                                                    // Related suggestions shelf that MUST NOT be scraped
                                                    JSONObject().put(
                                                        "musicCarouselShelfRenderer",
                                                        JSONObject().put(
                                                            "contents",
                                                            JSONArray().put(
                                                                trackItem("related9999", "Unrelated Suggested Song", "Someone Else", null, "3:00")
                                                            )
                                                        )
                                                    )
                                                )
                                        )
                                    )
                                )
                            )
                        )
                    )
                )
            )

        val result = VideoPlaylistParser.parseInitialPage(response, "PL12345678", ImportSource.VIDEO_MUSIC_PLAYLIST)
        assertTrue(result is VideoInitialParseResult.Success)
        val page = (result as VideoInitialParseResult.Success).page

        assertEquals("Indie Roadtrip", page.title)
        assertEquals("page-2-token", page.continuationToken)
        assertEquals(2, page.tracks.size)
        assertEquals("vid11111111", page.tracks[0].externalId)
        assertEquals("Electric Feel", page.tracks[0].title)
        assertEquals("MGMT", page.tracks[0].artist)
        assertEquals("Oracular Spectacular", page.tracks[0].album)
        assertEquals(229L, page.tracks[0].durationSeconds)
        assertEquals("vid22222222", page.tracks[1].externalId)
    }

    @Test
    fun parsesContinuationResponseAndPrivateAlertError() {
        val continuation = JSONObject().put(
            "continuationContents",
            JSONObject().put(
                "musicPlaylistShelfContinuation",
                JSONObject()
                    .put(
                        "contents",
                        JSONArray().put(trackItem("vid33333333", "Kids", "MGMT", "Oracular Spectacular", "5:02"))
                    )
                    .put(
                        "continuations",
                        JSONArray().put(
                            JSONObject().put(
                                "nextContinuationData",
                                JSONObject().put("continuation", "page-3-token")
                            )
                        )
                    )
            )
        )
        val page = VideoPlaylistParser.parseContinuationPage(continuation, ImportSource.VIDEO_MUSIC_PLAYLIST)
        assertEquals(1, page.tracks.size)
        assertEquals("Kids", page.tracks[0].title)
        assertEquals(302L, page.tracks[0].durationSeconds)
        assertEquals("page-3-token", page.continuationToken)

        val privateAlert = JSONObject().put(
            "alerts",
            JSONArray().put(
                JSONObject().put(
                    "alertRenderer",
                    JSONObject()
                        .put("type", "ERROR")
                        .put("text", runs("This playlist is private."))
                )
            )
        )
        val err = VideoPlaylistParser.parseInitialPage(privateAlert, "PLprivate123", ImportSource.VIDEO_PLAYLIST)
        assertTrue(err is VideoInitialParseResult.Failure)
        assertTrue((err as VideoInitialParseResult.Failure).error is ImportError.PrivatePlaylist)
    }

    @Test
    fun playlistStripsOnlyTheCreditedArtistFromCombinedLabels() {
        val rows = JSONArray()
            .put(trackItem("vid11111111", "First Light - Northern Stars", "Northern Stars", "Midnight", "3:45"))
            .put(trackItem("vid22222222", "First Light - Live", "Northern Stars", "Concert", "4:00"))
        val response = JSONObject().put("musicPlaylistShelfRenderer", JSONObject().put("contents", rows))
        val page = (VideoPlaylistParser.parseInitialPage(response, "PL12345678") as VideoInitialParseResult.Success).page

        assertEquals(listOf("First Light", "First Light - Live"), page.tracks.map { it.title })
        assertEquals(listOf("Northern Stars", "Northern Stars"), page.tracks.map { it.artist })
        assertEquals(listOf("Midnight", "Concert"), page.tracks.map { it.album })
    }

    private fun runs(text: String): JSONObject =
        JSONObject().put("runs", JSONArray().put(JSONObject().put("text", text)))

    private fun trackItem(
        videoId: String,
        title: String,
        artist: String,
        album: String?,
        duration: String
    ): JSONObject {
        val flex = JSONArray()
            .put(JSONObject().put("musicResponsiveListItemFlexColumnRenderer", JSONObject().put("text", runs(title))))
            .put(JSONObject().put("musicResponsiveListItemFlexColumnRenderer", JSONObject().put("text", runs(artist))))
        if (album != null) {
            flex.put(JSONObject().put("musicResponsiveListItemFlexColumnRenderer", JSONObject().put("text", runs(album))))
        }
        return JSONObject().put(
            "musicResponsiveListItemRenderer",
            JSONObject()
                .put("playlistItemData", JSONObject().put("videoId", videoId))
                .put("flexColumns", flex)
                .put(
                    "fixedColumns",
                    JSONArray().put(
                        JSONObject().put(
                            "musicResponsiveListItemFixedColumnRenderer",
                            JSONObject().put("text", runs(duration))
                        )
                    )
                )
        )
    }

    private fun deletedTrackItem(): JSONObject = JSONObject().put(
        "musicResponsiveListItemRenderer",
        JSONObject().put(
            "flexColumns",
            JSONArray().put(
                JSONObject().put("musicResponsiveListItemFlexColumnRenderer", JSONObject().put("text", runs("[Deleted video]")))
            )
        )
    )
}
