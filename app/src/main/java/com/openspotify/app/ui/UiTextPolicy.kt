package com.openspotify.app.ui

/**
 * Shared, testable text formatting rules for UI labels.
 * Keeps singular/plural copy and collection subtitles consistent across screens.
 */
object UiTextPolicy {
    fun countNoun(count: Int, singular: String, plural: String = "${singular}s"): String {
        val noun = if (count == 1) singular else plural
        return "$count $noun"
    }

    fun songs(count: Int): String = countNoun(count, "song")
    fun albums(count: Int): String = countNoun(count, "album")
    fun artists(count: Int): String = countNoun(count, "artist")
    fun playlists(count: Int): String = countNoun(count, "playlist")
    fun plays(count: Int): String = countNoun(count, "play")
    fun tracks(count: Int): String = countNoun(count, "track")
    fun downloads(count: Int): String = countNoun(count, "download")

    /**
     * Builds "<Kind> · <subtitle>" while avoiding a repeated leading kind label
     * such as "Album · Album" or a subtitle that already starts with the kind.
     */
    fun collectionSubtitle(kindLabel: String, subtitle: String?): String {
        val kind = kindLabel.trim()
        val sub = subtitle?.trim().orEmpty()
        if (sub.isBlank()) return kind
        if (kind.isBlank()) return sub
        if (sub.equals(kind, ignoreCase = true)) return kind
        val separators = listOf(" · ", " • ", " - ", ": ")
        val duplicatePrefix = separators.firstOrNull { sub.startsWith("$kind$it", ignoreCase = true) }
        if (duplicatePrefix != null) {
            val remainder = sub.removePrefix(sub.take(kind.length + duplicatePrefix.length)).trim()
            return if (remainder.isBlank()) kind else "$kind · $remainder"
        }
        return "$kind · $sub"
    }
}
