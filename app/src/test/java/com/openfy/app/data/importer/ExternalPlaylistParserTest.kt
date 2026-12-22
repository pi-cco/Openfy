package com.openfy.app.data.importer

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalPlaylistParserTest {

    private val playlistId = "37i9dQZF1DXcBWIGoYBM5M"

    @Test
    fun parsesEmbedHtmlNormalizingNbspAndHandlingLocalTracks() {
        val nextData = JSONObject().put(
            "props",
            JSONObject().put(
                "pageProps",
                JSONObject()
                    .put("status", 200)
                    .put(
                        "state",
                        JSONObject().put(
                            "data",
                            JSONObject().put(
                                "entity",
                                JSONObject()
                                    .put("type", "playlist")
                                    .put("name", "Late Night Drive")
                                    .put("subtitle", "Openfy User")
                                    .put(
                                        "visualIdentity",
                                        JSONObject().put(
                                            "image",
                                            JSONArray()
                                                .put(JSONObject().put("url", "https://i.scdn.co/small.jpg").put("maxWidth", 300))
                                                .put(JSONObject().put("url", "https://i.scdn.co/large.jpg").put("maxWidth", 640))
                                        )
                                    )
                                    .put(
                                        "trackList",
                                        JSONArray()
                                            .put(
                                                JSONObject()
                                                    .put("uri", "spotify:track:0VjIjW4GlUZAMYd2vXMi3b")
                                                    .put("title", "Save Your Tears")
                                                    .put("subtitle", "The Weeknd,\u00a0Ariana Grande")
                                                    .put("duration", 191000)
                                            )
                                            .put(
                                                JSONObject()
                                                    .put("uri", "spotify:local:My+Indie+Band:Demo+Tape:Midnight+Echo:205")
                                                    .put("title", "")
                                                    .put("subtitle", "")
                                                    .put("duration", 0)
                                            )
                                            .put(
                                                JSONObject()
                                                    .put("uri", "spotify:episode:512ojhOuo1ktJprKbVcKyQ")
                                                    .put("title", "Podcast Episode 1")
                                                    .put("subtitle", "Host")
                                                    .put("duration", 1800000)
                                            )
                                    )
                            )
                        )
                    )
            )
        )
        val html = """
            <!doctype html><html><head></head><body>
            <script id="__NEXT_DATA__" type="application/json">${nextData}</script>
            </body></html>
        """.trimIndent()

        val result = ExternalPlaylistParser.parseEmbedHtml(html, playlistId)
        assertTrue(result is PlaylistFetchResult.Success)
        val playlist = (result as PlaylistFetchResult.Success).playlist

        assertEquals("Late Night Drive", playlist.name)
        assertEquals("Openfy User", playlist.ownerName)
        assertEquals("https://i.scdn.co/large.jpg", playlist.artworkUrl)
        assertEquals(2, playlist.tracks.size)

        val first = playlist.tracks[0]
        assertEquals("Save Your Tears", first.title)
        assertEquals("The Weeknd, Ariana Grande", first.artist)
        assertFalse(first.artist.contains('\u00a0'))
        assertEquals(191L, first.durationSeconds)
        assertEquals("0VjIjW4GlUZAMYd2vXMi3b", first.externalId)
        assertFalse(first.isLocal)

        val local = playlist.tracks[1]
        assertEquals("Midnight Echo", local.title)
        assertEquals("My Indie Band", local.artist)
        assertEquals("Demo Tape", local.album)
        assertEquals(205L, local.durationSeconds)
        assertTrue(local.isLocal)
    }

    @Test
    fun returnsNotFoundWhenEmbedStatusIs404() {
        val html = """
            <script id="__NEXT_DATA__" type="application/json">
            {"props":{"pageProps":{"status":404}}}
            </script>
        """.trimIndent()

        val result = ExternalPlaylistParser.parseEmbedHtml(html, playlistId)
        assertTrue(result is PlaylistFetchResult.Failure)
        assertTrue((result as PlaylistFetchResult.Failure).error is ImportError.NotFound)
    }

    @Test
    fun parsesPathfinderV2ResponseWithTracksAndLocalTracks() {
        val response = JSONObject().put(
            "data",
            JSONObject().put(
                "playlistV2",
                JSONObject()
                    .put("__typename", "Playlist")
                    .put("name", "Synthwave Classics")
                    .put("description", "Retro beats")
                    .put("ownerV2", JSONObject().put("data", JSONObject().put("name", "Curator")))
                    .put(
                        "content",
                        JSONObject()
                            .put("totalCount", 250)
                            .put(
                                "items",
                                JSONArray()
                                    .put(
                                        JSONObject().put(
                                            "itemV2",
                                            JSONObject().put(
                                                "data",
                                                JSONObject()
                                                    .put("__typename", "Track")
                                                    .put("uri", "spotify:track:0DiWol3AO6WpXZgp0goxAV")
                                                    .put("name", "One More Time")
                                                    .put(
                                                        "artists",
                                                        JSONObject().put(
                                                            "items",
                                                            JSONArray().put(
                                                                JSONObject().put("profile", JSONObject().put("name", "Daft Punk"))
                                                            )
                                                        )
                                                    )
                                                    .put(
                                                        "albumOfTrack",
                                                        JSONObject()
                                                            .put("name", "Discovery")
                                                            .put(
                                                                "coverArt",
                                                                JSONObject().put(
                                                                    "sources",
                                                                    JSONArray()
                                                                        .put(JSONObject().put("url", "https://img/64.jpg").put("width", 64))
                                                                        .put(JSONObject().put("url", "https://img/640.jpg").put("width", 640))
                                                                )
                                                            )
                                                    )
                                                    .put("trackDuration", JSONObject().put("totalMilliseconds", 320000))
                                            )
                                        )
                                    )
                                    .put(
                                        JSONObject().put(
                                            "itemV2",
                                            JSONObject().put(
                                                "data",
                                                JSONObject()
                                                    .put("__typename", "LocalTrack")
                                                    .put("uri", "spotify:local:Synth:Demo:Night+Run:185")
                                                    .put("name", "Night Run")
                                                    .put("artistName", "Synth")
                                                    .put("albumName", "Demo")
                                                    .put("localTrackDuration", JSONObject().put("totalMilliseconds", 185000))
                                            )
                                        )
                                    )
                            )
                    )
            )
        )

        val parsed = ExternalPlaylistParser.parsePathfinderResponse(response)
        assertTrue(parsed is ExternalPathfinderParseResult.Success)
        val page = (parsed as ExternalPathfinderParseResult.Success).page
        assertEquals("Synthwave Classics", page.playlistName)
        assertEquals(250, page.totalCount)
        assertEquals(2, page.tracks.size)
        assertEquals("Daft Punk", page.tracks[0].artist)
        assertEquals("Discovery", page.tracks[0].album)
        assertEquals("https://img/640.jpg", page.tracks[0].thumbnailUrl)
        assertEquals(320L, page.tracks[0].durationSeconds)
        assertTrue(page.tracks[1].isLocal)
    }

    @Test
    fun detectsPersistedQueryMismatchAndExtractsUpdatedHashFromBundle() {
        val mismatchJson = JSONObject().put(
            "errors",
            JSONArray().put(JSONObject().put("message", "PersistedQueryNotFound"))
        )
        assertEquals(
            ExternalPathfinderParseResult.PersistedQueryMismatch,
            ExternalPlaylistParser.parsePathfinderResponse(mismatchJson)
        )

        val expectedHash = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val bundleJs = """var q=new e("fetchPlaylistContents","query","$expectedHash",null);"""
        assertEquals(expectedHash, ExternalPlaylistParser.extractQueryHashFromBundle(bundleJs))

        val oembed = ExternalPlaylistParser.parseOEmbed(
            JSONObject()
                .put("title", "Focus Flow")
                .put("thumbnail_url", "https://i.scdn.co/focus.jpg")
        )
        assertEquals("Focus Flow", oembed?.title)
        assertEquals("https://i.scdn.co/focus.jpg", oembed?.thumbnailUrl)
    }
}
