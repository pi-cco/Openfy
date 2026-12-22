package com.openspotify.app.data.download

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.openspotify.app.data.model.DownloadNetworkMode
import com.openspotify.app.data.model.DownloadQueueItem
import com.openspotify.app.data.model.DownloadState
import com.openspotify.app.data.model.Track
import com.openspotify.app.data.network.ConnectivityPolicy
import com.openspotify.app.data.network.DownloadConnectivityResult
import com.openspotify.app.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.max

object DownloadQueueManager {
    const val CHANNEL_ID = "downloads"
    const val NOTIF_ID = 2201
    const val ACTION_CANCEL_ALL = "com.openspotify.app.action.CANCEL_ALL_DOWNLOADS"
    const val ACTION_CANCEL_ONE = "com.openspotify.app.action.CANCEL_ONE_DOWNLOAD"
    const val EXTRA_ID = "id"
    private const val TAG = "DownloadQueueManager"
    private const val PREFS_NAME = "player_prefs"
    private const val KEY_PENDING_DOWNLOADS = "pending_downloads_json"
    private const val KEY_DOWNLOAD_NETWORK_MODE = "download_network_mode"
    private const val AUTO_RETRY_DELAY_MS = 8_000L
    private const val MAX_AUTO_RETRIES = 3
    private const val FINISHED_RETENTION_MS = 4_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _queue = MutableStateFlow<List<DownloadQueueItem>>(emptyList())
    val queue: StateFlow<List<DownloadQueueItem>> = _queue

    private val jobs = ConcurrentHashMap<String, Job>()
    private val retryJobs = ConcurrentHashMap<String, Job>()
    private val trackLocks = ConcurrentHashMap<String, Mutex>()
    private val attempts = ConcurrentHashMap<String, Int>()
    private val cancelled = ConcurrentHashMap.newKeySet<String>()
    private val running = AtomicBoolean(false)
    private val serviceTimedOut = AtomicBoolean(false)
    private val itemIdCounter = AtomicLong(0L)
    private val downloadManagerLock = Any()
    @SuppressLint("StaticFieldLeak")
    @Volatile private var sharedDownloadManager: DownloadManager? = null
    @Volatile private var appContext: Context? = null

    /** Optional deferred resolver for Deezer/Spotify/imported tracks before downloading. */
    @Volatile
    var trackResolver: (suspend (Track) -> Track?)? = null

    fun init(context: Context) {
        appContext = context.applicationContext
        ensureChannel()
    }

    private fun downloadManager(context: Context): DownloadManager =
        sharedDownloadManager ?: synchronized(downloadManagerLock) {
            sharedDownloadManager ?: DownloadManager(context.applicationContext).also {
                sharedDownloadManager = it
            }
        }

    fun enqueue(context: Context, tracks: List<Track>) {
        init(context)
        serviceTimedOut.set(false)
        val batchTs = System.currentTimeMillis()
        val items = tracks.map { track ->
            DownloadQueueItem(
                id = "${track.id}_${batchTs}_${itemIdCounter.incrementAndGet()}",
                trackId = track.id,
                title = track.displayTitle,
                artist = track.displayArtist,
                state = DownloadState.QUEUED,
                sourceUrl = track.sourceUrl,
                durationSeconds = track.durationSeconds,
                thumbnailUrl = track.thumbnailUrl,
                album = track.album,
                genre = track.genre
            )
        }
        items.forEach { attempts[it.id] = 1 }
        _queue.update { it + items }
        persistPending()
        ensureRunning()
    }

    fun isRetryPending(id: String): Boolean =
        retryJobs.containsKey(id) || _queue.value.any { it.id == id && it.retryPending }

    private fun isActiveItem(item: DownloadQueueItem): Boolean =
        DownloadQueuePolicy.isActiveItem(item) { id -> isRetryPending(id) }

    fun cancel(id: String) {
        cancelled += id
        jobs[id]?.cancel()
        retryJobs.remove(id)?.cancel()
        update(
            id,
            state = DownloadState.CANCELLED,
            message = "Cancelled",
            bytesPerSecond = 0L,
            retryPending = false
        )
        persistPending()
        refreshNotification()
    }

