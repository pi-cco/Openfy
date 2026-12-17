package com.openspotify.app.data.search

object TrackTitleParser {
    private val separators = listOf(" – ", " — ", " - ", " | ", " // ")

    fun parse(raw: String): Pair<String, String> {
        val cleaned = raw
            .replace(Regex("""\s*\[[^\]]*]\s*"""), " ")
            .replace(Regex("\\s*\\([^)]*(official|audio|lyrics?|video|hd|hq)[^)]*\\)", RegexOption.IGNORE_CASE), " ")
            .trim()
        for (sep in separators) {
            val parts = cleaned.split(sep, limit = 2)
            if (parts.size == 2 && parts[0].isNotBlank() && parts[1].isNotBlank()) {
                return parts[1].trim() to parts[0].trim()
            }
        }
        return cleaned to ""
    }
}
