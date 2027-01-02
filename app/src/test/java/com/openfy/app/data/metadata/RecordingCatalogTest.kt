package com.openfy.app.data.metadata

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordingCatalogTest {
    private val id = "b1111111-1111-4111-8111-111111111111"
    private val recording = JSONObject(
        """
        {"id":"$id","title":"Home","length":223400,"video":false,
         "artist-credit":[{"name":"Nova","joinphrase":" feat. "},{"name":"Åsa","joinphrase":""}],
         "releases":[{"id":"c2222222-2222-4222-8222-222222222222","title":"Night","status":"Official"},
                     {"id":"c3333333-3333-4333-8333-333333333333","title":"Sampler","status":"Bootleg"}]}
        """.trimIndent()
    )

    @Test
    fun keepsCreditedNamesAndJoinPhrasesAndIgnoresUnofficialReleases() {
        val result = requireNotNull(MusicBrainzRecordingCatalog.parseRecording(recording))
        assertEquals("Nova feat. Åsa", result.artist)
        assertEquals(listOf("Nova", "Åsa"), result.artistNames)
        assertEquals(setOf("Night"), result.officialAlbums)
        assertNull(MusicBrainzRecordingCatalog.parseRecording(recording.put("artist-credit", JSONObject.NULL)))
    }

    @Test
    fun incompleteSearchCannotEstablishUniqueness() {
        assertTrue(MusicBrainzRecordingCatalog.parseSearch(JSONObject("""{"count":2,"recordings":[$recording]}""")).isEmpty())
        assertEquals(id, MusicBrainzRecordingCatalog.parseSearch(JSONObject("""{"count":1,"recordings":[$recording]}""")).single().id)
    }

    @Test
    fun matchesExactSourceUrlsAndIgnoresUnrelatedOrEndedLinks() {
        val resource = "https://example.com/song"
        val streaming = "7e41ef12-a124-4324-afdb-fdbae687a89c"
        val result = MusicBrainzRecordingCatalog.parseLinks(
            JSONObject(
                """
                {"urls":[{"resource":"$resource","relations":[
                    {"type-id":"$streaming","ended":false,"recording":{"id":"$id"}},
                    {"type-id":"$streaming","ended":true,"recording":{"id":"c3333333-3333-4333-8333-333333333333"}},
                    {"type-id":"unrelated","recording":{"id":"c2222222-2222-4222-8222-222222222222"}}
                ]},{"resource":"https://example.com/other","relations":[
                    {"type-id":"$streaming","recording":{"id":"c3333333-3333-4333-8333-333333333333"}}
                ]}]}
                """.trimIndent()
            ),
            mapOf(resource to "source-id")
        )
        assertEquals(mapOf("source-id" to setOf(id)), result)
    }
}
