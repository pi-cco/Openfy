package com.openfy.app.data.metadata

import com.openfy.app.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetadataParserTest {
    private val enricher = MetadataEnricher()

    @Test
    fun rejectsAlbumOfAnotherArtistWithTheSameSongTitle() {
        val response = """{"results":[{"trackName":"Home","artistName":"Other","collectionName":"Wrong Album"}]}"""
        assertNull(enricher.parseItunesMetadata(response, "Home", "Sunset").album)
    }

    @Test
    fun rejectsAlbumOfAnotherSongByTheSameArtist() {
        val response = """{"data":[{"title":"Away","artist":{"name":"Sunset"},"album":{"title":"Wrong Album"}}]}"""
        assertNull(enricher.parseDeezerMetadata(response, "Home", "Sunset").album)
    }

    @Test
    fun preservesNonLatinCreditsAndDoesNotGuessBetweenArtistsWhenMissing() {
        val response = """{"results":[
            {"trackName":"家","artistName":"雪","collectionName":"Winter"},
            {"trackName":"家","artistName":"花","collectionName":"Spring"}
        ]}"""
        assertNull(enricher.parseItunesMetadata(response, "家", "Unknown artist").artist)
        assertEquals("Spring", enricher.parseItunesMetadata(response, "家", "花").album)
    }

    @Test
    fun itunesParserExtractsBestMatchMetadataAndDuration() {
        val json = """
            {
              "resultCount": 2,
              "results": [
                {
                  "trackName": "Completely Different Song",
                  "artistName": "Somebody Else",
                  "collectionName": "Other Album",
                  "primaryGenreName": "Pop",
                  "artworkUrl100": "https://is1.mzstatic.com/image/thumb/Music/other/100x100bb.jpg",
                  "trackTimeMillis": 999000
                },
                {
                  "trackName": "Get Lucky",
                  "artistName": "Daft Punk",
                  "collectionName": "Random Access Memories",
                  "primaryGenreName": "Electronic",
                  "artworkUrl100": "https://is1.mzstatic.com/image/thumb/Music/abc/100x100bb.jpg",
                  "trackTimeMillis": 369000
                }
              ]
            }
        """.trimIndent()

        val metadata = enricher.parseItunesMetadata(json, "Get Lucky", "Daft Punk")

        assertEquals("Daft Punk", metadata.artist)
        assertEquals("Random Access Memories", metadata.album)
        assertEquals("Electronic", metadata.genre)
        assertEquals(
            "https://is1.mzstatic.com/image/thumb/Music/abc/600x600bb.jpg",
            metadata.artwork
        )
        assertEquals(369L, metadata.durationSeconds ?: -1L)
    }

    @Test
    fun deezerParserExtractsBestMatchMetadataAndDuration() {
        val json = """
            {
              "data": [
                {
                  "title": "Not The Track",
                  "duration": 120,
                  "artist": { "name": "Nobody" },
                  "album": {
                    "title": "Nope",
                    "cover_big": "https://cdn.example/other.jpg",
                    "genres": { "data": [ { "name": "Rock" } ] }
                  }
                },
                {
                  "title": "Instant Crush",
                  "duration": 337,
                  "artist": { "name": "Daft Punk" },
                  "album": {
                    "title": "Random Access Memories",
                    "cover_xl": "https://cdn.example/cover-xl.jpg",
                    "cover_big": "https://cdn.example/cover-big.jpg",
                    "genres": { "data": [ { "name": "Electronic" } ] }
                  }
                }
              ]
            }
        """.trimIndent()

        val metadata = enricher.parseDeezerMetadata(json, "Instant Crush", "Daft Punk")

        assertEquals("Daft Punk", metadata.artist)
        assertEquals("Random Access Memories", metadata.album)
        assertEquals("Electronic", metadata.genre)
        assertEquals("https://cdn.example/cover-xl.jpg", metadata.artwork)
        assertEquals(337L, metadata.durationSeconds ?: -1L)
    }

    @Test
    fun parsersHandleMalformedAndMissingDataDefensively() {
        assertEquals(TrackMetadata(), enricher.parseItunesMetadata("", "Song", "Artist"))
        assertEquals(TrackMetadata(), enricher.parseItunesMetadata("not json", "Song", "Artist"))
        assertEquals(TrackMetadata(), enricher.parseItunesMetadata("{}", "Song", "Artist"))
        assertEquals(TrackMetadata(), enricher.parseDeezerMetadata("[]", "Song", "Artist"))

        val malformedItunes = """
            {
              "results": [
                null,
                5,
                { "trackName": null, "trackTimeMillis": "not-a-number" }
              ]
            }
        """.trimIndent()
        assertEquals(TrackMetadata(), enricher.parseItunesMetadata(malformedItunes, "Song", "Artist"))

        val malformedDeezer = """
            {
              "data": [
                null,
                {
                  "title": "Instant Crush",
                  "duration": -5,
                  "artist": { "name": "Daft Punk" },
                  "album": { "title": "Random Access Memories", "genres": { "data": [] } }
                }
              ]
            }
        """.trimIndent()
        val deezer = enricher.parseDeezerMetadata(malformedDeezer, "Instant Crush", "Daft Punk")
        assertEquals("Daft Punk", deezer.artist)
        assertEquals("Random Access Memories", deezer.album)
        assertNull(deezer.genre)
        assertNull(deezer.artwork)
        assertNull(deezer.durationSeconds)

        val zeroDuration = """
            {
              "results": [
                {
                  "trackName": "Get Lucky",
                  "artistName": "Daft Punk",
                  "trackTimeMillis": 400
                }
              ]
            }
        """.trimIndent()
        val itunes = enricher.parseItunesMetadata(zeroDuration, "Get Lucky", "Daft Punk")
        assertEquals("Daft Punk", itunes.artist)
        assertNull(itunes.album)
        assertNull(itunes.durationSeconds)
    }

    @Test
    fun parsersAcceptNumericStringDurations() {
        val itunes = enricher.parseItunesMetadata(
            """{"results":[{"trackName":"Get Lucky","artistName":"Daft Punk","trackTimeMillis":"245500"}]}""",
            "Get Lucky",
            "Daft Punk"
        )
        assertEquals(245L, itunes.durationSeconds ?: -1L)

        val deezer = enricher.parseDeezerMetadata(
            """{"data":[{"title":"Get Lucky","duration":"245","artist":{"name":"Daft Punk"}}]}""",
            "Get Lucky",
            "Daft Punk"
        )
        assertEquals(245L, deezer.durationSeconds ?: -1L)
    }

    @Test
    fun applyMetadataFillsDurationOnlyWhenMissing() {
        val metadata = TrackMetadata(
            artist = "Daft Punk",
            album = "Random Access Memories",
            genre = "Electronic",
            artwork = "https://cdn.example/cover.jpg",
            durationSeconds = 369L
        )
        val missing = Track(
            id = "1",
            title = "Get Lucky",
            artist = "Unknown artist",
            album = "Uncategorized",
            genre = "Uncategorized",
            durationSeconds = 0L
        )
        val filled = enricher.applyMetadata(missing, metadata)
        assertEquals("Daft Punk", filled.artist)
        assertEquals("Random Access Memories", filled.album)
        assertEquals("Electronic", filled.genre)
        assertEquals("https://cdn.example/cover.jpg", filled.thumbnailUrl)
        assertEquals(369L, filled.durationSeconds)

        val known = Track(id = "2", title = "Get Lucky", durationSeconds = 180L)
        val preserved = enricher.applyMetadata(known, metadata)
        assertEquals(180L, preserved.durationSeconds)

        val unknown = enricher.applyMetadata(
            Track(id = "3", title = "Get Lucky", durationSeconds = 0L),
            TrackMetadata()
        )
        assertEquals("Unknown artist", unknown.artist)
        assertEquals("Uncategorized", unknown.album)
        assertEquals(0L, unknown.durationSeconds)
    }
}