    fun cancelAll() {
        _queue.value.filter { isActiveItem(it) }.forEach { cancel(it.id) }
    }

    /** Manual retry: clears the cancelled flag and gives the item a fresh attempt budget. */
    fun retry(id: String) {
        if (_queue.value.none { it.id == id }) return
        serviceTimedOut.set(false)
        cancelled -= id
        retryJobs.remove(id)?.cancel()
        attempts[id] = 1
        val ctx = appContext
        if (ctx != null) {
            val decision = currentDownloadDecision(ctx)
            if (decision != DownloadConnectivityResult.ALLOWED) {
                update(
                    id,
                    state = DownloadState.FAILED,
                    message = networkBlockMessage(decision),
                    bytesDownloaded = 0L,
                    totalBytes = -1L,
                    bytesPerSecond = 0L,
                    retryPending = false
                )
                persistPending()
                refreshNotification()
                return
            }
        }
        update(
            id,
            state = DownloadState.QUEUED,
            message = "Retrying…",
            bytesDownloaded = 0L,
            totalBytes = -1L,
            bytesPerSecond = 0L,
            retryPending = false
        )
        persistPending()
        refreshNotification()
        ensureRunning()
    }

    /** Removes a finished/failed/cancelled row from the overlay. */
    fun dismiss(id: String) {
        cancelled -= id
        retryJobs.remove(id)?.cancel()
        jobs.remove(id)?.cancel()
        attempts.remove(id)
        _queue.update { list -> list.filterNot { it.id == id } }
        persistPending()
        refreshNotification()
    }

    fun clearFinished() {
        val toDrop = _queue.value.filterNot { isActiveItem(it) }.map { it.id }
        toDrop.forEach { id ->
            retryJobs.remove(id)?.cancel()
            attempts.remove(id)
        }
        _queue.update { list -> list.filter { isActiveItem(it) } }
        persistPending()
        refreshNotification()
    }

    fun hasActive(): Boolean = _queue.value.any { isActiveItem(it) }

    internal fun isServiceTimedOut(): Boolean = serviceTimedOut.get()

    internal fun persistPendingNow() {
        persistPending()
    }

    internal fun onServiceTimeout() {
        serviceTimedOut.set(true)
        jobs.values.forEach { it.cancel() }
        retryJobs.keys.toList().forEach { id -> retryJobs.remove(id)?.cancel() }
        _queue.update { list ->
            list.map { item ->
                if (item.state == DownloadState.DOWNLOADING || (item.state == DownloadState.FAILED && item.retryPending)) {
                    item.copy(
                        state = DownloadState.QUEUED,
                        message = "Paused",
                        bytesPerSecond = 0L,
                        retryPending = false
                    )
                } else {
                    item
                }
            }
        }
        persistPending()
    }

