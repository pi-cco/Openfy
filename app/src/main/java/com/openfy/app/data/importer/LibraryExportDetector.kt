package com.openfy.app.data.importer

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Android 8–16 safe detector for Spotify GDPR / Exportify / M3U export files.
 *
 * Security & privacy invariants:
 * - Never accesses `/data/data/com.spotify.music` or `/Android/data/com.spotify.music`.
 * - Never requests runtime storage permissions.
 * - Guards every filesystem, SAF, and MediaStore probe against `SecurityException` and `Throwable`.
 * - Bounds directory scan depth (<= 2) and total entries (<= 200).
 * - Content-verifies every candidate file via [LibraryExportParser] so unrelated files never
 *   trigger the migration prompt.
 */
class LibraryExportDetector {

    suspend fun detect(context: Context): MigrationDetectionResult = withContext(Dispatchers.IO) {
        val bundles = mutableListOf<ParsedExportBundle>()
        val matchedFiles = LinkedHashSet<String>()
        val warnings = LinkedHashSet<String>()
        val seenKeys = HashSet<String>()
        var inspectedEntries = 0
        var scannedLocations = 0

        // 1. App-owned external directories (always accessible without runtime permissions)
        val appDirs = buildAppOwnedDirectories(context)
        for (dir in appDirs) {
            currentCoroutineContext().ensureActive()
            if (inspectedEntries >= MAX_ENTRIES) break
            scannedLocations++
            inspectedEntries = scanDirectoryBounded(
                dir = dir,
                depth = 0,
                isDedicatedImportDir = true,
                inspectedSoFar = inspectedEntries,
                seenKeys = seenKeys,
                bundles = bundles,
                matchedFiles = matchedFiles,
                warnings = warnings
            )
        }

        // 2. Persisted SAF URIs previously granted by the user
        val persistedUris = try {
            context.contentResolver.persistedUriPermissions
                .filter { it.isReadPermission }
                .map { it.uri }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            emptyList()
        } catch (_: Throwable) {
            emptyList()
        }
        for (uri in persistedUris) {
            currentCoroutineContext().ensureActive()
            if (inspectedEntries >= MAX_ENTRIES) break
            scannedLocations++
            inspectedEntries = scanPersistedSafUri(
                context = context,
                uri = uri,
                inspectedSoFar = inspectedEntries,
                seenKeys = seenKeys,
                bundles = bundles,
                matchedFiles = matchedFiles,
                warnings = warnings
            )
        }

        // 3. MediaStore.Downloads (API 29+, read-only without storage permissions)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && inspectedEntries < MAX_ENTRIES) {
            scannedLocations++
            inspectedEntries = scanMediaStoreDownloads(
                context = context,
                inspectedSoFar = inspectedEntries,
                seenKeys = seenKeys,
                bundles = bundles,
                matchedFiles = matchedFiles,
                warnings = warnings
            )
        }

        // 4. Readable public directories (ONLY if already readable without requesting permission)
        val publicDirs = buildReadablePublicDirectories()
        for (dir in publicDirs) {
            currentCoroutineContext().ensureActive()
            if (inspectedEntries >= MAX_ENTRIES) break
            scannedLocations++
            inspectedEntries = scanDirectoryBounded(
                dir = dir,
                depth = 0,
                isDedicatedImportDir = false,
                inspectedSoFar = inspectedEntries,
                seenKeys = seenKeys,
                bundles = bundles,
                matchedFiles = matchedFiles,
                warnings = warnings
            )
        }

