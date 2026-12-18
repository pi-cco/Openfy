package com.openspotify.app.data.search

import com.openspotify.app.data.model.SearchItemKind
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InnertubeSongPublishedTimeTest {
    private val provider = InnertubeSearchProvider()

    @Test
    fun songMappingPopulatesPublishedTimeFromSubtitle() {
        val relativeItem = songJson("vid1", "Song One", "Artist A • 1.2M views • 3 years ago • 3:45")
        val yearItem = songJson("vid2", "Song Two", "Artist B • Album X • 2019 • 4:02")
        val recentItem = songJson("vid3", "Song Three", "Artist C • 2 months ago • 2:55")
        val unknownItem = songJson("vid4", "Song Four", "Artist D • Album Y • 3:10")
        val greenDayItem = songJson("vid5", "American Idiot", "Green Day • American Idiot • 2:54")
        val yesterdayItem = songJson("vid6", "Yesterday", "The Beatles • Yesterday • 2:05")
        val yearNamedArtistItem = songJson("vid7", "Track", "2019 • Album Z • 3:12")

        assertEquals("3 years ago", provider.parseMusicItem(relativeItem, SearchItemKind.SONG)?.publishedTime)
        assertEquals("2019", provider.parseMusicItem(yearItem, SearchItemKind.SONG)?.publishedTime)
        assertEquals("2 months ago", provider.parseMusicItem(recentItem, SearchItemKind.SONG)?.publishedTime)
        assertNull(provider.parseMusicItem(unknownItem, SearchItemKind.SONG)?.publishedTime)
        assertNull(provider.parseMusicItem(greenDayItem, SearchItemKind.SONG)?.publishedTime)
        assertNull(provider.parseMusicItem(yesterdayItem, SearchItemKind.SONG)?.publishedTime)
        assertNull(provider.parseMusicItem(yearNamedArtistItem, SearchItemKind.SONG)?.publishedTime)
    }

    @Test
    fun publishedFromSubtitleRejectsArtistAndAlbumFalsePositives() {
        assertNull(InnertubeSearchProvider.publishedFromSubtitle("Green Day • American Idiot • 2:54"))
        assertNull(InnertubeSearchProvider.publishedFromSubtitle("The Beatles • Yesterday • 2:05"))
        assertEquals("3 years ago", InnertubeSearchProvider.publishedFromSubtitle("Artist • 3 years ago • 3:12"))
        assertEquals("2019", InnertubeSearchProvider.publishedFromSubtitle("Artist • 2019 • 3:12"))
    }

    @Test
    fun uploadAgeFilterMatchesYearsAgoExactYearsRecentAndUnknownDates() {
        assertTrue(UploadAgeFilterPolicy.matchesMinUploadYears("3 years ago", minYears = 3, currentYear = 2026))
        assertFalse(UploadAgeFilterPolicy.matchesMinUploadYears("3 years ago", minYears = 5, currentYear = 2026))
        assertTrue(UploadAgeFilterPolicy.matchesMinUploadYears("2019", minYears = 5, currentYear = 2026))
        assertFalse(UploadAgeFilterPolicy.matchesMinUploadYears("2024", minYears = 3, currentYear = 2026))
        assertFalse(UploadAgeFilterPolicy.matchesMinUploadYears("2 months ago", minYears = 1, currentYear = 2026))
        assertTrue(UploadAgeFilterPolicy.matchesMinUploadYears("2 months ago", minYears = 0, currentYear = 2026))
        assertFalse(UploadAgeFilterPolicy.matchesMinUploadYears(null, minYears = 1, currentYear = 2026))
        assertTrue(UploadAgeFilterPolicy.matchesMinUploadYears(null, minYears = null, currentYear = 2026))
    }

    private fun songJson(videoId: String, title: String, subtitle: String): JSONObject =
        JSONObject()
            .put("playlistItemData", JSONObject().put("videoId", videoId))
            .put(
                "flexColumns",
                JSONArray()
                    .put(flexColumn(title))
                    .put(flexColumn(subtitle))
            )

    private fun flexColumn(text: String): JSONObject = JSONObject().put(
        "musicResponsiveListItemFlexColumnRenderer",
        JSONObject().put("text", JSONObject().put("simpleText", text))
    )
}
