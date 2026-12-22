package com.openspotify.app.ui

/**
 * Pure decision helpers for bottom chrome insets, filter chips and album sheet labels.
 * Kept free of Compose/Android runtime types so they can be unit-tested on the JVM.
 */
object HomeUiPolicy {
    private const val CHROME_WITH_MINI_PLAYER_DP = 148f
    private const val CHROME_WITHOUT_MINI_PLAYER_DP = 82f
    private const val PLAYER_ROUTE_BOTTOM_GAP_DP = 16f

    /**
     * BottomNav already applies navigationBarsPadding internally. When the IME is taller
     * than the navigation bar we only lift the chrome by the difference so the final
     * content edge ends up at max(ime, navigationBars) above the bottom of the window.
     */
    fun bottomChromeLiftDp(imeBottomDp: Float, navigationBarBottomDp: Float): Float =
        (imeBottomDp.coerceAtLeast(0f) - navigationBarBottomDp.coerceAtLeast(0f)).coerceAtLeast(0f)

    /**
     * Bottom content padding for scrollable screens so the last item clears both the
     * keyboard (when open) and the bottom chrome overlay.
     */
    fun bottomOverlayPaddingDp(
        imeBottomDp: Float,
        navigationBarBottomDp: Float,
        showBottomChrome: Boolean,
        hasCurrentTrack: Boolean
    ): Float {
        val systemBottom = maxOf(
            imeBottomDp.coerceAtLeast(0f),
            navigationBarBottomDp.coerceAtLeast(0f)
        )
        val chrome = when {
            !showBottomChrome -> PLAYER_ROUTE_BOTTOM_GAP_DP
            hasCurrentTrack -> CHROME_WITH_MINI_PLAYER_DP
            else -> CHROME_WITHOUT_MINI_PLAYER_DP
        }
        return systemBottom + chrome
    }

    fun isChipClipped(
        itemOffset: Int,
        itemSize: Int,
        viewportStart: Int,
        viewportEnd: Int
    ): Boolean {
        if (itemSize <= 0 || viewportEnd <= viewportStart) return false
        return itemOffset < viewportStart || itemOffset + itemSize > viewportEnd
    }

    fun totalDurationLabel(totalSeconds: Long): String {
        if (totalSeconds <= 0L) return ""
        val totalMinutes = totalSeconds / 60L
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return when {
            hours > 0L && minutes > 0L -> "$hours hr $minutes min"
            hours > 0L -> "$hours hr"
            totalMinutes > 0L -> "$totalMinutes min"
            else -> "<1 min"
        }
    }

    fun albumSheetSubtitle(
        artist: String?,
        trackCount: Int,
        totalDurationSeconds: Long
    ): String = buildList {
        val cleanArtist = artist?.trim().orEmpty()
        if (cleanArtist.isNotEmpty()) add(cleanArtist)
        add(UiTextPolicy.songs(trackCount))
        val duration = totalDurationLabel(totalDurationSeconds)
        if (duration.isNotEmpty()) add(duration)
    }.joinToString(" · ")

    /**
     * Home cards carry a kind-prefixed subtitle (e.g. "Album · 3 songs") for shelves, but
     * the sheet header renders the kind as its own label above the title.
     */
    fun sheetDetailSubtitle(kindLabel: String, cardSubtitle: String?): String {
        val kind = kindLabel.trim()
        val subtitle = cardSubtitle?.trim().orEmpty()
        if (kind.isEmpty() || subtitle.isEmpty()) return subtitle
        if (!subtitle.startsWith(kind, ignoreCase = true)) return subtitle
        val remainder = subtitle.substring(kind.length)
        val separators = listOf(" · ", " • ", " - ", ": ")
        val separator = separators.firstOrNull { remainder.startsWith(it) } ?: return subtitle
        return remainder.removePrefix(separator).trim().ifEmpty { subtitle }
    }
}
