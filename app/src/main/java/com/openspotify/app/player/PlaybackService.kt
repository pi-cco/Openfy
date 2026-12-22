package com.openspotify.app.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.openspotify.app.R
import com.openspotify.app.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PlaybackService : MediaLibraryService() {
    private var mediaSession: MediaLibrarySession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var fadeJob: Job? = null
    private var fadeInStartPositionMs: Long? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        createChannel()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId(CHANNEL_ID)
                .setChannelName(R.string.channel_playback_name)
                .build()
        )
        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(this).setDataSourceFactory(PlaybackCache.dataSourceFactory(this))
            )
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int
            ) {
                fadeInStartPositionMs = when (reason) {
                    Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
                    Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> 0L
                    else -> player.currentPosition.coerceAtLeast(0L)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(
                    TAG,
                    "Playback error [${error.errorCodeName} / ${error.errorCode}]: ${error.message}",
                    error
                )
            }
        })
        val sessionIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            sessionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        mediaSession = MediaLibrarySession.Builder(this, player, object : MediaLibrarySession.Callback {})
            .setSessionActivity(sessionActivityPendingIntent)
            .build()
        fadeJob = serviceScope.launch {
            val preferences = getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
            while (true) {
                val fadeMs = preferences.getInt(
                    PlaybackSettings.KEY_CROSSFADE_SECONDS,
                    PlaybackSettings.DEFAULT_CROSSFADE_SECONDS
                ).coerceIn(0, PlaybackSettings.MAX_CROSSFADE_SECONDS) * 1000L
                if (fadeMs == 0L || !player.isPlaying || player.playbackState == Player.STATE_IDLE) {
                    if (player.volume != 1f) {
                        player.volume = 1f
                    }
                    fadeInStartPositionMs = null
                    delay(IDLE_FADE_POLL_MS)
                } else {
                    val positionMs = player.currentPosition.coerceAtLeast(0)
                    val durationMs = player.duration
                    val canFadeOut = player.hasNextMediaItem() ||
                        player.repeatMode != Player.REPEAT_MODE_OFF
                    val fadeOutGain = TrackFade.fadeOutGain(
                        positionMs = positionMs,
                        durationMs = durationMs,
                        fadeMs = fadeMs,
                        hasNextTrack = canFadeOut
                    )
                    val fadeStart = fadeInStartPositionMs
                    val fadeInGain = if (fadeStart != null) {
                        if (positionMs < fadeStart) {
                            fadeInStartPositionMs = null
                            1f
                        } else {
                            TrackFade.fadeInGain(positionMs, fadeStart, fadeMs)
                        }
                    } else {
                        1f
                    }
                    val targetVolume = minOf(fadeOutGain, fadeInGain)
                    if (player.volume != targetVolume) {
                        player.volume = targetVolume
                    }
                    if (fadeInGain >= 1f) fadeInStartPositionMs = null
                    delay(ACTIVE_FADE_POLL_MS)
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        runCatching {
            val player = mediaSession?.player
            player?.stop()
            player?.clearMediaItems()
        }
        runCatching { stopSelf() }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        fadeJob?.cancel()
        serviceScope.coroutineContext[Job]?.cancel()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_playback_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = getString(R.string.channel_playback_desc) }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "open_spotify_playback"
        private const val TAG = "OpenfyPlaybackService"
        private const val ACTIVE_FADE_POLL_MS = 50L
        private const val IDLE_FADE_POLL_MS = 300L
    }
}
