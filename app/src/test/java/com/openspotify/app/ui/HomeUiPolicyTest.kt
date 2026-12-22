package com.openspotify.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeUiPolicyTest {
    @Test
    fun bottomChromeLiftOnlyAccountsForImeAboveNavigationBar() {
        assertEquals(0f, HomeUiPolicy.bottomChromeLiftDp(0f, 24f), 0.001f)
        assertEquals(0f, HomeUiPolicy.bottomChromeLiftDp(24f, 24f), 0.001f)
        assertEquals(276f, HomeUiPolicy.bottomChromeLiftDp(300f, 24f), 0.001f)
        assertEquals(300f, HomeUiPolicy.bottomChromeLiftDp(300f, 0f), 0.001f)
        assertEquals(0f, HomeUiPolicy.bottomChromeLiftDp(-5f, -1f), 0.001f)
    }

    @Test
    fun bottomOverlayPaddingUsesMaxOfImeAndNavigationBar() {
        assertEquals(82f, HomeUiPolicy.bottomOverlayPaddingDp(0f, 0f, true, false), 0.001f)
        assertEquals(106f, HomeUiPolicy.bottomOverlayPaddingDp(0f, 24f, true, false), 0.001f)
        assertEquals(382f, HomeUiPolicy.bottomOverlayPaddingDp(300f, 24f, true, false), 0.001f)
        assertEquals(448f, HomeUiPolicy.bottomOverlayPaddingDp(300f, 24f, true, true), 0.001f)
        assertEquals(316f, HomeUiPolicy.bottomOverlayPaddingDp(300f, 24f, false, true), 0.001f)
        assertEquals(40f, HomeUiPolicy.bottomOverlayPaddingDp(0f, 24f, false, false), 0.001f)
    }

    @Test
    fun detectsChipsClippedAtEitherViewportEdge() {
        assertFalse(HomeUiPolicy.isChipClipped(16, 80, 0, 360))
        assertTrue(HomeUiPolicy.isChipClipped(-12, 80, 0, 360))
        assertTrue(HomeUiPolicy.isChipClipped(300, 80, 0, 360))
        assertFalse(HomeUiPolicy.isChipClipped(280, 80, 0, 360))
        assertFalse(HomeUiPolicy.isChipClipped(0, 0, 0, 360))
    }

    @Test
    fun formatsAlbumTotalDuration() {
        assertEquals("", HomeUiPolicy.totalDurationLabel(0L))
        assertEquals("<1 min", HomeUiPolicy.totalDurationLabel(45L))
        assertEquals("2 min", HomeUiPolicy.totalDurationLabel(125L))
        assertEquals("1 hr", HomeUiPolicy.totalDurationLabel(3600L))
        assertEquals("1 hr 5 min", HomeUiPolicy.totalDurationLabel(3900L))
    }

    @Test
    fun buildsAlbumSheetSubtitleFromMergedTracks() {
        assertEquals("EMORA · 1 song · 2 min", HomeUiPolicy.albumSheetSubtitle("EMORA", 1, 125L))
        assertEquals("Drake · 18 songs · 1 hr 2 min", HomeUiPolicy.albumSheetSubtitle(" Drake ", 18, 3720L))
        assertEquals("1 song", HomeUiPolicy.albumSheetSubtitle(null, 1, 0L))
        assertEquals("3 songs", HomeUiPolicy.albumSheetSubtitle("  ", 3, -5L))
    }

    @Test
    fun stripsKindPrefixForSheetDetailSubtitle() {
        assertEquals("1 song", HomeUiPolicy.sheetDetailSubtitle("ALBUM", "Album · 1 song"))
        assertEquals("3 songs", HomeUiPolicy.sheetDetailSubtitle("Playlist", "Playlist • 3 songs"))
        assertEquals("3 songs", HomeUiPolicy.sheetDetailSubtitle("GENRE", "3 songs"))
        assertEquals("", HomeUiPolicy.sheetDetailSubtitle("ALBUM", null))
        assertEquals("Album", HomeUiPolicy.sheetDetailSubtitle("ALBUM", "Album"))
    }
}
