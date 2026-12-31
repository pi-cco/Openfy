package com.openfy.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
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

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(tracks: List<FavoriteTrackEntity>)

    @Query("DELETE FROM favorite_tracks WHERE id = :id")
    suspend fun delete(id: String)

    @Transaction
    suspend fun replaceResolvedTrack(
        oldTrackId: String,
        newTrackId: String,
        sourceUrl: String?,
        thumbnailUrl: String?,
        durationSeconds: Long
    ) {
        if (oldTrackId.isBlank() || newTrackId.isBlank()) return
        val existingOld = find(oldTrackId) ?: return

        if (oldTrackId == newTrackId) {
            val updated = existingOld.copy(
                sourceUrl = sourceUrl ?: existingOld.sourceUrl,
                thumbnailUrl = thumbnailUrl ?: existingOld.thumbnailUrl,
                durationSeconds = if (durationSeconds > 0L) durationSeconds else existingOld.durationSeconds
            )
            if (updated != existingOld) {
                upsert(updated)
            }
            return
        }

        val existingNew = find(newTrackId)
        if (existingNew != null) {
            val merged = existingNew.copy(
                sourceUrl = existingNew.sourceUrl ?: sourceUrl ?: existingOld.sourceUrl,
                album = existingNew.album ?: existingOld.album,
                thumbnailUrl = existingNew.thumbnailUrl ?: thumbnailUrl ?: existingOld.thumbnailUrl,
                durationSeconds = existingNew.durationSeconds.takeIf { it > 0L }
                    ?: durationSeconds.takeIf { it > 0L }
                    ?: existingOld.durationSeconds
            )
            if (merged != existingNew) {
                upsert(merged)
            }
            delete(oldTrackId)
        } else {
            delete(oldTrackId)
            upsert(
                existingOld.copy(
                    id = newTrackId,
                    sourceUrl = sourceUrl ?: existingOld.sourceUrl,
                    thumbnailUrl = thumbnailUrl ?: existingOld.thumbnailUrl,
                    durationSeconds = if (durationSeconds > 0L) durationSeconds else existingOld.durationSeconds
                )
            )
        }
    }
}
