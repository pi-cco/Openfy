package com.openfy.app.data.support

import com.openfy.app.data.testing.InMemorySharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarPromptPolicyTest {

    @Test
    fun recordLaunchIncrementsCountAndStoresFirstLaunchOnce() {
        val prefs = InMemorySharedPreferences()

        val first = StarPromptPolicy.recordLaunch(prefs, nowMs = 1_000L)
        val second = StarPromptPolicy.recordLaunch(prefs, nowMs = 9_000L)

        assertEquals(1, first)
        assertEquals(2, second)
        assertEquals(2, prefs.getInt(StarPromptPolicy.KEY_LAUNCH_COUNT, 0))
        assertEquals(1_000L, prefs.getLong(StarPromptPolicy.KEY_FIRST_LAUNCH_AT_MS, 0L))
    }

    @Test
    fun shouldShowOnlyAfterMinimumLaunchesAndAge() {
        val prefs = InMemorySharedPreferences()
        repeat(9) { StarPromptPolicy.recordLaunch(prefs, nowMs = 1_000L) }
        assertFalse(StarPromptPolicy.shouldShow(prefs, nowMs = 1_000L + StarPromptPolicy.MIN_AGE_MS))

        StarPromptPolicy.recordLaunch(prefs, nowMs = 2_000L)
        assertFalse(StarPromptPolicy.shouldShow(prefs, nowMs = 1_000L + StarPromptPolicy.MIN_AGE_MS - 1))
        assertTrue(StarPromptPolicy.shouldShow(prefs, nowMs = 1_000L + StarPromptPolicy.MIN_AGE_MS))
    }

    @Test
    fun markDoneSuppressesFuturePrompt() {
        val prefs = InMemorySharedPreferences()
        repeat(10) { StarPromptPolicy.recordLaunch(prefs, nowMs = 100L) }

        assertTrue(StarPromptPolicy.shouldShow(prefs, nowMs = 100L + StarPromptPolicy.MIN_AGE_MS))
        StarPromptPolicy.markDone(prefs)
        assertFalse(StarPromptPolicy.shouldShow(prefs, nowMs = 100L + StarPromptPolicy.MIN_AGE_MS + 1))
    }
}
