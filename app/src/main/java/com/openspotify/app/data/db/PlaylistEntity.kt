package com.openspotify.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAt: Long = System.currentTimeMillis()
)

data class PlaylistSummary(
    val id: String,
    val name: String,
    val createdAt: Long,
    val trackCount: Int,
    val artwork: String? = null,
    val totalDurationSeconds: Long = 0
)
