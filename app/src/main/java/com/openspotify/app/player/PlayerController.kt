package com.openspotify.app.player

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import com.openspotify.app.data.model.RecommendationScope
import com.openspotify.app.data.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

object PlayerController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controller: MediaController? = null
    private var queue: List<Track> = emptyList()
    private var uris: Map<String, String> = emptyMap()
    private var sleepJob: Job? = null
    private var progressJob: Job? = null
    private var prefs: SharedPreferences? = null
    private var pendingPlay: (() -> Unit)? = null
    private var appContext: Context? = null

    var onTrackPlayed: ((Track) -> Unit)? = null
    var onNextRequested: ((Track) -> Unit)? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _currentIndex = MutableStateFlow(-1)
    val currentIndex: StateFlow<Int> = _currentIndex

    private val _currentTrack = MutableStateFlow<Track?>(null)
    val currentTrack: StateFlow<Track?> = _currentTrack

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle

    private val _globalShuffle = MutableStateFlow(false)
    val globalShuffle: StateFlow<Boolean> = _globalShuffle

    private val _repeat = MutableStateFlow(false)
    val repeat: StateFlow<Boolean> = _repeat

    private var _recommendationScope = MutableStateFlow(RecommendationScope.ACROSS_COLLECTIONS)
    val recommendationScope: StateFlow<RecommendationScope> get() = _recommendationScope

    private val _sleepRemainingSeconds = MutableStateFlow(0L)
    val sleepRemainingSeconds: StateFlow<Long> = _sleepRemainingSeconds

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs

    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queueItems: StateFlow<List<Track>> = _queue

    private val _userQueuedIds = MutableStateFlow<Set<String>>(emptySet())
    val userQueuedIds: StateFlow<Set<String>> = _userQueuedIds

    // Ordered oldest -> newest. Bounded so long listening sessions do not grow forever.
    private val listenHistory = mutableListOf<String>()
    private val skippedIds = mutableListOf<String>()
    private var historyCursor = -1
    private var navigatingHistory = false

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            controller?.let { syncProgress(it) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            controller?.let { syncProgress(it) }
            if (playbackState == Player.STATE_ENDED) {
                val current = _currentTrack.value
                if (current != null && onNextRequested != null) onNextRequested?.invoke(current) else nextInQueue()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val index = queue.indexOfFirst { it.id == mediaItem?.mediaId }
            val wasHistoryNavigation = navigatingHistory
            navigatingHistory = false
            _currentIndex.value = index
            _currentTrack.value = queue.getOrNull(index)
            _positionMs.value = 0
            if (!wasHistoryNavigation && index >= 0) {
                pruneUserQueued(index)
                recordHistory(index)
                onTrackPlayed?.invoke(queue[index])
            }
        }
    }

    fun connect(context: Context) {
        appContext = context.applicationContext
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
            _repeat.value = prefs?.getBoolean(KEY_REPEAT, false) ?: false
            _recommendationScope = MutableStateFlow(
                runCatching {
                    RecommendationScope.valueOf(
                        prefs?.getString(KEY_RECOMMENDATION_SCOPE, RecommendationScope.ACROSS_COLLECTIONS.name)
                            ?: RecommendationScope.ACROSS_COLLECTIONS.name
                    )
                }.getOrDefault(RecommendationScope.ACROSS_COLLECTIONS)
            )
        }
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            try {
                controller = future.get()
                controller?.addListener(listener)
                controller?.repeatMode = if (_repeat.value) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
                _isConnected.value = true
                _isPlaying.value = controller?.isPlaying == true
                startProgressLoop()
                val pending = pendingPlay
                pendingPlay = null
                pending?.invoke()
            } catch (_: Exception) {
                _isConnected.value = false
            }
        }, MoreExecutors.directExecutor())
    }

    fun release() {
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        progressJob?.cancel()
        progressJob = null
        _isConnected.value = false
        _isPlaying.value = false
    }

    fun stopAndRelease() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepRemainingSeconds.value = 0
        try {
            controller?.stop()
            controller?.clearMediaItems()
        } catch (_: Exception) {}
        release()
        queue = emptyList()
        uris = emptyMap()
        _queue.value = emptyList()
        _userQueuedIds.value = emptySet()
        _currentIndex.value = -1
        _currentTrack.value = null
        _positionMs.value = 0
        _durationMs.value = 0
        resetHistory()
    }

    fun playLocal(tracks: List<Track>, startIndex: Int = 0) {
        setQueue(tracks, startIndex) { track -> track.localPath ?: "" }
    }

    fun playRemote(tracks: List<Track>, paths: Map<String, String>, startIndex: Int = 0) {
        setQueue(tracks, startIndex) { track -> paths[track.id] ?: "" }
    }

    fun playTracks(tracks: List<Track>, urisById: Map<String, String>, startIndex: Int = 0) {
        setQueue(tracks, startIndex) { track -> urisById[track.id] ?: track.localPath ?: "" }
    }

    private fun resetHistory() {
        listenHistory.clear()
        skippedIds.clear()
        historyCursor = -1
        navigatingHistory = false
    }

    /** Adds a played song to the bounded history, discarding any forward branch. */
    private fun recordHistory(index: Int) {
        val id = queue.getOrNull(index)?.id ?: return
        if (historyCursor in listenHistory.indices && historyCursor < listenHistory.lastIndex) {
            while (listenHistory.size - 1 > historyCursor) {
                listenHistory.removeAt(listenHistory.lastIndex)
            }
        }
        if (listenHistory.isEmpty() || listenHistory.last() != id) {
            listenHistory.add(id)
            if (listenHistory.size > MAX_LISTEN_HISTORY) {
                listenHistory.removeAt(0)
                if (historyCursor > 0) historyCursor--
            }
        }
        historyCursor = listenHistory.lastIndex
    }

    /** Finds the nearest history entry still present in the queue. */
    private fun historyTarget(direction: Int): Pair<Int, String>? {
        var candidate = historyCursor + direction
        while (candidate in listenHistory.indices) {
            val id = listenHistory[candidate]
            if (queue.any { it.id == id }) return candidate to id
            candidate += direction
        }
        return null
    }

    /** Recently heard songs, newest last, for avoiding immediate repeats on smart skip. */
    fun recentHistoryIds(limit: Int = 10): Set<String> =
        if (limit <= 0) emptySet() else listenHistory.takeLast(limit).toSet()

    /** Songs the user explicitly skipped, so recommendations do not bring them straight back. */
    fun recentSkippedIds(limit: Int = 10): Set<String> =
        if (limit <= 0) emptySet() else skippedIds.takeLast(limit).toSet()

    private fun recordSkipped(id: String) {
        skippedIds.remove(id)
        skippedIds += id
        while (skippedIds.size > MAX_SKIPPED_HISTORY) skippedIds.removeAt(0)
    }

    private fun pruneUserQueued(currentIndex: Int) {
        if (currentIndex < 0) return
        val consumed = queue.take(currentIndex + 1).map { it.id }.toSet()
        if (consumed.isNotEmpty()) _userQueuedIds.value = _userQueuedIds.value - consumed
    }

    private fun setQueue(tracks: List<Track>, startIndex: Int, uriFor: (Track) -> String) {
        if (tracks.isEmpty()) return
        _userQueuedIds.value = emptySet()
        resetHistory()
        queue = tracks
        uris = tracks.associate { it.id to uriFor(it) }
        _queue.value = tracks
        val items = tracks.map { mediaItem(it, uris[it.id].orEmpty()) }
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        _currentIndex.value = safeIndex
        _currentTrack.value = tracks.getOrNull(safeIndex)
        _positionMs.value = 0
        controller?.let { player ->
            player.setMediaItems(items, safeIndex, 0L)
            player.prepare()
            player.play()
        }
    }

    private fun mediaItem(track: Track, uri: String) = MediaItem.Builder()
        .setUri(uri)
        .setMediaId(track.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.displayTitle)
                .setArtist(track.displayArtist)
                .build()
        )
        .build()

    fun addToQueue(track: Track) {
        val player = controller ?: return
        val uri = uris[track.id] ?: track.localPath.orEmpty()
        if (uri.isBlank()) return
        player.addMediaItem(mediaItem(track, uri))
        queue = queue + track
        uris = uris + (track.id to uri)
        _userQueuedIds.value = _userQueuedIds.value + track.id
        _queue.value = queue
    }

    /** Replaces the item directly after the current one, or appends when at the end. */
    fun replaceNext(track: Track, uri: String) {
        val player = controller ?: return
        if (uri.isBlank()) return
        val insertAt = _currentIndex.value + 1
        val item = mediaItem(track, uri)
        if (insertAt < player.mediaItemCount) {
            player.removeMediaItem(insertAt)
            player.addMediaItem(insertAt, item)
        } else {
            player.addMediaItem(item)
        }
        val newQueue = queue.toMutableList()
        if (insertAt < newQueue.size) newQueue[insertAt] = track else newQueue.add(track)
        queue = newQueue
        uris = uris + (track.id to uri)
        _queue.value = queue
    }

    fun removeFromQueue(index: Int) {
        val player = controller ?: return
        if (index !in queue.indices) return
        val removed = queue[index]
        val oldCurrent = _currentIndex.value
        player.removeMediaItem(index)
        val newQueue = queue.toMutableList().apply { removeAt(index) }
        queue = newQueue
        uris = uris.toMutableMap().apply { remove(removed.id) }.toMap()
        _userQueuedIds.value = _userQueuedIds.value - removed.id
        _queue.value = queue
        _currentIndex.value = when {
            queue.isEmpty() -> -1
            index < oldCurrent -> oldCurrent - 1
            index == oldCurrent -> minOf(index, queue.lastIndex)
            else -> oldCurrent
        }
        if (queue.isEmpty()) {
            _currentTrack.value = null
            player.stop()
        } else if (index == oldCurrent) {
            _currentTrack.value = queue.getOrNull(_currentIndex.value)
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        val player = controller ?: return
        if (from !in queue.indices || to !in queue.indices || from == to) return
        val item = player.getMediaItemAt(from)
        player.removeMediaItem(from)
        val adjustedTo = if (from < to) to - 1 else to
        player.addMediaItem(adjustedTo, item)
        val newQueue = queue.toMutableList().apply { add(adjustedTo, removeAt(from)) }
        queue = newQueue
        _queue.value = queue
        val oldCurrent = _currentIndex.value
        _currentIndex.value = when {
            from == oldCurrent -> adjustedTo
            from < oldCurrent && adjustedTo >= oldCurrent -> oldCurrent - 1
            from > oldCurrent && adjustedTo <= oldCurrent -> oldCurrent + 1
            else -> oldCurrent
        }
    }

    fun playPause() {
        val player = controller ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    /** Moves forward through previously heard songs before falling back to normal next. */
    fun next() {
        val player = controller ?: return
        val target = historyTarget(1)
        if (target != null) {
            val index = queue.indexOfFirst { it.id == target.second }
            if (index >= 0 && index != _currentIndex.value) {
                historyCursor = target.first
                navigatingHistory = true
                player.seekTo(index, 0L)
                return
            }
        }
        val current = _currentTrack.value
        if (current != null) {
            recordSkipped(current.id)
            if (onNextRequested != null) {
                onNextRequested?.invoke(current)
                return
            }
        }
        nextInQueue()
    }

    fun nextInQueue() {
        val player = controller ?: return
        if (queue.isEmpty()) return
        val nextIndex = _currentIndex.value + 1
        if (nextIndex in queue.indices) {
            player.seekTo(nextIndex, 0L)
        } else if (_repeat.value) {
            player.seekTo(0, 0L)
        }
    }

    /** Inserts a related track after the current item and immediately plays it. */
    fun playNext(track: Track, uri: String) {
        val player = controller ?: return
        if (uri.isBlank()) return
        val insertAt = (_currentIndex.value + 1).coerceIn(0, queue.size)
        player.addMediaItem(insertAt, mediaItem(track, uri))
        queue = queue.toMutableList().apply { add(insertAt, track) }
        uris = uris + (track.id to uri)
        _queue.value = queue
        player.seekTo(insertAt, 0L)
        player.play()
    }

    /** Moves back through previously heard songs; at the start, restarts the current song. */
    fun previous() {
        val player = controller ?: return
        val target = historyTarget(-1)
        if (target != null) {
            val index = queue.indexOfFirst { it.id == target.second }
            if (index >= 0 && index != _currentIndex.value) {
                historyCursor = target.first
                navigatingHistory = true
                player.seekTo(index, 0L)
                return
            }
        }
        val restartIndex = _currentIndex.value.coerceAtLeast(0)
        if (queue.isNotEmpty()) player.seekTo(restartIndex, 0L)
    }

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _positionMs.value = ms
    }

    fun playAtIndex(index: Int) {
        val player = controller ?: return
        if (index in queue.indices) player.seekTo(index, 0L)
    }

    /** Plays an already queued track without inserting a duplicate media item. */
    fun playQueuedTrack(id: String): Boolean {
        val player = controller ?: return false
        val index = queue.indexOfFirst { it.id == id }
        if (index < 0) return false
        player.seekTo(index, 0L)
        player.play()
        return true
    }

    fun toggleShuffle() = setShuffle(!_shuffle.value)

    fun setShuffle(enabled: Boolean) {
        _shuffle.value = enabled
        controller?.shuffleModeEnabled = enabled
    }

    fun toggleGlobalShuffle() = setGlobalShuffle(!_globalShuffle.value)

    fun setGlobalShuffle(enabled: Boolean) {
        _globalShuffle.value = enabled
    }

    fun toggleRepeat() = setRepeat(!_repeat.value)

    fun setRepeat(enabled: Boolean) {
        _repeat.value = enabled
        prefs?.edit()?.putBoolean(KEY_REPEAT, enabled)?.apply()
        controller?.repeatMode = if (enabled) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
    }

    fun setRecommendationScope(scope: RecommendationScope) {
        _recommendationScope.value = scope
        prefs?.edit()?.putString(KEY_RECOMMENDATION_SCOPE, scope.name)?.apply()
    }

    fun toggleRecommendationScope() {
        val next = if (_recommendationScope.value == RecommendationScope.SAME_COLLECTION) {
            RecommendationScope.ACROSS_COLLECTIONS
        } else {
            RecommendationScope.SAME_COLLECTION
        }
        setRecommendationScope(next)
    }

    fun setSleepTimer(minutes: Long) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _sleepRemainingSeconds.value = 0
            return
        }
        var remaining = minutes * 60
        _sleepRemainingSeconds.value = remaining
        sleepJob = scope.launch {
            while (remaining > 0) {
                delay(1000)
                remaining--
                _sleepRemainingSeconds.value = remaining
            }
            controller?.pause()
            _sleepRemainingSeconds.value = 0
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                controller?.let { syncProgress(it) }
                delay(500)
            }
        }
    }

    private fun syncProgress(player: Player) {
        _positionMs.value = player.currentPosition.coerceAtLeast(0)
        _durationMs.value = player.duration.coerceAtLeast(0)
    }

    private const val KEY_REPEAT = "repeat_playlist"
    private const val KEY_RECOMMENDATION_SCOPE = "recommendation_scope"
    private const val MAX_LISTEN_HISTORY = 100
    private const val MAX_SKIPPED_HISTORY = 20
}
