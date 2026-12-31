package com.openfy.app.data.search

object TrackTitleParser {
    private val spaces = Regex("""[\s\p{Z}]+""")
    private val separator = Regex("""[\s\p{Z}]+(?:[-–—|]|//)[\s\p{Z}]+""")
    private val topicSuffix = Regex("""[\s\p{Z}]+[-–—][\s\p{Z}]+Topic[\s\p{Z}]*$""", RegexOption.IGNORE_CASE)
    private const val MEDIA_LABEL =
        """(?:(?:official )?(?:(?:music |lyrics? )?video|audio|lyrics?|visuali[sz]er)(?: (?:hd|hq|4k))?|hd|hq|4k)"""
    private val trailingLabel = Regex(
        """(?:\( *$MEDIA_LABEL *\)|\[ *$MEDIA_LABEL *]| (?:[-–—|]|//) $MEDIA_LABEL)$""",
        RegexOption.IGNORE_CASE
    )
    private val version = Regex(
        """(?:\d{4} )?remaster(?:ed)?(?: \d{4})?|live (?:at|from|in) .+|""" +
            """(?:live|acoustic|instrumental|unplugged|remix|radio edit|demo|mono|stereo|bonus track)(?: version)?|""" +
            """(?:album|single|extended|original) (?:version|mix)""",
        RegexOption.IGNORE_CASE
    )

    /** A credited song can have its own punctuation. Only strip a repeated, complete credit. */
    fun parse(raw: String, creditedArtist: String = ""): Pair<String, String> =
        parseLabel(raw, cleanCredit(creditedArtist), allowGuess = creditedArtist.isBlank())

    /** An uploader may be a label or a curator, so a conventional artist-first label can take priority. */
    fun parseVideo(raw: String, uploader: String): Pair<String, String> =
        parseLabel(raw, cleanCredit(uploader), allowGuess = !topicSuffix.containsMatchIn(uploader))

    internal fun cleanCredit(raw: String): String {
        val name = spaces.replace(raw, " ").trim()
        if (name.equals("Release - Topic", ignoreCase = true)) return ""
        return topicSuffix.replace(name, "")
    }

    internal fun withoutRepeat(label: String, repeated: String): String {
        if (repeated.isBlank()) return label
        for (match in separator.findAll(label)) {
            val left = label.substring(0, match.range.first)
            val right = label.substring(match.range.last + 1)
            if (left.equals(repeated, true)) return right
            if (right.equals(repeated, true)) return left
        }
        return label
    }

    private fun parseLabel(raw: String, artist: String, allowGuess: Boolean): Pair<String, String> {
        val title = cleanTitle(spaces.replace(raw, " ").trim())
        val stripped = withoutRepeat(title, artist)
        if (!allowGuess || stripped != title) return stripped to artist
        val split = separator.find(title) ?: return title to artist
        val prefix = title.take(split.range.first)
        val rest = title.drop(split.range.last + 1)
        if (version.matches(rest)) return title to artist
        return rest to prefix
    }

    private fun cleanTitle(raw: String): String {
        var title = raw
        while (true) {
            val label = trailingLabel.find(title) ?: return title
            title = title.substring(0, label.range.first).trimEnd().ifBlank { return title }
        }
    }
}
