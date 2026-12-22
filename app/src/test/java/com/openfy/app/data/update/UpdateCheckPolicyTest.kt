package com.openfy.app.data.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckPolicyTest {

    @Test
    fun autoCheckRespectsTogglesNetworkCooldownAndRateLimit() {
        val base = 1_700_000_000_000L
        val sixHours = UpdateCheckPolicy.DEFAULT_CHECK_COOLDOWN_MS

        // First ever check when enabled + online
        assertTrue(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = false,
                hasNetwork = true,
                nowMs = base,
                lastCheckAtMs = 0L,
                rateLimitResetMs = 0L
            )
        )

        // Disabled auto-check
        assertFalse(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = false,
                offlineOnly = false,
                hasNetwork = true,
                nowMs = base,
                lastCheckAtMs = 0L,
                rateLimitResetMs = 0L
            )
        )

        // Offline-only mode enabled
        assertFalse(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = true,
                hasNetwork = true,
                nowMs = base,
                lastCheckAtMs = 0L,
                rateLimitResetMs = 0L
            )
        )

        // No network connectivity
        assertFalse(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = false,
                hasNetwork = false,
                nowMs = base,
                lastCheckAtMs = 0L,
                rateLimitResetMs = 0L
            )
        )

        // Within 6-hour cooldown
        assertFalse(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = false,
                hasNetwork = true,
                nowMs = base + sixHours - 1L,
                lastCheckAtMs = base,
                rateLimitResetMs = 0L
            )
        )

        // Conditional ETag cache allows a startup check inside the cooldown
        assertTrue(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = false,
                hasNetwork = true,
                nowMs = base + 1L,
                lastCheckAtMs = base,
                rateLimitResetMs = 0L,
                hasConditionalCache = true
            )
        )
        // ...but still respects the toggle, offline mode, network and rate limiting
        assertFalse(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = false,
                offlineOnly = false,
                hasNetwork = true,
                nowMs = base + 1L,
                lastCheckAtMs = base,
                rateLimitResetMs = 0L,
                hasConditionalCache = true
            )
        )
        assertFalse(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = true,
                hasNetwork = true,
                nowMs = base + 1L,
                lastCheckAtMs = base,
                rateLimitResetMs = 0L,
                hasConditionalCache = true
            )
        )
        assertFalse(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = false,
                hasNetwork = true,
                nowMs = base + 1L,
                lastCheckAtMs = base,
                rateLimitResetMs = base + sixHours,
                hasConditionalCache = true
            )
        )

        // At 6-hour cooldown boundary
        assertTrue(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = false,
                hasNetwork = true,
                nowMs = base + sixHours,
                lastCheckAtMs = base,
                rateLimitResetMs = 0L
            )
        )

        // Rate-limit active vs expired
        assertFalse(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = false,
                hasNetwork = true,
                nowMs = base + sixHours,
                lastCheckAtMs = base,
                rateLimitResetMs = base + sixHours + 60_000L
            )
        )
        assertTrue(
            UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = true,
                offlineOnly = false,
                hasNetwork = true,
                nowMs = base + sixHours + 60_000L,
                lastCheckAtMs = base,
                rateLimitResetMs = base + sixHours + 60_000L
            )
        )
    }

    @Test
    fun updateSheetVisibilityRespectsSkipAndSnoozeUnlessManual() {
        val v103 = SemanticVersion(1, 0, 3)
        val v104 = SemanticVersion(1, 0, 4)
        val now = 1_700_000_000_000L

        // Skipped version hidden on auto check, newer version shown
        assertFalse(
            UpdateCheckPolicy.shouldShowUpdateSheet(
                releaseVersion = v103,
                skippedVersion = "1.0.3",
                snoozedUntilMs = 0L,
                nowMs = now,
                manual = false
            )
        )
        assertTrue(
            UpdateCheckPolicy.shouldShowUpdateSheet(
                releaseVersion = v104,
                skippedVersion = "1.0.3",
                snoozedUntilMs = 0L,
                nowMs = now,
                manual = false
            )
        )

        // Snoozed hidden until snoozedUntilMs passes
        assertFalse(
            UpdateCheckPolicy.shouldShowUpdateSheet(
                releaseVersion = v103,
                skippedVersion = null,
                snoozedUntilMs = now + 60_000L,
                nowMs = now,
                manual = false
            )
        )
        assertTrue(
            UpdateCheckPolicy.shouldShowUpdateSheet(
                releaseVersion = v103,
                skippedVersion = null,
                snoozedUntilMs = now,
                nowMs = now,
                manual = false
            )
        )

        // Manual check always shows the sheet even when skipped AND snoozed
        assertTrue(
            UpdateCheckPolicy.shouldShowUpdateSheet(
                releaseVersion = v103,
                skippedVersion = "1.0.3",
                snoozedUntilMs = now + 86_400_000L,
                nowMs = now,
                manual = true
            )
        )
    }

    @Test
    fun verifiesSigningCertificatesIncludingV3RotationAndMultiSignerRules() {
        val certA = "AA:BB:CC:DD"
        val certALowerNoColons = "aabbccdd"
        val certB = "11:22:33:44"
        val certC = "99:88:77:66"

        // Exact single-signer match (case/colon insensitive)
        assertTrue(
            UpdateCheckPolicy.areSigningCertificatesCompatible(
                installedSigners = setOf(certA),
                archiveSigners = setOf(certALowerNoColons)
            )
        )

        // Single-signer v3 key rotation via archiveHistory
        assertTrue(
            UpdateCheckPolicy.areSigningCertificatesCompatible(
                installedSigners = setOf(certA),
                archiveSigners = setOf(certB),
                archiveHistory = setOf(certA, certB)
            )
        )

        // Different key without rotation lineage
        assertFalse(
            UpdateCheckPolicy.areSigningCertificatesCompatible(
                installedSigners = setOf(certA),
                archiveSigners = setOf(certB),
                archiveHistory = setOf(certB)
            )
        )

        // Inconsistent history missing archive's current signer
        assertFalse(
            UpdateCheckPolicy.areSigningCertificatesCompatible(
                installedSigners = setOf(certA),
                archiveSigners = setOf(certB),
                archiveHistory = setOf(certA)
            )
        )

        // Multi-signer exact match allowed, partial or rotated multi-signer rejected
        assertTrue(
            UpdateCheckPolicy.areSigningCertificatesCompatible(
                installedSigners = setOf(certA, certB),
                archiveSigners = setOf(certB, certA)
            )
        )
        assertFalse(
            UpdateCheckPolicy.areSigningCertificatesCompatible(
                installedSigners = setOf(certA, certB),
                archiveSigners = setOf(certA),
                archiveHistory = setOf(certA, certB)
            )
        )
        assertFalse(
            UpdateCheckPolicy.areSigningCertificatesCompatible(
                installedSigners = setOf(certA),
                archiveSigners = setOf(certA, certC),
                archiveHistory = setOf(certA, certC)
            )
        )

        // Empty signers always rejected
        assertFalse(UpdateCheckPolicy.areSigningCertificatesCompatible(emptySet(), setOf(certA)))
        assertFalse(UpdateCheckPolicy.areSigningCertificatesCompatible(setOf(certA), emptySet()))
    }
}
