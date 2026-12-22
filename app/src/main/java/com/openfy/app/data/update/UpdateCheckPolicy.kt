package com.openfy.app.data.update

import java.util.Locale

/**
 * Pure-JVM decision policies for automatic update checks, update prompt visibility, and
 * APK signing certificate lineage compatibility across Android 8.0 (API 26) – Android 16 (API 36).
 */
object UpdateCheckPolicy {

    const val DEFAULT_CHECK_COOLDOWN_MS: Long = 6L * 60L * 60L * 1000L // 6 hours
    const val DEFAULT_SNOOZE_DURATION_MS: Long = 24L * 60L * 60L * 1000L // 24 hours

    /**
     * [hasConditionalCache] allows a cheap conditional (`If-None-Match`) startup check inside
     * the normal [cooldownMs]: an unchanged release list returns 304, while a newly published
     * release returns 200 and prompts immediately instead of waiting up to six hours.
     */
    fun shouldAutoCheck(
        autoCheckEnabled: Boolean,
        offlineOnly: Boolean,
        hasNetwork: Boolean,
        nowMs: Long,
        lastCheckAtMs: Long,
        rateLimitResetMs: Long,
        cooldownMs: Long = DEFAULT_CHECK_COOLDOWN_MS,
        hasConditionalCache: Boolean = false
    ): Boolean {
        if (!autoCheckEnabled) return false
        if (offlineOnly) return false
        if (!hasNetwork) return false
        if (rateLimitResetMs > 0L && nowMs < rateLimitResetMs) return false
        if (hasConditionalCache) return true
        if (lastCheckAtMs > 0L && nowMs >= lastCheckAtMs && (nowMs - lastCheckAtMs) < cooldownMs) {
            return false
        }
        return true
    }

    fun shouldShowUpdateSheet(
        releaseVersion: SemanticVersion,
        skippedVersion: String?,
        snoozedUntilMs: Long,
        nowMs: Long,
        manual: Boolean
    ): Boolean {
        if (manual) return true
        val skippedRaw = skippedVersion?.trim().orEmpty()
        if (skippedRaw.isNotEmpty()) {
            val skippedSemVer = SemanticVersion.parse(skippedRaw)
            if (skippedSemVer != null) {
                if (releaseVersion <= skippedSemVer) return false
            } else if (skippedRaw.equals(releaseVersion.normalized, ignoreCase = true)) {
                return false
            }
        }
        if (snoozedUntilMs > 0L && nowMs < snoozedUntilMs) return false
        return true
    }

    /**
     * Checks whether [archiveSigners] (and optional APK Signature Scheme v3 [archiveHistory])
     * can legally upgrade an app signed by [installedSigners].
     *
     * - Empty sets are always rejected.
     * - Exact signer set equality is accepted (covers single-signer, multi-signer, and API 26–27).
     * - Single-signer v3 key rotation is accepted when both the installed signer and the archive's
     *   current signer appear in [archiveHistory]. Multi-signer APKs do not support v3 rotation
     *   in Android and require an exact set match.
     */
    fun areSigningCertificatesCompatible(
        installedSigners: Set<String>,
        archiveSigners: Set<String>,
        archiveHistory: Set<String> = emptySet()
    ): Boolean {
        val installed = installedSigners.mapNotNull(::normalizeFingerprint).toSet()
        val archive = archiveSigners.mapNotNull(::normalizeFingerprint).toSet()
        if (installed.isEmpty() || archive.isEmpty()) return false

        if (installed == archive) return true

        if (installed.size == 1 && archive.size == 1 && archiveHistory.isNotEmpty()) {
            val history = archiveHistory.mapNotNull(::normalizeFingerprint).toSet()
            val installedKey = installed.first()
            val archiveKey = archive.first()
            return installedKey in history && archiveKey in history
        }

        return false
    }

    private fun normalizeFingerprint(raw: String): String? {
        val cleaned = raw.trim().replace(":", "").replace(" ", "").uppercase(Locale.ROOT)
        return cleaned.ifEmpty { null }
    }
}
