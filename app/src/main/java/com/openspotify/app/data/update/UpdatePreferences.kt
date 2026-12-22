package com.openspotify.app.data.update

import android.content.Context
import android.content.SharedPreferences

data class ActiveDownloadMeta(
    val assetId: Long,
    val url: String,
    val expectedSize: Long,
    val sha256: String?
)

data class PendingInstallMeta(
    val apkPath: String,
    val version: String,
    val sha256: String?,
    val sha256Verified: Boolean = false,
    val tagName: String = "",
    val title: String = "",
    val htmlUrl: String = "",
    val sizeBytes: Long = 0L,
    val savedAtMs: Long = 0L
)

/**
 * SharedPreferences persistence for auto-update state, HTTP ETag caching, snooze/skip decisions,
 * resumable partial downloads, and pending installs across Android 11–16 permission-grant restarts.
 */
class UpdatePreferences internal constructor(
    private val prefs: SharedPreferences
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    var autoCheckEnabled: Boolean
        get() = prefs.getBoolean(KEY_AUTO_CHECK_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_AUTO_CHECK_ENABLED, value).apply()
        }

    var lastCheckAtMs: Long
        get() = prefs.getLong(KEY_LAST_CHECK_AT_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_LAST_CHECK_AT_MS, value).apply()
        }

    var etag: String?
        get() = prefs.getString(KEY_ETAG, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_ETAG, value?.takeIf { it.isNotBlank() }).apply()
        }

    var cachedReleasesJson: String?
        get() = prefs.getString(KEY_CACHED_RELEASES_JSON, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_CACHED_RELEASES_JSON, value?.takeIf { it.isNotBlank() }).apply()
        }

    var rateLimitResetMs: Long
        get() = prefs.getLong(KEY_RATE_LIMIT_RESET_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_RATE_LIMIT_RESET_MS, value).apply()
        }

    var skippedVersion: String?
        get() = prefs.getString(KEY_SKIPPED_VERSION, null)?.takeIf { it.isNotBlank() }
        set(value) {
            prefs.edit().putString(KEY_SKIPPED_VERSION, value?.takeIf { it.isNotBlank() }).apply()
        }

    var snoozedUntilMs: Long
        get() = prefs.getLong(KEY_SNOOZED_UNTIL_MS, 0L)
        set(value) {
            prefs.edit().putLong(KEY_SNOOZED_UNTIL_MS, value).apply()
        }

    val partAssetId: Long
        get() = prefs.getLong(KEY_PART_ASSET_ID, 0L)

    val partUrl: String?
        get() = prefs.getString(KEY_PART_URL, null)?.takeIf { it.isNotBlank() }

    val partExpectedSize: Long
        get() = prefs.getLong(KEY_PART_EXPECTED_SIZE, 0L)

    val partSha256: String?
        get() = prefs.getString(KEY_PART_SHA256, null)?.takeIf { it.isNotBlank() }

    var activeDownloadMeta: ActiveDownloadMeta?
        get() {
            val url = partUrl ?: return null
            val assetId = partAssetId
            val expectedSize = partExpectedSize
            if (assetId <= 0L && expectedSize <= 0L) return null
            return ActiveDownloadMeta(
                assetId = assetId,
                url = url,
                expectedSize = expectedSize,
                sha256 = partSha256
            )
        }
        set(value) {
            if (value == null) {
                clearActiveDownload()
            } else {
                prefs.edit()
                    .putLong(KEY_PART_ASSET_ID, value.assetId)
                    .putString(KEY_PART_URL, value.url)
                    .putLong(KEY_PART_EXPECTED_SIZE, value.expectedSize)
                    .putString(KEY_PART_SHA256, value.sha256)
                    .apply()
            }
        }

    fun clearActiveDownload() {
        prefs.edit()
            .remove(KEY_PART_ASSET_ID)
            .remove(KEY_PART_URL)
            .remove(KEY_PART_EXPECTED_SIZE)
            .remove(KEY_PART_SHA256)
            .apply()
    }

    val pendingApkPath: String?
        get() = prefs.getString(KEY_PENDING_APK_PATH, null)?.takeIf { it.isNotBlank() }

    val pendingVersion: String?
        get() = prefs.getString(KEY_PENDING_VERSION, null)?.takeIf { it.isNotBlank() }

    val pendingSha256: String?
        get() = prefs.getString(KEY_PENDING_SHA256, null)?.takeIf { it.isNotBlank() }

    var pendingInstallMeta: PendingInstallMeta?
        get() {
            val path = pendingApkPath ?: return null
            val version = pendingVersion ?: return null
            return PendingInstallMeta(
                apkPath = path,
                version = version,
                sha256 = pendingSha256,
                sha256Verified = prefs.getBoolean(KEY_PENDING_SHA256_VERIFIED, false),
                tagName = prefs.getString(KEY_PENDING_TAG_NAME, null).orEmpty(),
                title = prefs.getString(KEY_PENDING_TITLE, null).orEmpty(),
                htmlUrl = prefs.getString(KEY_PENDING_HTML_URL, null).orEmpty(),
                sizeBytes = prefs.getLong(KEY_PENDING_SIZE_BYTES, 0L),
                savedAtMs = prefs.getLong(KEY_PENDING_SAVED_AT_MS, 0L)
            )
        }
        set(value) {
            if (value == null) {
                clearPendingInstall()
            } else {
                prefs.edit()
                    .putString(KEY_PENDING_APK_PATH, value.apkPath)
                    .putString(KEY_PENDING_VERSION, value.version)
                    .putString(KEY_PENDING_SHA256, value.sha256)
                    .putBoolean(KEY_PENDING_SHA256_VERIFIED, value.sha256Verified)
                    .putString(KEY_PENDING_TAG_NAME, value.tagName)
                    .putString(KEY_PENDING_TITLE, value.title)
                    .putString(KEY_PENDING_HTML_URL, value.htmlUrl)
                    .putLong(KEY_PENDING_SIZE_BYTES, value.sizeBytes)
                    .putLong(KEY_PENDING_SAVED_AT_MS, value.savedAtMs)
                    .apply()
            }
        }

    fun clearPendingInstall() {
        prefs.edit()
            .remove(KEY_PENDING_APK_PATH)
            .remove(KEY_PENDING_VERSION)
            .remove(KEY_PENDING_SHA256)
            .remove(KEY_PENDING_SHA256_VERIFIED)
            .remove(KEY_PENDING_TAG_NAME)
            .remove(KEY_PENDING_TITLE)
            .remove(KEY_PENDING_HTML_URL)
            .remove(KEY_PENDING_SIZE_BYTES)
            .remove(KEY_PENDING_SAVED_AT_MS)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "app_updates"

        private const val KEY_AUTO_CHECK_ENABLED = "auto_check_enabled"
        private const val KEY_LAST_CHECK_AT_MS = "last_check_at_ms"
        private const val KEY_ETAG = "etag"
        private const val KEY_CACHED_RELEASES_JSON = "cached_releases_json"
        private const val KEY_RATE_LIMIT_RESET_MS = "rate_limit_reset_ms"
        private const val KEY_SKIPPED_VERSION = "skipped_version"
        private const val KEY_SNOOZED_UNTIL_MS = "snoozed_until_ms"

        private const val KEY_PART_ASSET_ID = "part_asset_id"
        private const val KEY_PART_URL = "part_url"
        private const val KEY_PART_EXPECTED_SIZE = "part_expected_size"
        private const val KEY_PART_SHA256 = "part_sha256"

        private const val KEY_PENDING_APK_PATH = "pending_apk_path"
        private const val KEY_PENDING_VERSION = "pending_version"
        private const val KEY_PENDING_SHA256 = "pending_sha256"
        private const val KEY_PENDING_SHA256_VERIFIED = "pending_sha256_verified"
        private const val KEY_PENDING_TAG_NAME = "pending_tag_name"
        private const val KEY_PENDING_TITLE = "pending_title"
        private const val KEY_PENDING_HTML_URL = "pending_html_url"
        private const val KEY_PENDING_SIZE_BYTES = "pending_size_bytes"
        private const val KEY_PENDING_SAVED_AT_MS = "pending_saved_at_ms"
    }
}