        val merged = LibraryExportParser.mergeBundles(bundles)
        val plan = LibraryExportParser.buildMigrationPlan(merged)
        MigrationDetectionResult(
            plan = plan,
            scannedLocations = scannedLocations,
            matchedFiles = matchedFiles.toList(),
            warnings = (warnings + merged.warnings).toList()
        )
    }

    suspend fun inspectUris(
        context: Context,
        uris: List<Uri>
    ): MigrationDetectionResult = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) {
            return@withContext MigrationDetectionResult(plan = null)
        }
        val bundles = mutableListOf<ParsedExportBundle>()
        val matchedFiles = LinkedHashSet<String>()
        val warnings = LinkedHashSet<String>()

        for (uri in uris.take(MAX_ENTRIES)) {
            currentCoroutineContext().ensureActive()
            val displayName = resolveDisplayName(context, uri)
            try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    when (val result = LibraryExportParser.parseStream(displayName, stream, strictExternalCatalogOnly = false)) {
                        is ExportParseResult.Success -> {
                            bundles += result.bundle
                            matchedFiles += displayName
                        }
                        is ExportParseResult.Error -> {
                            if (result.error is ImportError.SecurityLimitExceeded) {
                                warnings += result.error.userMessage
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                warnings += "Permission denied reading $displayName."
            } catch (_: Throwable) {
                warnings += "Could not read $displayName."
            }
        }

        val merged = LibraryExportParser.mergeBundles(bundles)
        val plan = LibraryExportParser.buildMigrationPlan(merged)
        MigrationDetectionResult(
            plan = plan,
            scannedLocations = uris.size,
            matchedFiles = matchedFiles.toList(),
            warnings = (warnings + merged.warnings).toList()
        )
    }

    private fun buildAppOwnedDirectories(context: Context): List<File> {
        val dirs = LinkedHashSet<File>()
        try {
            val base = context.getExternalFilesDir(null)
            if (base != null) {
                dirs += File(base, "import")
                dirs += File(base, "Spotify")
                dirs += File(base, "Downloads")
                dirs += File(base, "Documents")
                dirs += base
            }
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)?.let(dirs::add)
            context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)?.let(dirs::add)
        } catch (_: SecurityException) {
            return emptyList()
        } catch (_: Throwable) {
            return emptyList()
        }
        return dirs.filter { safeReadableDirectory(it) }
    }

    @Suppress("DEPRECATION")
    private fun buildReadablePublicDirectories(): List<File> {
        val dirs = LinkedHashSet<File>()
        val types = listOf(
            Environment.DIRECTORY_DOWNLOADS,
            Environment.DIRECTORY_DOCUMENTS,
            Environment.DIRECTORY_MUSIC
        )
        for (type in types) {
            try {
                val dir = Environment.getExternalStoragePublicDirectory(type)
                if (dir != null && isAllowedPath(dir) && safeReadableDirectory(dir)) {
                    dirs += dir
                }
            } catch (_: SecurityException) {
                // Expected on scoped storage without access; silently ignore
            } catch (_: Throwable) {
                // Ignore inaccessible paths
            }
        }
        return dirs.toList()
    }

    private suspend fun scanDirectoryBounded(
        dir: File,
        depth: Int,
        isDedicatedImportDir: Boolean,
        inspectedSoFar: Int,
        seenKeys: MutableSet<String>,
        bundles: MutableList<ParsedExportBundle>,
        matchedFiles: MutableSet<String>,
        warnings: MutableSet<String>
    ): Int {
        if (depth > MAX_DEPTH || inspectedSoFar >= MAX_ENTRIES) return inspectedSoFar
        if (!isAllowedPath(dir) || !safeReadableDirectory(dir)) return inspectedSoFar

        val children = try {
            dir.listFiles()
        } catch (_: SecurityException) {
            null
        } catch (_: Throwable) {
            null
        } ?: return inspectedSoFar

        var count = inspectedSoFar
        for (child in children) {
            currentCoroutineContext().ensureActive()
            if (count >= MAX_ENTRIES) break
            if (!isAllowedPath(child)) continue

            val isDir = try {
                child.isDirectory
            } catch (_: Throwable) {
                false
            }

            if (isDir) {
                if (depth < MAX_DEPTH) {
                    count = scanDirectoryBounded(
                        dir = child,
                        depth = depth + 1,
                        isDedicatedImportDir = isDedicatedImportDir ||
                            child.name.contains("spotify", ignoreCase = true),
                        inspectedSoFar = count,
                        seenKeys = seenKeys,
                        bundles = bundles,
                        matchedFiles = matchedFiles,
                        warnings = warnings
                    )
                }
                continue
            }

            count++
            val name = child.name
            val size = try {
                child.length()
            } catch (_: Throwable) {
                0L
            }
            if (!isCandidateFile(name, size, isDedicatedImportDir)) continue

            val dedupKey = try {
                "${name.lowercase(Locale.ROOT)}:$size"
            } catch (_: Throwable) {
                child.absolutePath
            }
            if (!seenKeys.add(dedupKey)) continue

            try {
                if (!child.canRead()) continue
                child.inputStream().use { stream ->
                    when (val result = LibraryExportParser.parseStream(name, stream, strictExternalCatalogOnly = true)) {
                        is ExportParseResult.Success -> {
                            bundles += result.bundle
                            matchedFiles += name
                        }
                        is ExportParseResult.Error -> {
                            if (result.error is ImportError.SecurityLimitExceeded) {
                                warnings += result.error.userMessage
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: SecurityException) {
                // Silently skip unreadable file
            } catch (_: Throwable) {
                // Silently skip unreadable/corrupt candidate
            }
        }
        return count
    }

    private suspend fun scanPersistedSafUri(
        context: Context,
        uri: Uri,
        inspectedSoFar: Int,
        seenKeys: MutableSet<String>,
        bundles: MutableList<ParsedExportBundle>,
        matchedFiles: MutableSet<String>,
        warnings: MutableSet<String>
    ): Int {
        var count = inspectedSoFar
        try {
            if (DocumentsContract.isTreeUri(uri)) {
                val rootDocId = DocumentsContract.getTreeDocumentId(uri)
                count = scanSafTreeRecursive(
                    context = context,
                    treeUri = uri,
                    parentDocId = rootDocId,
                    depth = 0,
                    inspectedSoFar = count,
                    seenKeys = seenKeys,
                    bundles = bundles,
                    matchedFiles = matchedFiles,
                    warnings = warnings
                )
            } else if (count < MAX_ENTRIES) {
                count++
                val name = resolveDisplayName(context, uri)
                val size = resolveDisplaySize(context, uri)
                if (isCandidateFile(name, size, isDedicatedImportDir = true) &&
                    seenKeys.add("${name.lowercase(Locale.ROOT)}:$size")
                ) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val parsed = LibraryExportParser.parseStream(name, stream, strictExternalCatalogOnly = true)
                        if (parsed is ExportParseResult.Success) {
                            bundles += parsed.bundle
                            matchedFiles += name
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            // Revoked or restricted SAF grant
        } catch (_: Throwable) {
            // Ignore provider errors
        }
        return count
    }

    private suspend fun scanSafTreeRecursive(
        context: Context,
        treeUri: Uri,
        parentDocId: String,
        depth: Int,
        inspectedSoFar: Int,
        seenKeys: MutableSet<String>,
        bundles: MutableList<ParsedExportBundle>,
        matchedFiles: MutableSet<String>,
        warnings: MutableSet<String>
    ): Int {
        if (depth > MAX_DEPTH || inspectedSoFar >= MAX_ENTRIES) return inspectedSoFar
        var count = inspectedSoFar
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )
        try {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext() && count < MAX_ENTRIES) {
                    currentCoroutineContext().ensureActive()
                    val docId = if (idIdx >= 0) cursor.getString(idIdx).orEmpty() else continue
                    val name = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty() else ""
                    val mime = if (mimeIdx >= 0) cursor.getString(mimeIdx).orEmpty() else ""
                    val size = if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) cursor.getLong(sizeIdx) else 0L

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        if (depth < MAX_DEPTH) {
                            count = scanSafTreeRecursive(
                                context = context,
                                treeUri = treeUri,
                                parentDocId = docId,
                                depth = depth + 1,
                                inspectedSoFar = count,
                                seenKeys = seenKeys,
                                bundles = bundles,
                                matchedFiles = matchedFiles,
                                warnings = warnings
                            )
                        }
                        continue
                    }

                    count++
                    if (!isCandidateFile(name, size, isDedicatedImportDir = true)) continue
                    if (!seenKeys.add("${name.lowercase(Locale.ROOT)}:$size")) continue

                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    try {
                        context.contentResolver.openInputStream(docUri)?.use { stream ->
                            when (val parsed = LibraryExportParser.parseStream(name, stream, strictExternalCatalogOnly = true)) {
                                is ExportParseResult.Success -> {
                                    bundles += parsed.bundle
                                    matchedFiles += name
                                }
                                is ExportParseResult.Error -> {
                                    if (parsed.error is ImportError.SecurityLimitExceeded) {
                                        warnings += parsed.error.userMessage
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Throwable) {
                        // Ignore unreadable child document
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            // Silently ignore
        } catch (_: Throwable) {
            // Silently ignore
        }
        return count
    }

    private suspend fun scanMediaStoreDownloads(
        context: Context,
        inspectedSoFar: Int,
        seenKeys: MutableSet<String>,
        bundles: MutableList<ParsedExportBundle>,
        matchedFiles: MutableSet<String>,
        warnings: MutableSet<String>
    ): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return inspectedSoFar
        var count = inspectedSoFar
        val projection = arrayOf(
            MediaStore.Downloads._ID,
            MediaStore.Downloads.DISPLAY_NAME,
            MediaStore.Downloads.SIZE
        )
        try {
            context.contentResolver.query(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                projection,
                null,
                null,
                "${MediaStore.Downloads.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)

                while (cursor.moveToNext() && count < MAX_ENTRIES) {
                    currentCoroutineContext().ensureActive()
                    count++
                    val id = cursor.getLong(idCol)
                    val name = cursor.getString(nameCol).orEmpty()
                    val size = cursor.getLong(sizeCol)
                    if (!isCandidateFile(name, size, isDedicatedImportDir = false)) continue
                    if (!seenKeys.add("${name.lowercase(Locale.ROOT)}:$size")) continue

                    val itemUri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id.toString())
                    try {
                        context.contentResolver.openInputStream(itemUri)?.use { stream ->
                            when (val parsed = LibraryExportParser.parseStream(name, stream, strictExternalCatalogOnly = true)) {
                                is ExportParseResult.Success -> {
                                    bundles += parsed.bundle
                                    matchedFiles += name
                                }
                                is ExportParseResult.Error -> {
                                    if (parsed.error is ImportError.SecurityLimitExceeded) {
                                        warnings += parsed.error.userMessage
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: SecurityException) {
                        // Scoped storage: entry owned by another app
                    } catch (_: Throwable) {
                        // Ignore unreadable download entry
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            // Expected on restricted devices
        } catch (_: Throwable) {
            // Ignore MediaStore failure
        }
        return count
    }

    private fun isCandidateFile(
        fileName: String,
        sizeBytes: Long,
        isDedicatedImportDir: Boolean
    ): Boolean {
        val lower = fileName.lowercase(Locale.ROOT)
        val isZip = lower.endsWith(".zip")
        val isJson = lower.endsWith(".json")
        val isCsv = lower.endsWith(".csv")
        val isM3u = lower.endsWith(".m3u") || lower.endsWith(".m3u8")
        if (!isZip && !isJson && !isCsv && !isM3u) return false

        val maxSize = if (isZip) LibraryExportParser.MAX_ZIP_TOTAL_BYTES else LibraryExportParser.MAX_SINGLE_FILE_BYTES
        if (sizeBytes > maxSize) return false

        if (isDedicatedImportDir) return true

        val looksExternalNamed = lower.contains("spotify") ||
            lower.contains("exportify") ||
            lower.startsWith("playlist") ||
            lower.startsWith("yourlibrary") ||
            lower.startsWith("your_library") ||
            lower.contains("liked_songs") ||
            lower.contains("liked songs")
        return looksExternalNamed
    }

    @SuppressLint("SdCardPath")
    private fun isAllowedPath(file: File): Boolean {
        val path = try {
            file.path.lowercase(Locale.ROOT)
        } catch (_: Throwable) {
            return false
        }
        // Strictly forbid touching Spotify's private app data or external app data directories
        if (path.contains("/data/data/com.spotify") ||
            path.contains("/android/data/com.spotify") ||
            path.contains("/android/obb/com.spotify")
        ) {
            return false
        }
        return true
    }

    private fun safeReadableDirectory(dir: File): Boolean = try {
        dir.exists() && dir.isDirectory && dir.canRead()
    } catch (_: SecurityException) {
        false
    } catch (_: Throwable) {
        false
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = c.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Throwable) {
            // Fall back to URI path segment
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.ifBlank { "export" } ?: "export"
    }

    private fun resolveDisplaySize(context: Context, uri: Uri): Long {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !c.isNull(idx)) {
                        return c.getLong(idx)
                    }
                }
            }
        } catch (_: Throwable) {
            // Unknown size
        }
        return 0L
    }

    companion object {
        const val MAX_DEPTH = 2
        const val MAX_ENTRIES = 200
    }
}
