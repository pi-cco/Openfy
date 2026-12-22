package com.openfy.app.data.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LibraryExportParserTest {

    @Test
    fun parsesExternalGdprPlaylistJsonAndYourLibraryJson() {
        val playlistJson = """
            {
              "playlists": [
                {
                  "name": "Morning Run",
                  "description": "High tempo",
                  "items": [
                    {
                      "track": {
                        "trackName": "Blinding Lights",
                        "artistName": "The Weeknd",
                        "albumName": "After Hours",
                        "trackUri": "spotify:track:0VjIjW4GlUZAMYd2vXMi3b"
                      },
                      "episode": null,
                      "localTrack": null,
                      "addedDate": "2024-05-01"
                    },
                    {
                      "track": null,
                      "localTrack": {
                        "uri": "spotify:local:Local+Artist:Demo:Warmup:180"
                      },
                      "addedDate": "2024-05-02"
                    },
                    {
                      "track": null,
                      "episode": {
                        "episodeName": "Daily News"
                      }
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val parsedPlaylists = LibraryExportParser.parseJson("Playlist1.json", playlistJson, strictExternalCatalogOnly = true)
        assertTrue(parsedPlaylists is ExportParseResult.Success)
        val bundle = (parsedPlaylists as ExportParseResult.Success).bundle
        assertEquals(1, bundle.playlists.size)
        assertEquals("Morning Run", bundle.playlists[0].name)
        assertEquals(2, bundle.playlists[0].tracks.size)
        assertEquals("0VjIjW4GlUZAMYd2vXMi3b", bundle.playlists[0].tracks[0].externalId)
        assertTrue(bundle.playlists[0].tracks[1].isLocal)
        assertEquals("Warmup", bundle.playlists[0].tracks[1].title)

        val libraryJson = """
            {
              "tracks": [
                {
                  "artist": "Daft Punk",
                  "album": "Discovery",
                  "track": "One More Time",
                  "uri": "spotify:track:0DiWol3AO6WpXZgp0goxAV"
                }
              ],
              "albums": [],
              "shows": []
            }
        """.trimIndent()

        val parsedLibrary = LibraryExportParser.parseJson("YourLibrary.json", libraryJson, strictExternalCatalogOnly = true)
        assertTrue(parsedLibrary is ExportParseResult.Success)
        val libBundle = (parsedLibrary as ExportParseResult.Success).bundle
        assertEquals(1, libBundle.likedSongs.size)
        assertEquals("One More Time", libBundle.likedSongs[0].title)
        assertEquals("Daft Punk", libBundle.likedSongs[0].artist)
    }

    @Test
    fun parsesExportifyCsvWithBomQuotedCommasEscapedQuotesAndEmbeddedNewlines() {
        val csv = "\uFEFF" +
            "Track URI,Track Name,Artist Name(s),Album Name,Duration (ms),Added At\r\n" +
            "spotify:track:4cOdK2wGLETKBW3PvgPWqT,\"Don\"\"t Stop Me Now\",\"Queen;Freddie Mercury\",\"Jazz\nRemaster\",209000,2024-01-15T10:00:00Z\r\n" +
            "spotify:track:0VjIjW4GlUZAMYd2vXMi3b,\"EARFQUAKE\",\"Tyler, The Creator\",IGOR,190000,2024-01-16T10:00:00Z\r\n"

        val result = LibraryExportParser.parseCsv("road_trip.csv", csv, strictExternalCatalogOnly = true)
        assertTrue(result is ExportParseResult.Success)
        val bundle = (result as ExportParseResult.Success).bundle
        assertEquals(1, bundle.playlists.size)
        val playlist = bundle.playlists.single()
        assertEquals("road trip", playlist.name)
        assertEquals(2, playlist.tracks.size)
        assertEquals("Don\"t Stop Me Now", playlist.tracks[0].title)
        assertEquals("Queen, Freddie Mercury", playlist.tracks[0].artist)
        assertEquals(209L, playlist.tracks[0].durationSeconds)
        assertEquals("Tyler, The Creator", playlist.tracks[1].artist)
        assertEquals(190L, playlist.tracks[1].durationSeconds)
    }

    @Test
    fun rejectsUnrelatedJsonAndGenericCsvInStrictDetectionMode() {
        val randomJson = """{"settings":{"theme":"dark"},"tracks":[1,2,3]}"""
        assertTrue(
            LibraryExportParser.parseJson("settings.json", randomJson, strictExternalCatalogOnly = true) is ExportParseResult.Error
        )

        val genericCsv = "Title,Artist\nHello,World\n"
        assertTrue(
            LibraryExportParser.parseCsv("contacts.csv", genericCsv, strictExternalCatalogOnly = true) is ExportParseResult.Error
        )
        // Allowed when user manually selects the file
        assertTrue(
            LibraryExportParser.parseCsv("my_mix.csv", genericCsv, strictExternalCatalogOnly = false) is ExportParseResult.Success
        )
    }

    @Test
    fun parsesM3u8WithPlaylistDirectiveAndExternalUri() {
        val m3u = """
            #EXTM3U
            #PLAYLIST:Chill Evening
            #EXTINF:245,Bonobo - Kerala
            spotify:track:5DAjrIEDgxixb1R4hQ6h4v
            #EXTINF:210,Tycho - Awake
            https://open.spotify.com/track/2qC1sUo8xxRRqYsaYEdDuZ
        """.trimIndent()

        val result = LibraryExportParser.parseM3u("spotify_chill.m3u8", m3u, strictExternalCatalogOnly = true)
        assertTrue(result is ExportParseResult.Success)
        val playlist = (result as ExportParseResult.Success).bundle.playlists.single()
        assertEquals("Chill Evening", playlist.name)
        assertEquals(2, playlist.tracks.size)
        assertEquals("Kerala", playlist.tracks[0].title)
        assertEquals("Bonobo", playlist.tracks[0].artist)
        assertEquals(245L, playlist.tracks[0].durationSeconds)
        assertEquals("5DAjrIEDgxixb1R4hQ6h4v", playlist.tracks[0].externalId)
        assertEquals("2qC1sUo8xxRRqYsaYEdDuZ", playlist.tracks[1].externalId)
    }

    @Test
    fun parsesValidGdprZipAndRejectsZipSlipAndEntryOverflow() {
        val validZip = buildZip(
            mapOf(
                "MyData/Playlist1.json" to """{"playlists":[{"name":"Gym","items":[{"track":{"trackName":"Stronger","artistName":"Daft Punk","trackUri":"spotify:track:0DiWol3AO6WpXZgp0goxAV"}}]}]}""",
                "MyData/YourLibrary.json" to """{"tracks":[{"artist":"M83","album":"Hurry Up","track":"Midnight City","uri":"spotify:track:1eyzqe2QqGZUmfcPZtrIyt"}],"albums":[]}""",
                "__MACOSX/._Playlist1.json" to "garbage"
            )
        )
        val validResult = LibraryExportParser.parseZip("my_spotify_data.zip", ByteArrayInputStream(validZip), strictExternalCatalogOnly = true)
        assertTrue(validResult is ExportParseResult.Success)
        val plan = LibraryExportParser.buildMigrationPlan((validResult as ExportParseResult.Success).bundle)
        assertNotNull(plan)
        assertEquals(1, plan!!.playlistCount)
        assertEquals(1, plan.likedSongCount)

        // Zip Slip rejection
        val slipZip = buildZip(mapOf("../../evil/Playlist1.json" to "{}"))
        val slipResult = LibraryExportParser.parseZip("evil.zip", ByteArrayInputStream(slipZip), strictExternalCatalogOnly = false)
        assertTrue(slipResult is ExportParseResult.Error)
        assertTrue((slipResult as ExportParseResult.Error).error is ImportError.SecurityLimitExceeded)

        // Absolute path rejection
        assertTrue(LibraryExportParser.isUnsafeZipEntryName("/etc/passwd"))
        assertTrue(LibraryExportParser.isUnsafeZipEntryName("C:\\Windows\\system.ini"))
        assertFalse(LibraryExportParser.isUnsafeZipEntryName("MyData/Playlist1.json"))

        // Entry count cap rejection (>200 entries)
        val tooManyEntries = (1..205).associate { "entry_$it.txt" to "x" }
        val overflowZip = buildZip(tooManyEntries)
        val overflowResult = LibraryExportParser.parseZip("many.zip", ByteArrayInputStream(overflowZip), strictExternalCatalogOnly = false)
        assertTrue(overflowResult is ExportParseResult.Error)
        assertTrue((overflowResult as ExportParseResult.Error).error is ImportError.SecurityLimitExceeded)
    }

    private fun buildZip(entries: Map<String, String>): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            for ((name, content) in entries) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }
}
