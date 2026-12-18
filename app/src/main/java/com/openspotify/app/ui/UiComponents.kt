package com.openspotify.app.ui

import android.content.Context
import android.content.Intent
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.openspotify.app.data.model.Track
import com.openspotify.app.player.PlayerController
import java.io.File
import kotlin.math.absoluteValue
import kotlin.math.min

@Composable
fun AudioOutputPickerButton() {
    val context = LocalContext.current
    IconButton(onClick = { openAudioOutputPicker(context) }) {
        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Choose audio output")
    }
}

@Composable
fun ArtistAvatar(name: String, vm: AppViewModel, size: Dp, modifier: Modifier = Modifier) {
    val artistArtworks by vm.artistArtworks.collectAsState()
    LaunchedEffect(name) { vm.preloadArtistArtwork(name) }
    val imageUrl = artistArtworks[name.trim().lowercase()]
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center
    ) {
        if (!imageUrl.isNullOrBlank()) {
            AsyncImage(
                model = if (imageUrl.startsWith("/")) File(imageUrl) else imageUrl,
                contentDescription = "Artist image for $name",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                Icons.Default.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(size * 0.48f)
            )
        }
    }
}

private fun openAudioOutputPicker(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        MediaRouter2.getInstance(context).showSystemOutputSwitcher()
    ) {
        return
    }
    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
}

fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val total = ms / 1000
    val minutes = total / 60
    val seconds = total % 60
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}

/** Shared visual encoding for activable modes: green when on, muted when off. */
@Composable
fun ModeTint(active: Boolean): Color =
    if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

/** Matching subtle background used with [ModeTint] for activable modes. */
@Composable
fun ModeBackground(active: Boolean): Color =
    if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else Color.Transparent

@Composable
fun SectionHeading(title: String, action: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        action?.invoke()
    }
}

@Composable
fun SleepTimerStatus() {
    val remaining by PlayerController.sleepRemainingSeconds.collectAsState()
    if (remaining <= 0) return

    val minutes = remaining / 60
    val seconds = (remaining % 60).toString().padStart(2, '0')
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(50),
        modifier = Modifier.padding(horizontal = 4.dp)
            .semantics {
                contentDescription = "Sleep timer, $minutes minutes $seconds seconds remaining"
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Default.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(4.dp))
            Text(
                "$minutes:$seconds",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
fun MiniPlayer(nav: NavController, vm: AppViewModel) {
    val current by PlayerController.currentTrack.collectAsState()
    val playing by PlayerController.isPlaying.collectAsState()
    val position by PlayerController.positionMs.collectAsState()
    val duration by PlayerController.durationMs.collectAsState()
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())
    val downloaded by vm.library.collectAsState(initial = emptyList())

    val track = current ?: return
    val isFavorite = track.id in favoriteIds
    val isDownloaded = downloaded.any { it.id == track.id && File(it.localPath).exists() }
    val progress = if (duration > 0) min(position.toFloat() / duration.toFloat(), 1f) else 0f
    var slideDirection by remember { mutableIntStateOf(1) }
    val trackById = remember { mutableStateMapOf(track.id to track) }
    LaunchedEffect(track) { trackById[track.id] = track }

    Surface(
        color = Color(0xFF282828),
        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp),
        shadowElevation = 12.dp
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onDragEnd = {
                                when {
                                    totalDrag <= -56f -> {
                                        slideDirection = 1
                                        PlayerController.next()
                                    }
                                    totalDrag >= 56f -> {
                                        slideDirection = -1
                                        PlayerController.previous()
                                    }
                                }
                            },
                            onDragCancel = { totalDrag = 0f }
                        ) { change, dragAmount ->
                            change.consume()
                            totalDrag += dragAmount
                        }
                    }
                    .clickable { nav.navigate("player") }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AnimatedContent(
                    targetState = track.id,
                    modifier = Modifier.weight(1f),
                    transitionSpec = {
                        if (slideDirection >= 0) {
                            (slideInHorizontally(initialOffsetX = { it }, animationSpec = tween(200)) + fadeIn(animationSpec = tween(200))) togetherWith
                                (slideOutHorizontally(targetOffsetX = { -it }, animationSpec = tween(200)) + fadeOut(animationSpec = tween(200)))
                        } else {
                            (slideInHorizontally(initialOffsetX = { -it }, animationSpec = tween(200)) + fadeIn(animationSpec = tween(200))) togetherWith
                                (slideOutHorizontally(targetOffsetX = { it }, animationSpec = tween(200)) + fadeOut(animationSpec = tween(200)))
                        }
                    },
                    label = "mini-track"
                ) { visibleId ->
                    val visibleTrack = trackById[visibleId] ?: track
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (!visibleTrack.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = visibleTrack.thumbnailUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(46.dp).clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            Spacer(Modifier.size(46.dp))
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                visibleTrack.displayTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                visibleTrack.displayArtist,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                if (!isDownloaded && !track.sourceUrl.isNullOrBlank()) {
                    IconButton(
                        onClick = { vm.downloadTrack(track) },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = "Download ${track.displayTitle}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                IconButton(
                    onClick = { vm.toggleFavorite(track) },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        slideDirection = -1
                        PlayerController.previous()
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(Icons.Default.SkipPrevious, "Previous track")
                }
                IconButton(
                    onClick = { PlayerController.playPause() },
                    modifier = Modifier.size(42.dp)
                ) {
                    Icon(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = {
                        slideDirection = 1
                        PlayerController.next()
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(Icons.Default.SkipNext, "Next track")
                }
            }
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = Color(0xFF3E3E3E)
            )
        }
    }
}


