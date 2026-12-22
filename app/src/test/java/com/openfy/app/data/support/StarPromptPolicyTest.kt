package com.openfy.app.data.support

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StarPromptPolicyTest {

    private class FakePrefs : SharedPreferences {
        private val data = linkedMapOf<String, Any?>()
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<*>)?.filterIsInstance<String>()?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun edit(): SharedPreferences.Editor = Editor(data)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        private class Editor(private val data: MutableMap<String, Any?>) : SharedPreferences.Editor {
            private val pending = linkedMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clear = false
            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply { if (key != null) pending[key] = values }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
            override fun remove(key: String?): SharedPreferences.Editor = apply { if (key != null) removals += key }
            override fun clear(): SharedPreferences.Editor = apply { clear = true }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() {
                if (clear) data.clear()
                removals.forEach { data.remove(it) }
                data.putAll(pending)
            }
        }
    }

    @Test
    fun recordLaunchIncrementsCountAndStoresFirstLaunchOnce() {
        val prefs = FakePrefs()

        val first = StarPromptPolicy.recordLaunch(prefs, nowMs = 1_000L)
        val second = StarPromptPolicy.recordLaunch(prefs, nowMs = 9_000L)

        assertEquals(1, first)
        assertEquals(2, second)
        assertEquals(2, prefs.getInt(StarPromptPolicy.KEY_LAUNCH_COUNT, 0))
        assertEquals(1_000L, prefs.getLong(StarPromptPolicy.KEY_FIRST_LAUNCH_AT_MS, 0L))
    }

    @Test
    fun shouldShowOnlyAfterMinimumLaunchesAndAge() {
        val prefs = FakePrefs()
        repeat(9) { StarPromptPolicy.recordLaunch(prefs, nowMs = 1_000L) }
        assertFalse(StarPromptPolicy.shouldShow(prefs, nowMs = 1_000L + StarPromptPolicy.MIN_AGE_MS))

        StarPromptPolicy.recordLaunch(prefs, nowMs = 2_000L)
        assertFalse(StarPromptPolicy.shouldShow(prefs, nowMs = 1_000L + StarPromptPolicy.MIN_AGE_MS - 1))
        assertTrue(StarPromptPolicy.shouldShow(prefs, nowMs = 1_000L + StarPromptPolicy.MIN_AGE_MS))
    }

    @Test
    fun markDoneSuppressesFuturePrompt() {
        val prefs = FakePrefs()
        repeat(10) { StarPromptPolicy.recordLaunch(prefs, nowMs = 100L) }

        assertTrue(StarPromptPolicy.shouldShow(prefs, nowMs = 100L + StarPromptPolicy.MIN_AGE_MS))
        StarPromptPolicy.markDone(prefs)
        assertFalse(StarPromptPolicy.shouldShow(prefs, nowMs = 100L + StarPromptPolicy.MIN_AGE_MS + 1))
    }
}
