package com.openspotify.app.data.download

import android.app.Service
import android.content.Intent
import android.os.IBinder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
        scope.launch {
            DownloadQueueManager.runLoop(this@DownloadService)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }
}
