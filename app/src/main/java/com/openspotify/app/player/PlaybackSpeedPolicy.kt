package com.openspotify.app.player

import java.util.Locale
import kotlin.math.roundToInt

internal object PlaybackSpeedPolicy {
    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 2.0f
    const val DEFAULT_SPEED = 1.0f

    val PRESETS: List<Float> = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

    fun clamp(speed: Float): Float {
        if (speed.isNaN()) return DEFAULT_SPEED
        return speed.coerceIn(MIN_SPEED, MAX_SPEED)
    }

    fun formatLabel(speed: Float): String {
        val clamped = clamp(speed)
        val hundredths = (clamped * 100f).roundToInt()
        return if (hundredths % 10 == 0) {
            String.format(Locale.US, "%.1fx", hundredths / 100f)
        } else {
            String.format(Locale.US, "%.2fx", hundredths / 100f)
        }
    }

    fun nextPreset(current: Float): Float {
        val clamped = clamp(current)
        return PRESETS.firstOrNull { it > clamped + 0.001f } ?: PRESETS.first()
    }
}
