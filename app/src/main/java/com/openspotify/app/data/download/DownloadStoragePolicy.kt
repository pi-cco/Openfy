package com.openspotify.app.data.download

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import android.os.StatFs
import java.io.File

enum class DownloadStorageKind {
    INTERNAL,
    SD_CARD
}

data class StorageOption(
    val kind: DownloadStorageKind,
    val id: String,
    val label: String,
    val directory: File,
    val freeBytes: Long,
    val available: Boolean = true
)

data class ResolvedDownloadDir(
    val directory: File,
    val usedFallback: Boolean,
    val warningMessage: String? = null
)

data class StorageMoveResult(
    val movedCount: Int,
    val skippedCount: Int,
    val failedCount: Int
)

internal object DownloadStoragePolicy {
    const val PREF_STORAGE_ID = "download_storage_id"
    const val PREF_STORAGE_KIND = "download_storage_kind"
    const val SUBFOLDER_NAME = "OpenSpotify"

    fun resolveTarget(
        options: List<StorageOption>,
        preferredId: String?,
        preferredKind: DownloadStorageKind
    ): ResolvedDownloadDir {
        val availableOptions = options.filter { it.available }
        val internal = availableOptions.firstOrNull { it.kind == DownloadStorageKind.INTERNAL }
            ?: availableOptions.firstOrNull()
        requireNotNull(internal) { "No storage directory available for downloads" }

        if (preferredKind == DownloadStorageKind.INTERNAL) {
            val match = availableOptions.firstOrNull { it.id == preferredId } ?: internal
            return ResolvedDownloadDir(directory = match.directory, usedFallback = false)
        }

        val sdMatch = availableOptions.firstOrNull {
            it.kind == DownloadStorageKind.SD_CARD && (preferredId.isNullOrBlank() || it.id == preferredId)
        } ?: availableOptions.firstOrNull { it.kind == DownloadStorageKind.SD_CARD }

        return if (sdMatch != null) {
            ResolvedDownloadDir(directory = sdMatch.directory, usedFallback = false)
        } else {
            ResolvedDownloadDir(
                directory = internal.directory,
                usedFallback = true,
                warningMessage = "SD card unavailable. Saving to Internal storage."
            )
        }
    }

    /**
     * Counts downloaded files that are currently stored outside the SD card folder
     * when the user's preferred storage is SD card and the card is mounted again.
     */
    fun countTracksOutsideTarget(
        preferredKind: DownloadStorageKind,
        sdOption: StorageOption?,
        localPaths: List<String>
    ): Int {
        if (preferredKind != DownloadStorageKind.SD_CARD || sdOption == null || !sdOption.available) {
            return 0
        }
        val targetPrefix = normalizedPath(sdOption.directory)
        return localPaths.count { path ->
            path.isNotBlank() && !normalizedPath(File(path)).startsWith(targetPrefix)
        }
    }

    private fun normalizedPath(file: File): String =
        runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
            .trimEnd(File.separatorChar) + File.separatorChar

    fun availableOptions(context: Context): List<StorageOption> {
        val dirs = context.getExternalFilesDirs(Environment.DIRECTORY_MUSIC)
            .filterNotNull()
            .filter { dir ->
                val state = runCatching { Environment.getExternalStorageState(dir) }.getOrNull()
                state == null || state == Environment.MEDIA_MOUNTED
            }
        val options = mutableListOf<StorageOption>()
        var sdIndex = 0
        dirs.forEachIndexed { index, base ->
            val removable = runCatching { Environment.isExternalStorageRemovable(base) }
                .getOrDefault(index > 0)
            val kind = if (removable) DownloadStorageKind.SD_CARD else DownloadStorageKind.INTERNAL
            val musicDir = File(base, SUBFOLDER_NAME)
            val freeBytes = runCatching {
                if (!base.exists()) base.mkdirs()
                StatFs(base.absolutePath).availableBytes
            }.getOrDefault(0L)
            val label = if (kind == DownloadStorageKind.SD_CARD) {
                sdIndex++
                if (sdIndex == 1) "SD card" else "SD card $sdIndex"
            } else {
                "Internal storage"
            }
            options += StorageOption(
                kind = kind,
                id = if (kind == DownloadStorageKind.INTERNAL) "internal" else "sd:${base.absolutePath}",
                label = label,
                directory = musicDir,
                freeBytes = freeBytes,
                available = true
            )
        }
        if (options.none { it.kind == DownloadStorageKind.INTERNAL }) {
            val fallbackBase = context.filesDir
            val freeBytes = runCatching { StatFs(fallbackBase.absolutePath).availableBytes }.getOrDefault(0L)
            options.add(
                0,
                StorageOption(
                    kind = DownloadStorageKind.INTERNAL,
                    id = "internal",
                    label = "Internal storage",
                    directory = File(fallbackBase, SUBFOLDER_NAME),
                    freeBytes = freeBytes,
                    available = true
                )
            )
        }
        return options
    }

    fun preferredKind(prefs: SharedPreferences): DownloadStorageKind =
        runCatching {
            DownloadStorageKind.valueOf(
                prefs.getString(PREF_STORAGE_KIND, DownloadStorageKind.INTERNAL.name)
                    ?: DownloadStorageKind.INTERNAL.name
            )
        }.getOrDefault(DownloadStorageKind.INTERNAL)

    fun preferredId(prefs: SharedPreferences): String? =
        prefs.getString(PREF_STORAGE_ID, null)
}
