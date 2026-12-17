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

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            controller?.let { syncProgress(it) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            controller?.let { syncProgress(it) }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val index = queue.indexOfFirst { it.id == mediaItem?.mediaId }
            _currentIndex.value = index
            _currentTrack.value = queue.getOrNull(index)
            _positionMs.value = 0
            if (index >= 0) onTrackPlayed?.invoke(queue[index])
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
        _currentIndex.value = -1
        _currentTrack.value = null
        _positionMs.value = 0
        _durationMs.value = 0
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

    private fun setQueue(tracks: List<Track>, startIndex: Int, uriFor: (Track) -> String) {
        if (tracks.isEmpty()) return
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
        _queue.value = queue
    }

    fun playPause() {
        val player = controller ?: return
        if (player.isPlaying) player.pause() else player.play()
    }

    fun next() {
        val current = _currentTrack.value
        if (current != null && onNextRequested != null) {
            onNextRequested?.invoke(current)
            return
        }
        nextInQueue()
    }

    fun nextInQueue() {
        controller?.seekToNextMediaItem()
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

    fun previous() = controller?.seekToPreviousMediaItem()

    fun seekTo(ms: Long) {
        controller?.seekTo(ms)
        _positionMs.value = ms
    }

    fun playAtIndex(index: Int) {
        val player = controller ?: return
        if (index in queue.indices) player.seekTo(index, 0L)
    }

    fun toggleShuffle() = setShuffle(!_shuffle.value)

    fun setShuffle(enabled: Boolean) {
        _shuffle.value = enabled
        controller?.shuffleModeEnabled = enabled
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
}
