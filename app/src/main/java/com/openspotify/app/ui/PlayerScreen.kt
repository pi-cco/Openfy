@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.openspotify.app.player.PlayerController

@Composable
fun PlayerScreen(nav: NavController, vm: AppViewModel) {
    val queue by PlayerController.queueItems.collectAsState()
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())
    val index by PlayerController.currentIndex.collectAsState()
    val playing by PlayerController.isPlaying.collectAsState()
    val shuffle by PlayerController.shuffle.collectAsState()
    val repeat by PlayerController.repeat.collectAsState()
    val recommendationScope by PlayerController.recommendationScope.collectAsState()
    val duplicateChoice by vm.duplicateChoice.collectAsState()
    val sleep by PlayerController.sleepRemainingSeconds.collectAsState()
    val position by PlayerController.positionMs.collectAsState()
    val duration by PlayerController.durationMs.collectAsState()
    val lyricsState by vm.lyrics.collectAsState()

    val current = queue.getOrNull(index)
    var menuExpanded by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showFullLyrics by remember { mutableStateOf(false) }
    val fullLyricListState = rememberLazyListState()

    val activeLyric = remember(lyricsState.lines, lyricsState.timed, position) {
        if (!lyricsState.timed || lyricsState.lines.isEmpty()) {
            -1
        } else {
            var found = -1
            for (i in lyricsState.lines.indices) {
                if (lyricsState.lines[i].timeMs <= position) found = i else break
            }
            found
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Now Playing") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    OfflineOnlyToggle(vm)
                    if (current != null) {
                        val isFavorite = current.id in favoriteIds
                        IconButton(onClick = { vm.toggleFavorite(current) }) {
                            Icon(
                                if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                                tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(Icons.Default.MoreVert, "More options")
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        DropdownMenuItem(text = { Text("Settings") }, onClick = { menuExpanded = false; vm.setShowSettings(true) })
                        DropdownMenuItem(
                            text = { Text("Add to playlist") },
                            onClick = {
                                menuExpanded = false
                                if (current != null) showAddToPlaylist = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to queue") },
                            onClick = {
                                menuExpanded = false
                                if (current != null) PlayerController.addToQueue(current)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Queue") },
                            onClick = {
                                menuExpanded = false
                                showQueue = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (shuffle) "Shuffle: on" else "Shuffle: off") },
                            onClick = {
                                menuExpanded = false
                                PlayerController.toggleShuffle()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (repeat) "Loop playlist: on" else "Loop playlist: off") },
                            onClick = {
                                menuExpanded = false
                                PlayerController.toggleRepeat()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Recommended: ${recommendationScope.label}") },
                            onClick = {
                                menuExpanded = false
                                PlayerController.toggleRecommendationScope()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate downloads: ${duplicateChoice.label}") },
                            onClick = {
                                menuExpanded = false
                                vm.cycleDuplicateChoice()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Download") },
                            enabled = current?.sourceUrl != null && current.localPath == null,
                            onClick = {
                                menuExpanded = false
                                if (current != null) vm.downloadTrack(current)
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Sleep timer" + if (sleep > 0) ": ${sleep / 60}m ${sleep % 60}s" else ": off"
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                showSleep = true
                            }
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (current != null) {
                Spacer(Modifier.height(12.dp))
                if (!current.thumbnailUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = current.thumbnailUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(220.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .align(Alignment.CenterHorizontally)
                    )
                } else {
                    Spacer(Modifier.height(220.dp))
                }
                Spacer(Modifier.height(16.dp))
                Column(Modifier.fillMaxWidth()) {
                    Text(current.displayTitle, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(current.displayArtist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                Spacer(Modifier.height(36.dp))
                Text("Nothing playing", style = MaterialTheme.typography.headlineSmall)
            }

            Spacer(Modifier.height(12.dp))
            val progress = if (duration > 0) (position.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
            Slider(
                value = progress,
                onValueChange = { value -> PlayerController.seekTo((value * duration.toFloat()).toLong().coerceAtLeast(0)) },
                enabled = duration > 0,
                modifier = Modifier.fillMaxWidth()
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatTime(position), style = MaterialTheme.typography.labelSmall)
                Text(formatTime(duration), style = MaterialTheme.typography.labelSmall)
            }

            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                IconButton(onClick = { PlayerController.toggleShuffle() }) {
                    Icon(
                        Icons.Default.Shuffle,
                        "Shuffle collection",
                        tint = if (shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { vm.playGlobalShuffle(current) }) {
                    GlobalShuffleIcon(tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { PlayerController.previous() }) { Icon(Icons.Default.SkipPrevious, "Previous") }
                IconButton(onClick = { PlayerController.playPause() }) {
                    Icon(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        "Play or pause",
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = { PlayerController.next() }) { Icon(Icons.Default.SkipNext, "Next") }
                IconButton(onClick = { PlayerController.toggleRepeat() }) {
                    Icon(
                        Icons.Default.Repeat,
                        "Loop playlist",
                        tint = if (repeat) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Text("Queue (${queue.size})", style = MaterialTheme.typography.titleMedium)
            Column {
                queue.forEachIndexed { i, track ->
                    Row(
                        Modifier.fillMaxWidth().clickable { PlayerController.playAtIndex(i) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${i + 1}",
                            color = if (i == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                track.displayTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (i == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                track.displayArtist,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (i == index && playing) {
                            Icon(Icons.Default.PlayArrow, "Playing", tint = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Lyrics",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    if (lyricsState.loading) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                    if (lyricsState.message.isNotBlank()) {
                        TextButton(onClick = { vm.loadLyrics(current) }) { Text("Retry") }
                    }
                    TextButton(
                        onClick = { showFullLyrics = true },
                        enabled = lyricsState.lines.isNotEmpty()
                    ) { Text("Full screen") }
                }
                Spacer(Modifier.height(6.dp))

                when {
                    lyricsState.lines.isNotEmpty() -> {
                        val last = lyricsState.lines.lastIndex
                        val start = if (activeLyric >= 0) (activeLyric - 1).coerceAtLeast(0) else 0
                        val end = if (activeLyric >= 0) (activeLyric + 4).coerceAtMost(last) else 4.coerceAtMost(last)
                        for (i in start..end) {
                            val line = lyricsState.lines[i]
                            val active = lyricsState.timed && i == activeLyric
                            Text(
                                line.text,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                color = if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = if (lyricsState.timed && i < activeLyric) 0.45f else 0.75f
                                    )
                                },
                                style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                        if (!lyricsState.timed) {
                            Text(
                                "No timed lyrics available; showing plain text.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    lyricsState.loading -> Text(
                        "Loading lyrics...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    lyricsState.message.isNotBlank() -> Text(
                        lyricsState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    else -> Text(
                        "No lyrics available for this song.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showFullLyrics && lyricsState.lines.isNotEmpty()) {
        LaunchedEffect(activeLyric) {
            if (activeLyric >= 0) {
                fullLyricListState.animateScrollToItem(activeLyric, -160)
            }
        }
        Dialog(
            onDismissRequest = { showFullLyrics = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(Modifier.fillMaxSize().padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Lyrics", style = MaterialTheme.typography.headlineSmall)
                            if (current != null) {
                                Text(
                                    current.displayTitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(onClick = { showFullLyrics = false }) {
                            Icon(Icons.Default.Close, "Close lyrics")
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(
                        state = fullLyricListState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(lyricsState.lines) { i, line ->
                            val active = lyricsState.timed && i == activeLyric
                            Text(
                                line.text,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                color = if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = if (lyricsState.timed && i < activeLyric) 0.45f else 0.8f
                                    )
                                },
                                style = if (active) {
                                    MaterialTheme.typography.headlineSmall
                                } else {
                                    MaterialTheme.typography.titleMedium
                                },
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    }

    val playlistTarget = current
    if (showAddToPlaylist && playlistTarget != null) {
        AddToPlaylistDialog(vm, playlistTarget, onDismiss = { showAddToPlaylist = false })
    }

    if (showQueue) {
        AlertDialog(
            onDismissRequest = { showQueue = false },
            title = { Text("Queue") },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp)) {
                    itemsIndexed(queue) { i, track ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    PlayerController.playAtIndex(i)
                                    showQueue = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${i + 1}",
                                color = if (i == index) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(track.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    track.displayArtist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showQueue = false }) { Text("Close") } }
        )
    }

    if (showSleep) {
        AlertDialog(
            onDismissRequest = { showSleep = false },
            title = { Text("Sleep timer") },
            text = {
                Column {
                    listOf(5L, 15L, 30L, 60L, 0L).forEach { minutes ->
                        TextButton(onClick = {
                            PlayerController.setSleepTimer(minutes)
                            showSleep = false
                        }) {
                            Text(if (minutes == 0L) "Off" else "$minutes minutes")
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSleep = false }) { Text("Close") } }
        )
    }
}


/** Globe outline crossed with a shuffle arrow: global shuffle across collections. */
@Composable
private fun GlobalShuffleIcon(tint: Color) {
    Canvas(modifier = Modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.7.dp.toPx())
        drawCircle(color = tint, radius = w * 0.36f, center = Offset(w / 2f, h / 2f), style = stroke)
        drawLine(tint, Offset(w / 2f, h * 0.14f), Offset(w / 2f, h * 0.86f), strokeWidth = 1.2.dp.toPx())
        drawLine(tint, Offset(w * 0.16f, h / 2f), Offset(w * 0.84f, h / 2f), strokeWidth = 1.2.dp.toPx())
        drawLine(tint, Offset(w * 0.55f, h * 0.26f), Offset(w * 0.86f, h * 0.26f), strokeWidth = 1.6.dp.toPx())
        drawLine(tint, Offset(w * 0.86f, h * 0.26f), Offset(w * 0.78f, h * 0.19f), strokeWidth = 1.6.dp.toPx())
        drawLine(tint, Offset(w * 0.86f, h * 0.26f), Offset(w * 0.78f, h * 0.33f), strokeWidth = 1.6.dp.toPx())
        drawLine(tint, Offset(w * 0.14f, h * 0.74f), Offset(w * 0.45f, h * 0.74f), strokeWidth = 1.6.dp.toPx())
        drawLine(tint, Offset(w * 0.45f, h * 0.74f), Offset(w * 0.37f, h * 0.67f), strokeWidth = 1.6.dp.toPx())
        drawLine(tint, Offset(w * 0.45f, h * 0.74f), Offset(w * 0.37f, h * 0.81f), strokeWidth = 1.6.dp.toPx())
        drawLine(tint, Offset(w * 0.38f, h * 0.66f), Offset(w * 0.62f, h * 0.34f), strokeWidth = 1.6.dp.toPx())
    }
}
