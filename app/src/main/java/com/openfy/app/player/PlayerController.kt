package com.openfy.app.player

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.openfy.app.data.model.RecommendationScope
import com.openfy.app.data.model.Track
import com.openfy.app.data.metadata.LibraryMetadataPolicy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

object PlayerController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controller: MediaController? = null
    private var connectFuture: ListenableFuture<MediaController>? = null
    private var connecting = false
    private var queue: List<Track> = emptyList()
    private var uris: Map<String, String> = emptyMap()
    private var mimeTypes: Map<String, String> = emptyMap()
    private var sleepJob: Job? = null
    private var progressJob: Job? = null
    private var prefs: SharedPreferences? = null
    private var pendingPlay: (() -> Unit)? = null
    private var appContext: Context? = null
    private var pendingResumeTrackId: String? = null
    private var pendingResumePositionMs = 0L
    private var lastPositionPersistedAtMs = 0L
    private var onlineCollectionPlayback = false

    var onTrackPlayed: ((Track) -> Unit)? = null
    var onNextRequested: ((Track) -> Unit)? = null
    var onResumeRequested: ((Track) -> Unit)? = null
    var onPlaybackError: ((Track, PlaybackException) -> Unit)? = null

    private val _isConnected = MutableStateFlow(false)
    val isConnected: StateFlow<Boolean> = _isConnected

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering

    private val _isResolving = MutableStateFlow(false)
    val isResolving: StateFlow<Boolean> = _isResolving

    private val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError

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

    private val _crossfadeSeconds = MutableStateFlow(PlaybackSettings.DEFAULT_CROSSFADE_SECONDS)
    val crossfadeSeconds: StateFlow<Int> = _crossfadeSeconds

    private val _recommendationScope = MutableStateFlow(RecommendationScope.ACROSS_COLLECTIONS)
    val recommendationScope: StateFlow<RecommendationScope> = _recommendationScope

    private val _playbackSpeed = MutableStateFlow(PlaybackSpeedPolicy.DEFAULT_SPEED)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed

    private val _sleepRemainingSeconds = MutableStateFlow(0L)
    val sleepRemainingSeconds: StateFlow<Long> = _sleepRemainingSeconds

    private val _sleepEndOfTrack = MutableStateFlow(false)
    val sleepEndOfTrack: StateFlow<Boolean> = _sleepEndOfTrack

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
    private var pendingHistoryTransitions = 0

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (PlaybackStatusPolicy.shouldClearErrorOnPlaying(isPlaying, _isResolving.value)) {
                _playbackError.value = null
            }
            activeController()?.let { syncProgress(it) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _isBuffering.value = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_READY) {
                _playbackError.value = null
            }
            val player = activeController()
            player?.let { syncProgress(it) }
            if (playbackState == Player.STATE_ENDED) {
                if (_sleepEndOfTrack.value) {
                    _sleepEndOfTrack.value = false
                    player?.pause()
                    return
                }
                val current = _currentTrack.value
                val action = PlaybackModePolicy.playbackEndAction(
                    hasNextMediaItem = player?.hasNextMediaItem() == true,
                    repeatEnabled = _repeat.value && !onlineCollectionPlayback,
                    hasRecommendation = onNextRequested != null
                )
                when (action) {
                    PlaybackModePolicy.NextAction.QUEUE -> player?.seekToNextMediaItem()
                    PlaybackModePolicy.NextAction.SMART -> current?.let { onNextRequested?.invoke(it) }
                    PlaybackModePolicy.NextAction.NONE -> Unit
                    PlaybackModePolicy.NextAction.HISTORY -> Unit
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Log.e(
                TAG,
                "Player error [${error.errorCodeName} / ${error.errorCode}]: ${error.message}",
                error
            )
            _isPlaying.value = false
            _isBuffering.value = false
            _isResolving.value = false
            val httpStatusCode = extractHttpStatusCode(error)
            val message = PlayerRecoveryPolicy.friendlyErrorMessage(
                errorCode = error.errorCode,
                httpStatusCode = httpStatusCode,
                detail = error.message
            )
            _playbackError.value = message
            _currentTrack.value?.let { track ->
                onPlaybackError?.invoke(track, error)
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _playbackError.value = null
            val mediaId = mediaItem?.mediaId
            val player = activeController()
            val controllerIndex = player?.currentMediaItemIndex
            val index = controllerIndex
                ?.takeIf { it in queue.indices && queue[it].id == mediaId }
                ?: queue.indexOfFirst { it.id == mediaId }
            val wasHistoryNavigation = pendingHistoryTransitions > 0
            if (wasHistoryNavigation) pendingHistoryTransitions--
            val newTrack = queue.getOrNull(index)
            _currentIndex.value = index
            _currentTrack.value = newTrack
            _positionMs.value = 0
            if (newTrack != null) {
                val playerDuration = player?.duration ?: -1L
                _durationMs.value = if (playerDuration > 0L) {
                    playerDuration
                } else {
                    (newTrack.durationSeconds * 1000L).coerceAtLeast(0L)
                }
            } else {
                _durationMs.value = 0L
            }
            if (!wasHistoryNavigation && index >= 0) {
                persistLastTrack(queue[index])
                pruneUserQueued(index)
                if (_sleepEndOfTrack.value && (
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                            reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                        )
                ) {
                    _sleepEndOfTrack.value = false
                    player?.pause()
                    return
                }
                recordHistory(index)
                onTrackPlayed?.invoke(queue[index])
            } else if (_sleepEndOfTrack.value && (
                    reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT
                    )
            ) {
                _sleepEndOfTrack.value = false
                player?.pause()
            }
        }
    }

    fun setResolving(resolving: Boolean) {
        _isResolving.value = resolving
        if (resolving) {
            _playbackError.value = null
        }
    }

    fun reportError(message: String?) {
        _isResolving.value = false
        _isBuffering.value = false
        _playbackError.value = message?.takeIf { it.isNotBlank() }
    }

    fun clearError() {
        _playbackError.value = null
    }

    fun connect(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        if (prefs == null) {
            prefs = appCtx.getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
            _repeat.value = prefs?.getBoolean(KEY_REPEAT, false) ?: false
            _crossfadeSeconds.value = prefs?.getInt(
                PlaybackSettings.KEY_CROSSFADE_SECONDS,
                PlaybackSettings.DEFAULT_CROSSFADE_SECONDS
            )?.coerceIn(0, PlaybackSettings.MAX_CROSSFADE_SECONDS)
                ?: PlaybackSettings.DEFAULT_CROSSFADE_SECONDS
            _recommendationScope.value = runCatching {
                RecommendationScope.valueOf(
                    prefs?.getString(KEY_RECOMMENDATION_SCOPE, RecommendationScope.ACROSS_COLLECTIONS.name)
                        ?: RecommendationScope.ACROSS_COLLECTIONS.name
                )
            }.getOrDefault(RecommendationScope.ACROSS_COLLECTIONS)
            _playbackSpeed.value = PlaybackSpeedPolicy.clamp(
                prefs?.getFloat(KEY_PLAYBACK_SPEED, PlaybackSpeedPolicy.DEFAULT_SPEED)
                    ?: PlaybackSpeedPolicy.DEFAULT_SPEED
            )
        }
        val existing = controller
        if (existing != null && existing.isConnected) return
        if (existing != null && !existing.isConnected) {
            release()
        }
        if (connecting) return

        connecting = true
        val token = SessionToken(appCtx, ComponentName(appCtx, PlaybackService::class.java))
        val future = MediaController.Builder(appCtx, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(c: MediaController) {
                    if (controller === c) {
                        runCatching { c.removeListener(listener) }
                        controller = null
                        progressJob?.cancel()
                        progressJob = null
                        _isConnected.value = false
                        _isPlaying.value = false
                        _isBuffering.value = false
                    }
                }
            })
            .buildAsync()
        connectFuture = future
        future.addListener({
            connecting = false
            if (connectFuture !== future) {
                runCatching {
                    if (!future.isCancelled) {
                        future.get().release()
                    }
                }
                return@addListener
            }
            connectFuture = null
            try {
                val activePlayer = future.get()
                if (!activePlayer.isConnected) {
                    runCatching { activePlayer.release() }
                    _isConnected.value = false
                    _isPlaying.value = false
                    _isBuffering.value = false
                    return@addListener
                }
                controller = activePlayer
                activePlayer.addListener(listener)
                activePlayer.repeatMode =
                    if (_repeat.value && !onlineCollectionPlayback) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
                syncShuffleMode()
                activePlayer.setPlaybackSpeed(_playbackSpeed.value)

                val pending = pendingPlay
                pendingPlay = null
                if (pending != null) {
                    _isConnected.value = true
                    _isPlaying.value = activePlayer.isPlaying
                    _isBuffering.value = activePlayer.playbackState == Player.STATE_BUFFERING
                    startProgressLoop()
                    pending.invoke()
                } else {
                    val hasActivePlayback = activePlayer.mediaItemCount > 0 && (
                        activePlayer.isPlaying ||
                            activePlayer.playbackState == Player.STATE_READY ||
                            activePlayer.playbackState == Player.STATE_BUFFERING
                        )
                    if (hasActivePlayback) {
                        syncQueueFromController(activePlayer)
                    } else {
                        val lastTrack = currentTrackForRestore()
                        activePlayer.pause()
                        activePlayer.stop()
                        activePlayer.clearMediaItems()
                        restoreLastTrack(lastTrack)
                    }
                    _isConnected.value = true
                    _isPlaying.value = activePlayer.isPlaying
                    _isBuffering.value = activePlayer.playbackState == Player.STATE_BUFFERING
                    startProgressLoop()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to connect MediaController", e)
                _isConnected.value = false
                _isPlaying.value = false
                _isBuffering.value = false
            }
        }, ContextCompat.getMainExecutor(appCtx))
    }

    private fun activeController(): MediaController? = controller?.takeIf { it.isConnected }

    private fun syncQueueFromController(player: MediaController) {
        val knownById = buildMap<String, Track> {
            loadLastTrack()?.let { put(it.id, it) }
            _currentTrack.value?.let { put(it.id, it) }
            queue.forEach { put(it.id, it) }
        }
        val updatedUris = uris.toMutableMap()
        val updatedMimeTypes = mimeTypes.toMutableMap()
        val reconstructed = (0 until player.mediaItemCount).map { i ->
            val item = player.getMediaItemAt(i)
            val id = item.mediaId.ifBlank { "item_$i" }
            val itemUri = item.localConfiguration?.uri?.toString()
            if (!itemUri.isNullOrBlank() && updatedUris[id].isNullOrBlank()) {
                updatedUris[id] = itemUri
            }
            val itemMime = item.localConfiguration?.mimeType
            if (!itemMime.isNullOrBlank() && updatedMimeTypes[id].isNullOrBlank()) {
                updatedMimeTypes[id] = itemMime
            }
            val known = knownById[id]
            val metaTitle = item.mediaMetadata.title?.toString().orEmpty()
            val metaArtist = item.mediaMetadata.artist?.toString().orEmpty()
            val metaThumbnail = item.mediaMetadata.artworkUri?.let { artwork ->
                when (artwork.scheme?.lowercase()) {
                    "http", "https", "content" -> artwork.toString()
                    "file" -> artwork.path
                    else -> null
                }
            }
            val metaAlbum = item.mediaMetadata.albumTitle?.toString()
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals(UNCATEGORIZED, ignoreCase = true) }
            val metaGenre = item.mediaMetadata.genre?.toString()
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.equals(UNCATEGORIZED, ignoreCase = true) }
            if (known != null) {
                known.copy(
                    title = known.title.ifBlank { metaTitle },
                    artist = known.artist.ifBlank { metaArtist },
                    thumbnailUrl = known.thumbnailUrl?.takeIf { it.isNotBlank() } ?: metaThumbnail,
                    album = known.album?.takeIf {
                        it.isNotBlank() && !it.equals(UNCATEGORIZED, ignoreCase = true)
                    } ?: metaAlbum,
                    genre = known.genre?.takeIf {
                        it.isNotBlank() && !it.equals(UNCATEGORIZED, ignoreCase = true)
                    } ?: metaGenre
                )
            } else {
                Track(
                    id = id,
                    title = metaTitle,
                    artist = metaArtist,
                    thumbnailUrl = metaThumbnail,
                    localPath = itemUri?.let { raw ->
                        when {
                            raw.startsWith("file://", ignoreCase = true) -> Uri.parse(raw).path
                            raw.startsWith("/") -> raw
                            else -> null
                        }
                    },
                    album = metaAlbum,
                    genre = metaGenre
                )
            }
        }
        uris = updatedUris.toMap()
        mimeTypes = updatedMimeTypes.toMap()
        queue = reconstructed
        _queue.value = reconstructed
        val idx = player.currentMediaItemIndex
            .takeIf { it in reconstructed.indices }
            ?: if (reconstructed.isNotEmpty()) 0 else -1
        _currentIndex.value = idx
        val current = reconstructed.getOrNull(idx)
        _currentTrack.value = current
        _positionMs.value = player.currentPosition.coerceAtLeast(0L)
        val fallbackDurationMs = ((current?.durationSeconds ?: 0L) * 1000L).coerceAtLeast(0L)
        _durationMs.value = if (player.duration > 0L) player.duration else fallbackDurationMs
    }

    fun release() {
        connectFuture = null
        connecting = false
        controller?.removeListener(listener)
        controller?.release()
        controller = null
        progressJob?.cancel()
        progressJob = null
        _isConnected.value = false
        _isPlaying.value = false
        _isBuffering.value = false
    }

    fun stopAndRelease() {
        sleepJob?.cancel()
        sleepJob = null
        _sleepRemainingSeconds.value = 0
        _sleepEndOfTrack.value = false
        val lastTrack = _currentTrack.value
        val savedPositionMs = if (lastTrack != null) {
            persistLastTrack(lastTrack)
            val player = activeController()
            val position = if (player != null && player.mediaItemCount > 0) {
                player.currentPosition.coerceAtLeast(0L)
            } else {
                _positionMs.value
            }
            persistPlaybackPosition(lastTrack, position)
            position
        } else 0L
        onlineCollectionPlayback = false
        pendingPlay = null
        try {
            controller?.pause()
            controller?.stop()
            controller?.clearMediaItems()
        } catch (_: Exception) {}
        release()
        queue = lastTrack?.let(::listOf).orEmpty()
        uris = emptyMap()
        mimeTypes = emptyMap()
        _isResolving.value = false
        _playbackError.value = null
        _queue.value = queue
        _userQueuedIds.value = emptySet()
        _currentIndex.value = if (lastTrack != null) 0 else -1
        _currentTrack.value = lastTrack
        _positionMs.value = savedPositionMs
        _durationMs.value = (lastTrack?.durationSeconds ?: 0L) * 1000L
        resetHistory()
    }

    fun refreshCredits(changes: List<Track>, creditIds: Set<String>? = null, albumIds: Set<String>? = null) {
        val byId = changes.associateBy { it.id }
        fun refresh(old: Track): Track {
            val new = byId[old.id] ?: return old
            val replaceCredit = creditIds == null || old.id in creditIds
            return old.copy(
                title = if (replaceCredit) new.title else old.title,
                artist = if (replaceCredit) new.artist else old.artist,
                album = if (albumIds == null || old.id in albumIds) new.album else old.album,
                genre = new.genre ?: old.genre
            )
        }
        queue = queue.map(::refresh)
        _queue.value = queue
        _currentTrack.value?.takeIf { it.id in byId }?.let {
            val updated = refresh(it)
            _currentTrack.value = updated
            persistLastTrack(updated)
        }
    }

    private fun persistLastTrack(track: Track) {
        val json = JSONObject().apply {
            put("id", track.id)
            put("title", track.title)
            put("artist", track.artist)
            put("durationSeconds", track.durationSeconds)
            put("thumbnailUrl", track.thumbnailUrl)
            put("sourceUrl", track.sourceUrl)
            put("localPath", track.localPath)
            put("album", track.album)
            put("genre", track.genre)
        }
        val preferences = prefs ?: return
        val editor = preferences.edit().putString(KEY_LAST_TRACK, json.toString())
        if (preferences.getString(KEY_LAST_POSITION_TRACK_ID, null) != track.id) {
            editor.putString(KEY_LAST_POSITION_TRACK_ID, track.id)
                .putLong(KEY_LAST_POSITION_MS, 0L)
        }
        editor.apply()
    }

    private fun persistPlaybackPosition(track: Track, positionMs: Long) {
        prefs?.edit()
            ?.putString(KEY_LAST_POSITION_TRACK_ID, track.id)
            ?.putLong(KEY_LAST_POSITION_MS, positionMs.coerceAtLeast(0L))
            ?.apply()
        lastPositionPersistedAtMs = SystemClock.elapsedRealtime()
    }

    private fun currentTrackForRestore(): Track? =
        _currentTrack.value ?: queue.getOrNull(_currentIndex.value) ?: loadLastTrack()

    private fun loadLastTrack(): Track? {
        val raw = prefs?.getString(KEY_LAST_TRACK, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            Track(
                id = json.getString("id"),
                title = json.getString("title"),
                artist = json.optString("artist"),
                durationSeconds = json.optLong("durationSeconds"),
                thumbnailUrl = json.optString("thumbnailUrl").takeUnless { it.isBlank() || it == "null" },
                sourceUrl = json.optString("sourceUrl").takeUnless { it.isBlank() || it == "null" },
                localPath = json.optString("localPath").takeUnless { it.isBlank() || it == "null" },
                album = json.optString("album").takeUnless { it.isBlank() || it == "null" },
                genre = json.optString("genre").takeUnless { it.isBlank() || it == "null" }
            ).let(LibraryMetadataPolicy::clean)
        }.getOrNull()
    }

    private fun restoreLastTrack(track: Track?) {
        if (track == null) return
        val restoredPosition = PlaybackResumePolicy.positionToRestore(
            savedTrackId = prefs?.getString(KEY_LAST_POSITION_TRACK_ID, null),
            trackId = track.id,
            savedPositionMs = prefs?.getLong(KEY_LAST_POSITION_MS, 0L) ?: 0L,
            durationMs = track.durationSeconds * 1000L
        )
        pendingResumeTrackId = track.id.takeIf { restoredPosition > 0L }
        pendingResumePositionMs = restoredPosition
        queue = listOf(track)
        _queue.value = queue
        _currentIndex.value = 0
        _currentTrack.value = track
        _positionMs.value = restoredPosition
        _durationMs.value = track.durationSeconds * 1000L
    }

    fun playLocal(tracks: List<Track>, startIndex: Int = 0) {
        setQueue(tracks, startIndex, emptyMap()) { track -> track.localPath ?: "" }
    }

    fun playRemote(
        tracks: List<Track>,
        paths: Map<String, String>,
        startIndex: Int = 0,
        mimeTypesById: Map<String, String> = emptyMap()
    ) {
        setQueue(tracks, startIndex, mimeTypesById) { track -> paths[track.id] ?: "" }
    }

    fun playTracks(
        tracks: List<Track>,
        urisById: Map<String, String>,
        startIndex: Int = 0,
        mimeTypesById: Map<String, String> = emptyMap()
    ) {
        setQueue(tracks, startIndex, mimeTypesById) { track -> urisById[track.id] ?: track.localPath ?: "" }
    }

    fun setOnlineCollectionPlayback(enabled: Boolean) {
        onlineCollectionPlayback = enabled
        activeController()?.repeatMode =
            if (_repeat.value && !enabled) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
    }

    private fun resetHistory() {
        listenHistory.clear()
        skippedIds.clear()
        historyCursor = -1
        pendingHistoryTransitions = 0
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
        if (currentIndex < 0 || _userQueuedIds.value.isEmpty()) return
        _userQueuedIds.value = QueueReorderPolicy.pruneUserQueued(
            userQueuedIds = _userQueuedIds.value,
            queueIds = queue.map { it.id },
            currentIndex = currentIndex
        )
    }

    private fun setQueue(
        tracks: List<Track>,
        startIndex: Int,
        mimeTypesById: Map<String, String> = emptyMap(),
        uriFor: (Track) -> String
    ) {
        if (tracks.isEmpty()) return
        _playbackError.value = null
        _isResolving.value = false
        _userQueuedIds.value = emptySet()
        resetHistory()
        queue = tracks
        uris = tracks.associate { it.id to uriFor(it) }
        mimeTypes = buildMap {
            tracks.forEach { track ->
                val uri = uris[track.id].orEmpty()
                PlaybackUrlPolicy.mimeTypeForPlayback(uri, mimeTypesById[track.id])?.let { mime ->
                    put(track.id, mime)
                }
            }
        }
        _queue.value = tracks
        val items = tracks.map { mediaItem(it, uris[it.id].orEmpty(), mimeTypes[it.id]) }
        val safeIndex = startIndex.coerceIn(0, items.lastIndex)
        val startTrack = tracks[safeIndex]
        val resumePositionMs = if (pendingResumeTrackId == startTrack.id) {
            PlaybackResumePolicy.positionToRestore(
                savedTrackId = pendingResumeTrackId,
                trackId = startTrack.id,
                savedPositionMs = pendingResumePositionMs,
                durationMs = startTrack.durationSeconds * 1000L
            )
        } else {
            0L
        }
        pendingResumeTrackId = null
        pendingResumePositionMs = 0L
        _currentIndex.value = safeIndex
        _currentTrack.value = startTrack
        persistLastTrack(startTrack)
        persistPlaybackPosition(startTrack, resumePositionMs)
        _positionMs.value = resumePositionMs
        _durationMs.value = (startTrack.durationSeconds * 1000L).coerceAtLeast(0L)
        val player = activeController()
        if (player != null) {
            pendingPlay = null
            player.setMediaItems(items, safeIndex, resumePositionMs)
            player.prepare()
            player.play()
        } else {
            pendingPlay = {
                activeController()?.let { p ->
                    p.setMediaItems(items, safeIndex, resumePositionMs)
                    p.prepare()
                    p.play()
                }
            }
            appContext?.let(::connect)
        }
    }

    private fun mediaItem(track: Track, uri: String, mimeType: String? = null): MediaItem {
        val parsedUri = if (uri.startsWith("/")) {
            Uri.fromFile(File(uri))
        } else {
            Uri.parse(uri)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.displayTitle)
            .setArtist(track.displayArtist)
        track.album?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals(UNCATEGORIZED, ignoreCase = true) }
            ?.let { metadata.setAlbumTitle(it) }
        track.genre?.trim()
            ?.takeIf { it.isNotEmpty() && !it.equals(UNCATEGORIZED, ignoreCase = true) }
            ?.let { metadata.setGenre(it) }
        artworkUri(track)?.let { metadata.setArtworkUri(it) }
        val builder = MediaItem.Builder()
            .setUri(parsedUri)
            .setMediaId(track.id)
            .setMediaMetadata(metadata.build())
        PlaybackUrlPolicy.mimeTypeForPlayback(uri, mimeType)?.let { effectiveMime ->
            builder.setMimeType(effectiveMime)
        }
        return builder.build()
    }

    /**
     * Resolves lock-screen/notification artwork. Remote thumbnails are preferred;
     * local artwork (if a track points at a cached image path) is exposed as a
     * file URI so Media3 can load it in-process for the session and notification.
     */
    private fun artworkUri(track: Track): Uri? {
        val raw = track.thumbnailUrl?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return when {
            raw.startsWith("https://", ignoreCase = true) ||
                raw.startsWith("http://", ignoreCase = true) ||
                raw.startsWith("content://", ignoreCase = true) -> Uri.parse(raw)
            raw.startsWith("file://", ignoreCase = true) -> {
                val path = runCatching { Uri.parse(raw).path }.getOrNull()
                path?.let(::File)?.takeIf { it.isFile }?.let(Uri::fromFile)
            }
            raw.startsWith("/") -> File(raw).takeIf { it.isFile }?.let(Uri::fromFile)
            else -> null
        }
    }

    fun addToQueue(track: Track, resolvedUri: String? = null, mimeType: String? = null): Boolean {
        val player = activeController() ?: return false
        val effectiveUri = resolvedUri?.takeIf { it.isNotBlank() }
            ?: uris[track.id]?.takeIf { it.isNotBlank() }
            ?: track.localPath.orEmpty()
        if (effectiveUri.isBlank()) return false
        val effectiveMime = PlaybackUrlPolicy.mimeTypeForPlayback(
            effectiveUri,
            mimeType ?: mimeTypes[track.id]
        )

        if (player.mediaItemCount == 0) {
            val current = _currentTrack.value
            val currentUri = if (queue.isNotEmpty() && current != null) {
                uris[current.id]?.takeIf { it.isNotBlank() }
                    ?: current.localPath?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            if (current != null && !currentUri.isNullOrBlank()) {
                val currentMime = PlaybackUrlPolicy.mimeTypeForPlayback(currentUri, mimeTypes[current.id])
                val resumePos = _positionMs.value.coerceAtLeast(0L)
                pendingResumeTrackId = null
                pendingResumePositionMs = 0L
                player.setMediaItem(mediaItem(current, currentUri, currentMime), resumePos)
                player.prepare()
                player.addMediaItem(mediaItem(track, effectiveUri, effectiveMime))
                queue = listOf(current, track)
                uris = uris + (current.id to currentUri) + (track.id to effectiveUri)
                mimeTypes = buildMap {
                    putAll(mimeTypes)
                    if (currentMime != null) put(current.id, currentMime) else remove(current.id)
                    if (effectiveMime != null) put(track.id, effectiveMime) else remove(track.id)
                }
                _currentIndex.value = 0
                _currentTrack.value = current
                _userQueuedIds.value = _userQueuedIds.value + track.id
                _queue.value = queue
            } else {
                pendingResumeTrackId = null
                pendingResumePositionMs = 0L
                queue = listOf(track)
                uris = mapOf(track.id to effectiveUri)
                mimeTypes = if (effectiveMime != null) mapOf(track.id to effectiveMime) else emptyMap()
                _userQueuedIds.value = emptySet()
                _currentIndex.value = 0
                _currentTrack.value = track
                _positionMs.value = 0L
                _durationMs.value = (track.durationSeconds * 1000L).coerceAtLeast(0L)
                _queue.value = queue
                player.setMediaItem(mediaItem(track, effectiveUri, effectiveMime))
                player.prepare()
            }
            return true
        }

        player.addMediaItem(mediaItem(track, effectiveUri, effectiveMime))
        queue = queue + track
        uris = uris + (track.id to effectiveUri)
        mimeTypes = if (effectiveMime != null) {
            mimeTypes + (track.id to effectiveMime)
        } else {
            mimeTypes - track.id
        }
        _userQueuedIds.value = _userQueuedIds.value + track.id
        _queue.value = queue
        return true
    }

    /** Replaces the item directly after the current one, or appends when at the end. */
    fun replaceNext(track: Track, uri: String, mimeType: String? = null) {
        val player = activeController() ?: return
        if (uri.isBlank()) return
        val insertAt = _currentIndex.value + 1
        val effectiveMime = PlaybackUrlPolicy.mimeTypeForPlayback(uri, mimeType)
        val item = mediaItem(track, uri, effectiveMime)
        val evicted = queue.getOrNull(insertAt)
        if (insertAt < player.mediaItemCount) {
            player.removeMediaItem(insertAt)
            player.addMediaItem(insertAt, item)
        } else {
            player.addMediaItem(item)
        }
        val newQueue = queue.toMutableList()
        if (insertAt < newQueue.size) newQueue[insertAt] = track else newQueue.add(track)
        queue = newQueue
        val remainingIds = newQueue.map { it.id }
        var nextUris = uris
        var nextMimeTypes = mimeTypes
        if (evicted != null && evicted.id != track.id && !QueueReorderPolicy.retainUriOnRemove(remainingIds, evicted.id)) {
            nextUris = nextUris - evicted.id
            nextMimeTypes = nextMimeTypes - evicted.id
        }
        if (evicted != null && evicted.id != track.id &&
            !QueueReorderPolicy.retainUserQueuedOnRemove(remainingIds, _currentIndex.value, evicted.id)
        ) {
            _userQueuedIds.value = _userQueuedIds.value - evicted.id
        }
        uris = nextUris + (track.id to uri)
        mimeTypes = if (effectiveMime != null) {
            nextMimeTypes + (track.id to effectiveMime)
        } else {
            nextMimeTypes - track.id
        }
        _queue.value = queue
    }

    fun removeFromQueue(index: Int) {
        val player = activeController() ?: return
        if (index !in queue.indices) return
        val removed = queue[index]
        val oldCurrent = _currentIndex.value
        if (index < player.mediaItemCount) {
            player.removeMediaItem(index)
        }
        val newQueue = queue.toMutableList().apply { removeAt(index) }
        queue = newQueue
        val newCurrent = when {
            queue.isEmpty() -> -1
            index < oldCurrent -> oldCurrent - 1
            index == oldCurrent -> minOf(index, queue.lastIndex)
            else -> oldCurrent
        }
        val remainingIds = newQueue.map { it.id }
        if (!QueueReorderPolicy.retainUriOnRemove(remainingIds, removed.id)) {
            uris = uris - removed.id
            mimeTypes = mimeTypes - removed.id
        }
        if (!QueueReorderPolicy.retainUserQueuedOnRemove(remainingIds, newCurrent, removed.id)) {
            _userQueuedIds.value = _userQueuedIds.value - removed.id
        }
        _queue.value = queue
        _currentIndex.value = newCurrent
        if (queue.isEmpty()) {
            _currentTrack.value = null
            _durationMs.value = 0L
            _positionMs.value = 0L
            _isPlaying.value = false
            _isBuffering.value = false
            player.stop()
            player.clearMediaItems()
        } else if (index == oldCurrent) {
            val nextTrack = queue.getOrNull(newCurrent)
            _currentTrack.value = nextTrack
            _positionMs.value = 0L
            _durationMs.value = ((nextTrack?.durationSeconds ?: 0L) * 1000L).coerceAtLeast(0L)
        }
    }

    /** Safely removes all queue entries matching [ids], e.g. when downloaded files are deleted. */
    fun removeTrackIdsFromQueue(ids: Set<String>) {
        if (ids.isEmpty()) return
        val matchingIndices = queue.indices.filter { queue[it].id in ids }
        if (matchingIndices.isEmpty()) {
            if (_currentTrack.value?.id in ids) {
                _currentTrack.value = null
                _currentIndex.value = -1
                _positionMs.value = 0L
                _durationMs.value = 0L
            }
        } else {
            val player = activeController()
            if (player != null) {
                for (index in matchingIndices.asReversed()) {
                    removeFromQueue(index)
                }
            } else {
                val oldCurrent = _currentIndex.value
                val oldCurrentId = queue.getOrNull(oldCurrent)?.id
                val newQueue = queue.filterNot { it.id in ids }
                val remainingIds = newQueue.map { it.id }
                val removedBeforeCurrent = matchingIndices.count { it < oldCurrent }
                val newCurrent = when {
                    newQueue.isEmpty() -> -1
                    oldCurrent >= 0 -> (oldCurrent - removedBeforeCurrent).coerceIn(0, newQueue.lastIndex)
                    else -> 0
                }
                queue = newQueue
                uris = uris.filterKeys { key -> key !in ids || QueueReorderPolicy.retainUriOnRemove(remainingIds, key) }
                mimeTypes = mimeTypes.filterKeys { key ->
                    key !in ids || QueueReorderPolicy.retainUriOnRemove(remainingIds, key)
                }
                _userQueuedIds.value = _userQueuedIds.value - ids
                _queue.value = newQueue
                _currentIndex.value = newCurrent
                if (newQueue.isEmpty()) {
                    _currentTrack.value = null
                    _positionMs.value = 0L
                    _durationMs.value = 0L
                } else {
                    val nextTrack = newQueue.getOrNull(newCurrent)
                    _currentTrack.value = nextTrack
                    if (oldCurrentId in ids) {
                        _positionMs.value = 0L
                        _durationMs.value = ((nextTrack?.durationSeconds ?: 0L) * 1000L).coerceAtLeast(0L)
                    }
                }
            }
        }
        if (pendingResumeTrackId in ids) {
            pendingResumeTrackId = null
            pendingResumePositionMs = 0L
        }
        if (loadLastTrack()?.id in ids) {
            prefs?.edit()
                ?.remove(KEY_LAST_TRACK)
                ?.remove(KEY_LAST_POSITION_TRACK_ID)
                ?.remove(KEY_LAST_POSITION_MS)
                ?.apply()
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        val player = activeController() ?: return
        if (from !in queue.indices) return
        val target = to.coerceIn(0, queue.lastIndex)
        if (from == target) return
        player.moveMediaItem(from, target)
        queue = QueueReorderPolicy.move(queue, from, target)
        _queue.value = queue
        _currentIndex.value = QueueReorderPolicy.moveIndex(_currentIndex.value, from, target)
    }

    fun clearUpcomingQueue() {
        val player = activeController() ?: return
        val currentIndex = _currentIndex.value
        if (currentIndex !in queue.indices) return
        val removeStart = currentIndex + 1
        if (removeStart >= player.mediaItemCount) return
        player.removeMediaItems(removeStart, player.mediaItemCount)
        val newQueue = queue.take(removeStart)
        val removedTracks = queue.drop(removeStart)
        val remainingIds = newQueue.map { it.id }
        val updatedUris = uris.toMutableMap()
        val updatedMimeTypes = mimeTypes.toMutableMap()
        removedTracks.forEach { removed ->
            if (!QueueReorderPolicy.retainUriOnRemove(remainingIds, removed.id)) {
                updatedUris.remove(removed.id)
                updatedMimeTypes.remove(removed.id)
            }
        }
        uris = updatedUris.toMap()
        mimeTypes = updatedMimeTypes.toMap()
        queue = newQueue
        _queue.value = newQueue
        _userQueuedIds.value = emptySet()
    }

    fun playPause() {
        val player = activeController()
        if (player == null) {
            if (_currentTrack.value != null) {
                pendingPlay = { playPause() }
                appContext?.let(::connect)
            }
            return
        }
        when {
            player.isPlaying -> player.pause()
            player.mediaItemCount == 0 || player.playerError != null -> {
                _playbackError.value = null
                _currentTrack.value?.let { track ->
                    val resume = onResumeRequested
                    if (resume != null) {
                        resume(track)
                    } else {
                        pendingPlay = { onResumeRequested?.invoke(track) }
                    }
                }
            }
            player.playbackState == Player.STATE_IDLE -> {
                _playbackError.value = null
                player.prepare()
                player.play()
            }
            player.playbackState == Player.STATE_ENDED -> {
                _playbackError.value = null
                player.seekTo(0L)
                player.play()
            }
            else -> {
                _playbackError.value = null
                player.play()
            }
        }
    }

    /** Moves forward through previously heard songs before falling back to normal next. */
    fun next() {
        val player = activeController() ?: return
        val target = historyTarget(1)
        val historyIndex = target?.let { queue.indexOfFirst { item -> item.id == it.second } } ?: -1
        if (target != null && historyIndex == _currentIndex.value) {
            // Skip past a duplicate history cursor entry pointing at the current track.
            historyCursor = target.first
        }
        val action = PlaybackModePolicy.nextAction(
            hasHistoryTarget = historyIndex >= 0 && historyIndex != _currentIndex.value,
            hasNextMediaItem = player.hasNextMediaItem(),
            repeatEnabled = _repeat.value && !onlineCollectionPlayback,
            hasRecommendation = onNextRequested != null
        )
        if (action == PlaybackModePolicy.NextAction.HISTORY && target != null) {
            historyCursor = target.first
            pendingHistoryTransitions++
            player.seekTo(historyIndex, 0L)
            return
        }
        val current = _currentTrack.value
        if (action == PlaybackModePolicy.NextAction.QUEUE) {
            current?.let { recordSkipped(it.id) }
            player.seekToNextMediaItem()
        } else if (action == PlaybackModePolicy.NextAction.SMART && current != null) {
            recordSkipped(current.id)
            onNextRequested?.invoke(current)
        } else {
            if (current != null) recordSkipped(current.id)
            if (action == PlaybackModePolicy.NextAction.NONE) {
                nextInQueue()
            }
        }
    }

    fun nextInQueue() {
        val player = activeController() ?: return
        if (queue.isEmpty()) return
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
        } else if (_repeat.value && !onlineCollectionPlayback) {
            player.seekTo(0, 0L)
        }
    }

    /** Inserts a related track after the current item and immediately plays it. */
    fun playNext(track: Track, uri: String, mimeType: String? = null) {
        val player = activeController() ?: return
        if (uri.isBlank()) return
        _playbackError.value = null
        val effectiveMime = PlaybackUrlPolicy.mimeTypeForPlayback(uri, mimeType)
        val maxInsert = minOf(queue.size, player.mediaItemCount)
        val insertAt = (_currentIndex.value + 1).coerceIn(0, maxInsert)
        player.addMediaItem(insertAt, mediaItem(track, uri, effectiveMime))
        queue = queue.toMutableList().apply { add(insertAt, track) }
        uris = uris + (track.id to uri)
        mimeTypes = if (effectiveMime != null) {
            mimeTypes + (track.id to effectiveMime)
        } else {
            mimeTypes - track.id
        }
        _queue.value = queue
        _currentIndex.value = insertAt
        _currentTrack.value = track
        _positionMs.value = 0L
        _durationMs.value = (track.durationSeconds * 1000L).coerceAtLeast(0L)
        player.seekTo(insertAt, 0L)
        if (player.playbackState == Player.STATE_IDLE) {
            player.prepare()
        }
        player.play()
    }

    /** Moves back through previously heard songs; at the start, restarts the current song. */
    fun previous() {
        val player = activeController() ?: return
        val target = historyTarget(-1)
        if (target != null) {
            val index = queue.indexOfFirst { it.id == target.second }
            if (index >= 0 && index != _currentIndex.value) {
                historyCursor = target.first
                pendingHistoryTransitions++
                player.seekTo(index, 0L)
                return
            }
        }
        val restartIndex = _currentIndex.value.coerceAtLeast(0)
        if (queue.isNotEmpty()) player.seekTo(restartIndex, 0L)
    }

    fun seekTo(ms: Long) {
        activeController()?.let { player ->
            player.seekTo(ms)
            _playbackError.value = null
        }
        _positionMs.value = ms
    }

    fun playAtIndex(index: Int) {
        val player = activeController() ?: return
        if (index in queue.indices) {
            _playbackError.value = null
            player.seekTo(index, 0L)
            if (player.playbackState == Player.STATE_IDLE) {
                player.prepare()
            }
            player.play()
        }
    }

    /** Plays an already queued track without inserting a duplicate media item. */
    fun playQueuedTrack(id: String): Boolean {
        val player = activeController() ?: return false
        val index = queue.indexOfFirst { it.id == id }
        if (index < 0) return false
        _playbackError.value = null
        player.seekTo(index, 0L)
        if (player.playbackState == Player.STATE_IDLE) {
            player.prepare()
        }
        player.play()
        return true
    }

    fun toggleShuffle() = setShuffle(!_shuffle.value)

    fun setShuffle(enabled: Boolean) {
        _shuffle.value = enabled
        syncShuffleMode()
    }

    fun toggleGlobalShuffle() = setGlobalShuffle(!_globalShuffle.value)

    fun setGlobalShuffle(enabled: Boolean) {
        _globalShuffle.value = enabled
        syncShuffleMode()
    }

    private fun syncShuffleMode() {
        activeController()?.shuffleModeEnabled =
            PlaybackModePolicy.playerShuffleEnabled(_shuffle.value, _globalShuffle.value)
    }

    fun toggleRepeat() = setRepeat(!_repeat.value)

    fun setRepeat(enabled: Boolean) {
        _repeat.value = enabled
        prefs?.edit()?.putBoolean(KEY_REPEAT, enabled)?.apply()
        activeController()?.repeatMode =
            if (enabled && !onlineCollectionPlayback) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
    }

    fun setCrossfadeSeconds(seconds: Int) {
        val safeSeconds = seconds.coerceIn(0, PlaybackSettings.MAX_CROSSFADE_SECONDS)
        _crossfadeSeconds.value = safeSeconds
        prefs?.edit()?.putInt(PlaybackSettings.KEY_CROSSFADE_SECONDS, safeSeconds)?.apply()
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

    fun setPlaybackSpeed(speed: Float) {
        val clamped = PlaybackSpeedPolicy.clamp(speed)
        _playbackSpeed.value = clamped
        prefs?.edit()?.putFloat(KEY_PLAYBACK_SPEED, clamped)?.apply()
        activeController()?.setPlaybackSpeed(clamped)
    }

    fun setSleepTimer(minutes: Long) {
        sleepJob?.cancel()
        sleepJob = null
        if (minutes <= 0) {
            _sleepRemainingSeconds.value = 0
            _sleepEndOfTrack.value = false
            return
        }
        _sleepEndOfTrack.value = false
        startSleepCountdown(minutes * 60)
    }

    fun setSleepAtEndOfTrack(enabled: Boolean) {
        if (enabled) {
            sleepJob?.cancel()
            sleepJob = null
            _sleepRemainingSeconds.value = 0L
            _sleepEndOfTrack.value = true
        } else {
            _sleepEndOfTrack.value = false
        }
    }

    fun extendSleepTimer(minutes: Long) {
        if (minutes <= 0L) return
        _sleepEndOfTrack.value = false
        val newTotalSeconds = _sleepRemainingSeconds.value.coerceAtLeast(0L) + minutes * 60L
        startSleepCountdown(newTotalSeconds)
    }

    private fun startSleepCountdown(totalSeconds: Long) {
        sleepJob?.cancel()
        if (totalSeconds <= 0L) {
            _sleepRemainingSeconds.value = 0L
            return
        }
        var remaining = totalSeconds
        _sleepRemainingSeconds.value = remaining
        sleepJob = scope.launch {
            while (remaining > 0) {
                delay(1000)
                remaining--
                _sleepRemainingSeconds.value = remaining
            }
            activeController()?.pause()
            _sleepRemainingSeconds.value = 0
        }
    }

    private fun startProgressLoop() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                activeController()?.let { syncProgress(it) }
                delay(500)
            }
        }
    }

    private fun syncProgress(player: Player) {
        if (player.mediaItemCount == 0) return
        _positionMs.value = player.currentPosition.coerceAtLeast(0)
        val track = _currentTrack.value
        val fallbackDurationMs = ((track?.durationSeconds ?: 0L) * 1000L).coerceAtLeast(0L)
        _durationMs.value = if (player.duration > 0L) player.duration else fallbackDurationMs
        if (track == null) return
        if (player.currentMediaItem?.mediaId != track.id) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastPositionPersistedAtMs >= POSITION_PERSIST_INTERVAL_MS) {
            persistPlaybackPosition(track, _positionMs.value)
        }
    }

    @OptIn(UnstableApi::class)
    private fun extractHttpStatusCode(error: Throwable?): Int? {
        var current = error
        var depth = 0
        while (current != null && depth < 8) {
            if (current is HttpDataSource.InvalidResponseCodeException) {
                return current.responseCode
            }
            current = current.cause
            depth++
        }
        return null
    }

    private const val TAG = "OpenfyPlayer"
    private const val UNCATEGORIZED = "Uncategorized"
    private const val KEY_REPEAT = "repeat_playlist"
    private const val KEY_RECOMMENDATION_SCOPE = "recommendation_scope"
    private const val KEY_PLAYBACK_SPEED = "playback_speed"
    private const val KEY_LAST_TRACK = "last_played_track"
    private const val KEY_LAST_POSITION_TRACK_ID = "last_played_track_position_id"
    private const val KEY_LAST_POSITION_MS = "last_played_track_position_ms"
    private const val POSITION_PERSIST_INTERVAL_MS = 5_000L
    private const val MAX_LISTEN_HISTORY = 100
    private const val MAX_SKIPPED_HISTORY = 20
}