@Composable
fun GenreArtwork(name: String, size: Dp, modifier: Modifier = Modifier) {
    val key = name.lowercase().trim()
    val palettes = listOf(
        listOf(Color(0xFFFF512F), Color(0xFFDD2476)), // hot
        listOf(Color(0xFF4776E6), Color(0xFF8E54E9)), // purple blue
        listOf(Color(0xFF11998E), Color(0xFF38EF7D)), // green
        listOf(Color(0xFFF7971E), Color(0xFFFFD200)), // gold
        listOf(Color(0xFFFC466B), Color(0xFF3F5EFB)), // pink blue
        listOf(Color(0xFF00B4DB), Color(0xFF0083B0)), // ocean
        listOf(Color(0xFFee0979), Color(0xFFff6a00)), // sunset
        listOf(Color(0xFF8360C3), Color(0xFF2EBF91)), // aurora
        listOf(Color(0xFF373B44), Color(0xFF4286F4)), // steel
        listOf(Color(0xFFE65C00), Color(0xFFF9D423)), // amber
    )
    val icon = when {
        listOf("rock", "metal", "punk", "grunge").any { key.contains(it) } -> "🎸"
        listOf("pop", "k-pop", "dance").any { key.contains(it) } -> "✨"
        listOf("hip", "rap", "trap", "drill").any { key.contains(it) } -> "🎤"
        listOf("jazz", "blues", "soul").any { key.contains(it) } -> "🎷"
        listOf("classical", "piano", "orchestra", "instrumental").any { key.contains(it) } -> "🎻"
        listOf("electro", "edm", "house", "techno", "trance").any { key.contains(it) } -> "⚡"
        listOf("lofi", "lo-fi", "chill", "ambient", "relax").any { key.contains(it) } -> "🌙"
        listOf("latin", "reggaeton", "salsa").any { key.contains(it) } -> "🔥"
        listOf("country", "folk", "acoustic").any { key.contains(it) } -> "🤠"
        listOf("indie", "alternative").any { key.contains(it) } -> "🌈"
        listOf("r&b", "rnb").any { key.contains(it) } -> "💜"
        listOf("gaming", "game").any { key.contains(it) } -> "🎮"
        listOf("podcast", "talk").any { key.contains(it) } -> "🎙️"
        else -> "🎵"
    }
    val colors = palettes[(key.hashCode().absoluteValue) % palettes.size]
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(10.dp))
            .background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(4.dp)
                .size(size * 0.35f)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.12f))
        )
        Text(
            text = icon,
            fontSize = (size.value * 0.42f).sp,
        )
        Text(
            text = name.take(1).uppercase(),
            color = Color.White.copy(alpha = 0.18f),
            fontSize = (size.value * 0.55f).sp,
            fontWeight = FontWeight.Black,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 2.dp)
        )
    }
}


fun artworkForSize(url: String?, size: Int): String? {
    val u = url?.trim().orEmpty()
    if (u.isEmpty()) return null
    if (u.startsWith("/") || u.startsWith("file:") || u.startsWith("content:")) return u
    // Google-hosted thumbnails often encode size as =w60-h60...
    val sized = Regex("=w\\d+-h\\d+([\\w-]*)").replace(u) { "=w${size}-h${size}${it.groupValues[1]}" }
    if (sized != u) return sized
    // YouTube video thumbs: bump to higher-res variant.
    return when {
        u.contains("i.ytimg.com/vi/", true) || u.contains("img.youtube.com/vi/", true) ->
            u.replace("/default.jpg", "/hq720.jpg")
                .replace("/mqdefault.jpg", "/hq720.jpg")
                .replace("/hqdefault.jpg", "/hq720.jpg")
                .replace("/sddefault.jpg", "/hq720.jpg")
        else -> u
    }
}
