package com.openspotify.app.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackSpeedPolicyTest {
    @Test
    fun presetsMatchExpectedValues() {
        assertEquals(listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f), PlaybackSpeedPolicy.PRESETS)
    }

    @Test
    fun clampEnforcesValidRangeAndHandlesNaN() {
        assertEquals(0.5f, PlaybackSpeedPolicy.clamp(0.1f), 0.001f)
        assertEquals(2.0f, PlaybackSpeedPolicy.clamp(3.5f), 0.001f)
        assertEquals(1.25f, PlaybackSpeedPolicy.clamp(1.25f), 0.001f)
        assertEquals(1.0f, PlaybackSpeedPolicy.clamp(Float.NaN), 0.001f)
    }

    @Test
    fun formatLabelFormatsSpeedsDeterministically() {
        assertEquals("0.5x", PlaybackSpeedPolicy.formatLabel(0.5f))
        assertEquals("0.75x", PlaybackSpeedPolicy.formatLabel(0.75f))
        assertEquals("1.0x", PlaybackSpeedPolicy.formatLabel(1.0f))
        assertEquals("1.25x", PlaybackSpeedPolicy.formatLabel(1.25f))
        assertEquals("1.5x", PlaybackSpeedPolicy.formatLabel(1.5f))
        assertEquals("2.0x", PlaybackSpeedPolicy.formatLabel(2.0f))
        assertEquals("2.0x", PlaybackSpeedPolicy.formatLabel(4.0f))
    }

    @Test
    fun nextPresetCyclesAndWrapsAround() {
        assertEquals(1.0f, PlaybackSpeedPolicy.nextPreset(0.75f), 0.001f)
        assertEquals(1.25f, PlaybackSpeedPolicy.nextPreset(1.0f), 0.001f)
        assertEquals(1.5f, PlaybackSpeedPolicy.nextPreset(1.25f), 0.001f)
        assertEquals(2.0f, PlaybackSpeedPolicy.nextPreset(1.5f), 0.001f)
        assertEquals(0.75f, PlaybackSpeedPolicy.nextPreset(2.0f), 0.001f)
        assertEquals(0.75f, PlaybackSpeedPolicy.nextPreset(0.5f), 0.001f)
    }
}
