package com.openspotify.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        DownloadedTrackEntity::class,
        SearchHistoryEntity::class,
        FavoriteTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun downloadedTrackDao(): DownloadedTrackDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun favoriteTrackDao(): FavoriteTrackDao
    abstract fun playlistDao(): PlaylistDao

    companion object {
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

        /**
         * Some development builds cached artist catalogs in schema v6. This branch does not use
         * that table, so a downgrade only drops the disposable cache and keeps downloaded music,
         * playlists and favourites intact.
         */
        val MIGRATION_6_5 = object : Migration(6, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS artist_catalogs")
            }
        }
    }
}
