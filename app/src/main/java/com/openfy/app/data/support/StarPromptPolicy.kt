package com.openfy.app.data.support

import android.content.SharedPreferences

object StarPromptPolicy {
    const val PREFS_NAME = "support_prefs"
    const val KEY_LAUNCH_COUNT = "launch_count"
    const val KEY_FIRST_LAUNCH_AT_MS = "first_launch_at_ms"
    const val KEY_PROMPT_DONE = "star_prompt_done"

    const val MIN_LAUNCHES = 10
    const val MIN_AGE_MS: Long = 3L * 24L * 60L * 60L * 1000L

    fun recordLaunch(prefs: SharedPreferences, nowMs: Long): Int {
        val nextCount = prefs.getInt(KEY_LAUNCH_COUNT, 0) + 1
        val editor = prefs.edit().putInt(KEY_LAUNCH_COUNT, nextCount)
        if (!prefs.contains(KEY_FIRST_LAUNCH_AT_MS)) {
            editor.putLong(KEY_FIRST_LAUNCH_AT_MS, nowMs)
        }
        editor.apply()
        return nextCount
    }

    fun shouldShow(
        prefs: SharedPreferences,
        nowMs: Long,
        minLaunches: Int = MIN_LAUNCHES,
        minAgeMs: Long = MIN_AGE_MS
    ): Boolean {
        if (prefs.getBoolean(KEY_PROMPT_DONE, false)) return false
        val launches = prefs.getInt(KEY_LAUNCH_COUNT, 0)
        val firstLaunchAt = prefs.getLong(KEY_FIRST_LAUNCH_AT_MS, 0L)
        if (launches < minLaunches || firstLaunchAt <= 0L) return false
        return nowMs - firstLaunchAt >= minAgeMs
    }

    fun markDone(prefs: SharedPreferences) {
        prefs.edit().putBoolean(KEY_PROMPT_DONE, true).apply()
    }
}
