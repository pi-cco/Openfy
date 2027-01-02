package com.openfy.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.openfy.app.data.metadata.LibraryMetadataPolicy
import com.openfy.app.data.model.Track

@Database(
    entities = [
        DownloadedTrackEntity::class,
        SearchHistoryEntity::class,
        FavoriteTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        LibraryMetadataCheckEntity::class,
        LibraryMetadataOverrideEntity::class
    ],
    version = 8,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadedTrackDao(): DownloadedTrackDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun favoriteTrackDao(): FavoriteTrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun libraryMetadataDao(): LibraryMetadataDao

    companion object {
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS library_metadata_checks (" +
                        "sourceId TEXT NOT NULL PRIMARY KEY, checkedAt INTEGER NOT NULL, recordingId TEXT, " +
                        "title TEXT, artist TEXT, sourceArtist TEXT, durationMillis INTEGER, album TEXT)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS library_metadata_overrides (trackId TEXT NOT NULL PRIMARY KEY)"
                )
            }
        }

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN genre TEXT NOT NULL DEFAULT 'Uncategorized'")
                db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN favorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN playCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN lastPlayedAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS search_history (" +
                        "`query` TEXT NOT NULL PRIMARY KEY, " +
                        "`lastUsedAt` INTEGER NOT NULL)"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS favorite_tracks (" +
                        "`id` TEXT NOT NULL PRIMARY KEY, " +
                        "`title` TEXT NOT NULL, " +
                        "`artist` TEXT NOT NULL, " +
                        "`durationSeconds` INTEGER NOT NULL, " +
                        "`thumbnailUrl` TEXT, " +
                        "`sourceUrl` TEXT, " +
                        "`addedAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO favorite_tracks " +
                        "(id, title, artist, durationSeconds, thumbnailUrl, sourceUrl, addedAt) " +
                        "SELECT id, title, artist, durationSeconds, thumbnailUrl, NULL, addedAt " +
                        "FROM downloaded_tracks WHERE favorite = 1"
                )
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS playlists (" +
                        "`id` TEXT NOT NULL PRIMARY KEY, " +
                        "`name` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS playlist_tracks (" +
                        "`playlistId` TEXT NOT NULL, " +
                        "`trackId` TEXT NOT NULL, " +
                        "`title` TEXT NOT NULL, " +
                        "`artist` TEXT NOT NULL, " +
                        "`durationSeconds` INTEGER NOT NULL, " +
                        "`thumbnailUrl` TEXT, " +
                        "`sourceUrl` TEXT, " +
                        "`localPath` TEXT, " +
                        "`position` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`playlistId`, `trackId`))"
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE downloaded_tracks ADD COLUMN album TEXT NOT NULL DEFAULT 'Uncategorized'")
            }
        }

        val MIGRATION_5_7 = object : Migration(5, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE favorite_tracks ADD COLUMN album TEXT")
                db.execSQL("ALTER TABLE playlist_tracks ADD COLUMN album TEXT")
                db.execSQL("UPDATE favorite_tracks SET album = (SELECT album FROM downloaded_tracks d WHERE d.id = favorite_tracks.id)")
                db.execSQL("UPDATE playlist_tracks SET album = (SELECT album FROM downloaded_tracks d WHERE d.id = playlist_tracks.trackId)")
                cleanCredits(db, "downloaded_tracks")
                cleanCredits(db, "favorite_tracks")
                cleanCredits(db, "playlist_tracks")
            }
        }

        // Development builds added a disposable catalog cache to the v5 schema.
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS artist_catalogs")
                MIGRATION_5_7.migrate(db)
            }
        }

        private fun cleanCredits(db: SupportSQLiteDatabase, table: String) {
            // Close each cursor before updating. Keep memory bounded for large imports.
            var lastRow = Long.MIN_VALUE
            while (true) {
                val edits = mutableListOf<Pair<Long, Track>>()
                db.query("SELECT rowid, title, artist FROM $table WHERE rowid > ? ORDER BY rowid LIMIT 500",
                    arrayOf(lastRow)).use { rows ->
                    if (!rows.moveToFirst()) return
                    do {
                        lastRow = rows.getLong(0)
                        val old = Track("", rows.getString(1), rows.getString(2))
                        val clean = LibraryMetadataPolicy.clean(old)
                        if (old != clean) edits += lastRow to clean
                    } while (rows.moveToNext())
                }
                for ((row, track) in edits) {
                    db.execSQL("UPDATE $table SET title = ?, artist = ? WHERE rowid = ?",
                        arrayOf(track.title, track.artist, row))
                }
            }
        }
    }
}
