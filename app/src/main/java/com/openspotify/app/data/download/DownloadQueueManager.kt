package com.openspotify.app.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.openspotify.app.data.model.DownloadQueueItem
import com.openspotify.app.data.model.DownloadState
import com.openspotify.app.data.model.Track
import kotlinx.coroutines.*
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max

object DownloadQueueManager {
    const val CHANNEL_ID = "downloads"
    const val NOTIF_ID = 2201
    const val ACTION_CANCEL_ALL = "com.openspotify.app.action.CANCEL_ALL_DOWNLOADS"
    const val ACTION_CANCEL_ONE = "com.openspotify.app.action.CANCEL_ONE_DOWNLOAD"
    const val EXTRA_ID = "id"
    private const val AUTO_RETRY_DELAY_MS = 8_000L
    private const val MAX_AUTO_RETRIES = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _queue = MutableStateFlow<List<DownloadQueueItem>>(emptyList())
    val queue: StateFlow<List<DownloadQueueItem>> = _queue

    private val jobs = ConcurrentHashMap<String, Job>()
    private val retryJobs = ConcurrentHashMap<String, Job>()
    private val attempts = ConcurrentHashMap<String, Int>()
    private val cancelled = ConcurrentHashMap.newKeySet<String>()
    @Volatile private var running = false
    @Volatile private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        ensureChannel()
    }

    fun enqueue(context: Context, tracks: List<Track>) {
        init(context)
        val items = tracks.map { track ->
            DownloadQueueItem(
                id = track.id + "_" + System.nanoTime(),
                trackId = track.id,
                title = track.displayTitle,
                artist = track.displayArtist,
                state = DownloadState.QUEUED,
                sourceUrl = track.sourceUrl
            )
        }
        items.forEach { attempts[it.id] = 1 }
        _queue.value = _queue.value + items
        persistPending()
        ensureRunning()
    }

    fun isRetryPending(id: String): Boolean = retryJobs.containsKey(id)

    private fun isActiveItem(item: DownloadQueueItem): Boolean =
        item.state == DownloadState.QUEUED || item.state == DownloadState.DOWNLOADING ||
            (item.state == DownloadState.FAILED && retryJobs.containsKey(item.id))

    fun cancel(id: String) {
        cancelled += id
        jobs[id]?.cancel()
        retryJobs[id]?.cancel()
        retryJobs.remove(id)
        update(id, state = DownloadState.CANCELLED, message = "Cancelled", bytesPerSecond = 0L)
        persistPending()
        refreshNotification()
    }

    fun cancelAll() {
        _queue.value.filter { isActiveItem(it) }.forEach { cancel(it.id) }
    }

    /** Manual retry: clears the cancelled flag and gives the item a fresh attempt budget. */
    fun retry(id: String) {
        if (_queue.value.none { it.id == id }) return
        cancelled -= id
        retryJobs[id]?.cancel()
        retryJobs.remove(id)
        attempts[id] = 1
        update(
            id,
            state = DownloadState.QUEUED,
            message = "Retrying…",
            bytesDownloaded = 0L,
            totalBytes = -1L,
            bytesPerSecond = 0L
        )
        persistPending()
        refreshNotification()
        ensureRunning()
    }

    /** Removes a finished/failed/cancelled row from the overlay. */
    fun dismiss(id: String) {
        retryJobs[id]?.cancel()
        retryJobs.remove(id)
        jobs.remove(id)
        cancelled -= id
        attempts.remove(id)
        _queue.value = _queue.value.filterNot { it.id == id }
        persistPending()
        refreshNotification()
    }

    fun clearFinished() {
        _queue.value.filterNot { isActiveItem(it) }.forEach {
            retryJobs[it.id]?.cancel()
            retryJobs.remove(it.id)
            attempts.remove(it.id)
        }
        _queue.value = _queue.value.filter { isActiveItem(it) }
        persistPending()
        refreshNotification()
    }

    fun hasActive(): Boolean = _queue.value.any { isActiveItem(it) }

    fun resumePendingIfAny(context: Context) {
        init(context)
        if (hasActive()) { ensureRunning(); return }
        val prefs = context.getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("pending_downloads_json", null) ?: return
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return
        val restored = mutableListOf<DownloadQueueItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            restored += DownloadQueueItem(
                id = o.optString("id"),
                trackId = o.optString("trackId"),
                title = o.optString("title"),
                artist = o.optString("artist"),
                state = DownloadState.QUEUED,
                sourceUrl = o.optString("sourceUrl").takeIf { it.isNotBlank() }
            )
        }
        if (restored.isNotEmpty()) {
            _queue.value = restored + _queue.value.filter { it.state != DownloadState.QUEUED }
            ensureRunning()
        }
    }

    private fun ensureRunning() {
        if (running) return
        val ctx = appContext ?: return
        val intent = Intent(ctx, DownloadService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(intent) else ctx.startService(intent)
    }

    internal suspend fun runLoop(context: Context) {
        if (running) return
        running = true
        init(context)
        try {
            val parallel = max(1, (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 3))
            coroutineScope {
                repeat(parallel) { worker ->
                    launch {
                        while (true) {
                            val next = claimNextQueued() ?: break
                            downloadOneDirect(context, next)
                        }
                    }
                }
            }
            // drain any remaining queued items (edge case)
            while (true) {
                val next = claimNextQueued() ?: break
                downloadOneDirect(context, next)
            }
            // Keep the service alive while failed items are waiting for their automatic retry.
            while (retryJobs.isNotEmpty()) {
                delay(250)
                while (true) {
                    val next = claimNextQueued() ?: break
                    downloadOneDirect(context, next)
                }
            }
        } finally {
            running = false
            persistPending()
            refreshNotification()
            val ctx = appContext
            if (ctx != null && !hasActive()) {
                NotificationManagerCompat.from(ctx).cancel(NOTIF_ID)
                ctx.stopService(Intent(ctx, DownloadService::class.java))
            }
        }
    }

    @Synchronized
    private fun claimNextQueued(): DownloadQueueItem? {
        val item = _queue.value.firstOrNull { it.state == DownloadState.QUEUED } ?: return null
        if (cancelled.contains(item.id)) {
            updateLocked(item.id, state = DownloadState.CANCELLED, message = "Cancelled")
            return claimNextQueued()
        }
        retryJobs[item.id]?.cancel()
        retryJobs.remove(item.id)
        updateLocked(item.id, state = DownloadState.DOWNLOADING, message = "")
        return item
    }

    private suspend fun downloadOneDirect(context: Context, next: DownloadQueueItem) {
        refreshNotification()
        val dm = DownloadManager(context.applicationContext)
        val track = Track(id = next.trackId, title = next.title, artist = next.artist, sourceUrl = next.sourceUrl)
        try {
            dm.download(track) { bytes, total, speed ->
                update(next.id, bytesDownloaded = bytes, totalBytes = total, bytesPerSecond = speed)
                refreshNotification()
            }
            if (!cancelled.contains(next.id)) {
                update(next.id, state = DownloadState.DONE, message = "Completed", bytesPerSecond = 0L)
                scheduleRemoval(next.id)
            }
        } catch (e: CancellationException) {
            update(next.id, state = DownloadState.CANCELLED, message = "Cancelled", bytesPerSecond = 0L)
            throw e
        } catch (e: Exception) {
            if (cancelled.contains(next.id)) {
                update(next.id, state = DownloadState.CANCELLED, message = "Cancelled", bytesPerSecond = 0L)
            } else {
                val made = attempts[next.id] ?: 1
                val reason = e.message?.take(80)?.ifBlank { "Download failed" } ?: "Download failed"
                if (made < MAX_AUTO_RETRIES) {
                    attempts[next.id] = made + 1
                    update(
                        next.id,
                        state = DownloadState.FAILED,
                        message = "Retrying in ${AUTO_RETRY_DELAY_MS / 1000}s (${made}/${MAX_AUTO_RETRIES}) · $reason",
                        bytesDownloaded = 0L,
                        totalBytes = -1L,
                        bytesPerSecond = 0L
                    )
                    scheduleAutoRetry(next.id)
                } else {
                    update(
                        next.id,
                        state = DownloadState.FAILED,
                        message = "Failed after $made attempts · $reason",
                        bytesPerSecond = 0L
                    )
                }
            }
        } finally {
            persistPending()
            refreshNotification()
        }
    }

    private fun scheduleRemoval(id: String) {
        scope.launch {
            delay(2000)
            val item = _queue.value.firstOrNull { it.id == id } ?: return@launch
            if (item.state == DownloadState.DONE) {
                _queue.value = _queue.value.filterNot { it.id == id }
                refreshNotification()
            }
        }
    }

    private fun scheduleAutoRetry(id: String) {
        retryJobs[id]?.cancel()
        retryJobs[id] = scope.launch {
            delay(AUTO_RETRY_DELAY_MS)
            val item = _queue.value.firstOrNull { it.id == id } ?: return@launch
            if (cancelled.contains(id) || item.state != DownloadState.FAILED) {
                retryJobs.remove(id)
                return@launch
            }
            val nextAttempt = (attempts[id] ?: 1)
            if (nextAttempt > MAX_AUTO_RETRIES) {
                update(id, message = "Failed after $MAX_AUTO_RETRIES attempts · ${item.message.substringAfterLast("· ").ifBlank { "Download failed" }}", bytesPerSecond = 0L)
                persistPending()
                refreshNotification()
                retryJobs.remove(id)
                return@launch
            }
            update(
                id,
                state = DownloadState.QUEUED,
                message = "Retrying…",
                bytesDownloaded = 0L,
                totalBytes = -1L,
                bytesPerSecond = 0L
            )
            persistPending()
            refreshNotification()
            ensureRunning()
            retryJobs.remove(id)
        }
    }

    @Synchronized
    private fun updateLocked(id: String, state: DownloadState? = null, message: String? = null, bytesDownloaded: Long? = null, totalBytes: Long? = null, bytesPerSecond: Long? = null) {
        _queue.value = _queue.value.map {
            if (it.id != id) it else it.copy(
                state = state ?: it.state,
                message = message ?: it.message,
                bytesDownloaded = bytesDownloaded ?: it.bytesDownloaded,
                totalBytes = totalBytes ?: it.totalBytes,
                bytesPerSecond = bytesPerSecond ?: it.bytesPerSecond
            )
        }
    }

    private fun update(id: String, state: DownloadState? = null, message: String? = null, bytesDownloaded: Long? = null, totalBytes: Long? = null, bytesPerSecond: Long? = null) {
        updateLocked(id, state, message, bytesDownloaded, totalBytes, bytesPerSecond)
    }

    private fun persistPending() {
        val ctx = appContext ?: return
        val pending = _queue.value.filter { isActiveItem(it) }
        val arr = JSONArray()
        pending.forEach {
            arr.put(JSONObject().put("id", it.id).put("trackId", it.trackId).put("title", it.title).put("artist", it.artist).put("sourceUrl", it.sourceUrl ?: ""))
        }
        ctx.getSharedPreferences("player_prefs", Context.MODE_PRIVATE).edit().putString("pending_downloads_json", arr.toString()).apply()
    }

    private fun ensureChannel() {
        val ctx = appContext ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Song download progress"
            })
        }
    }

    fun buildNotification(context: Context): Notification {
        init(context)
        val active = _queue.value.filter { isActiveItem(it) }
        val done = _queue.value.count { it.state == DownloadState.DONE }
        val total = _queue.value.size.coerceAtLeast(active.size)
        val current = active.firstOrNull()
        val title = when {
            current == null -> "Downloads complete"
            active.size == 1 && current.state == DownloadState.FAILED -> "Retrying ${current.title}"
            active.size == 1 -> "Downloading ${current.title}"
            else -> "Downloading ${active.size} songs"
        }
        val pct = current?.let { if (it.totalBytes > 0) ((it.bytesDownloaded * 100) / it.totalBytes).toInt().coerceIn(0, 100) else null }
        val text = when {
            current == null -> "$done downloaded"
            pct != null -> "$pct% • $done/$total done"
            else -> "$done/$total done"
        }
        val openIntent = PendingIntent.getActivity(
            context, 0,
            context.packageManager.getLaunchIntentForPackage(context.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val cancelIntent = PendingIntent.getService(
            context, 1,
            Intent(context, DownloadService::class.java).setAction(ACTION_CANCEL_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0)
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(active.isNotEmpty())
            .setContentIntent(openIntent)
            .addAction(0, "Cancel all", cancelIntent)
        if (pct != null) builder.setProgress(100, pct, false) else builder.setProgress(0, 0, active.isNotEmpty())
        return builder.build()
    }

    fun refreshNotification() {
        val ctx = appContext ?: return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val active = _queue.value.any { it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING }
        if (!active) {
            nm.cancel(NOTIF_ID)
            return
        }
        nm.notify(NOTIF_ID, buildNotification(ctx))
    }
}
