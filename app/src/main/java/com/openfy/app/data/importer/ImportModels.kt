package com.openfy.app.data.importer

import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.security.MessageDigest

enum class ImportSource(val label: String) {
    EXTERNAL_PLAYLIST("Spotify"),
    VIDEO_MUSIC_PLAYLIST("YouTube Music"),
    VIDEO_PLAYLIST("YouTube"),
    EXTERNAL_EXPORT("Spotify Export");

    companion object {
        /** Reads both current and legacy enum names from persisted import data. */
        fun fromStoredName(raw: String?): ImportSource? {
            if (raw.isNullOrBlank()) return null
            return entries.firstOrNull { it.name == raw }
                ?: when (raw) {
                    "SPOTIFY" -> EXTERNAL_PLAYLIST
                    "YOUTUBE_MUSIC" -> VIDEO_MUSIC_PLAYLIST
                    "YOUTUBE" -> VIDEO_PLAYLIST
                    "SPOTIFY_EXPORT" -> EXTERNAL_EXPORT
                    else -> null
                }
        }
    }
}

sealed class ImportError(val userMessage: String) {
    data class UnsupportedUrlType(
        val detail: String = "Only playlist links can be imported."
    ) : ImportError(detail)

    data class InvalidUrl(
        val detail: String = "Enter a valid Spotify or YouTube playlist link."
    ) : ImportError(detail)

    data class PrivatePlaylist(
        val detail: String = "This playlist is private or unavailable. Make it public or import a Spotify export file."
    ) : ImportError(detail)

    data class NotFound(
        val detail: String = "Playlist not found or unavailable."
    ) : ImportError(detail)

    data class EmptyPlaylist(
        val detail: String = "This playlist has no importable tracks."
    ) : ImportError(detail)

    data class NetworkError(
        val detail: String = "Network error while fetching the playlist. Check your connection and try again."
    ) : ImportError(detail)

    data class RateLimited(
        val detail: String = "Provider rate-limited this request. Wait a moment and try again."
    ) : ImportError(detail)

    data class OfflineMode(
        val detail: String = "Turn off Offline Only mode to import playlists from links."
    ) : ImportError(detail)

    data class ParseError(
        val detail: String = "Could not read playlist metadata from the source."
    ) : ImportError(detail)

    data class InvalidExportFile(
        val detail: String = "No valid Spotify playlists or liked songs were found in the selected files."
    ) : ImportError(detail)

    data class SecurityLimitExceeded(
        val detail: String = "Export archive exceeded safety limits and could not be imported."
    ) : ImportError(detail)

    data class Cancelled(
        val detail: String = "Import cancelled."
    ) : ImportError(detail)
}

data class ImportedTrack(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSeconds: Long = 0L,
    val thumbnailUrl: String? = null,
    val externalId: String? = null,
    val sourceUrl: String? = null,
    val isLocal: Boolean = false,
    val addedAtMillis: Long? = null,
    val source: ImportSource = ImportSource.EXTERNAL_PLAYLIST
)

data class ImportedPlaylist(
    val externalId: String,
    val source: ImportSource,
    val name: String,
    val description: String? = null,
    val ownerName: String? = null,
    val artworkUrl: String? = null,
    val sourceUrl: String? = null,
    val tracks: List<ImportedTrack>,
    val totalExpectedTracks: Int? = null,
    val partialImportNote: String? = null
)

sealed class PlaylistFetchResult {
    data class Success(val playlist: ImportedPlaylist) : PlaylistFetchResult()
    data class Failure(val error: ImportError) : PlaylistFetchResult()
}

sealed class UrlImportOutcome {
    data class Success(
        val playlistId: String,
        val playlistName: String,
        val source: ImportSource,
        val addedTracks: Int,
        val totalTracks: Int,
        val skippedDuplicates: Int,
        val matchedLocalTracks: Int,
        val updatedExistingPlaylist: Boolean,
        val partialImportNote: String? = null
    ) : UrlImportOutcome()

    data class Failure(val error: ImportError) : UrlImportOutcome()
}

data class ImportPlaylistUiState(
    val loading: Boolean = false,
    val statusText: String? = null,
    val errorMessage: String? = null,
    val success: UrlImportOutcome.Success? = null
)

enum class ExportFormat {
    EXTERNAL_PLAYLIST_JSON,
    EXTERNAL_LIBRARY_JSON,
    EXPORTIFY_CSV,
    GENERIC_CSV,
    M3U,
    ZIP_ARCHIVE
}

data class ParsedExportBundle(
    val playlists: List<ImportedPlaylist> = emptyList(),
    val likedSongs: List<ImportedTrack> = emptyList(),
    val sourceLabels: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val totalTracks: Int get() = likedSongs.size + playlists.sumOf { it.tracks.size }
    val isEmpty: Boolean get() = playlists.isEmpty() && likedSongs.isEmpty()
}

