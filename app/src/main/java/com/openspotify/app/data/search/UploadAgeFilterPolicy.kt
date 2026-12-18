package com.openspotify.app.data.search

import java.util.Calendar

object UploadAgeFilterPolicy {
    private val YEAR_REGEX = Regex("(19|20)\\d{2}")
    private val YEARS_AGO_REGEX = Regex("(\\d+)\\s+years?")
    private val RECENT_TOKENS = listOf("hour", "day", "week", "month", "today", "yesterday", "minute")

    fun matchesMinUploadYears(
        publishedTime: String?,
        minYears: Int?,
        currentYear: Int = Calendar.getInstance().get(Calendar.YEAR)
    ): Boolean {
        if (minYears == null) return true
        val p = publishedTime?.lowercase()?.trim().orEmpty()
        if (p.isBlank()) return false

        val year = YEAR_REGEX.find(p)?.value?.toIntOrNull()
        if (year != null) return (currentYear - year) >= minYears

        val yearsAgo = YEARS_AGO_REGEX.find(p)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (yearsAgo != null) return yearsAgo >= minYears

        if (RECENT_TOKENS.any { it in p }) return minYears <= 0

        return minYears <= 0
    }
}
