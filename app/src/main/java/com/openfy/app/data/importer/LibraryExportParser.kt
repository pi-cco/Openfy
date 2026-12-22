package com.openfy.app.data.importer

import com.openfy.app.data.search.TrackTitleParser
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream

sealed class ExportParseResult {
    data class Success(val bundle: ParsedExportBundle) : ExportParseResult()
    data class Error(val error: ImportError) : ExportParseResult()
}

/**
 * Pure JVM parser & strict schema validator for Spotify GDPR JSON exports (`Playlist*.json`,
 * `YourLibrary.json`), ZIP archives, Exportify / generic CSV files, and M3U/M3U8 playlists.
 *
 * Enforces Zip Slip protection, entry count caps, per-entry size limits, and total uncompressed
 * size limits without writing extracted entries to disk.
 */
object LibraryExportParser {

    const val MAX_ZIP_ENTRIES = 200
    const val MAX_ZIP_ENTRY_BYTES = 25L * 1024L * 1024L
    const val MAX_ZIP_TOTAL_BYTES = 100L * 1024L * 1024L
    const val MAX_SINGLE_FILE_BYTES = 25L * 1024L * 1024L

    private val EXTERNAL_TRACK_URI_REGEX = Regex("""spotify:track:([A-Za-z0-9]{22})""", RegexOption.IGNORE_CASE)
    private val EXTERNAL_TRACK_URL_REGEX = Regex(
        """https?://open\.spotify\.com/(?:intl-[a-z-]+/)?track/([A-Za-z0-9]{22})""",
        RegexOption.IGNORE_CASE
    )
    private val WINDOWS_DRIVE_PREFIX = Regex("""^[A-Za-z]:""")

