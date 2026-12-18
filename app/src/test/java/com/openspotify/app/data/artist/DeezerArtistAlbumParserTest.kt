package com.openspotify.app.data.artist

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeezerArtistAlbumParserTest {
    @Test
    fun artistLookupRequiresAnExactNameMatch() {
        val response = JSONObject().put(
            "data",
            JSONArray()
                .put(JSONObject().put("id", 1).put("name", "Rumatera Covers"))
                .put(JSONObject().put("id", 554671).put("name", "Rumatera"))
        )

        assertEquals(554671L, DeezerArtistAlbumParser.exactArtistId(response, "Rumatera"))
        assertNull(DeezerArtistAlbumParser.exactArtistId(response, "Rumatera Tribute"))
    }

    @Test
    fun albumLookupKeepsFullAlbumsAndSkipsEpsAndSingles() {
        val response = JSONObject().put(
            "data",
            JSONArray()
                .put(
                    JSONObject()
                        .put("id", 100)
                        .put("title", "71 Gradi")
                        .put("record_type", "album")
                        .put("cover_xl", "https://images.example/album.jpg")
                        .put("release_date", "2010-04-25")
                )
                .put(
                    JSONObject()
                        .put("id", 101)
                        .put("title", "Ciao Bella")
                        .put("record_type", "ep")
                )
                .put(
                    JSONObject()
                        .put("id", 102)
                        .put("title", "Single")
                        .put("record_type", "single")
                )
        )

        assertEquals(
            listOf(DeezerArtistAlbum(100, "71 Gradi", "https://images.example/album.jpg", "2010-04-25")),
            DeezerArtistAlbumParser.albums(response)
        )
    }

    @Test
    fun trackLookupPreservesAlbumOrderAndArtistCredit() {
        val response = JSONObject().put(
            "data",
            JSONArray()
                .put(
                    JSONObject()
                        .put("title", "First song")
                        .put("duration", 201)
                        .put("artist", JSONObject().put("name", "Rumatera"))
                )
                .put(
                    JSONObject()
                        .put("title", "Second song")
                        .put("duration", 187)
                        .put("artist", JSONObject().put("name", "Rumatera"))
                )
        )

        assertEquals(
            listOf(
                DeezerTrack("First song", "Rumatera", 201),
                DeezerTrack("Second song", "Rumatera", 187)
            ),
            DeezerArtistAlbumParser.tracks(response)
        )
    }
}
