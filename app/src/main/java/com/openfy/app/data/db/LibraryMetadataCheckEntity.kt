package com.openfy.app.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "library_metadata_checks")
data class LibraryMetadataCheckEntity(
    @PrimaryKey val sourceId: String,
    val checkedAt: Long,
    val recordingId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val sourceArtist: String? = null,
    val durationMillis: Long? = null,
    val album: String? = null
)

@Entity(tableName = "library_metadata_overrides")
data class LibraryMetadataOverrideEntity(@PrimaryKey val trackId: String)
