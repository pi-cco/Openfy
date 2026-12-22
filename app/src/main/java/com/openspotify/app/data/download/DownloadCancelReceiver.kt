package com.openspotify.app.data.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class DownloadCancelReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        DownloadQueueManager.init(context)
        when (intent?.action) {
            DownloadQueueManager.ACTION_CANCEL_ALL -> DownloadQueueManager.cancelAll()
            DownloadQueueManager.ACTION_CANCEL_ONE -> {
                intent.getStringExtra(DownloadQueueManager.EXTRA_ID)?.let { DownloadQueueManager.cancel(it) }
            }
        }
    }
}