    fun resumePendingIfAny(context: Context) {
        init(context)
        serviceTimedOut.set(false)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PENDING_DOWNLOADS, null)
        // Drop stale completed/cancelled rows left from an earlier activity/session.
        // Failures stay so they remain discoverable until the user dismisses them.
        _queue.update { list ->
            list.filterNot { it.state == DownloadState.DONE || it.state == DownloadState.CANCELLED }
        }
        if (hasActive()) {
            if (!ensureNetworkAllowsPendingWork(context)) return
            ensureRunning()
            return
        }
        val restored = raw?.let(DownloadQueueCodec::decode).orEmpty()
        if (restored.isNotEmpty()) {
            restored.forEach { attempts.putIfAbsent(it.id, 1) }
            val restoredIds = restored.mapTo(HashSet()) { it.id }
            _queue.update { current ->
                restored + current.filter { it.state != DownloadState.QUEUED && it.id !in restoredIds }
            }
            if (!ensureNetworkAllowsPendingWork(context)) return
            ensureRunning()
        }
    }

    internal fun ensureRunning(context: Context? = appContext) {
        if (running.get() || serviceTimedOut.get()) return
        val ctx = context?.applicationContext ?: appContext ?: return
        val intent = Intent(ctx, DownloadService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Unable to start DownloadService (security)", e)
            persistPending()
        } catch (e: IllegalStateException) {
            // Covers ForegroundServiceStartNotAllowedException on API 31+ when backgrounded.
            Log.w(TAG, "Unable to start DownloadService from background", e)
            persistPending()
        }
    }

    internal suspend fun runLoop(context: Context) {
        if (!running.compareAndSet(false, true)) return
        init(context)
        try {
            val parallel = max(1, (Runtime.getRuntime().availableProcessors() / 2).coerceIn(1, 3))
            coroutineScope {
                repeat(parallel) {
                    launch {
                        while (currentCoroutineContext().isActive) {
                            val next = claimNextQueued()
                            if (next != null) {
                                val previousJob = jobs[next.id]
                                val itemJob = launch {
                                    previousJob?.join()
                                    val lock = trackLocks.computeIfAbsent(next.trackId) { Mutex() }
                                    lock.withLock {
                                        if (cancelled.contains(next.id)) {
                                            update(
                                                next.id,
                                                state = DownloadState.CANCELLED,
                                                message = "Cancelled",
                                                bytesPerSecond = 0L,
                                                retryPending = false
                                            )
                                            return@withLock
                                        }
                                        downloadOneDirect(context, next)
                                    }
                                }
                                jobs[next.id] = itemJob
                                if (cancelled.contains(next.id)) {
                                    itemJob.cancel()
                                }
                                try {
                                    itemJob.join()
                                } finally {
                                    jobs.remove(next.id, itemJob)
                                }
                            } else if (hasActive()) {
                                delay(250)
                            } else {
                                break
                            }
                        }
                    }
                }
            }
        } finally {
            running.set(false)
            persistPending()
            refreshNotification()
            val ctx = appContext
            if (ctx != null) {
                if (hasActive() && !serviceTimedOut.get()) {
                    ensureRunning(ctx)
                } else if (!hasActive()) {
                    (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(NOTIF_ID)
                    scheduleFinishedPrune()
                }
            }
        }
    }

    private fun scheduleFinishedPrune() {
        scope.launch {
            delay(FINISHED_RETENTION_MS)
            val removeIds = DownloadQueuePolicy.prunableFinishedIds(_queue.value)
            if (removeIds.isEmpty()) return@launch
            removeIds.forEach { id ->
                attempts.remove(id)
                cancelled.remove(id)
            }
            _queue.update { list -> list.filterNot { it.id in removeIds } }
            persistPending()
            refreshNotification()
        }
    }

    private fun claimNextQueued(): DownloadQueueItem? {
        while (true) {
            var claimed: DownloadQueueItem? = null
            var skippedCancelledId: String? = null
            _queue.update { list ->
                claimed = null
                skippedCancelledId = null
                val index = list.indexOfFirst { it.state == DownloadState.QUEUED }
                if (index < 0) return@update list
                val candidate = list[index]
                if (cancelled.contains(candidate.id)) {
                    skippedCancelledId = candidate.id
                    list.toMutableList().apply {
                        this[index] = candidate.copy(
                            state = DownloadState.CANCELLED,
                            message = "Cancelled",
                            bytesPerSecond = 0L,
                            retryPending = false
                        )
                    }
                } else {
                    claimed = candidate
                    list.toMutableList().apply {
                        this[index] = candidate.copy(
                            state = DownloadState.DOWNLOADING,
                            message = "",
                            retryPending = false
                        )
                    }
                }
            }
            if (skippedCancelledId != null) continue
            val item = claimed ?: return null
            retryJobs.remove(item.id)?.cancel()
            return item
        }
    }

    private fun currentDownloadDecision(context: Context): DownloadConnectivityResult {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val mode = runCatching {
            DownloadNetworkMode.valueOf(
                prefs.getString(KEY_DOWNLOAD_NETWORK_MODE, DownloadNetworkMode.WIFI_OR_MOBILE.name)
                    ?: DownloadNetworkMode.WIFI_OR_MOBILE.name
            )
        }.getOrDefault(DownloadNetworkMode.WIFI_OR_MOBILE)
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = cm?.activeNetwork
        val caps = if (cm != null && network != null) cm.getNetworkCapabilities(network) else null
        return ConnectivityPolicy.downloadDecision(
            hasActiveNetwork = network != null,
            hasInternetCapability = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true,
            hasValidatedCapability = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true,
            hasWifiTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true,
            hasEthernetTransport = caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true,
            mode = mode
        )
    }

    private fun networkBlockMessage(decision: DownloadConnectivityResult): String = when (decision) {
        DownloadConnectivityResult.OFFLINE -> ConnectivityPolicy.DOWNLOAD_OFFLINE_MESSAGE
        DownloadConnectivityResult.WIFI_ONLY -> ConnectivityPolicy.DOWNLOAD_WIFI_ONLY_MESSAGE
        DownloadConnectivityResult.ALLOWED -> ""
    }

    /**
     * Fails queued/retry-pending items immediately with friendly copy when the
     * network cannot run downloads, avoiding repeated auto-retries while offline.
     */
    private fun ensureNetworkAllowsPendingWork(context: Context): Boolean {
        val decision = currentDownloadDecision(context)
        if (decision == DownloadConnectivityResult.ALLOWED) return true
        val message = networkBlockMessage(decision)
        retryJobs.keys.toList().forEach { id -> retryJobs.remove(id)?.cancel() }
        _queue.update { list ->
            list.map { item ->
                if (item.state == DownloadState.QUEUED ||
                    (item.state == DownloadState.FAILED && item.retryPending)
                ) {
                    item.copy(
                        state = DownloadState.FAILED,
                        message = message,
                        bytesPerSecond = 0L,
                        retryPending = false
                    )
                } else {
                    item
                }
            }
        }
        persistPending()
        refreshNotification()
        return false
    }

    private suspend fun downloadOneDirect(context: Context, next: DownloadQueueItem) {
        refreshNotification()
        val decision = currentDownloadDecision(context)
        if (decision != DownloadConnectivityResult.ALLOWED) {
            update(
                next.id,
                state = DownloadState.FAILED,
                message = networkBlockMessage(decision),
                bytesPerSecond = 0L,
                retryPending = false
            )
            persistPending()
            refreshNotification()
            return
        }
        val dm = downloadManager(context)
        val initialTrack = Track(
            id = next.trackId,
            title = next.title,
            artist = next.artist,
            durationSeconds = next.durationSeconds,
            thumbnailUrl = next.thumbnailUrl,
            sourceUrl = next.sourceUrl,
            album = next.album,
            genre = next.genre
        )
        try {
            val resolver = trackResolver
            val resolvedTrack = if (resolver != null) {
                resolver.invoke(initialTrack)
                    ?: throw IllegalStateException("Could not resolve playable audio source")
            } else {
                initialTrack
            }
            dm.download(resolvedTrack) { bytes, total, speed ->
                update(next.id, bytesDownloaded = bytes, totalBytes = total, bytesPerSecond = speed)
                refreshNotification()
            }
            if (!cancelled.contains(next.id)) {
                update(
                    next.id,
                    state = DownloadState.DONE,
                    message = "Completed",
                    bytesPerSecond = 0L,
                    retryPending = false
                )
            }
        } catch (e: CancellationException) {
            if (cancelled.contains(next.id)) {
                update(
                    next.id,
                    state = DownloadState.CANCELLED,
                    message = "Cancelled",
                    bytesPerSecond = 0L,
                    retryPending = false
                )
            } else {
                update(
                    next.id,
                    state = DownloadState.QUEUED,
                    message = "Paused",
                    bytesPerSecond = 0L,
                    retryPending = false
                )
            }
            throw e
        } catch (e: Exception) {
            if (cancelled.contains(next.id)) {
                update(
                    next.id,
                    state = DownloadState.CANCELLED,
                    message = "Cancelled",
                    bytesPerSecond = 0L,
                    retryPending = false
                )
            } else {
                val made = attempts[next.id] ?: 1
                val failure = DownloadFailurePolicy.classify(e)
                Log.w(TAG, "Download failed for ${next.trackId} (attempt $made/$MAX_AUTO_RETRIES): ${e.message}", e)
                if (failure.isRetryable && made < MAX_AUTO_RETRIES) {
                    attempts[next.id] = made + 1
                    update(
                        next.id,
                        state = DownloadState.FAILED,
                        message = DownloadFailurePolicy.retryingMessage(
                            attempt = made,
                            maxAttempts = MAX_AUTO_RETRIES,
                            secondsUntilRetry = AUTO_RETRY_DELAY_MS / 1000,
                            reason = failure.reason
                        ),
                        bytesDownloaded = 0L,
                        totalBytes = -1L,
                        bytesPerSecond = 0L,
                        retryPending = true
                    )
                    scheduleAutoRetry(next.id)
                } else {
                    update(
                        next.id,
                        state = DownloadState.FAILED,
                        message = DownloadFailurePolicy.finalFailureMessage(made, failure.reason),
                        bytesPerSecond = 0L,
                        retryPending = false
                    )
                }
            }
        } finally {
            persistPending()
            refreshNotification()
        }
    }

    private fun scheduleAutoRetry(id: String) {
        retryJobs.remove(id)?.cancel()
        val retryJob = scope.launch(start = CoroutineStart.LAZY) {
            val self = currentCoroutineContext()[Job]
            try {
                delay(AUTO_RETRY_DELAY_MS)
                val item = _queue.value.firstOrNull { it.id == id } ?: return@launch
                if (cancelled.contains(id) || item.state != DownloadState.FAILED) {
                    return@launch
                }
                val nextAttempt = attempts[id] ?: 1
                if (nextAttempt > MAX_AUTO_RETRIES) {
                    val reason = item.message.substringAfterLast("· ", "").ifBlank {
                        DownloadFailurePolicy.REASON_GENERIC
                    }
                    update(
                        id,
                        message = DownloadFailurePolicy.finalFailureMessage(MAX_AUTO_RETRIES, reason),
                        bytesPerSecond = 0L,
                        retryPending = false
                    )
                    persistPending()
                    refreshNotification()
                    return@launch
                }
                update(
                    id,
                    state = DownloadState.QUEUED,
                    message = "Retrying…",
                    bytesDownloaded = 0L,
                    totalBytes = -1L,
                    bytesPerSecond = 0L,
                    retryPending = false
                )
                persistPending()
                refreshNotification()
                ensureRunning()
            } finally {
                if (self != null) {
                    retryJobs.remove(id, self)
                }
            }
        }
        retryJobs[id] = retryJob
        retryJob.start()
    }

    private fun update(
        id: String,
        state: DownloadState? = null,
        message: String? = null,
        bytesDownloaded: Long? = null,
        totalBytes: Long? = null,
        bytesPerSecond: Long? = null,
        retryPending: Boolean? = null
    ) {
        _queue.update { list ->
            list.map {
                if (it.id != id) {
                    it
                } else {
                    it.copy(
                        state = state ?: it.state,
                        message = message ?: it.message,
                        bytesDownloaded = bytesDownloaded ?: it.bytesDownloaded,
                        totalBytes = totalBytes ?: it.totalBytes,
                        bytesPerSecond = bytesPerSecond ?: it.bytesPerSecond,
                        retryPending = retryPending ?: it.retryPending
                    )
                }
            }
        }
    }

    private fun persistPending() {
        val ctx = appContext ?: return
        val pending = _queue.value.filter { isActiveItem(it) }
        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PENDING_DOWNLOADS, DownloadQueueCodec.encode(pending))
            .apply()
    }

    private fun ensureChannel() {
        val ctx = appContext ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Song download progress"
                }
            )
        }
    }

    fun buildNotification(context: Context): Notification {
        init(context)
        val snapshot = _queue.value
        val active = snapshot.filter { isActiveItem(it) }
        val done = snapshot.count { it.state == DownloadState.DONE }
        val total = snapshot.size.coerceAtLeast(active.size)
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
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val cancelIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, DownloadCancelReceiver::class.java).setAction(ACTION_CANCEL_ALL),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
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

    private fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun refreshNotification() {
        val ctx = appContext ?: return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val active = _queue.value.any { isActiveItem(it) }
        if (!active) {
            nm.cancel(NOTIF_ID)
            return
        }
        if (!canPostNotifications(ctx)) return
        try {
            nm.notify(NOTIF_ID, buildNotification(ctx))
        } catch (_: SecurityException) {
            // Notification permission unavailable.
        }
    }
}
