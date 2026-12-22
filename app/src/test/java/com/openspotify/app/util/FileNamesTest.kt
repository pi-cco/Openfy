package com.openspotify.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FileNamesTest {
    @Test
    fun safeRejectsDotOnlyAndHiddenFileNames() {
        assertEquals("track", FileNames.safe("."))
        assertEquals("track", FileNames.safe(".."))
        assertEquals("track", FileNames.safe("..."))
        assertEquals("track", FileNames.safe("  . .  "))
        assertEquals("hidden", FileNames.safe(".hidden"))
        assertEquals("hidden", FileNames.safe("..hidden"))
        assertEquals("track", FileNames.safe("   "))
        assertEquals("track", FileNames.safe(""))
    }

    @Test
    fun safeCollapsesDotRunsAndReplacesUnsafeChars() {
        assertEquals("foo_bar", FileNames.safe("foo..bar"))
        assertEquals("a_b", FileNames.safe("a....b"))
        assertEquals("A_B_C_D_E", FileNames.safe("A/B:C*D?E"))
        val traversal = FileNames.safe("../etc/passwd")
        assertFalse(traversal.contains(".."))
        assertFalse(traversal.startsWith("."))
        assertFalse(traversal.contains("/"))
    }

    @Test
    fun safeTruncatesAndStripsTrailingDotOrSpaceAfterTruncation() {
        val longName = "a".repeat(120)
        assertEquals(80, FileNames.safe(longName).length)

        val dotAtBoundary = "a".repeat(79) + ".suffix"
        val truncated = FileNames.safe(dotAtBoundary, maxLength = 80)
        assertEquals(79, truncated.length)
        assertFalse(truncated.endsWith("."))
        assertFalse(truncated.endsWith(" "))
    }

    @Test
    fun trackStemRespectsMaxLengthAndPreventsCollisions() {
        val longArtist = "A".repeat(200)
        val longTitle = "B".repeat(200)
        val stem = FileNames.trackStem(longArtist, longTitle, "dQw4w9WgXcQ")
        assertTrue("Expected stem <= 152 chars, got ${stem.length}", stem.length <= 152)
        assertTrue(stem.toByteArray(Charsets.UTF_8).size <= 152)

        val original = FileNames.trackStem("Artist", "Song", "vid123")
        val remix = FileNames.trackStem("Artist", "Song", "vid456")
        val keepBoth = FileNames.trackStem("Artist", "Song (2)", "vid123#dup_1")
        assertNotEquals(original, remix)
        assertNotEquals(original, keepBoth)
    }
}
