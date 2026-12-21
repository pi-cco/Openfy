package com.openspotify.app.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadedTrackDao {
    @Query("SELECT * FROM downloaded_tracks ORDER BY addedAt DESC")
    fun all(): Flow<List<DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks ORDER BY addedAt DESC")
    suspend fun allOnce(): List<DownloadedTrackEntity>

    @Query("SELECT * FROM downloaded_tracks WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT 12")
    fun recentlyPlayed(): Flow<List<DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks WHERE favorite = 1 ORDER BY addedAt DESC")
    fun favorites(): Flow<List<DownloadedTrackEntity>>

    @Query("SELECT * FROM downloaded_tracks WHERE id = :id LIMIT 1")
    suspend fun find(id: String): DownloadedTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: DownloadedTrackEntity)

    @Delete
    suspend fun delete(track: DownloadedTrackEntity)

    @Query("DELETE FROM downloaded_tracks WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("UPDATE downloaded_tracks SET genre = :genre WHERE id = :id")
    suspend fun setGenre(id: String, genre: String)

    @Query("UPDATE downloaded_tracks SET album = :album WHERE id = :id")
    suspend fun setAlbum(id: String, album: String)

    @Query("UPDATE downloaded_tracks SET localPath = :localPath WHERE id = :id")
    suspend fun setLocalPath(id: String, localPath: String)

    @Query("UPDATE downloaded_tracks SET favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE downloaded_tracks SET playCount = playCount + 1, lastPlayedAt = :now WHERE id = :id")
    suspend fun markPlayed(id: String, now: Long = System.currentTimeMillis())
}
