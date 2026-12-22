package com.openspotify.app.data.lyrics

import com.openspotify.app.data.artist.DeezerArtistAlbumParser
import com.openspotify.app.data.model.Track
import com.openspotify.app.util.optNullableString
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsNullSafeTest {
    @Test
    fun optNullableStringHandlesMissingJsonNullAndLiteralNullString() {
        val obj = JSONObject()
            .put("jsonNull", JSONObject.NULL)
            .put("literalNull", "null")
            .put("upperNull", " NULL ")
            .put("blank", "   ")
            .put("valid", "  hello world  ")

        assertNull(obj.optNullableString("missing"))
        assertNull(obj.optNullableString("jsonNull"))
        assertNull(obj.optNullableString("literalNull"))
        assertNull(obj.optNullableString("upperNull"))
        assertNull(obj.optNullableString("blank"))
        assertEquals("hello world", obj.optNullableString("valid"))
    }

    @Test
    fun lyricsRepositoryFallsBackToPlainLyricsWhenSyncedLyricsIsJsonNull() = runBlocking {
        val repo = LyricsRepository { request ->
            if (request.url.encodedPath == "/api/get") {
                JSONObject()
                    .put("syncedLyrics", JSONObject.NULL)
                    .put("plainLyrics", "First plain line\nSecond plain line")
                    .toString()
            } else {
                null
            }
        }
        val track = Track(id = "t1", title = "Plain Song", artist = "Artist", durationSeconds = 180)
        val result = repo.fetch(track).getOrThrow()

        assertFalse(result.timed)
        assertEquals(listOf("First plain line", "Second plain line"), result.lines.map { it.text })
    }

    @Test
    fun lyricsRepositoryFallsBackToPlainLyricsWhenSyncedLyricsIsLiteralNullString() = runBlocking {
        val repo = LyricsRepository { request ->
            if (request.url.encodedPath == "/api/get") {
                JSONObject()
                    .put("syncedLyrics", "null")
                    .put("plainLyrics", "AOSP plain line one\nAOSP plain line two")
                    .toString()
            } else {
                null
            }
        }
        val track = Track(id = "t2", title = "AOSP Null Bug", artist = "Artist", durationSeconds = 200)
        val result = repo.fetch(track).getOrThrow()

        assertFalse(result.timed)
        assertEquals(listOf("AOSP plain line one", "AOSP plain line two"), result.lines.map { it.text })
    }

    @Test
    fun lyricsRepositorySearchesWhenExactMatchHasOnlyNullFields() = runBlocking {
        val repo = LyricsRepository { request ->
            when (request.url.encodedPath) {
                "/api/get" -> JSONObject()
                    .put("syncedLyrics", JSONObject.NULL)
                    .put("plainLyrics", "null")
                    .toString()
                "/api/search" -> JSONArray()
                    .put(
                        JSONObject()
                            .put("trackName", "Sunset")
                            .put("artistName", "The Midnight")
                            .put("duration", 275.0)
                            .put("syncedLyrics", JSONObject.NULL)
                            .put("plainLyrics", "Put on my jacket\nAnd walk out into the night")
                    )
                    .toString()
                else -> null
            }
        }
        val track = Track(id = "t3", title = "Sunset", artist = "The Midnight", durationSeconds = 275)
        val result = repo.fetch(track).getOrThrow()

        assertFalse(result.timed)
        assertEquals(
            listOf("Put on my jacket", "And walk out into the night"),
            result.lines.map { it.text }
        )
    }

    @Test
    fun deezerParserTreatsNullCoverAndReleaseDateSafely() {
        val response = JSONObject().put(
            "data",
            JSONArray()
                .put(
                    JSONObject()
                        .put("id", 42)
                        .put("title", "Album One")
                        .put("record_type", "album")
                        .put("cover_xl", "null")
                        .put("cover_big", "https://cdn.example/cover_big.jpg")
                        .put("release_date", JSONObject.NULL)
                )
                .put(
                    JSONObject()
                        .put("id", 43)
                        .put("title", "null")
                        .put("record_type", "album")
                )
        )

        val albums = DeezerArtistAlbumParser.albums(response)
        assertEquals(1, albums.size)
        assertEquals("https://cdn.example/cover_big.jpg", albums.single().thumbnailUrl)
        assertTrue(albums.single().releaseDate.isEmpty())
    }
}
