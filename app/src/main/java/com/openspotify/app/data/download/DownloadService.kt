package com.openspotify.app.data.download

import android.app.Service
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val stateLock = Any()
    private var loopJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        DownloadQueueManager.init(this)
        when (intent?.action) {
            DownloadQueueManager.ACTION_CANCEL_ALL -> {
                DownloadQueueManager.cancelAll()
            }
            DownloadQueueManager.ACTION_CANCEL_ONE -> {
                intent.getStringExtra(DownloadQueueManager.EXTRA_ID)?.let { DownloadQueueManager.cancel(it) }
            }
        }
        startForeground(DownloadQueueManager.NOTIF_ID, DownloadQueueManager.buildNotification(this))
        synchronized(stateLock) {
            if (loopJob?.isActive == true) {
                DownloadQueueManager.refreshNotification()
                return START_NOT_STICKY
            }
            if (!DownloadQueueManager.hasActive()) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            loopJob = scope.launch {
                try {
                    DownloadQueueManager.runLoop(this@DownloadService)
                } finally {
                    synchronized(stateLock) {
                        loopJob = null
                        if (!DownloadQueueManager.hasActive()) {
                            stopForeground(STOP_FOREGROUND_REMOVE)
                            stopSelf()
                        } else {
                            DownloadQueueManager.ensureRunning(this@DownloadService)
                        }
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
