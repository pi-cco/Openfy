package com.openspotify.app.data.update

import java.io.File

data class ReleaseAsset(
    val id: Long,
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    val contentType: String = "",
    val state: String = "uploaded",
    val sha256: String? = null
)

data class AppRelease(
    val id: Long,
    val tagName: String,
    val version: SemanticVersion,
    val title: String,
    val changelog: String,
    val publishedAt: String,
    val htmlUrl: String,
    val apkAsset: ReleaseAsset,
    val expectedSha256: String? = null,
    val checksumAssetUrl: String? = null
)

sealed interface GitHubFetchOutcome {
    data class Success(
        val rawJson: String,
        val etag: String?,
        val fromCache: Boolean = false
    ) : GitHubFetchOutcome

    data class RateLimited(
        val resetAtMs: Long
    ) : GitHubFetchOutcome

    data class Unavailable(
        val message: String,
        val httpCode: Int? = null
    ) : GitHubFetchOutcome

    data class NetworkError(
        val message: String,
        val cause: Throwable? = null
    ) : GitHubFetchOutcome
}

sealed interface ApkVerificationResult {
    data class Valid(
        val versionName: String,
        val versionCode: Long,
        val signerFingerprint: String
    ) : ApkVerificationResult

    data class SignatureMismatch(
        val installedFingerprint: String,
        val downloadedFingerprint: String
    ) : ApkVerificationResult

    data class Invalid(
        val reason: String
    ) : ApkVerificationResult
}

sealed interface UpdateUiState {
    val showSheet: Boolean

    data object Idle : UpdateUiState {
        override val showSheet: Boolean = false
    }

    data class Checking(
        val manual: Boolean
    ) : UpdateUiState {
        override val showSheet: Boolean = false
    }

    data class UpToDate(
        val installedVersion: String,
        val checkedAtMs: Long
    ) : UpdateUiState {
        override val showSheet: Boolean = false
    }

    data class Available(
        val release: AppRelease,
        override val showSheet: Boolean = true
    ) : UpdateUiState

    data class Downloading(
        val release: AppRelease,
        val bytesDownloaded: Long,
        val totalBytes: Long,
        val bytesPerSecond: Long,
        override val showSheet: Boolean = true
    ) : UpdateUiState {
        val progressFraction: Float?
            get() = if (totalBytes > 0L) {
                (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
            } else {
                null
            }
    }

    data class Verifying(
        val release: AppRelease,
        override val showSheet: Boolean = true
    ) : UpdateUiState

    data class ReadyToInstall(
        val release: AppRelease,
        val apkFile: File,
        val sha256Verified: Boolean,
        override val showSheet: Boolean = true
    ) : UpdateUiState

    data class PermissionRequired(
        val release: AppRelease,
        val apkFile: File,
        override val showSheet: Boolean = true
    ) : UpdateUiState

    data class SignatureMismatch(
        val release: AppRelease,
        val installedFingerprint: String,
        val downloadedFingerprint: String,
        override val showSheet: Boolean = true
    ) : UpdateUiState

    data class Error(
        val message: String,
        val release: AppRelease? = null,
        val canResume: Boolean = false,
        val manual: Boolean = true,
        override val showSheet: Boolean = true
    ) : UpdateUiState
}
