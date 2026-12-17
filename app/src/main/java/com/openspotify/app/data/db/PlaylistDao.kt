package com.openspotify.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPosition(playlistId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun create(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addTrack(track: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrack(playlistId: String, trackId: String)
}
