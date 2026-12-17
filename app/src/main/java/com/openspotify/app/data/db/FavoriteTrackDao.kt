package com.openspotify.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FavoriteTrackDao {
    @Query("SELECT * FROM favorite_tracks ORDER BY addedAt DESC")
    fun all(): Flow<List<FavoriteTrackEntity>>

    @Query("SELECT * FROM favorite_tracks ORDER BY addedAt DESC")
    suspend fun allOnce(): List<FavoriteTrackEntity>

    @Query("SELECT id FROM favorite_tracks")
    fun ids(): Flow<List<String>>

    @Query("SELECT * FROM favorite_tracks WHERE id = :id LIMIT 1")
    suspend fun find(id: String): FavoriteTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(track: FavoriteTrackEntity)

    @Query("DELETE FROM favorite_tracks WHERE id = :id")
    suspend fun delete(id: String)
}
