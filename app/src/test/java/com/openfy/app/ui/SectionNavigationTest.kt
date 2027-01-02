package com.openfy.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SectionNavigationTest {
    @Test
    fun artistAndPlaylistDetailsKeepTheirOriginSectionSelected() {
        assertEquals(AppSection.LIBRARY, AppSection.forDestination("artist/{section}/{artistName}", "library"))
        assertEquals(AppSection.HOME, AppSection.forDestination("artist/{section}/{artistName}", "home"))
        assertEquals(AppSection.SEARCH, AppSection.forDestination("artist/{section}/{artistName}", "search"))
        assertEquals(AppSection.LIBRARY, AppSection.forDestination("playlist/{section}/{playlistId}", "library"))
        assertNull(AppSection.forDestination("artist/{section}/{artistName}", "invalid"))
        assertNull(AppSection.forDestination("player"))
    }

    @Test
    fun tappingActiveSectionOnDetailPopsToItsRoot() {
        assertEquals(SectionRootAction.POP_TO_ROOT,
            sectionRootAction("artist/{section}/{artistName}", AppSection.LIBRARY, AppSection.LIBRARY))
        assertEquals(SectionRootAction.POP_TO_ROOT,
            sectionRootAction("playlist/{section}/{playlistId}", AppSection.HOME, AppSection.HOME))
    }

    @Test
    fun tappingActiveRootResetsScreenAndSwitchesToOtherSectionsAtRoot() {
        for (section in AppSection.entries) {
            assertEquals(SectionRootAction.RESET, sectionRootAction(section.route, section, section))
        }
        assertEquals(SectionRootAction.NAVIGATE_TO_ROOT,
            sectionRootAction("artist/{section}/{artistName}", AppSection.LIBRARY, AppSection.SEARCH))
    }
}
