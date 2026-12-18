package com.openspotify.app.data.lyrics

import com.openspotify.app.data.model.LyricLine
import com.openspotify.app.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {
    @Test
    fun parsesTimedAndMultiTagLinesSortedByTimestamp() {
        val raw = """
            [ar:Test Artist]
            [00:15.50]Second verse
            [00:05.2][01:02.125]Repeated chorus
            [00:10.000]
            [00:02]Intro line
        """.trimIndent()

        val parsed = LrcParser.parseLrc(raw)

        assertEquals(
            listOf(
                LyricLine(2_000L, "Intro line"),
                LyricLine(5_200L, "Repeated chorus"),
                LyricLine(15_500L, "Second verse"),
                LyricLine(62_125L, "Repeated chorus")
            ),
            parsed
        )
    }

    @Test
    fun parsesPlainTextFallbackIgnoringBlankLines() {
        val raw = """
            Line one

              Line two  
            
            Line three
        """.trimIndent()

        assertEquals(
            listOf(
                LyricLine(0L, "Line one"),
                LyricLine(0L, "Line two"),
                LyricLine(0L, "Line three")
            ),
            LrcParser.parsePlain(raw)
        )
    }

    @Test
    fun activeLineIndexFindsCurrentLineAcrossPlaybackPositions() {
        val lines = listOf(
            LyricLine(2_000L, "One"),
            LyricLine(5_200L, "Two"),
            LyricLine(15_500L, "Three")
        )

        assertEquals(-1, LrcParser.activeLineIndex(emptyList(), 5_000L))
        assertEquals(-1, LrcParser.activeLineIndex(lines, 1_999L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 2_000L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 5_199L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 5_200L))
        assertEquals(2, LrcParser.activeLineIndex(lines, 99_000L))
    }

    @Test
    fun fetchPropagatesCancellationException() = runBlocking {
        val repo = LyricsRepository { throw CancellationException("cancelled") }
        val track = Track(id = "t1", title = "Song", artist = "Artist", durationSeconds = 180)

        var cancelled = false
        try {
            repo.fetch(track)
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
    }
}