    fun parseStream(
        fileName: String,
        inputStream: InputStream,
        strictExternalCatalogOnly: Boolean = false
    ): ExportParseResult {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".zip") -> parseZip(fileName, inputStream, strictExternalCatalogOnly)
            lower.endsWith(".json") -> {
                val bytes = readBoundedBytes(inputStream, MAX_SINGLE_FILE_BYTES)
                    ?: return ExportParseResult.Error(
                        ImportError.SecurityLimitExceeded("JSON file exceeds the 25 MB safety limit.")
                    )
                parseJson(fileName, bytes.toString(Charsets.UTF_8), strictExternalCatalogOnly)
            }
            lower.endsWith(".csv") -> {
                val bytes = readBoundedBytes(inputStream, MAX_SINGLE_FILE_BYTES)
                    ?: return ExportParseResult.Error(
                        ImportError.SecurityLimitExceeded("CSV file exceeds the 25 MB safety limit.")
                    )
                parseCsv(fileName, bytes.toString(Charsets.UTF_8), strictExternalCatalogOnly)
            }
            lower.endsWith(".m3u") || lower.endsWith(".m3u8") -> {
                val bytes = readBoundedBytes(inputStream, MAX_SINGLE_FILE_BYTES)
                    ?: return ExportParseResult.Error(
                        ImportError.SecurityLimitExceeded("M3U file exceeds the 25 MB safety limit.")
                    )
                parseM3u(fileName, bytes.toString(Charsets.UTF_8), strictExternalCatalogOnly)
            }
            else -> {
                // Content sniff fallback when filename lacks a recognized extension (e.g. SAF URIs)
                val bytes = readBoundedBytes(inputStream, MAX_SINGLE_FILE_BYTES)
                    ?: return ExportParseResult.Error(
                        ImportError.SecurityLimitExceeded("File exceeds the 25 MB safety limit.")
                    )
                if (bytes.size >= 4 &&
                    bytes[0] == 0x50.toByte() &&
                    bytes[1] == 0x4B.toByte() &&
                    (bytes[2] == 0x03.toByte() || bytes[2] == 0x05.toByte())
                ) {
                    parseZip(fileName, bytes.inputStream(), strictExternalCatalogOnly)
                } else {
                    val text = stripBom(bytes.toString(Charsets.UTF_8))
                    val trimmed = text.trimStart()
                    when {
                        trimmed.startsWith("{") -> parseJson(fileName, text, strictExternalCatalogOnly)
                        trimmed.startsWith("#EXTM3U", ignoreCase = true) ||
                            trimmed.startsWith("#EXTINF:", ignoreCase = true) ->
                            parseM3u(fileName, text, strictExternalCatalogOnly)
                        else -> parseCsv(fileName, text, strictExternalCatalogOnly)
                    }
                }
            }
        }
    }

    fun parseZip(
        fileName: String,
        inputStream: InputStream,
        strictExternalCatalogOnly: Boolean = false
    ): ExportParseResult {
        val playlists = mutableListOf<ImportedPlaylist>()
        val likedSongs = mutableListOf<ImportedTrack>()
        val sourceLabels = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        var entryCount = 0
        var totalUncompressedBytes = 0L

        try {
            ZipInputStream(inputStream).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val rawName = entry.name.orEmpty()

                    if (isUnsafeZipEntryName(rawName)) {
                        return ExportParseResult.Error(
                            ImportError.SecurityLimitExceeded(
                                "Blocked unsafe archive path in $fileName."
                            )
                        )
                    }

                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        return ExportParseResult.Error(
                            ImportError.SecurityLimitExceeded(
                                "Archive $fileName exceeds the maximum of $MAX_ZIP_ENTRIES entries."
                            )
                        )
                    }

                    if (entry.isDirectory || isMacMetadataEntry(rawName)) {
                        zis.closeEntry()
                        continue
                    }

                    val leafName = rawName.substringAfterLast('/').substringAfterLast('\\')
                    val lower = leafName.lowercase(Locale.ROOT)
                    val isSupported = lower.endsWith(".json") ||
                        lower.endsWith(".csv") ||
                        lower.endsWith(".m3u") ||
                        lower.endsWith(".m3u8")

                    if (!isSupported) {
                        zis.closeEntry()
                        continue
                    }

                    val declaredSize = entry.size
                    if (declaredSize > MAX_ZIP_ENTRY_BYTES) {
                        return ExportParseResult.Error(
                            ImportError.SecurityLimitExceeded(
                                "Archive entry $leafName exceeds the 25 MB limit."
                            )
                        )
                    }

                    val remainingBudget = MAX_ZIP_TOTAL_BYTES - totalUncompressedBytes
                    val entryLimit = minOf(MAX_ZIP_ENTRY_BYTES, remainingBudget)
                    if (entryLimit <= 0L) {
                        return ExportParseResult.Error(
                            ImportError.SecurityLimitExceeded(
                                "Archive $fileName exceeds the 100 MB total uncompressed limit."
                            )
                        )
                    }

                    val bytes = readBoundedBytes(zis, entryLimit)
                        ?: return ExportParseResult.Error(
                            ImportError.SecurityLimitExceeded(
                                "Archive $fileName exceeded size safety limits while reading $leafName."
                            )
                        )
                    totalUncompressedBytes += bytes.size.toLong()
                    if (totalUncompressedBytes > MAX_ZIP_TOTAL_BYTES) {
                        return ExportParseResult.Error(
                            ImportError.SecurityLimitExceeded(
                                "Archive $fileName exceeds the 100 MB total uncompressed limit."
                            )
                        )
                    }

                    val text = bytes.toString(Charsets.UTF_8)
                    val innerResult = when {
                        lower.endsWith(".json") -> parseJson(leafName, text, strictExternalCatalogOnly)
                        lower.endsWith(".csv") -> parseCsv(leafName, text, strictExternalCatalogOnly)
                        else -> parseM3u(leafName, text, strictExternalCatalogOnly)
                    }

                    if (innerResult is ExportParseResult.Success) {
                        playlists += innerResult.bundle.playlists
                        likedSongs += innerResult.bundle.likedSongs
                        sourceLabels += innerResult.bundle.sourceLabels
                        warnings += innerResult.bundle.warnings
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: Exception) {
            return ExportParseResult.Error(
                ImportError.InvalidExportFile("Could not read ZIP archive $fileName: ${e.message ?: "corrupt archive"}")
            )
        }

        val merged = mergeBundles(
            listOf(
                ParsedExportBundle(
                    playlists = playlists,
                    likedSongs = likedSongs,
                    sourceLabels = sourceLabels.ifEmpty { listOf(fileName) },
                    warnings = warnings
                )
            )
        )
        return if (merged.isEmpty) {
            ExportParseResult.Error(ImportError.InvalidExportFile())
        } else {
            ExportParseResult.Success(merged)
        }
    }

    fun parseJson(
        fileName: String,
        content: String,
        strictExternalCatalogOnly: Boolean = false
    ): ExportParseResult {
        val cleaned = stripBom(content).trim()
        if (!cleaned.startsWith("{")) {
            return ExportParseResult.Error(ImportError.InvalidExportFile())
        }
        val root = runCatching { JSONObject(cleaned) }.getOrNull()
            ?: return ExportParseResult.Error(ImportError.InvalidExportFile("Malformed JSON in $fileName."))

        // Case 1: Spotify Account Data Playlist*.json
        val playlistsArray = root.optJSONArray("playlists")
        if (playlistsArray != null) {
            val parsedPlaylists = parseExternalPlaylistsJson(playlistsArray)
            if (parsedPlaylists.isNotEmpty()) {
                return ExportParseResult.Success(
                    ParsedExportBundle(
                        playlists = parsedPlaylists,
                        sourceLabels = listOf(fileName)
                    )
                )
            }
        }

        // Case 2: Spotify Account Data YourLibrary.json
        val tracksArray = root.optJSONArray("tracks")
        if (tracksArray != null) {
            val liked = parseYourLibraryJson(root, tracksArray, strictExternalCatalogOnly)
            if (liked.isNotEmpty()) {
                return ExportParseResult.Success(
                    ParsedExportBundle(
                        likedSongs = liked,
                        sourceLabels = listOf(fileName)
                    )
                )
            }
        }

        return ExportParseResult.Error(ImportError.InvalidExportFile())
    }

    fun parseCsv(
        fileName: String,
        content: String,
        strictExternalCatalogOnly: Boolean = false
    ): ExportParseResult {
        val cleaned = stripBom(content)
        if (cleaned.isBlank()) return ExportParseResult.Error(ImportError.InvalidExportFile())

        val delimiter = detectCsvDelimiter(cleaned)
        val rows = parseRfc4180Csv(cleaned, delimiter)
        if (rows.size < 2) return ExportParseResult.Error(ImportError.InvalidExportFile())

        val headerRow = rows.first().map { normalizeSpaces(it).lowercase(Locale.ROOT) }
        val titleCol = findColumnIndex(headerRow, listOf("track name", "song name", "track", "title", "song"))
        val artistCol = findColumnIndex(
            headerRow,
            listOf("artist name(s)", "artist names", "artist name", "artists", "artist")
        )
        if (titleCol < 0 || artistCol < 0) {
            return ExportParseResult.Error(ImportError.InvalidExportFile())
        }

        val uriCol = findColumnIndex(headerRow, listOf("track uri", "spotify uri", "uri", "track id", "spotify id"))
        val albumCol = findColumnIndex(headerRow, listOf("album name", "album"))
        val durationMsCol = findColumnIndex(
            headerRow,
            listOf("duration (ms)", "track duration (ms)", "duration ms", "duration_ms")
        )
        val durationCol = if (durationMsCol >= 0) -1 else findColumnIndex(headerRow, listOf("duration", "length"))
        val addedAtCol = findColumnIndex(headerRow, listOf("added at", "added date", "added"))
        val playlistCol = findColumnIndex(headerRow, listOf("playlist name", "playlist"))

        val hasExportifySignature = uriCol >= 0 ||
            headerRow.contains("artist name(s)") ||
            (headerRow.contains("track name") && (headerRow.contains("duration (ms)") || headerRow.contains("album name")))

        var sawExternalUriValue = false
        val groupedByPlaylist = LinkedHashMap<String, MutableList<ImportedTrack>>()
        val defaultPlaylistName = derivePlaylistNameFromFile(fileName)
        val fileLooksLikeLiked = isLikedSongsName(defaultPlaylistName)

        for (rowIndex in 1 until rows.size) {
            val row = rows[rowIndex]
            if (row.all { it.isBlank() }) continue

            val title = normalizeSpaces(row.getOrNull(titleCol))
            val rawArtist = normalizeSpaces(row.getOrNull(artistCol))
            if (title.isBlank()) continue

            // Exportify separates multiple artists with semicolons (e.g. "Artist A;Artist B")
            val artist = rawArtist
                .split(';')
                .map { normalizeSpaces(it) }
                .filter { it.isNotEmpty() }
                .joinToString(", ")

            val album = albumCol.takeIf { it >= 0 }
                ?.let { normalizeSpaces(row.getOrNull(it)).ifBlank { null } }

            val rawUri = uriCol.takeIf { it >= 0 }?.let { row.getOrNull(it)?.trim().orEmpty() }.orEmpty()
            val externalId = extractExternalTrackId(rawUri)
            if (externalId != null || rawUri.startsWith("spotify:", ignoreCase = true)) {
                sawExternalUriValue = true
            }
            val isLocal = rawUri.startsWith("spotify:local:", ignoreCase = true)

            val durationSec = when {
                durationMsCol >= 0 -> {
                    val ms = row.getOrNull(durationMsCol)?.trim()?.toLongOrNull() ?: 0L
                    (ms.coerceAtLeast(0L)) / 1000L
                }
                durationCol >= 0 -> parseFlexibleDurationSeconds(row.getOrNull(durationCol).orEmpty())
                else -> 0L
            }

            val addedAtMillis = addedAtCol.takeIf { it >= 0 }
                ?.let { parseIsoDateToMillis(row.getOrNull(it).orEmpty()) }

            val track = ImportedTrack(
                title = title,
                artist = artist,
                album = album,
                durationSeconds = durationSec,
                externalId = externalId,
                sourceUrl = externalId?.let { "${DeferredTrackResolutionPolicy.SOURCE_EXTERNAL_TRACK}$it" }
                    ?: DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
                isLocal = isLocal,
                addedAtMillis = addedAtMillis,
                source = ImportSource.EXTERNAL_EXPORT
            )

            val targetPlaylist = playlistCol.takeIf { it >= 0 }
                ?.let { normalizeSpaces(row.getOrNull(it)).ifBlank { null } }
                ?: defaultPlaylistName
            groupedByPlaylist.getOrPut(targetPlaylist) { mutableListOf() }.add(track)
        }

        if (strictExternalCatalogOnly && !hasExportifySignature && !sawExternalUriValue) {
            return ExportParseResult.Error(ImportError.InvalidExportFile())
        }

        val playlists = mutableListOf<ImportedPlaylist>()
        val likedSongs = mutableListOf<ImportedTrack>()

        for ((name, tracks) in groupedByPlaylist) {
            if (tracks.isEmpty()) continue
            if ((playlistCol >= 0 && isLikedSongsName(name)) || (playlistCol < 0 && fileLooksLikeLiked)) {
                likedSongs += tracks
            } else {
                playlists += ImportedPlaylist(
                    externalId = stableExportPlaylistId(name),
                    source = ImportSource.EXTERNAL_EXPORT,
                    name = name,
                    tracks = tracks
                )
            }
        }

        if (playlists.isEmpty() && likedSongs.isEmpty()) {
            return ExportParseResult.Error(ImportError.InvalidExportFile())
        }

        return ExportParseResult.Success(
            ParsedExportBundle(
                playlists = playlists,
                likedSongs = likedSongs,
                sourceLabels = listOf(fileName)
            )
        )
    }

    fun parseM3u(
        fileName: String,
        content: String,
        strictExternalCatalogOnly: Boolean = false
    ): ExportParseResult {
        val cleaned = stripBom(content)
        val lines = cleaned.lineSequence().map { it.trim() }.toList()
        if (lines.isEmpty()) return ExportParseResult.Error(ImportError.InvalidExportFile())

        val hasExtM3uHeader = lines.firstOrNull { it.isNotEmpty() }?.startsWith("#EXTM3U", ignoreCase = true) == true
        var playlistName = derivePlaylistNameFromFile(fileName)
        var pendingDuration = 0L
        var pendingTitle = ""
        var pendingArtist = ""
        var hasPendingExtInf = false
        var sawExternalRef = false
        val tracks = mutableListOf<ImportedTrack>()

        fun flushPending(pathLine: String?) {
            if (!hasPendingExtInf) return
            val externalId = pathLine?.let(::extractExternalTrackId)
            if (externalId != null || pathLine?.contains("spotify", ignoreCase = true) == true) {
                sawExternalRef = true
            }
            if (pendingTitle.isNotBlank()) {
                tracks += ImportedTrack(
                    title = pendingTitle,
                    artist = pendingArtist,
                    durationSeconds = pendingDuration.coerceAtLeast(0L),
                    externalId = externalId,
                    sourceUrl = externalId?.let { "${DeferredTrackResolutionPolicy.SOURCE_EXTERNAL_TRACK}$it" }
                        ?: DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
                    isLocal = externalId == null,
                    source = ImportSource.EXTERNAL_EXPORT
                )
            }
            hasPendingExtInf = false
            pendingDuration = 0L
            pendingTitle = ""
            pendingArtist = ""
        }

        for (line in lines) {
            if (line.isEmpty()) continue
            when {
                line.startsWith("#PLAYLIST:", ignoreCase = true) -> {
                    val custom = normalizeSpaces(line.substring("#PLAYLIST:".length))
                    if (custom.isNotBlank()) playlistName = custom
                }
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    if (hasPendingExtInf) flushPending(null)
                    val payload = line.substring("#EXTINF:".length)
                    val commaIdx = payload.indexOf(',')
                    val durPart = if (commaIdx >= 0) payload.substring(0, commaIdx).trim() else payload.trim()
                    val labelPart = if (commaIdx >= 0) normalizeSpaces(payload.substring(commaIdx + 1)) else ""
                    pendingDuration = durPart.substringBefore(' ').toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                    val (parsedTitle, parsedArtist) = TrackTitleParser.parse(labelPart)
                    pendingTitle = parsedTitle.ifBlank { labelPart }
                    pendingArtist = parsedArtist
                    hasPendingExtInf = true
                }
                line.startsWith("#") -> Unit
                else -> {
                    if (hasPendingExtInf) {
                        flushPending(line)
                    }
                }
            }
        }
        if (hasPendingExtInf) flushPending(null)

        if (tracks.isEmpty()) return ExportParseResult.Error(ImportError.InvalidExportFile())
        if (strictExternalCatalogOnly) {
            val fileMentionsExternalCatalog = fileName.contains("spotify", ignoreCase = true)
            if (!hasExtM3uHeader || (!sawExternalRef && !fileMentionsExternalCatalog)) {
                return ExportParseResult.Error(ImportError.InvalidExportFile())
            }
        }

        val liked = isLikedSongsName(playlistName)
        return ExportParseResult.Success(
            if (liked) {
                ParsedExportBundle(likedSongs = tracks, sourceLabels = listOf(fileName))
            } else {
                ParsedExportBundle(
                    playlists = listOf(
                        ImportedPlaylist(
                            externalId = stableExportPlaylistId(playlistName),
                            source = ImportSource.EXTERNAL_EXPORT,
                            name = playlistName,
                            tracks = tracks
                        )
                    ),
                    sourceLabels = listOf(fileName)
                )
            }
        )
    }

    fun mergeBundles(bundles: List<ParsedExportBundle>): ParsedExportBundle {
        val playlistsByKey = LinkedHashMap<String, ImportedPlaylist>()
        val allLiked = mutableListOf<ImportedTrack>()
        val sourceLabels = LinkedHashSet<String>()
        val warnings = LinkedHashSet<String>()

        for (bundle in bundles) {
            sourceLabels += bundle.sourceLabels
            warnings += bundle.warnings
            allLiked += bundle.likedSongs
            for (playlist in bundle.playlists) {
                val key = "${playlist.source.name}:${playlist.externalId}"
                val existing = playlistsByKey[key]
                if (existing == null) {
                    val (deduped, _) = ImportedTrackMatchPolicy.deduplicateTracks(playlist.tracks)
                    if (deduped.isNotEmpty()) {
                        playlistsByKey[key] = playlist.copy(tracks = deduped)
                    }
                } else {
                    val (mergedTracks, _) = ImportedTrackMatchPolicy.deduplicateTracks(
                        existing.tracks + playlist.tracks
                    )
                    playlistsByKey[key] = existing.copy(
                        description = existing.description ?: playlist.description,
                        artworkUrl = existing.artworkUrl ?: playlist.artworkUrl,
                        tracks = mergedTracks
                    )
                }
            }
        }

        val (dedupedLiked, _) = ImportedTrackMatchPolicy.deduplicateTracks(allLiked)
        return ParsedExportBundle(
            playlists = playlistsByKey.values.toList(),
            likedSongs = dedupedLiked,
            sourceLabels = sourceLabels.toList(),
            warnings = warnings.toList()
        )
    }

    fun buildMigrationPlan(bundle: ParsedExportBundle): LibraryMigrationPlan? {
        val merged = mergeBundles(listOf(bundle))
        if (merged.isEmpty) return null
        val fingerprint = buildString {
            append(merged.likedSongs.size).append('|')
            merged.likedSongs.take(10).forEach { append(it.artist).append(':').append(it.title).append(';') }
            merged.playlists.forEach { pl ->
                append(pl.externalId).append(':').append(pl.tracks.size).append(';')
            }
        }
        val planId = "sp-mig-${sha256Hex(fingerprint).take(16)}"
        val summary = merged.sourceLabels.take(3).joinToString(", ")
        return LibraryMigrationPlan(
            planId = planId,
            playlists = merged.playlists,
            likedSongs = merged.likedSongs,
            sourceSummary = summary,
            warnings = merged.warnings
        )
    }

    internal fun isUnsafeZipEntryName(entryName: String): Boolean {
        if (entryName.isBlank()) return true
        if (entryName.contains('\u0000')) return true
        if (entryName.startsWith("/") || entryName.startsWith("\\")) return true
        if (WINDOWS_DRIVE_PREFIX.containsMatchIn(entryName)) return true
        val segments = entryName.split('/', '\\')
        return segments.any { it == ".." }
    }

    /**
     * Full RFC-4180 CSV parser supporting quoted fields containing commas, escaped double quotes
     * (`""`), embedded newlines inside quotes, and both CRLF and LF line endings.
     */
    internal fun parseRfc4180Csv(content: String, delimiter: Char = ','): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var currentRow = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val len = content.length

        while (i < len) {
            val ch = content[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < len && content[i + 1] == '"') {
                        field.append('"')
                        i += 2
                    } else {
                        inQuotes = false
                        i++
                    }
                } else {
                    field.append(ch)
                    i++
                }
            } else {
                when (ch) {
                    '"' -> {
                        if (field.isEmpty()) {
                            inQuotes = true
                        } else {
                            field.append(ch)
                        }
                        i++
                    }
                    delimiter -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        i++
                    }
                    '\r' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                        if (i + 1 < len && content[i + 1] == '\n') i += 2 else i++
                    }
                    '\n' -> {
                        currentRow.add(field.toString())
                        field.setLength(0)
                        rows.add(currentRow)
                        currentRow = mutableListOf()
                        i++
                    }
                    else -> {
                        field.append(ch)
                        i++
                    }
                }
            }
        }

        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(field.toString())
            rows.add(currentRow)
        }
        return rows
    }

    private fun parseExternalPlaylistsJson(playlistsArray: JSONArray): List<ImportedPlaylist> {
        val result = mutableListOf<ImportedPlaylist>()
        for (i in 0 until playlistsArray.length()) {
            val playlistObj = playlistsArray.optJSONObject(i) ?: continue
            val name = normalizeSpaces(playlistObj.optCleanString("name"))
            val items = playlistObj.optJSONArray("items") ?: playlistObj.optJSONArray("tracks") ?: continue
            if (name.isBlank()) continue

            val description = normalizeSpaces(playlistObj.optCleanString("description")).ifBlank { null }
            val tracks = mutableListOf<ImportedTrack>()

            for (j in 0 until items.length()) {
                val entry = items.optJSONObject(j) ?: continue
                val addedAt = parseIsoDateToMillis(entry.optCleanString("addedDate"))

                val trackObj = entry.optJSONObject("track")
                if (trackObj != null) {
                    val title = normalizeSpaces(
                        trackObj.optCleanString("trackName").ifBlank { trackObj.optCleanString("name") }
                    )
                    val artist = normalizeSpaces(
                        trackObj.optCleanString("artistName").ifBlank { trackObj.optCleanString("artist") }
                    )
                    if (title.isNotBlank()) {
                        val album = normalizeSpaces(
                            trackObj.optCleanString("albumName").ifBlank { trackObj.optCleanString("album") }
                        ).ifBlank { null }
                        val rawUri = trackObj.optCleanString("trackUri").ifBlank { trackObj.optCleanString("uri") }
                        val externalId = extractExternalTrackId(rawUri)
                        tracks += ImportedTrack(
                            title = title,
                            artist = artist,
                            album = album,
                            externalId = externalId,
                            sourceUrl = externalId?.let { "${DeferredTrackResolutionPolicy.SOURCE_EXTERNAL_TRACK}$it" }
                                ?: DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
                            isLocal = false,
                            addedAtMillis = addedAt,
                            source = ImportSource.EXTERNAL_EXPORT
                        )
                    }
                    continue
                }

                val localTrackObj = entry.optJSONObject("localTrack")
                if (localTrackObj != null) {
                    val uri = localTrackObj.optCleanString("uri").trim()
                    val parsedLocal = ExternalPlaylistParser.parseLocalTrackUri(uri)
                    val title = normalizeSpaces(localTrackObj.optCleanString("trackName"))
                        .ifBlank { parsedLocal?.title.orEmpty() }
                    val artist = normalizeSpaces(localTrackObj.optCleanString("artistName"))
                        .ifBlank { parsedLocal?.artist.orEmpty() }
                    val album = normalizeSpaces(localTrackObj.optCleanString("albumName"))
                        .ifBlank { parsedLocal?.album.orEmpty() }
                        .ifBlank { null }
                    if (title.isNotBlank()) {
                        tracks += ImportedTrack(
                            title = title,
                            artist = artist,
                            album = album,
                            durationSeconds = parsedLocal?.durationSeconds ?: 0L,
                            externalId = null,
                            sourceUrl = DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
                            isLocal = true,
                            addedAtMillis = addedAt,
                            source = ImportSource.EXTERNAL_EXPORT
                        )
                    }
                }
            }

            if (tracks.isNotEmpty()) {
                result += ImportedPlaylist(
                    externalId = stableExportPlaylistId(name),
                    source = ImportSource.EXTERNAL_EXPORT,
                    name = name,
                    description = description,
                    tracks = tracks
                )
            }
        }
        return result
    }

    private fun parseYourLibraryJson(
        root: JSONObject,
        tracksArray: JSONArray,
        strictExternalCatalogOnly: Boolean
    ): List<ImportedTrack> {
        val hasLibrarySiblingKeys = root.has("albums") ||
            root.has("shows") ||
            root.has("episodes") ||
            root.has("bannedTracks") ||
            root.has("artists")

        val tracks = mutableListOf<ImportedTrack>()
        var sawExternalUri = false

        for (i in 0 until tracksArray.length()) {
            val obj = tracksArray.optJSONObject(i) ?: continue
            val title = normalizeSpaces(obj.optCleanString("track").ifBlank { obj.optCleanString("trackName") })
            val artist = normalizeSpaces(obj.optCleanString("artist").ifBlank { obj.optCleanString("artistName") })
            if (title.isBlank() || artist.isBlank()) continue

            val album = normalizeSpaces(obj.optCleanString("album").ifBlank { obj.optCleanString("albumName") }).ifBlank { null }
            val uri = obj.optCleanString("uri").ifBlank { obj.optCleanString("trackUri") }.trim()
            val externalId = extractExternalTrackId(uri)
            if (externalId != null || uri.startsWith("spotify:", ignoreCase = true)) {
                sawExternalUri = true
            }
            tracks += ImportedTrack(
                title = title,
                artist = artist,
                album = album,
                externalId = externalId,
                sourceUrl = externalId?.let { "${DeferredTrackResolutionPolicy.SOURCE_EXTERNAL_TRACK}$it" }
                    ?: DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
                isLocal = uri.startsWith("spotify:local:", ignoreCase = true),
                source = ImportSource.EXTERNAL_EXPORT
            )
        }

        if (strictExternalCatalogOnly && !sawExternalUri && !hasLibrarySiblingKeys) {
            return emptyList()
        }
        return tracks
    }

    private fun readBoundedBytes(inputStream: InputStream, maxBytes: Long): ByteArray? {
        val buffer = ByteArray(16 * 1024)
        val out = ByteArrayOutputStream()
        var total = 0L
        while (true) {
            val read = inputStream.read(buffer)
            if (read < 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    private fun isMacMetadataEntry(name: String): Boolean {
        val normalized = name.replace('\\', '/')
        val leaf = normalized.substringAfterLast('/')
        return normalized.startsWith("__MACOSX/") || leaf.startsWith("._") || leaf == ".DS_Store"
    }

    private fun detectCsvDelimiter(content: String): Char {
        val firstLine = content.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
        var commas = 0
        var semicolons = 0
        var inQuotes = false
        for (ch in firstLine) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                !inQuotes && ch == ',' -> commas++
                !inQuotes && ch == ';' -> semicolons++
            }
        }
        return if (commas == 0 && semicolons > 0) ';' else ','
    }

    private fun findColumnIndex(headers: List<String>, aliases: List<String>): Int {
        for (alias in aliases) {
            val idx = headers.indexOfFirst { it == alias }
            if (idx >= 0) return idx
        }
        return -1
    }

    private fun extractExternalTrackId(raw: String): String? {
        if (raw.isBlank()) return null
        EXTERNAL_TRACK_URI_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        EXTERNAL_TRACK_URL_REGEX.find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        val trimmed = raw.trim()
        return trimmed.takeIf { it.matches(Regex("^[A-Za-z0-9]{22}$")) }
    }

    private fun parseFlexibleDurationSeconds(raw: String): Long {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return 0L
        trimmed.toLongOrNull()?.let { numeric ->
            return if (numeric > 10_000L) numeric / 1000L else numeric.coerceAtLeast(0L)
        }
        return VideoPlaylistParser.parseDurationSeconds(trimmed)
    }

    private fun parseIsoDateToMillis(raw: String): Long? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null") return null
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd"
        )
        for (pattern in patterns) {
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.ROOT).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }.parse(trimmed)?.time
            }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    private fun derivePlaylistNameFromFile(fileName: String): String {
        val leaf = fileName.substringAfterLast('/').substringAfterLast('\\')
        val withoutExt = leaf.substringBeforeLast('.')
        return normalizeSpaces(withoutExt.replace('_', ' ')).ifBlank { "Imported Playlist" }
    }

    private fun isLikedSongsName(name: String): Boolean {
        val lower = normalizeSpaces(name).lowercase(Locale.ROOT)
        return lower == "liked songs" ||
            lower == "liked tracks" ||
            lower == "saved tracks" ||
            lower == "your library" ||
            lower == "yourlibrary"
    }

    private fun stableExportPlaylistId(playlistName: String): String {
        val normalized = normalizeSpaces(playlistName).lowercase(Locale.ROOT)
        return "export:${sha256Hex(normalized).take(16)}"
    }

    private fun stripBom(text: String): String =
        if (text.startsWith("\uFEFF")) text.substring(1) else text
}
