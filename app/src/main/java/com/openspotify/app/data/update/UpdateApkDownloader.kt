package com.openspotify.app.data.update

import android.content.Context
import android.os.StatFs
import android.os.SystemClock
import com.openspotify.app.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit

sealed interface UpdateDownloadResult {
    data class Success(
        val apkFile: File,
        val sha256Verified: Boolean
    ) : UpdateDownloadResult

    data class Error(
        val message: String,
        val canResume: Boolean
    ) : UpdateDownloadResult
}

/**
 * Resumable HTTPS-only APK downloader storing files in `cacheDir/updates` with strict filename
 * sanitization, free-space pre-checks, HTTP Range resume (`206` / `200` / `416`), throttled
 * progress updates, ZIP magic header + streaming SHA-256 verification, and atomic rename.
 */
class UpdateApkDownloader(
    context: Context,
    private val prefs: UpdatePreferences,
    private val client: OkHttpClient = defaultDownloadClient()
) {
    private val updatesDir: File = File(context.applicationContext.cacheDir, UPDATES_DIR_NAME)

    fun updatesDirectory(): File = updatesDir

    fun targetApkFile(release: AppRelease): File {
        ensureUpdatesDir()
        val safeName = sanitizeApkFileName(release.apkAsset.name, release.version)
        val file = File(updatesDir, safeName)
        ensureWithinUpdatesDir(file)
        return file
    }

    fun targetPartFile(release: AppRelease): File {
        val apkFile = targetApkFile(release)
        val partFile = File(updatesDir, "${apkFile.name}$PART_SUFFIX")
        ensureWithinUpdatesDir(partFile)
        return partFile
    }

    fun deleteActivePartFile(release: AppRelease? = null) {
        if (release != null) {
            runCatching { targetPartFile(release).delete() }
        } else if (updatesDir.isDirectory) {
            updatesDir.listFiles()
                ?.filter { it.isFile && it.name.endsWith(PART_SUFFIX) }
                ?.forEach { runCatching { it.delete() } }
        }
        prefs.clearActiveDownload()
    }

    fun hasResumablePart(release: AppRelease): Boolean {
        val partFile = runCatching { targetPartFile(release) }.getOrNull() ?: return false
        if (!partFile.isFile || partFile.length() <= 0L) return false
        val meta = prefs.activeDownloadMeta ?: return false
        return matchesMeta(meta, release.apkAsset)
    }

    suspend fun download(
        release: AppRelease,
        installedVersion: String,
        isExplicitCancel: () -> Boolean = { false },
        onProgress: (bytesDownloaded: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit = { _, _, _ -> },
        onVerifying: () -> Unit = {}
    ): UpdateDownloadResult = withContext(Dispatchers.IO) {
        val asset = release.apkAsset
        if (!GitHubReleaseParser.isTrustedGitHubHttpsUrl(asset.downloadUrl)) {
            return@withContext UpdateDownloadResult.Error(
                message = "Update download URL is not from a trusted GitHub HTTPS host.",
                canResume = false
            )
        }

        ensureUpdatesDir()
        val finalFile = targetApkFile(release)
        val partFile = targetPartFile(release)
        val expectedSize = asset.sizeBytes
        val expectedSha256 = release.expectedSha256

        // Reuse an already-downloaded and verified final APK if present.
        if (finalFile.isFile && isVerifiedApkFile(finalFile, expectedSize, expectedSha256)) {
            prefs.clearActiveDownload()
            return@withContext UpdateDownloadResult.Success(
                apkFile = finalFile,
                sha256Verified = expectedSha256 != null
            )
        } else if (finalFile.exists()) {
            finalFile.delete()
        }

        // Determine safe resume offset for existing .part file.
        var existingBytes = resolveResumeOffset(partFile, asset)

        // If the .part file already reached expectedSize (e.g. interrupted right before rename),
        // verify it before deciding whether to finalize or re-download from 0.
        if (expectedSize > 0L && existingBytes == expectedSize && partFile.isFile) {
            onVerifying()
            val finalized = verifyAndFinalizePart(partFile, finalFile, expectedSize, expectedSha256)
            if (finalized is UpdateDownloadResult.Success) {
                return@withContext finalized
            }
            partFile.delete()
            prefs.clearActiveDownload()
            existingBytes = 0L
        }

        // Pre-check free space with generous headroom for APK + Android package installer staging.
        val remaining = (expectedSize - existingBytes).coerceAtLeast(0L)
        val requiredFreeBytes = remaining + maxOf(MIN_FREE_HEADROOM_BYTES, expectedSize / 4L)
        val availableBytes = availableCacheBytes()
        if (availableBytes in 0L until requiredFreeBytes) {
            return@withContext UpdateDownloadResult.Error(
                message = "Not enough free storage space to download this update (${formatMegabytes(requiredFreeBytes)} needed).",
                canResume = false
            )
        }

        prefs.activeDownloadMeta = ActiveDownloadMeta(
            assetId = asset.id,
            url = asset.downloadUrl,
            expectedSize = expectedSize,
            sha256 = expectedSha256
        )

        var retriedAfter416 = false
        var resumeOffset = existingBytes

        while (true) {
            currentCoroutineContext().ensureActive()
            val requestBuilder = Request.Builder()
                .url(asset.downloadUrl)
                .header("User-Agent", userAgent(installedVersion))
                .get()
            if (resumeOffset > 0L) {
                requestBuilder.header("Range", "bytes=$resumeOffset-")
            }

            val call = client.newCall(requestBuilder.build())
            val cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
                call.cancel()
            }

            try {
                val shouldRetry416 = call.execute().use { response ->
                    when (response.code) {
                        416 -> {
                            partFile.delete()
                            resumeOffset = 0L
                            if (!retriedAfter416) {
                                retriedAfter416 = true
                                return@use true
                            }
                            throw NonResumableDownloadException(
                                "Server rejected resume range (HTTP 416). Please try downloading again."
                            )
                        }
                        206 -> {
                            val contentRange = response.header("Content-Range").orEmpty()
                            val validRange = resumeOffset > 0L &&
                                (contentRange.isBlank() || contentRange.startsWith("bytes $resumeOffset-"))
                            if (!validRange) {
                                partFile.delete()
                                resumeOffset = 0L
                                if (!retriedAfter416) {
                                    retriedAfter416 = true
                                    return@use true
                                }
                                throw NonResumableDownloadException(
                                    "Server returned an unexpected byte range for the update."
                                )
                            }
                            val body = response.body
                                ?: throw IOException("Empty response body from GitHub.")
                            val totalBytes = parseTotalBytesFromContentRange(contentRange)
                                ?: expectedSize.takeIf { it > 0L }
                                ?: (resumeOffset + body.contentLength().coerceAtLeast(0L))
                            streamToPartFile(
                                body = body,
                                partFile = partFile,
                                append = true,
                                startOffset = resumeOffset,
                                totalBytes = totalBytes,
                                onProgress = onProgress
                            )
                            false
                        }
                        200 -> {
                            // Server ignored Range header; restart cleanly from byte 0.
                            resumeOffset = 0L
                            val body = response.body
                                ?: throw IOException("Empty response body from GitHub.")
                            val totalBytes = expectedSize.takeIf { it > 0L }
                                ?: body.contentLength().coerceAtLeast(0L)
                            streamToPartFile(
                                body = body,
                                partFile = partFile,
                                append = false,
                                startOffset = 0L,
                                totalBytes = totalBytes,
                                onProgress = onProgress
                            )
                            false
                        }
                        404, 410 -> {
                            partFile.delete()
                            prefs.clearActiveDownload()
                            throw NonResumableDownloadException(
                                "This release APK is no longer available on GitHub (HTTP ${response.code})."
                            )
                        }
                        else -> {
                            throw IOException("Download failed with HTTP ${response.code}.")
                        }
                    }
                }

                if (shouldRetry416) {
                    continue
                }

                // Stream completed — verify integrity and finalize atomically.
                currentCoroutineContext().ensureActive()
                onVerifying()
                return@withContext verifyAndFinalizePart(
                    partFile = partFile,
                    finalFile = finalFile,
                    expectedSize = expectedSize,
                    expectedSha256 = expectedSha256
                )
            } catch (e: CancellationException) {
                if (isExplicitCancel()) {
                    partFile.delete()
                    prefs.clearActiveDownload()
                }
                throw e
            } catch (e: NonResumableDownloadException) {
                return@withContext UpdateDownloadResult.Error(
                    message = e.message ?: "Could not download update.",
                    canResume = false
                )
            } catch (e: IOException) {
                if (!currentCoroutineContext().isActive || isExplicitCancel()) {
                    if (isExplicitCancel()) {
                        partFile.delete()
                        prefs.clearActiveDownload()
                    }
                    throw CancellationException("Update download cancelled", e)
                }
                // Retain .part on transient network/IO errors so user can resume.
                val resumable = partFile.isFile && partFile.length() > 0L
                return@withContext UpdateDownloadResult.Error(
                    message = "Download interrupted. Check your connection and try again.",
                    canResume = resumable
                )
            } finally {
                cancelHandle?.dispose()
            }
        }
        @Suppress("UNREACHABLE_CODE")
        UpdateDownloadResult.Error(message = "Could not download update.", canResume = false)
    }

    /**
     * Removes downloaded APKs for versions `<= installedVersion` and expired/orphaned `.part` files.
     */
    fun cleanupStaleFiles(installedVersion: SemanticVersion) {
        if (!updatesDir.isDirectory) return
        val now = System.currentTimeMillis()
        val activeMeta = prefs.activeDownloadMeta
        val pendingPath = prefs.pendingApkPath?.let { runCatching { File(it).canonicalPath }.getOrNull() }

        updatesDir.listFiles()?.forEach { file ->
            if (!file.isFile) return@forEach
            val fileCanonical = runCatching { file.canonicalPath }.getOrNull()
            val fileVersion = extractEmbeddedVersion(file.name)
            val isStaleAge = (now - file.lastModified()) > STALE_FILE_MAX_AGE_MS

            when {
                file.name.endsWith(PART_SUFFIX) -> {
                    val isOldVersion = fileVersion != null && fileVersion <= installedVersion
                    val isOrphaned = activeMeta == null
                    if (isOldVersion || isStaleAge || isOrphaned) {
                        runCatching { file.delete() }
                        if (isOldVersion) {
                            prefs.clearActiveDownload()
                        }
                    }
                }
                file.name.endsWith(".apk", ignoreCase = true) -> {
                    val isPendingNewer = fileCanonical != null && fileCanonical == pendingPath &&
                        (fileVersion == null || fileVersion > installedVersion)
                    if (isPendingNewer) return@forEach
                    if ((fileVersion != null && fileVersion <= installedVersion) || isStaleAge) {
                        runCatching { file.delete() }
                    }
                }
                isStaleAge -> {
                    runCatching { file.delete() }
                }
            }
        }
    }

    private suspend fun streamToPartFile(
        body: okhttp3.ResponseBody,
        partFile: File,
        append: Boolean,
        startOffset: Long,
        totalBytes: Long,
        onProgress: (bytesDownloaded: Long, totalBytes: Long, bytesPerSecond: Long) -> Unit
    ) {
        var downloaded = startOffset
        var lastEmitAtMs = SystemClock.elapsedRealtime()
        var windowStartMs = lastEmitAtMs
        var windowBytes = 0L
        var smoothedSpeed = 0L

        onProgress(downloaded, totalBytes, 0L)

        val buffer = ByteArray(IO_BUFFER_SIZE)
        body.byteStream().use { input ->
            FileOutputStream(partFile, append).use { output ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read == 0) continue
                    output.write(buffer, 0, read)
                    downloaded += read
                    windowBytes += read

                    val now = SystemClock.elapsedRealtime()
                    val elapsedSinceEmit = now - lastEmitAtMs
                    if (elapsedSinceEmit >= PROGRESS_THROTTLE_MS) {
                        val windowElapsed = (now - windowStartMs).coerceAtLeast(1L)
                        val instantBps = (windowBytes * 1000L) / windowElapsed
                        smoothedSpeed = if (smoothedSpeed <= 0L) {
                            instantBps
                        } else {
                            ((smoothedSpeed * 6L) + (instantBps * 4L)) / 10L
                        }
                        onProgress(downloaded, totalBytes, smoothedSpeed)
                        lastEmitAtMs = now
                        if (windowElapsed >= SPEED_WINDOW_RESET_MS) {
                            windowStartMs = now
                            windowBytes = 0L
                        }
                    }
                }
                output.flush()
            }
        }
        onProgress(downloaded, totalBytes, smoothedSpeed)
    }

    private fun verifyAndFinalizePart(
        partFile: File,
        finalFile: File,
        expectedSize: Long,
        expectedSha256: String?
    ): UpdateDownloadResult {
        if (!partFile.isFile || partFile.length() <= 0L) {
            partFile.delete()
            prefs.clearActiveDownload()
            return UpdateDownloadResult.Error(
                message = "Downloaded update file is missing or empty.",
                canResume = false
            )
        }

        if (expectedSize > 0L && partFile.length() != expectedSize) {
            partFile.delete()
            prefs.clearActiveDownload()
            return UpdateDownloadResult.Error(
                message = "Downloaded APK size did not match the release metadata.",
                canResume = false
            )
        }

        if (!hasZipMagicHeader(partFile)) {
            partFile.delete()
            prefs.clearActiveDownload()
            return UpdateDownloadResult.Error(
                message = "Downloaded file is not a valid APK package.",
                canResume = false
            )
        }

        if (expectedSha256 != null) {
            val actualSha256 = runCatching { computeFileSha256(partFile) }.getOrNull()
            if (actualSha256 == null || !actualSha256.equals(expectedSha256, ignoreCase = true)) {
                partFile.delete()
                prefs.clearActiveDownload()
                return UpdateDownloadResult.Error(
                    message = "SHA-256 verification failed. The downloaded file may be corrupted.",
                    canResume = false
                )
            }
        }

        if (!moveAtomicallyOrCopy(partFile, finalFile)) {
            partFile.delete()
            prefs.clearActiveDownload()
            return UpdateDownloadResult.Error(
                message = "Could not save the verified update APK to cache.",
                canResume = false
            )
        }

        prefs.clearActiveDownload()
        return UpdateDownloadResult.Success(
            apkFile = finalFile,
            sha256Verified = expectedSha256 != null
        )
    }

    private fun resolveResumeOffset(partFile: File, asset: ReleaseAsset): Long {
        if (!partFile.isFile) return 0L
        val meta = prefs.activeDownloadMeta
        val length = partFile.length()
        if (meta == null || !matchesMeta(meta, asset) || length <= 0L ||
            (asset.sizeBytes > 0L && length > asset.sizeBytes)
        ) {
            partFile.delete()
            prefs.clearActiveDownload()
            return 0L
        }
        return length
    }

    private fun matchesMeta(meta: ActiveDownloadMeta, asset: ReleaseAsset): Boolean =
        meta.assetId == asset.id &&
            meta.url == asset.downloadUrl &&
            meta.expectedSize == asset.sizeBytes

    private fun isVerifiedApkFile(
        file: File,
        expectedSize: Long,
        expectedSha256: String?
    ): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        if (expectedSize > 0L && file.length() != expectedSize) return false
        if (!hasZipMagicHeader(file)) return false
        if (expectedSha256 != null) {
            val actual = runCatching { computeFileSha256(file) }.getOrNull() ?: return false
            if (!actual.equals(expectedSha256, ignoreCase = true)) return false
        }
        return true
    }

    private fun hasZipMagicHeader(file: File): Boolean = runCatching {
        val header = ByteArray(4)
        FileInputStream(file).use { input ->
            if (input.read(header) != 4) return false
        }
        header[0] == 0x50.toByte() &&
            header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() &&
            header[3] == 0x04.toByte()
    }.getOrDefault(false)

    private fun moveAtomicallyOrCopy(src: File, dst: File): Boolean {
        if (dst.exists() && !dst.delete()) return false
        if (src.renameTo(dst)) return true
        return try {
            FileInputStream(src).use { input ->
                FileOutputStream(dst, false).use { output ->
                    val buf = ByteArray(IO_BUFFER_SIZE)
                    while (true) {
                        val read = input.read(buf)
                        if (read < 0) break
                        output.write(buf, 0, read)
                    }
                    output.flush()
                }
            }
            val ok = dst.length() == src.length()
            if (ok) {
                src.delete()
            } else {
                dst.delete()
            }
            ok
        } catch (_: IOException) {
            dst.delete()
            false
        }
    }

    private fun availableCacheBytes(): Long = runCatching {
        ensureUpdatesDir()
        StatFs(updatesDir.absolutePath).availableBytes
    }.getOrDefault(-1L)

    private fun ensureUpdatesDir() {
        if (!updatesDir.exists()) {
            updatesDir.mkdirs()
        }
    }

    private fun ensureWithinUpdatesDir(file: File) {
        val dirCanonical = updatesDir.canonicalFile
        val parentCanonical = file.canonicalFile.parentFile
        require(parentCanonical == dirCanonical) {
            "Unsafe update file path outside updates cache directory"
        }
    }

    private fun parseTotalBytesFromContentRange(header: String): Long? {
        val slash = header.lastIndexOf('/')
        if (slash < 0 || slash == header.lastIndex) return null
        val totalStr = header.substring(slash + 1).trim()
        return totalStr.toLongOrNull()?.takeIf { it > 0L }
    }

    private fun userAgent(installedVersion: String): String {
        val clean = installedVersion.trim().ifEmpty { BuildConfig.VERSION_NAME }
        return "Openfy/$clean (Android)"
    }

    private fun formatMegabytes(bytes: Long): String =
        String.format(Locale.US, "%.0f MB", bytes / (1024.0 * 1024.0))

    private class NonResumableDownloadException(message: String) : Exception(message)

    companion object {
        const val UPDATES_DIR_NAME = "updates"
        private const val PART_SUFFIX = ".part"
        private const val IO_BUFFER_SIZE = 32 * 1024
        private const val PROGRESS_THROTTLE_MS = 200L
        private const val SPEED_WINDOW_RESET_MS = 1_500L
        private const val MIN_FREE_HEADROOM_BYTES = 64L * 1024L * 1024L // 64 MB
        private const val STALE_FILE_MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L // 7 days

        private val SAFE_FILENAME_CHARS = Regex("[^A-Za-z0-9._-]")
        private val EMBEDDED_VERSION_REGEX = Regex("^openfy-([0-9A-Za-z.-]+)__")

        fun sanitizeApkFileName(assetName: String, version: SemanticVersion): String {
            val slash = maxOf(assetName.lastIndexOf('/'), assetName.lastIndexOf('\\'))
            val baseOnly = if (slash >= 0) assetName.substring(slash + 1) else assetName
            var safe = SAFE_FILENAME_CHARS.replace(baseOnly, "_")
            while (safe.contains("..")) {
                safe = safe.replace("..", "_")
            }
            safe = safe.trimStart('.', '_', '-')
            if (safe.isEmpty()) {
                safe = "update.apk"
            }
            if (!safe.endsWith(".apk", ignoreCase = true)) {
                safe = "$safe.apk"
            }
            val versionPrefix = "openfy-${version.normalized}__"
            val full = if (safe.startsWith(versionPrefix, ignoreCase = true)) {
                safe
            } else {
                "$versionPrefix$safe"
            }
            return if (full.length > 120) {
                val ext = ".apk"
                full.substring(0, 120 - ext.length) + ext
            } else {
                full
            }
        }

        fun extractEmbeddedVersion(fileName: String): SemanticVersion? {
            val match = EMBEDDED_VERSION_REGEX.find(fileName) ?: return null
            return SemanticVersion.parse(match.groupValues[1])
        }

        fun computeFileSha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        }

        private fun defaultDownloadClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(0, TimeUnit.MILLISECONDS) // Unbounded total time for ~113 MB APKs
            .followRedirects(true)
            .followSslRedirects(false)
            .addNetworkInterceptor { chain ->
                val request = chain.request()
                if (!request.url.isHttps) {
                    throw IOException("Blocked insecure HTTP redirect to ${request.url.host}")
                }
                chain.proceed(request)
            }
            .build()
    }
}
