package com.openspotify.app.data.download

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.ServiceCompat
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
    private var lastStartId: Int = -1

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
        if (!startForegroundSafely()) {
            DownloadQueueManager.persistPendingNow()
            stopSelfResult(startId)
            return START_NOT_STICKY
        }
        synchronized(stateLock) {
            lastStartId = startId
            if (loopJob?.isActive == true) {
                DownloadQueueManager.refreshNotification()
                return START_NOT_STICKY
            }
            if (!DownloadQueueManager.hasActive()) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelfResult(lastStartId)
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
                            stopSelfResult(lastStartId)
                        } else if (!DownloadQueueManager.isServiceTimedOut()) {
                            DownloadQueueManager.ensureRunning(this@DownloadService)
                        }
                        Unit
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) {
        Log.w(TAG, "Download foreground service timed out (startId=$startId)")
        synchronized(stateLock) {
            lastStartId = startId
            loopJob?.cancel()
            loopJob = null
        }
        DownloadQueueManager.onServiceTimeout()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startForegroundSafely(): Boolean {
        return try {
            val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(
                this,
                DownloadQueueManager.NOTIF_ID,
                DownloadQueueManager.buildNotification(this),
                serviceType
            )
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Foreground service permission denied", e)
            false
        } catch (e: IllegalStateException) {
            // Covers ForegroundServiceStartNotAllowedException on Android 12+ and MissingForegroundServiceTypeException.
            Log.w(TAG, "Foreground service start not allowed", e)
            false
        }
    }

    private companion object {
        const val TAG = "DownloadService"
    }
}
