package com.openfy.app

import android.app.Application
import androidx.room.Room
import com.openfy.app.data.db.AppDatabase
import com.openfy.app.data.download.DownloadQueueManager
import com.openfy.app.data.importer.DeferredTrackResolutionPolicy
import com.openfy.app.data.search.InnertubeSearchProvider
import com.openfy.app.data.search.NewPipeDownloader

class OpenfyApp : Application() {
    val database: AppDatabase by lazy {
        Room.databaseBuilder(this, AppDatabase::class.java, "openfy.db")
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_7,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8
            )
            .build()
    }

    private val sharedSearchProvider: InnertubeSearchProvider by lazy {
        InnertubeSearchProvider()
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        NewPipeDownloader.ensureInitialized()
        DownloadQueueManager.trackResolver = { track ->
            if (!DeferredTrackResolutionPolicy.requiresResolution(track)) {
                track
            } else {
                val resolved = sharedSearchProvider.resolve(track)
                if (resolved != null && resolved.id != track.id) {
                    val playlistDao = database.playlistDao()
                    val favoriteDao = database.favoriteTrackDao()
                    playlistDao.replaceResolvedTrack(
                        oldTrackId = track.id,
                        newTrackId = resolved.id,
                        sourceUrl = resolved.sourceUrl,
                        thumbnailUrl = resolved.thumbnailUrl ?: track.thumbnailUrl,
                        durationSeconds = resolved.durationSeconds.takeIf { it > 0L } ?: track.durationSeconds,
                        localPath = resolved.localPath
                    )
                    favoriteDao.replaceResolvedTrack(
                        oldTrackId = track.id,
                        newTrackId = resolved.id,
                        sourceUrl = resolved.sourceUrl,
                        thumbnailUrl = resolved.thumbnailUrl ?: track.thumbnailUrl,
                        durationSeconds = resolved.durationSeconds.takeIf { it > 0L } ?: track.durationSeconds
                    )
                }
                resolved
            }
        }
    }

    companion object {
        lateinit var instance: OpenfyApp
            private set
    }
}
