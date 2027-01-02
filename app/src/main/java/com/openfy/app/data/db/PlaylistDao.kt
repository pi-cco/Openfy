package com.openfy.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {
    @Query(
        "SELECT p.id AS id, p.name AS name, p.createdAt AS createdAt, " +
            "COUNT(pt.trackId) AS trackCount, " +
            "(SELECT pt2.thumbnailUrl FROM playlist_tracks pt2 " +
            "WHERE pt2.playlistId = p.id ORDER BY pt2.position LIMIT 1) AS artwork, " +
            "COALESCE(SUM(pt.durationSeconds), 0) AS totalDurationSeconds " +
            "FROM playlists p " +
            "LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id " +
            "GROUP BY p.id ORDER BY p.createdAt DESC"
    )
    fun playlists(): Flow<List<PlaylistSummary>>

    @Query(
        "SELECT p.id AS id, p.name AS name, p.createdAt AS createdAt, " +
            "COUNT(pt.trackId) AS trackCount, " +
            "(SELECT pt2.thumbnailUrl FROM playlist_tracks pt2 " +
            "WHERE pt2.playlistId = p.id ORDER BY pt2.position LIMIT 1) AS artwork, " +
            "COALESCE(SUM(pt.durationSeconds), 0) AS totalDurationSeconds " +
            "FROM playlists p " +
            "LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id " +
            "GROUP BY p.id ORDER BY p.createdAt DESC"
    )
    suspend fun playlistsOnce(): List<PlaylistSummary>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position, trackId")
    fun tracks(playlistId: String): Flow<List<PlaylistTrackEntity>>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position, trackId")
    suspend fun tracksOnce(playlistId: String): List<PlaylistTrackEntity>

    @Query(
        "SELECT * FROM playlist_tracks WHERE playlistId IN " +
            "(SELECT playlistId FROM playlist_tracks WHERE trackId = :seedId) AND trackId != :seedId " +
            "ORDER BY position, playlistId, trackId LIMIT 400"
    )
    suspend fun tracksSharingPlaylist(seedId: String): List<PlaylistTrackEntity>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPosition(playlistId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun create(playlist: PlaylistEntity)

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun rename(id: String, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: String)

    @Transaction
    suspend fun deleteWithTracks(id: String) {
        clearPlaylistTracks(id)
        delete(id)
    }

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrack(track: PlaylistTrackEntity)

    @Query(
        "INSERT OR IGNORE INTO playlist_tracks " +
            "(playlistId, trackId, title, artist, durationSeconds, thumbnailUrl, sourceUrl, localPath, position, album) " +
            "SELECT :playlistId, id, title, artist, durationSeconds, thumbnailUrl, NULL, localPath, :position, album " +
            "FROM downloaded_tracks WHERE id = :trackId"
    )
    suspend fun insertTrackFromLibrary(playlistId: String, trackId: String, position: Int)

    @Transaction
    suspend fun addTracks(playlistId: String, trackIds: List<String>) {
        val existingIds = tracksOnce(playlistId).mapTo(mutableSetOf()) { it.trackId }
        var pos = nextPosition(playlistId)
        for (trackId in trackIds.distinct()) {
            if (trackId in existingIds) continue
            insertTrackFromLibrary(playlistId, trackId, pos++)
            existingIds += trackId
        }
    }

    @Transaction
    suspend fun addTrackEntities(playlistId: String, tracks: List<PlaylistTrackEntity>) {
        if (tracks.isEmpty()) return
        val existingIds = tracksOnce(playlistId).mapTo(HashSet()) { it.trackId }
        var pos = nextPosition(playlistId)
        for (track in tracks) {
            if (track.trackId.isBlank() || !existingIds.add(track.trackId)) continue
            addTrack(track.copy(playlistId = playlistId, position = pos++))
        }
    }

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrack(playlistId: String, trackId: String)

    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun setTrackPosition(playlistId: String, trackId: String, position: Int)

    @Transaction
    suspend fun updatePositions(playlistId: String, orderedTrackIds: List<String>) {
        orderedTrackIds.forEachIndexed { index, trackId ->
            setTrackPosition(playlistId, trackId, index)
        }
    }

    @Query("UPDATE playlist_tracks SET localPath = :localPath WHERE trackId = :trackId")
    suspend fun updateLocalPath(trackId: String, localPath: String?)

    @Query("SELECT * FROM playlist_tracks WHERE trackId = :trackId")
    suspend fun findTrackEntries(trackId: String): List<PlaylistTrackEntity>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId LIMIT 1")
    suspend fun findTrackEntry(playlistId: String, trackId: String): PlaylistTrackEntity?

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    suspend fun findPlaylist(id: String): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylistIgnore(playlist: PlaylistEntity): Long

    @Transaction
    suspend fun replaceResolvedTrack(
        oldTrackId: String,
        newTrackId: String,
        sourceUrl: String?,
        thumbnailUrl: String?,
        durationSeconds: Long,
        localPath: String?
    ) {
        if (oldTrackId.isBlank() || newTrackId.isBlank()) return
        val entries = findTrackEntries(oldTrackId)
        if (entries.isEmpty()) return

        if (oldTrackId == newTrackId) {
            for (entry in entries) {
                val updated = entry.copy(
                    sourceUrl = sourceUrl ?: entry.sourceUrl,
                    thumbnailUrl = thumbnailUrl ?: entry.thumbnailUrl,
                    durationSeconds = if (durationSeconds > 0L) durationSeconds else entry.durationSeconds,
                    localPath = localPath ?: entry.localPath
                )
                if (updated != entry) {
                    addTrack(updated)
                }
            }
            return
        }

        for (entry in entries) {
            val existingNew = findTrackEntry(entry.playlistId, newTrackId)
            if (existingNew != null) {
                val merged = existingNew.copy(
                    sourceUrl = existingNew.sourceUrl ?: sourceUrl ?: entry.sourceUrl,
                    album = existingNew.album ?: entry.album,
                    thumbnailUrl = existingNew.thumbnailUrl ?: thumbnailUrl ?: entry.thumbnailUrl,
                    durationSeconds = existingNew.durationSeconds.takeIf { it > 0L }
                        ?: durationSeconds.takeIf { it > 0L }
                        ?: entry.durationSeconds,
                    localPath = existingNew.localPath ?: localPath ?: entry.localPath
                )
                if (merged != existingNew) {
                    addTrack(merged)
                }
                removeTrack(entry.playlistId, oldTrackId)
            } else {
                removeTrack(entry.playlistId, oldTrackId)
                addTrack(
                    entry.copy(
                        trackId = newTrackId,
                        sourceUrl = sourceUrl ?: entry.sourceUrl,
                        thumbnailUrl = thumbnailUrl ?: entry.thumbnailUrl,
                        durationSeconds = if (durationSeconds > 0L) durationSeconds else entry.durationSeconds,
                        localPath = localPath ?: entry.localPath
                    )
                )
            }
        }
    }

    @Transaction
    suspend fun upsertPlaylistWithTracks(
        playlist: PlaylistEntity,
        tracks: List<PlaylistTrackEntity>
    ): Int {
        insertPlaylistIgnore(playlist)
        if (tracks.isEmpty()) return 0
        val existingIds = tracksOnce(playlist.id).mapTo(HashSet()) { it.trackId }
        var pos = nextPosition(playlist.id)
        var added = 0
        for (track in tracks) {
            if (track.trackId.isBlank() || !existingIds.add(track.trackId)) continue
            addTrack(track.copy(playlistId = playlist.id, position = pos++))
            added++
        }
        return added
    }
}
