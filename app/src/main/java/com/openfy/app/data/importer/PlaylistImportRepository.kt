package com.openfy.app.data.importer

import android.content.Context
import android.net.Uri
import com.openfy.app.data.db.DownloadedTrackDao
import com.openfy.app.data.db.DownloadedTrackEntity
import com.openfy.app.data.db.FavoriteTrackDao
import com.openfy.app.data.db.FavoriteTrackEntity
import com.openfy.app.data.db.PlaylistDao
import com.openfy.app.data.db.PlaylistEntity
import com.openfy.app.data.db.PlaylistTrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Coordinates Spotify & YouTube playlist link imports, safe Spotify export discovery, and
 * crash-resumable migration into Room (`PlaylistDao` and `FavoriteTrackDao`) while preserving all
 * existing user data and linking tracks already downloaded in the local library.
 */
class PlaylistImportRepository(
    private val context: Context,
    private val playlistDao: PlaylistDao,
    private val favoriteDao: FavoriteTrackDao,
    private val downloadedDao: DownloadedTrackDao,
    private val externalImporter: ExternalPlaylistImporter = ExternalPlaylistImporter(),
    private val videoImporter: VideoPlaylistImporter = VideoPlaylistImporter(),
    private val exportDetector: LibraryExportDetector = LibraryExportDetector(),
    private val registryStore: ImportRegistryStore = ImportRegistryStore(
        context.getSharedPreferences(ImportRegistryStore.PREFS_NAME, Context.MODE_PRIVATE)
    ),
    private val checkpointStore: MigrationCheckpointStore = MigrationCheckpointStore(context)
) {

    suspend fun importFromUrl(
        rawInput: String,
        onProgress: (String) -> Unit = {}
    ): UrlImportOutcome = withContext(Dispatchers.IO) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return@withContext UrlImportOutcome.Failure(ImportError.InvalidUrl())
        }

        val fetchResult: PlaylistFetchResult = when (val sp = ExternalPlaylistUrlParser.parse(trimmed)) {
            is ExternalPlaylistUrlParseResult.Playlist,
            is ExternalPlaylistUrlParseResult.ShortLink -> externalImporter.fetchPlaylist(trimmed, onProgress)
            is ExternalPlaylistUrlParseResult.Error -> PlaylistFetchResult.Failure(sp.error)
            ExternalPlaylistUrlParseResult.NotExternalPlaylist -> when (val yt = VideoPlaylistUrlParser.parse(trimmed)) {
                is YouTubeUrlParseResult.Playlist -> videoImporter.fetchPlaylist(trimmed, onProgress)
                is YouTubeUrlParseResult.Error -> PlaylistFetchResult.Failure(yt.error)
                YouTubeUrlParseResult.NotVideoPlaylist -> PlaylistFetchResult.Failure(ImportError.InvalidUrl())
            }
        }

        val imported = when (fetchResult) {
            is PlaylistFetchResult.Success -> fetchResult.playlist
            is PlaylistFetchResult.Failure -> return@withContext UrlImportOutcome.Failure(fetchResult.error)
        }

        onProgress("Saving playlist to library...")
        val (dedupedTracks, duplicateCount) = ImportedTrackMatchPolicy.deduplicateTracks(imported.tracks)
        if (dedupedTracks.isEmpty()) {
            return@withContext UrlImportOutcome.Failure(ImportError.EmptyPlaylist())
        }

        val localIndex = buildLocalLibraryIndex(downloadedDao.allOnce())
        val mapped = mapPlaylistTracks(dedupedTracks, localIndex)

        val (playlistId, updatedExisting) = resolveOrCreatePlaylistId(imported)
        val playlistName = imported.name.trim().ifBlank { "Imported Playlist" }
        val playlistEntity = PlaylistEntity(
            id = playlistId,
            name = playlistName
        )

        val addedCount = playlistDao.upsertPlaylistWithTracks(playlistEntity, mapped.entities)
        registryStore.register(
            source = imported.source,
            externalId = imported.externalId,
            localPlaylistId = playlistId,
            playlistName = playlistName
        )

        val existingSkipped = (mapped.entities.size - addedCount).coerceAtLeast(0)
        UrlImportOutcome.Success(
            playlistId = playlistId,
            playlistName = playlistName,
            source = imported.source,
            addedTracks = addedCount,
            totalTracks = mapped.entities.size,
            skippedDuplicates = duplicateCount + existingSkipped,
            matchedLocalTracks = mapped.localMatches,
            updatedExistingPlaylist = updatedExisting,
            partialImportNote = imported.partialImportNote
        )
    }

    suspend fun inspectUris(uris: List<Uri>): MigrationDetectionResult =
        exportDetector.inspectUris(context, uris)

    suspend fun detectFirstLaunchMigration(): MigrationPromptState? = withContext(Dispatchers.IO) {
        // 1. Always check interrupted migration checkpoint first
        checkpointStore.loadCheckpoint()?.let { pending ->
            if (!pending.plan.isEmpty) {
                return@withContext MigrationPromptState.ResumePending(
                    plan = pending.plan,
                    completedLikedCount = pending.completedLikedCount,
                    completedPlaylistKeys = pending.completedPlaylistKeys
                )
            } else {
                checkpointStore.clearCheckpoint()
            }
        }

        // 2. Respect prior decline or completed migration
        if (checkpointStore.migrationDeclined || checkpointStore.migrationCompleted) {
            return@withContext null
        }

        checkpointStore.firstLaunchChecked = true
        val detection = exportDetector.detect(context)
        val plan = detection.plan
        if (plan != null && !plan.isEmpty) {
            MigrationPromptState.Detected(
                plan = plan,
                matchedFiles = detection.matchedFiles
            )
        } else {
            null
        }
    }

    suspend fun scanDeviceForExports(): MigrationDetectionResult =
        exportDetector.detect(context)

    suspend fun runMigration(
        plan: LibraryMigrationPlan,
        onProgress: (MigrationProgress) -> Unit = {}
    ): MigrationSummary = withContext(Dispatchers.IO) {
        val (dedupedLiked, initialLikedDupes) = ImportedTrackMatchPolicy.deduplicateTracks(plan.likedSongs)
        val existingCheckpoint = checkpointStore.loadCheckpoint()?.takeIf { it.plan.planId == plan.planId }

        var checkpoint = existingCheckpoint ?: MigrationCheckpoint(
            plan = plan,
            likedSongsSkipped = initialLikedDupes
        )

        // Persist checkpoint before mutating Room so process death can always resume safely
        checkpointStore.saveCheckpoint(checkpoint)

        val likedBatchCount = if (dedupedLiked.isEmpty()) {
            0
        } else {
            (dedupedLiked.size + LIKED_BATCH_SIZE - 1) / LIKED_BATCH_SIZE
        }
        val totalSteps = (likedBatchCount + plan.playlists.size).coerceAtLeast(1)
        var completedSteps = ((checkpoint.completedLikedCount + LIKED_BATCH_SIZE - 1) / LIKED_BATCH_SIZE) +
            checkpoint.completedPlaylistKeys.size

        val localIndex = buildLocalLibraryIndex(downloadedDao.allOnce())

        // Phase A: Liked Songs in atomic batches of 100 (preserving all existing favorites)
        if (dedupedLiked.isNotEmpty() && checkpoint.completedLikedCount < dedupedLiked.size) {
            val existingFavorites = favoriteDao.allOnce()
            val existingFavIds = existingFavorites.mapTo(HashSet()) { it.id }
            val existingFavKeys = existingFavorites
                .mapNotNull { ImportedTrackMatchPolicy.normalizeKey(it.artist, it.title).takeIf(String::isNotEmpty) }
                .toHashSet()

            val baseTimestamp = System.currentTimeMillis()
            var offset = checkpoint.completedLikedCount
            while (offset < dedupedLiked.size) {
                currentCoroutineContext().ensureActive()
                val end = minOf(offset + LIKED_BATCH_SIZE, dedupedLiked.size)
                onProgress(
                    MigrationProgress(
                        stageLabel = "Importing Liked Songs ($end/${dedupedLiked.size})...",
                        completedSteps = completedSteps,
                        totalSteps = totalSteps,
                        importedLikedSongs = checkpoint.likedSongsAdded,
                        importedPlaylists = checkpoint.playlistsCreated + checkpoint.playlistsUpdated,
                        importedPlaylistTracks = checkpoint.playlistTracksAdded
                    )
                )

                val batchToInsert = ArrayList<FavoriteTrackEntity>(end - offset)
                var batchSkipped = 0
                var batchLocalMatches = 0

                for (index in offset until end) {
                    val track = dedupedLiked[index]
                    val resolved = resolveTrackIdentity(track, localIndex)
                    val normKey = ImportedTrackMatchPolicy.normalizeKey(track.artist, track.title)

                    if (resolved.trackId in existingFavIds ||
                        (normKey.isNotEmpty() && normKey in existingFavKeys)
                    ) {
                        batchSkipped++
                        continue
                    }

                    existingFavIds += resolved.trackId
                    if (normKey.isNotEmpty()) existingFavKeys += normKey
                    if (resolved.matchedLocal) batchLocalMatches++

                    val addedAt = track.addedAtMillis ?: (baseTimestamp - index.toLong())
                    batchToInsert += FavoriteTrackEntity(
                        id = resolved.trackId,
                        title = track.title.ifBlank { "Untitled" },
                        artist = track.artist.ifBlank { "Unknown artist" },
                        durationSeconds = resolved.durationSeconds,
                        thumbnailUrl = resolved.thumbnailUrl,
                        sourceUrl = resolved.sourceUrl,
                        addedAt = addedAt
                    )
                }

                if (batchToInsert.isNotEmpty()) {
                    favoriteDao.insertAllIgnore(batchToInsert)
                }

                offset = end
                completedSteps = (completedSteps + 1).coerceAtMost(totalSteps)
                checkpoint = checkpoint.copy(
                    completedLikedCount = offset,
                    likedSongsAdded = checkpoint.likedSongsAdded + batchToInsert.size,
                    likedSongsSkipped = checkpoint.likedSongsSkipped + batchSkipped,
                    localLibraryMatches = checkpoint.localLibraryMatches + batchLocalMatches,
                    updatedAtMillis = System.currentTimeMillis()
                )
                checkpointStore.saveCheckpoint(checkpoint)

                onProgress(
                    MigrationProgress(
                        stageLabel = "Imported Liked Songs ($offset/${dedupedLiked.size})",
                        completedSteps = completedSteps,
                        totalSteps = totalSteps,
                        importedLikedSongs = checkpoint.likedSongsAdded,
                        importedPlaylists = checkpoint.playlistsCreated + checkpoint.playlistsUpdated,
                        importedPlaylistTracks = checkpoint.playlistTracksAdded
                    )
                )
            }
        }

        // Phase B: Playlists (one atomic transaction per playlist, idempotent via ImportRegistryStore)
        for (playlist in plan.playlists) {
            currentCoroutineContext().ensureActive()
            val checkpointKey = playlistCheckpointKey(playlist)
            if (checkpointKey in checkpoint.completedPlaylistKeys) continue

            val cleanName = playlist.name.trim().ifBlank { "Imported Playlist" }
            onProgress(
                MigrationProgress(
                    stageLabel = "Importing \"$cleanName\"...",
                    completedSteps = completedSteps,
                    totalSteps = totalSteps,
                    importedLikedSongs = checkpoint.likedSongsAdded,
                    importedPlaylists = checkpoint.playlistsCreated + checkpoint.playlistsUpdated,
                    importedPlaylistTracks = checkpoint.playlistTracksAdded
                )
            )

            val (dedupedTracks, trackDupes) = ImportedTrackMatchPolicy.deduplicateTracks(playlist.tracks)
            val mapped = mapPlaylistTracks(dedupedTracks, localIndex)

            val (playlistId, updatedExisting) = resolveOrCreatePlaylistId(playlist)
            val addedTracks = playlistDao.upsertPlaylistWithTracks(
                playlist = PlaylistEntity(id = playlistId, name = cleanName),
                tracks = mapped.entities
            )
            registryStore.register(
                source = playlist.source,
                externalId = playlist.externalId,
                localPlaylistId = playlistId,
                playlistName = cleanName
            )

            val skippedInPlaylist = trackDupes + (mapped.entities.size - addedTracks).coerceAtLeast(0)
            completedSteps = (completedSteps + 1).coerceAtMost(totalSteps)
            checkpoint = checkpoint.copy(
                completedPlaylistKeys = checkpoint.completedPlaylistKeys + checkpointKey,
                playlistsCreated = checkpoint.playlistsCreated + if (updatedExisting) 0 else 1,
                playlistsUpdated = checkpoint.playlistsUpdated + if (updatedExisting) 1 else 0,
                playlistTracksAdded = checkpoint.playlistTracksAdded + addedTracks,
                playlistTracksSkipped = checkpoint.playlistTracksSkipped + skippedInPlaylist,
                localLibraryMatches = checkpoint.localLibraryMatches + mapped.localMatches,
                updatedAtMillis = System.currentTimeMillis()
            )
            checkpointStore.saveCheckpoint(checkpoint)

            onProgress(
                MigrationProgress(
                    stageLabel = "Imported \"$cleanName\"",
                    completedSteps = completedSteps,
                    totalSteps = totalSteps,
                    importedLikedSongs = checkpoint.likedSongsAdded,
                    importedPlaylists = checkpoint.playlistsCreated + checkpoint.playlistsUpdated,
                    importedPlaylistTracks = checkpoint.playlistTracksAdded
                )
            )
        }

        checkpointStore.migrationCompleted = true
        checkpointStore.migrationDeclined = false
        checkpointStore.clearCheckpoint()

        MigrationSummary(
            likedSongsAdded = checkpoint.likedSongsAdded,
            likedSongsSkipped = checkpoint.likedSongsSkipped,
            playlistsCreated = checkpoint.playlistsCreated,
            playlistsUpdated = checkpoint.playlistsUpdated,
            playlistTracksAdded = checkpoint.playlistTracksAdded,
            playlistTracksSkipped = checkpoint.playlistTracksSkipped,
            localLibraryMatches = checkpoint.localLibraryMatches,
            cancelled = false,
            warnings = plan.warnings
        )
    }

    fun declineMigration() {
        checkpointStore.migrationDeclined = true
    }

    fun dismissPendingCheckpoint() {
        checkpointStore.clearCheckpoint()
    }

    fun hasPendingCheckpoint(): Boolean = checkpointStore.hasPendingCheckpoint()

    private suspend fun resolveOrCreatePlaylistId(playlist: ImportedPlaylist): Pair<String, Boolean> {
        val registeredId = registryStore.findLocalPlaylistId(playlist.source, playlist.externalId)
        if (registeredId != null) {
            if (playlistDao.findPlaylist(registeredId) != null) {
                return registeredId to true
            }
            // User deleted the previously imported playlist; clean up stale registry entry
            registryStore.remove(playlist.source, playlist.externalId)
        }
        return UUID.randomUUID().toString() to false
    }

    private data class LocalLibraryIndex(
        val byId: Map<String, DownloadedTrackEntity>,
        val byNormalizedKey: Map<String, DownloadedTrackEntity>,
        val byPrimaryArtistAndTitle: Map<String, DownloadedTrackEntity>
    )

    private fun buildLocalLibraryIndex(tracks: List<DownloadedTrackEntity>): LocalLibraryIndex {
        val byId = HashMap<String, DownloadedTrackEntity>(tracks.size)
        val byNormKey = HashMap<String, DownloadedTrackEntity>(tracks.size)
        val byPrimary = HashMap<String, DownloadedTrackEntity>(tracks.size)
        for (track in tracks) {
            byId[track.id] = track
            val normKey = ImportedTrackMatchPolicy.normalizeKey(track.artist, track.title)
            if (normKey.isNotEmpty() && normKey !in byNormKey) {
                byNormKey[normKey] = track
            }
            val primaryArtist = ImportedTrackMatchPolicy.primaryArtistNormalized(track.artist)
            val normTitle = ImportedTrackMatchPolicy.normalizeTitleForKey(track.title)
            if (primaryArtist.isNotEmpty() && normTitle.isNotEmpty()) {
                val primaryKey = "$primaryArtist::$normTitle"
                if (primaryKey !in byPrimary) {
                    byPrimary[primaryKey] = track
                }
            }
        }
        return LocalLibraryIndex(byId, byNormKey, byPrimary)
    }

    private data class ResolvedTrackIdentity(
        val trackId: String,
        val sourceUrl: String?,
        val thumbnailUrl: String?,
        val durationSeconds: Long,
        val localPath: String?,
        val matchedLocal: Boolean
    )

    private fun resolveTrackIdentity(
        track: ImportedTrack,
        localIndex: LocalLibraryIndex
    ): ResolvedTrackIdentity {
        val extId = track.externalId?.trim()?.takeIf { it.isNotEmpty() }
        val isYouTube = track.source == ImportSource.VIDEO_PLAYLIST || track.source == ImportSource.VIDEO_MUSIC_PLAYLIST

        // 1. Direct ID match in local library (e.g., already downloaded YouTube video)
        val localById = if (isYouTube && extId != null) localIndex.byId[extId] else null

        // 2. Normalized (artist, title) match in local library
        val normKey = ImportedTrackMatchPolicy.normalizeKey(track.artist, track.title)
        val localByNorm = localById
            ?: normKey.takeIf { it.isNotEmpty() }?.let { localIndex.byNormalizedKey[it] }
            ?: run {
                val primaryArtist = ImportedTrackMatchPolicy.primaryArtistNormalized(track.artist)
                val normTitle = ImportedTrackMatchPolicy.normalizeTitleForKey(track.title)
                if (primaryArtist.isNotEmpty() && normTitle.isNotEmpty()) {
                    localIndex.byPrimaryArtistAndTitle["$primaryArtist::$normTitle"]
                } else {
                    null
                }
            }

        if (localByNorm != null) {
            return ResolvedTrackIdentity(
                trackId = localByNorm.id,
                sourceUrl = track.sourceUrl?.takeIf { isYouTube },
                thumbnailUrl = localByNorm.thumbnailUrl ?: track.thumbnailUrl,
                durationSeconds = localByNorm.durationSeconds.takeIf { it > 0L } ?: track.durationSeconds,
                localPath = localByNorm.localPath,
                matchedLocal = true
            )
        }

        // 3. Playable YouTube track (already has YouTube video ID)
        if (isYouTube && extId != null) {
            return ResolvedTrackIdentity(
                trackId = extId,
                sourceUrl = track.sourceUrl ?: "https://www.youtube.com/watch?v=$extId",
                thumbnailUrl = track.thumbnailUrl ?: "https://i.ytimg.com/vi/$extId/hqdefault.jpg",
                durationSeconds = track.durationSeconds.coerceAtLeast(0L),
                localPath = null,
                matchedLocal = false
            )
        }

        // 4. Spotify catalog track (deferred resolution on play/download)
        if (!track.isLocal && extId != null) {
            return ResolvedTrackIdentity(
                trackId = "${DeferredTrackResolutionPolicy.PREFIX_EXTERNAL_TRACK}$extId",
                sourceUrl = "${DeferredTrackResolutionPolicy.SOURCE_EXTERNAL_TRACK}$extId",
                thumbnailUrl = track.thumbnailUrl,
                durationSeconds = track.durationSeconds.coerceAtLeast(0L),
                localPath = null,
                matchedLocal = false
            )
        }

        // 5. Local / CSV / M3U track without external ID (deterministic deferred ID)
        val hashSeed = normKey.ifBlank { "${track.artist}|${track.title}|${track.durationSeconds}" }
        val impId = "${DeferredTrackResolutionPolicy.PREFIX_IMPORTED_TRACK}${sha256Hex(hashSeed).take(16)}"
        return ResolvedTrackIdentity(
            trackId = impId,
            sourceUrl = DeferredTrackResolutionPolicy.SOURCE_OPENFY_RESOLVE,
            thumbnailUrl = track.thumbnailUrl,
            durationSeconds = track.durationSeconds.coerceAtLeast(0L),
            localPath = null,
            matchedLocal = false
        )
    }

    private data class MappedPlaylistTracks(
        val entities: List<PlaylistTrackEntity>,
        val localMatches: Int
    )

    private fun mapPlaylistTracks(
        tracks: List<ImportedTrack>,
        localIndex: LocalLibraryIndex
    ): MappedPlaylistTracks {
        val entities = ArrayList<PlaylistTrackEntity>(tracks.size)
        var localMatches = 0
        tracks.forEachIndexed { index, track ->
            val resolved = resolveTrackIdentity(track, localIndex)
            if (resolved.matchedLocal) localMatches++
            entities += PlaylistTrackEntity(
                playlistId = "",
                trackId = resolved.trackId,
                title = track.title.ifBlank { "Untitled" },
                artist = track.artist.ifBlank { "Unknown artist" },
                durationSeconds = resolved.durationSeconds,
                thumbnailUrl = resolved.thumbnailUrl,
                sourceUrl = resolved.sourceUrl,
                localPath = resolved.localPath,
                position = index
            )
        }
        return MappedPlaylistTracks(entities, localMatches)
    }

    private fun playlistCheckpointKey(playlist: ImportedPlaylist): String =
        "${playlist.source.name}:${playlist.externalId}"

    companion object {
        private const val LIKED_BATCH_SIZE = 100
    }
}
