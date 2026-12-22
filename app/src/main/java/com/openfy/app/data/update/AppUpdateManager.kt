package com.openfy.app.data.update

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.openfy.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Coordinates the full in-app GitHub Releases auto-update lifecycle:
 * checking, companion checksum resolution, resumable APK download, SHA-256 + signature
 * verification, "Install unknown apps" permission handling (including Android 11–16 process death
 * recovery), installer launch, and cache garbage collection.
 */
class AppUpdateManager(
    appContext: Context,
    private val scope: CoroutineScope
) {
    private val context: Context = appContext.applicationContext
    private val prefs = UpdatePreferences(context)
    private val releaseClient = GitHubReleaseClient()
    private val downloader = UpdateApkDownloader(context, prefs)

    val installedVersionName: String = resolveInstalledVersionName(context)
    private val installedVersion: SemanticVersion? = SemanticVersion.parse(installedVersionName)

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val _autoCheckEnabled = MutableStateFlow(prefs.autoCheckEnabled)
    val autoCheckEnabled: StateFlow<Boolean> = _autoCheckEnabled.asStateFlow()

    private val _lastCheckedAtMs = MutableStateFlow(prefs.lastCheckAtMs)
    val lastCheckedAtMs: StateFlow<Long> = _lastCheckedAtMs.asStateFlow()

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var activeDownloadRelease: AppRelease? = null
    private val explicitCancel = AtomicBoolean(false)
    private val pendingResumeInFlight = AtomicBoolean(false)

    fun setAutoCheckEnabled(enabled: Boolean) {
        prefs.autoCheckEnabled = enabled
        _autoCheckEnabled.value = enabled
    }

    fun checkForUpdates(manual: Boolean, offlineOnly: Boolean) {
        val current = _state.value
        if (current is UpdateUiState.Downloading ||
            current is UpdateUiState.Verifying ||
            current is UpdateUiState.ReadyToInstall ||
            current is UpdateUiState.PermissionRequired
        ) {
            if (manual) reopenSheet()
            return
        }

        if (checkJob?.isActive == true) {
            if (!manual) return
            if (current is UpdateUiState.Checking && current.manual) return
            checkJob?.cancel()
        }

        val now = System.currentTimeMillis()
        val hasNet = hasNetworkConnection()

        if (!manual) {
            val allowed = UpdateCheckPolicy.shouldAutoCheck(
                autoCheckEnabled = prefs.autoCheckEnabled,
                offlineOnly = offlineOnly,
                hasNetwork = hasNet,
                nowMs = now,
                lastCheckAtMs = prefs.lastCheckAtMs,
                rateLimitResetMs = prefs.rateLimitResetMs,
                hasConditionalCache = !prefs.etag.isNullOrBlank() &&
                    !prefs.cachedReleasesJson.isNullOrBlank()
            )
            if (!allowed) return
        } else {
            if (offlineOnly) {
                _state.value = UpdateUiState.Error(
                    message = "Offline mode is enabled. Turn off Offline mode to check for updates.",
                    release = null,
                    canResume = false,
                    manual = true,
                    showSheet = true
                )
                return
            }
            if (!hasNet) {
                _state.value = UpdateUiState.Error(
                    message = "No internet connection. Connect to the internet and try again.",
                    release = null,
                    canResume = false,
                    manual = true,
                    showSheet = true
                )
                return
            }
        }

        val currentSemVer = installedVersion
        if (currentSemVer == null) {
            if (manual) {
                _state.value = UpdateUiState.Error(
                    message = "Unable to read installed app version ($installedVersionName).",
                    release = null,
                    canResume = false,
                    manual = true,
                    showSheet = true
                )
            }
            return
        }

        checkJob = scope.launch {
            _state.value = UpdateUiState.Checking(manual = manual)
            try {
                val outcome = releaseClient.fetchReleases(
                    installedVersion = installedVersionName,
                    etag = prefs.etag,
                    cachedJson = prefs.cachedReleasesJson
                )
                val checkedAt = System.currentTimeMillis()
                when (outcome) {
                    is GitHubFetchOutcome.Success -> {
                        prefs.lastCheckAtMs = checkedAt
                        prefs.rateLimitResetMs = 0L
                        _lastCheckedAtMs.value = checkedAt
                        if (!outcome.fromCache) {
                            prefs.etag = outcome.etag
                            prefs.cachedReleasesJson = outcome.rawJson
                        }

                        val update = withContext(Dispatchers.Default) {
                            GitHubReleaseParser.selectUpdate(
                                rawJson = outcome.rawJson,
                                installedVersion = currentSemVer,
                                supportedAbis = Build.SUPPORTED_ABIS.toList()
                            )
                        }

                        if (update == null) {
                            _state.value = if (manual) {
                                UpdateUiState.UpToDate(
                                    installedVersion = installedVersionName,
                                    checkedAtMs = checkedAt
                                )
                            } else {
                                UpdateUiState.Idle
                            }
                            return@launch
                        }

                        val enriched = resolveCompanionChecksumIfNeeded(update)
                        val showSheet = UpdateCheckPolicy.shouldShowUpdateSheet(
                            releaseVersion = enriched.version,
                            skippedVersion = prefs.skippedVersion,
                            snoozedUntilMs = prefs.snoozedUntilMs,
                            nowMs = checkedAt,
                            manual = manual
                        )
                        _state.value = UpdateUiState.Available(
                            release = enriched,
                            showSheet = showSheet
                        )
                    }
                    is GitHubFetchOutcome.RateLimited -> {
                        prefs.rateLimitResetMs = outcome.resetAtMs
                        _state.value = if (manual) {
                            UpdateUiState.Error(
                                message = formatRateLimitMessage(outcome.resetAtMs, checkedAt),
                                release = null,
                                canResume = false,
                                manual = true,
                                showSheet = true
                            )
                        } else {
                            UpdateUiState.Idle
                        }
                    }
                    is GitHubFetchOutcome.Unavailable -> {
                        _state.value = if (manual) {
                            UpdateUiState.Error(
                                message = outcome.message,
                                release = null,
                                canResume = false,
                                manual = true,
                                showSheet = true
                            )
                        } else {
                            UpdateUiState.Idle
                        }
                    }
                    is GitHubFetchOutcome.NetworkError -> {
                        _state.value = if (manual) {
                            UpdateUiState.Error(
                                message = outcome.message,
                                release = null,
                                canResume = false,
                                manual = true,
                                showSheet = true
                            )
                        } else {
                            UpdateUiState.Idle
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = if (manual) {
                    UpdateUiState.Error(
                        message = e.message?.takeIf { it.isNotBlank() }
                            ?: "Something went wrong while checking for updates.",
                        release = null,
                        canResume = false,
                        manual = true,
                        showSheet = true
                    )
                } else {
                    UpdateUiState.Idle
                }
            }
        }
    }

    fun startDownload(release: AppRelease) {
        if (downloadJob?.isActive == true && activeDownloadRelease?.apkAsset?.id == release.apkAsset.id) {
            reopenSheet()
            return
        }

        explicitCancel.set(false)
        downloadJob?.cancel()
        activeDownloadRelease = release

        downloadJob = scope.launch {
            try {
                val resolvedRelease = resolveCompanionChecksumIfNeeded(release)
                activeDownloadRelease = resolvedRelease

                _state.value = UpdateUiState.Downloading(
                    release = resolvedRelease,
                    bytesDownloaded = 0L,
                    totalBytes = resolvedRelease.apkAsset.sizeBytes,
                    bytesPerSecond = 0L,
                    showSheet = true
                )

                val result = downloader.download(
                    release = resolvedRelease,
                    installedVersion = installedVersionName,
                    isExplicitCancel = { explicitCancel.get() },
                    onProgress = { downloaded, total, bps ->
                        val keepSheetVisible = (_state.value as? UpdateUiState.Downloading)?.showSheet ?: true
                        _state.value = UpdateUiState.Downloading(
                            release = resolvedRelease,
                            bytesDownloaded = downloaded,
                            totalBytes = total,
                            bytesPerSecond = bps,
                            showSheet = keepSheetVisible
                        )
                    },
                    onVerifying = {
                        val keepSheetVisible = _state.value.showSheet
                        _state.value = UpdateUiState.Verifying(
                            release = resolvedRelease,
                            showSheet = keepSheetVisible
                        )
                    }
                )

                when (result) {
                    is UpdateDownloadResult.Success -> {
                        val keepSheetVisible = _state.value.showSheet
                        _state.value = UpdateUiState.Verifying(
                            release = resolvedRelease,
                            showSheet = keepSheetVisible
                        )

                        val verification = withContext(Dispatchers.IO) {
                            ApkVerifier.verify(context, result.apkFile)
                        }

                        when (verification) {
                            is ApkVerificationResult.Valid -> {
                                _state.value = UpdateUiState.ReadyToInstall(
                                    release = resolvedRelease,
                                    apkFile = result.apkFile,
                                    sha256Verified = result.sha256Verified,
                                    showSheet = keepSheetVisible
                                )
                            }
                            is ApkVerificationResult.SignatureMismatch -> {
                                withContext(Dispatchers.IO) {
                                    runCatching { result.apkFile.delete() }
                                }
                                prefs.clearPendingInstall()
                                _state.value = UpdateUiState.SignatureMismatch(
                                    release = resolvedRelease,
                                    installedFingerprint = verification.installedFingerprint,
                                    downloadedFingerprint = verification.downloadedFingerprint,
                                    showSheet = true
                                )
                            }
                            is ApkVerificationResult.Invalid -> {
                                withContext(Dispatchers.IO) {
                                    runCatching { result.apkFile.delete() }
                                }
                                prefs.clearPendingInstall()
                                _state.value = UpdateUiState.Error(
                                    message = verification.reason,
                                    release = resolvedRelease,
                                    canResume = false,
                                    manual = true,
                                    showSheet = true
                                )
                            }
                        }
                    }
                    is UpdateDownloadResult.Error -> {
                        _state.value = UpdateUiState.Error(
                            message = result.message,
                            release = resolvedRelease,
                            canResume = result.canResume,
                            manual = true,
                            showSheet = true
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                activeDownloadRelease = null
            }
        }
    }

    fun cancelDownload() {
        val releaseToRestore = when (val current = _state.value) {
            is UpdateUiState.Downloading -> current.release
            is UpdateUiState.Verifying -> current.release
            else -> activeDownloadRelease
        }

        explicitCancel.set(true)
        downloadJob?.cancel()
        downloadJob = null
        activeDownloadRelease = null

        scope.launch(Dispatchers.IO) {
            downloader.deleteActivePartFile(releaseToRestore)
        }

        if (releaseToRestore != null) {
            _state.value = UpdateUiState.Available(
                release = releaseToRestore,
                showSheet = true
            )
        } else if (_state.value is UpdateUiState.Downloading || _state.value is UpdateUiState.Verifying) {
            _state.value = UpdateUiState.Idle
        }
    }

    fun dismissSheet() {
        _state.value = when (val current = _state.value) {
            is UpdateUiState.Available -> current.copy(showSheet = false)
            is UpdateUiState.Downloading -> current.copy(showSheet = false)
            is UpdateUiState.Verifying -> current.copy(showSheet = false)
            is UpdateUiState.ReadyToInstall -> current.copy(showSheet = false)
            is UpdateUiState.PermissionRequired -> current.copy(showSheet = false)
            is UpdateUiState.SignatureMismatch -> current.copy(showSheet = false)
            is UpdateUiState.Error -> current.copy(showSheet = false)
            UpdateUiState.Idle,
            is UpdateUiState.Checking,
            is UpdateUiState.UpToDate -> current
        }
    }

    fun reopenSheet() {
        _state.value = when (val current = _state.value) {
            is UpdateUiState.Available -> current.copy(showSheet = true)
            is UpdateUiState.Downloading -> current.copy(showSheet = true)
            is UpdateUiState.Verifying -> current.copy(showSheet = true)
            is UpdateUiState.ReadyToInstall -> current.copy(showSheet = true)
            is UpdateUiState.PermissionRequired -> current.copy(showSheet = true)
            is UpdateUiState.SignatureMismatch -> current.copy(showSheet = true)
            is UpdateUiState.Error -> current.copy(showSheet = true)
            UpdateUiState.Idle,
            is UpdateUiState.Checking,
            is UpdateUiState.UpToDate -> current
        }
    }

    fun snoozeUpdate() {
        prefs.snoozedUntilMs = System.currentTimeMillis() + UpdateCheckPolicy.DEFAULT_SNOOZE_DURATION_MS
        dismissSheet()
    }

    fun skipVersion(release: AppRelease) {
        prefs.skippedVersion = release.version.normalized
        dismissSheet()
    }

    fun installReadyApk() {
        val (release, apkFile, sha256Verified) = when (val current = _state.value) {
            is UpdateUiState.ReadyToInstall -> Triple(current.release, current.apkFile, current.sha256Verified)
            is UpdateUiState.PermissionRequired -> Triple(
                current.release,
                current.apkFile,
                prefs.pendingInstallMeta?.sha256Verified ?: (current.release.expectedSha256 != null)
            )
            else -> return
        }

        if (!apkFile.isFile || apkFile.length() <= 0L) {
            prefs.clearPendingInstall()
            _state.value = UpdateUiState.Error(
                message = "The downloaded update file is no longer in cache. Download it again.",
                release = release,
                canResume = false,
                manual = true,
                showSheet = true
            )
            return
        }

        if (!AppUpdateInstaller.canRequestPackageInstalls(context)) {
            prefs.pendingInstallMeta = PendingInstallMeta(
                apkPath = apkFile.absolutePath,
                version = release.version.normalized,
                sha256 = release.expectedSha256,
                sha256Verified = sha256Verified,
                tagName = release.tagName,
                title = release.title,
                htmlUrl = release.htmlUrl,
                sizeBytes = release.apkAsset.sizeBytes,
                savedAtMs = System.currentTimeMillis()
            )
            _state.value = UpdateUiState.PermissionRequired(
                release = release,
                apkFile = apkFile,
                showSheet = true
            )
            return
        }

        launchVerifiedApk(release, apkFile, sha256Verified)
    }

    fun onReturnedFromUnknownSourcesSettings() {
        if (!AppUpdateInstaller.canRequestPackageInstalls(context)) return

        when (val current = _state.value) {
            is UpdateUiState.PermissionRequired -> {
                val shaVerified = prefs.pendingInstallMeta?.sha256Verified
                    ?: (current.release.expectedSha256 != null)
                launchVerifiedApk(current.release, current.apkFile, shaVerified)
            }
            is UpdateUiState.ReadyToInstall -> {
                launchVerifiedApk(current.release, current.apkFile, current.sha256Verified)
            }
            else -> {
                resumePendingInstallIfAllowed()
            }
        }
    }

    /**
     * Resumes a pending APK installation if Android 11–16 killed and recreated the app process
     * while the user granted "Install unknown apps" in System Settings.
     */
    fun resumePendingInstallIfAllowed() {
        val meta = prefs.pendingInstallMeta ?: return
        if (!AppUpdateInstaller.canRequestPackageInstalls(context)) return
        if (!pendingResumeInFlight.compareAndSet(false, true)) return

        scope.launch {
            try {
                val apkFile = File(meta.apkPath)
                val now = System.currentTimeMillis()
                val pendingSemVer = SemanticVersion.parse(meta.version)
                val currentSemVer = installedVersion

                val isAlreadyInstalled = pendingSemVer != null && currentSemVer != null &&
                    pendingSemVer <= currentSemVer
                val isExpired = meta.savedAtMs > 0L && (now - meta.savedAtMs) > PENDING_INSTALL_MAX_AGE_MS

                if (isAlreadyInstalled || isExpired) {
                    prefs.clearPendingInstall()
                    withContext(Dispatchers.IO) { runCatching { apkFile.delete() } }
                    return@launch
                }

                val isInsideUpdatesDir = withContext(Dispatchers.IO) {
                    runCatching {
                        apkFile.isFile &&
                            apkFile.length() > 0L &&
                            apkFile.canonicalFile.parentFile == downloader.updatesDirectory().canonicalFile
                    }.getOrDefault(false)
                }
                if (!isInsideUpdatesDir) {
                    prefs.clearPendingInstall()
                    return@launch
                }

                val reconstructedRelease = reconstructReleaseFromPendingMeta(meta, apkFile)
                _state.value = UpdateUiState.Verifying(
                    release = reconstructedRelease,
                    showSheet = true
                )

                val shaOk = withContext(Dispatchers.IO) {
                    val expected = meta.sha256
                    if (expected.isNullOrBlank()) {
                        true
                    } else {
                        val actual = runCatching { UpdateApkDownloader.computeFileSha256(apkFile) }.getOrNull()
                        actual != null && actual.equals(expected, ignoreCase = true)
                    }
                }
                if (!shaOk) {
                    prefs.clearPendingInstall()
                    withContext(Dispatchers.IO) { runCatching { apkFile.delete() } }
                    _state.value = UpdateUiState.Error(
                        message = "Pending update failed SHA-256 verification. Please download it again.",
                        release = null,
                        canResume = false,
                        manual = true,
                        showSheet = true
                    )
                    return@launch
                }

                val verification = withContext(Dispatchers.IO) {
                    ApkVerifier.verify(context, apkFile)
                }
                when (verification) {
                    is ApkVerificationResult.Valid -> {
                        launchVerifiedApk(
                            release = reconstructedRelease,
                            apkFile = apkFile,
                            sha256Verified = meta.sha256Verified && !meta.sha256.isNullOrBlank()
                        )
                    }
                    is ApkVerificationResult.SignatureMismatch -> {
                        prefs.clearPendingInstall()
                        withContext(Dispatchers.IO) { runCatching { apkFile.delete() } }
                        _state.value = UpdateUiState.SignatureMismatch(
                            release = reconstructedRelease,
                            installedFingerprint = verification.installedFingerprint,
                            downloadedFingerprint = verification.downloadedFingerprint,
                            showSheet = true
                        )
                    }
                    is ApkVerificationResult.Invalid -> {
                        prefs.clearPendingInstall()
                        withContext(Dispatchers.IO) { runCatching { apkFile.delete() } }
                        _state.value = UpdateUiState.Error(
                            message = verification.reason,
                            release = null,
                            canResume = false,
                            manual = true,
                            showSheet = true
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                pendingResumeInFlight.set(false)
            }
        }
    }

    fun cleanupOldUpdates() {
        val currentSemVer = installedVersion ?: return
        scope.launch(Dispatchers.IO) {
            val pendingMeta = prefs.pendingInstallMeta
            if (pendingMeta != null) {
                val pendingSemVer = SemanticVersion.parse(pendingMeta.version)
                val fileMissing = !File(pendingMeta.apkPath).isFile
                if (fileMissing || (pendingSemVer != null && pendingSemVer <= currentSemVer)) {
                    prefs.clearPendingInstall()
                }
            }
            downloader.cleanupStaleFiles(currentSemVer)
        }
    }

    private fun launchVerifiedApk(
        release: AppRelease,
        apkFile: File,
        sha256Verified: Boolean
    ) {
        prefs.clearPendingInstall()
        val result = AppUpdateInstaller.launchInstaller(context, apkFile)
        if (result.isSuccess) {
            _state.value = UpdateUiState.ReadyToInstall(
                release = release,
                apkFile = apkFile,
                sha256Verified = sha256Verified,
                showSheet = true
            )
        } else {
            val reason = result.exceptionOrNull()?.message?.takeIf { it.isNotBlank() }
                ?: "Could not launch the Android package installer."
            _state.value = UpdateUiState.Error(
                message = reason,
                release = release,
                canResume = false,
                manual = true,
                showSheet = true
            )
        }
    }

    private suspend fun resolveCompanionChecksumIfNeeded(release: AppRelease): AppRelease {
        if (release.apkAsset.sha256 != null) return release
        val sidecarUrl = release.checksumAssetUrl ?: return release
        val text = try {
            releaseClient.fetchChecksumText(sidecarUrl, installedVersionName)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return release

        val parsedHash = GitHubReleaseParser.parseChecksumText(text, release.apkAsset.name)
            ?: return release
        return release.copy(expectedSha256 = parsedHash)
    }

    private fun reconstructReleaseFromPendingMeta(
        meta: PendingInstallMeta,
        apkFile: File
    ): AppRelease {
        val version = SemanticVersion.parse(meta.version) ?: SemanticVersion(0, 0, 0)
        val tag = meta.tagName.ifBlank { version.displayTag }
        return AppRelease(
            id = 0L,
            tagName = tag,
            version = version,
            title = meta.title.ifBlank { tag },
            changelog = "",
            publishedAt = "",
            htmlUrl = meta.htmlUrl,
            apkAsset = ReleaseAsset(
                id = 0L,
                name = apkFile.name,
                downloadUrl = "",
                sizeBytes = meta.sizeBytes.takeIf { it > 0L } ?: apkFile.length(),
                sha256 = meta.sha256
            ),
            expectedSha256 = meta.sha256
        )
    }

    private fun hasNetworkConnection(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun formatRateLimitMessage(resetAtMs: Long, nowMs: Long): String {
        val remainingMinutes = ((resetAtMs - nowMs).coerceAtLeast(60_000L) + 59_999L) / 60_000L
        return if (remainingMinutes <= 1L) {
            "GitHub update check rate limit reached. Try again in about a minute."
        } else {
            "GitHub update check rate limit reached. Try again in about $remainingMinutes minutes."
        }
    }

    companion object {
        private const val PENDING_INSTALL_MAX_AGE_MS = 24L * 60L * 60L * 1000L // 24 hours

        private fun resolveInstalledVersionName(context: Context): String {
            return runCatching {
                val pm = context.packageManager
                val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(context.packageName, 0)
                }
                info.versionName?.takeIf { it.isNotBlank() }
            }.getOrNull() ?: BuildConfig.VERSION_NAME
        }
    }
}
