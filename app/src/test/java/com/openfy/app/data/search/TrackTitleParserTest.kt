package com.openfy.app.data.search

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackTitleParserTest {
    @Test
    fun creditedArtistCanOnlyBeRemovedAsACompleteLabel() {
        assertEquals(
            "First Light - Live [Acoustic]" to "Northern Stars",
            TrackTitleParser.parse("NORTHERN STARS – First Light - Live [Acoustic]", "Northern Stars")
        )
        assertEquals(
            "First Light" to "Northern Stars",
            TrackTitleParser.parse("First Light — Northern Stars (Official Video)", "Northern Stars")
        )
        assertEquals(
            "Northern Stars - Part Two" to "Stars",
            TrackTitleParser.parse("Northern Stars - Part Two", "Stars")
        )
        assertEquals(
            "First Light - Live" to "Stars, Moon",
            TrackTitleParser.parse("First Light - Live", "Stars, Moon")
        )
    }

    @Test
    fun videoUploaderCanIdentifyReversedCreditsAndAutomaticUploads() {
        assertEquals("Northern Stars", TrackTitleParser.cleanCredit("  Northern  Stars –  Topic "))
        assertEquals(
            "First Light" to "Northern Stars",
            TrackTitleParser.parseVideo("First Light | Northern Stars [Official Audio]", "Northern Stars")
        )
        assertEquals(
            "First Light - Part Two" to "Northern Stars",
            TrackTitleParser.parseVideo("First Light - Part Two", "Northern Stars - Topic")
        )
        assertEquals(
            "First Light - Live" to "Northern Stars",
            TrackTitleParser.parseVideo("First Light - Live", "Northern Stars")
        )
    }

    @Test
    fun uncreditedLabelsKeepVersionAndUseFirstSeparator() {
        assertEquals(
            "First Light – Live [Remix]" to "Northern Stars",
            TrackTitleParser.parseVideo("Northern Stars - First Light – Live [Remix]", "Music Channel")
        )
        assertEquals("First Light - 2020 Remaster" to "", TrackTitleParser.parse("First Light - 2020 Remaster"))
        assertEquals("First Light" to "Stars", TrackTitleParser.parse("Stars - First Light - Official Audio"))
        assertEquals("Live Forever" to "Stars", TrackTitleParser.parse("Stars - Live Forever"))
        assertEquals("[Audio]" to "", TrackTitleParser.parse("[Audio]"))
    }
}
