package com.openspotify.app.data.importer

import com.openspotify.app.data.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImportedTrackMatchPolicyTest {

    @Test
    fun deferredResolutionPolicyClassifiesDeezerSpotifyImportedAndYouTubeTracks() {
        val deezer = Track("deezer-track:123:0", "Song", "Artist", sourceUrl = "https://api.deezer.com/album/123")
        val spotify = Track("sp:0VjIjW4GlUZAMYd2vXMi3b", "Blinding Lights", "The Weeknd", sourceUrl = "https://open.spotify.com/track/0VjIjW4GlUZAMYd2vXMi3b")
        val imported = Track("imp:abcdef1234567890", "Garage Demo", "Local Band", sourceUrl = "openfy://resolve")
        val youtube = Track("dQw4w9WgXcQ", "Never Gonna Give You Up", "Rick Astley", sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ")

        assertTrue(DeferredTrackResolutionPolicy.requiresResolution(deezer))
        assertFalse(DeferredTrackResolutionPolicy.isImportedTrack(deezer))

        assertTrue(DeferredTrackResolutionPolicy.requiresResolution(spotify))
        assertTrue(DeferredTrackResolutionPolicy.isImportedTrack(spotify))

        assertTrue(DeferredTrackResolutionPolicy.requiresResolution(imported))
        assertTrue(DeferredTrackResolutionPolicy.isImportedTrack(imported))

        assertFalse(DeferredTrackResolutionPolicy.requiresResolution(youtube))
        assertFalse(DeferredTrackResolutionPolicy.isImportedTrack(youtube))
    }

    @Test
    fun normalizeKeyStripsRemasterNoiseButPreservesRemixAcousticAndLiveQualifiers() {
        val original = ImportedTrackMatchPolicy.normalizeKey("Queen", "Bohemian Rhapsody")
        val remasterDash = ImportedTrackMatchPolicy.normalizeKey("Queen", "Bohemian Rhapsody - Remastered 2011")
        val remasterParen = ImportedTrackMatchPolicy.normalizeKey("Queen", "Bohemian Rhapsody (2011 Remaster)")
        val officialVideo = ImportedTrackMatchPolicy.normalizeKey("Queen - Topic", "Bohemian Rhapsody [Official Music Video]")

        assertEquals(original, remasterDash)
        assertEquals(original, remasterParen)
        assertEquals(original, officialVideo)

        val studio = ImportedTrackMatchPolicy.normalizeKey("The Weeknd", "Blinding Lights")
        val acoustic = ImportedTrackMatchPolicy.normalizeKey("The Weeknd", "Blinding Lights (Acoustic)")
        val live = ImportedTrackMatchPolicy.normalizeKey("The Weeknd", "Blinding Lights (Live)")
        val remix = ImportedTrackMatchPolicy.normalizeKey("The Weeknd", "Blinding Lights (Major Lazer Remix)")

        assertNotEquals(studio, acoustic)
        assertNotEquals(studio, live)
        assertNotEquals(studio, remix)
        assertNotEquals(acoustic, live)
    }

    @Test
    fun selectBestMatchPrefersAccurateStudioTrackOverKaraokeNightcoreSlowedAndCovers() {
        val source = Track(
            id = "sp:0VjIjW4GlUZAMYd2vXMi3b",
            title = "Blinding Lights",
            artist = "The Weeknd",
            durationSeconds = 200L
        )
        val candidates = listOf(
            Track("c1", "Blinding Lights (Karaoke Version)", "Sing King", durationSeconds = 200L),
            Track("c2", "Blinding Lights (Slowed + Reverb)", "Lofi Edits", durationSeconds = 235L),
            Track("c3", "Blinding Lights (Nightcore / Sped Up)", "Nightcore Mix", durationSeconds = 165L),
            Track("c4", "Blinding Lights 8D Audio", "8D Tunes", durationSeconds = 200L),
            Track("c5", "Blinding Lights (Acoustic Cover)", "Indie Cover Band", durationSeconds = 201L),
            Track("c6", "Blinding Lights (Instrumental)", "The Weeknd", durationSeconds = 200L),
            Track("exact", "Blinding Lights", "The Weeknd - Topic", durationSeconds = 201L)
        )

        val matched = ImportedTrackMatchPolicy.selectBestMatch(source, candidates)
        assertEquals("exact", matched?.id)
    }

    @Test
    fun selectBestMatchHonorsExplicitInstrumentalOrRemixRequestsAndRejectsUnrelatedTracks() {
        val instrumentalSource = Track(
            id = "imp:1234",
            title = "Blinding Lights (Instrumental)",
            artist = "The Weeknd",
            durationSeconds = 200L
        )
        val matchedInst = ImportedTrackMatchPolicy.selectBestMatch(
            instrumentalSource,
            listOf(
                Track("voc", "Blinding Lights", "The Weeknd", durationSeconds = 200L),
                Track("inst", "Blinding Lights (Instrumental)", "The Weeknd", durationSeconds = 200L)
            )
        )
        assertEquals("inst", matchedInst?.id)

        val unrelated = ImportedTrackMatchPolicy.selectBestMatch(
            Track("sp:1", "Bohemian Rhapsody", "Queen", durationSeconds = 354L),
            listOf(
                Track("bad1", "Relaxing Rain Sounds 10 Hours", "Nature Sounds", durationSeconds = 36000L),
                Track("bad2", "Cooking Pasta Tutorial", "Chef Bob", durationSeconds = 600L)
            )
        )
        assertNull(unrelated)
    }

    @Test
    fun cleanSearchQueryAndDeduplicateTracksPreserveOrderAndCountDuplicates() {
        val query = ImportedTrackMatchPolicy.cleanSearchQuery(
            Track("sp:1", "Bohemian Rhapsody - Remastered 2011", "Queen")
        )
        assertEquals("Queen Bohemian Rhapsody", query)

        val tracks = listOf(
            ImportedTrack("Bohemian Rhapsody", "Queen", externalId = "id1"),
            ImportedTrack("Blinding Lights", "The Weeknd", externalId = "id2"),
            ImportedTrack("Bohemian Rhapsody - Remastered 2011", "Queen", externalId = "id3"),
            ImportedTrack("Blinding Lights", "The Weeknd", externalId = "id2"),
            ImportedTrack("Blinding Lights (Acoustic)", "The Weeknd", externalId = "id4")
        )
        val (deduped, duplicateCount) = ImportedTrackMatchPolicy.deduplicateTracks(tracks)

        assertEquals(3, deduped.size)
        assertEquals(2, duplicateCount)
        assertEquals(
            listOf("Bohemian Rhapsody", "Blinding Lights", "Blinding Lights (Acoustic)"),
            deduped.map { it.title }
        )
    }
}
