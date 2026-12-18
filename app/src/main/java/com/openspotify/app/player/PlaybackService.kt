package com.openspotify.app.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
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
        })
        mediaSession = MediaLibrarySession.Builder(this, player, object : MediaLibrarySession.Callback {}).build()
        fadeJob = serviceScope.launch {
            val preferences = getSharedPreferences("player_prefs", Context.MODE_PRIVATE)
            while (true) {
                val fadeMs = preferences.getInt(
                    PlaybackSettings.KEY_CROSSFADE_SECONDS,
                    PlaybackSettings.DEFAULT_CROSSFADE_SECONDS
                ).coerceIn(0, PlaybackSettings.MAX_CROSSFADE_SECONDS) * 1000L
                if (fadeMs == 0L || player.playbackState == Player.STATE_IDLE) {
                    player.volume = 1f
                    fadeInStartPositionMs = null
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
                    player.volume = minOf(fadeOutGain, fadeInGain)
                    if (fadeInGain >= 1f) fadeInStartPositionMs = null
                }
                delay(50)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onTaskRemoved(rootIntent: android.content.Intent?) {
        val player = mediaSession?.player
        player?.stop()
        player?.clearMediaItems()
        stopSelf()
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
            getString(com.openspotify.app.R.string.channel_playback_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = getString(com.openspotify.app.R.string.channel_playback_desc) }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_ID = "open_spotify_playback"
    }
}