data class LibraryMigrationPlan(
    val planId: String,
    val playlists: List<ImportedPlaylist>,
    val likedSongs: List<ImportedTrack>,
    val sourceSummary: String = "",
    val warnings: List<String> = emptyList()
) {
    val playlistCount: Int get() = playlists.size
    val likedSongCount: Int get() = likedSongs.size
    val totalTrackCount: Int get() = likedSongs.size + playlists.sumOf { it.tracks.size }
    val isEmpty: Boolean get() = playlists.isEmpty() && likedSongs.isEmpty()
}

data class MigrationDetectionResult(
    val plan: LibraryMigrationPlan?,
    val scannedLocations: Int = 0,
    val matchedFiles: List<String> = emptyList(),
    val warnings: List<String> = emptyList()
) {
    val found: Boolean get() = plan != null && !plan.isEmpty
}

data class MigrationProgress(
    val stageLabel: String,
    val completedSteps: Int,
    val totalSteps: Int,
    val importedLikedSongs: Int,
    val importedPlaylists: Int,
    val importedPlaylistTracks: Int
) {
    val fraction: Float
        get() = if (totalSteps <= 0) 0f else (completedSteps.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f)
}

data class MigrationSummary(
    val likedSongsAdded: Int,
    val likedSongsSkipped: Int,
    val playlistsCreated: Int,
    val playlistsUpdated: Int,
    val playlistTracksAdded: Int,
    val playlistTracksSkipped: Int,
    val localLibraryMatches: Int,
    val cancelled: Boolean = false,
    val warnings: List<String> = emptyList()
) {
    val totalAddedTracks: Int get() = likedSongsAdded + playlistTracksAdded
}

sealed class MigrationPromptState {
    data class Detected(
        val plan: LibraryMigrationPlan,
        val matchedFiles: List<String> = emptyList()
    ) : MigrationPromptState()

    data class ResumePending(
        val plan: LibraryMigrationPlan,
        val completedLikedCount: Int,
        val completedPlaylistKeys: Set<String>
    ) : MigrationPromptState()
}

sealed class LibraryMigrationDialogState {
    data object Hidden : LibraryMigrationDialogState()
    data class PromptDetected(
        val plan: LibraryMigrationPlan,
        val matchedFiles: List<String> = emptyList()
    ) : LibraryMigrationDialogState()

    data class PromptResume(
        val plan: LibraryMigrationPlan,
        val completedLikedCount: Int,
        val completedPlaylistCount: Int
    ) : LibraryMigrationDialogState()

    data class Running(val progress: MigrationProgress) : LibraryMigrationDialogState()
    data class Completed(val summary: MigrationSummary) : LibraryMigrationDialogState()
    data class Error(val message: String) : LibraryMigrationDialogState()
}

object PlaylistUrlDetector {
    fun detectSource(rawInput: String): ImportSource? {
        if (rawInput.isBlank()) return null
        return when (ExternalPlaylistUrlParser.parse(rawInput)) {
            is ExternalPlaylistUrlParseResult.Playlist,
            is ExternalPlaylistUrlParseResult.ShortLink -> ImportSource.EXTERNAL_PLAYLIST
            is ExternalPlaylistUrlParseResult.Error -> ImportSource.EXTERNAL_PLAYLIST
            ExternalPlaylistUrlParseResult.NotExternalPlaylist -> when (val yt = VideoPlaylistUrlParser.parse(rawInput)) {
                is YouTubeUrlParseResult.Playlist -> yt.source
                is YouTubeUrlParseResult.Error -> {
                    val lower = rawInput.lowercase()
                    if (lower.contains("music.youtube.com")) ImportSource.VIDEO_MUSIC_PLAYLIST else ImportSource.VIDEO_PLAYLIST
                }
                YouTubeUrlParseResult.NotVideoPlaylist -> null
            }
        }
    }
}

internal fun normalizeSpaces(raw: String?): String {
    if (raw.isNullOrEmpty()) return ""
    return raw
        .replace('\u00A0', ' ')
        .replace('\u2007', ' ')
        .replace('\u202F', ' ')
        .replace("\u200B", "")
        .replace('\uFEFF', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
}

internal fun org.json.JSONObject.optCleanString(key: String): String =
    if (isNull(key)) "" else optString(key, "")

internal fun sha256Hex(input: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

internal suspend fun <T> OkHttpClient.executeCancellable(
    request: Request,
    block: (Response) -> T
): T = suspendCancellableCoroutine { cont ->
    val call = newCall(request)
    cont.invokeOnCancellation {
        runCatching { call.cancel() }
    }
    call.enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (cont.isCancelled) return
            cont.resumeWith(Result.failure(e))
        }

        override fun onResponse(call: Call, response: Response) {
            if (cont.isCancelled) {
                response.close()
                return
            }
            try {
                val result = response.use(block)
                if (!cont.isCancelled) {
                    cont.resumeWith(Result.success(result))
                }
            } catch (t: Throwable) {
                if (!cont.isCancelled) {
                    cont.resumeWith(Result.failure(t))
                }
            }
        }
    })
}
