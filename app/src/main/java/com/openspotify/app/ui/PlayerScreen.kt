@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.openspotify.app.data.model.Track
import com.openspotify.app.player.PlayerController

@Composable
fun PlayerScreen(nav: NavController, vm: AppViewModel) {
    val queue by PlayerController.queueItems.collectAsState()
    val favoriteIds by vm.favoriteIds.collectAsState(initial = emptySet())
    val index by PlayerController.currentIndex.collectAsState()
    val playing by PlayerController.isPlaying.collectAsState()
    val shuffle by PlayerController.shuffle.collectAsState()
    val globalShuffle by PlayerController.globalShuffle.collectAsState()
    val repeat by PlayerController.repeat.collectAsState()
    val recommendationScope by PlayerController.recommendationScope.collectAsState()
    val sleep by PlayerController.sleepRemainingSeconds.collectAsState()
    val position by PlayerController.positionMs.collectAsState()
    val duration by PlayerController.durationMs.collectAsState()
    val lyricsState by vm.lyrics.collectAsState()
    val highResArtwork by vm.playerArtwork.collectAsState()
    val userQueuedIds by PlayerController.userQueuedIds.collectAsState()

    val current = queue.getOrNull(index)
    val displayQueue = remember(queue, index, userQueuedIds) {
        val upcoming = queue.mapIndexedNotNull { i, track ->
            if (i > index) QueueEntry(track, i) else null
        }
        val userAdded = upcoming.filter { it.track.id in userQueuedIds }
        if (userAdded.isNotEmpty()) userAdded else upcoming.take(3)
    }
    LaunchedEffect(current?.id) { vm.loadLyrics(current) }
    LaunchedEffect(current?.id) { vm.loadArtwork(current) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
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
                    SleepTimerStatus()
                    DownloadStatusControl(vm)
                    AudioOutputPickerButton()
                    OfflineOnlyToggle(vm)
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
                            text = { Text("Recommended: ${recommendationScope.label}") },
                            onClick = {
                                menuExpanded = false
                                PlayerController.toggleRecommendationScope()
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
                .padding(horizontal = 8.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (current != null) {
                Spacer(Modifier.height(12.dp))
                if (!current.thumbnailUrl.isNullOrBlank() || highResArtwork != null) {
                    AsyncImage(
                        model = highResArtwork ?: current.thumbnailUrl,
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
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(current.displayTitle, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(current.displayArtist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val isFavorite = current.id in favoriteIds
                    IconButton(
                        onClick = { vm.toggleFavorite(current) },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                            tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                    }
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
            val shuffleTint = ModeTint(shuffle)
            val globalTint = ModeTint(globalShuffle)
            val repeatTint = ModeTint(repeat)
            val sleepTint = if (sleep > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { PlayerController.toggleShuffle() },
                    modifier = Modifier.background(ModeBackground(shuffle), CircleShape)
                ) {
                    Icon(Icons.Default.Shuffle, "Shuffle collection", tint = shuffleTint)
                }
                IconButton(
                    onClick = { vm.toggleGlobalShuffle() },
                    modifier = Modifier.background(ModeBackground(globalShuffle), CircleShape)
                ) {
                    GlobalShuffleIcon(tint = globalTint)
                }
                IconButton(onClick = { PlayerController.previous() }) {
                    Icon(Icons.Default.SkipPrevious, "Previous")
                }
                IconButton(
                    onClick = { PlayerController.playPause() },
                    modifier = Modifier.size(56.dp).background(
                        MaterialTheme.colorScheme.primaryContainer,
                        CircleShape
                    )
                ) {
                    Icon(
                        if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                        "Play or pause",
                        modifier = Modifier.size(42.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                IconButton(onClick = { PlayerController.next() }) {
                    Icon(Icons.Default.SkipNext, "Next")
                }
                IconButton(
                    onClick = { PlayerController.toggleRepeat() },
                    modifier = Modifier.background(ModeBackground(repeat), CircleShape)
                ) {
                    Icon(Icons.Default.Repeat, "Loop playlist", tint = repeatTint)
                }
                IconButton(
                    onClick = { showSleep = true },
                    modifier = Modifier.background(ModeBackground(sleep > 0), CircleShape)
                ) {
                    Icon(
                        Icons.Default.Timer,
                        contentDescription = if (sleep > 0) "Sleep timer active" else "Set sleep timer",
                        tint = sleepTint
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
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

            Spacer(Modifier.height(16.dp))
            Text("Queue (${displayQueue.size})", style = MaterialTheme.typography.titleMedium)
            QueueList(displayQueue, Modifier.fillMaxWidth())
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

private data class QueueEntry(val track: Track, val index: Int)

@Composable
private fun QueueList(
    entries: List<QueueEntry>,
    modifier: Modifier = Modifier,
    onTrackClick: (Int) -> Unit = { PlayerController.playAtIndex(it) }
) {
    Column(modifier) {
        entries.forEachIndexed { position, entry ->
            QueueRow(
                entry = entry,
                position = position,
                previousIndex = entries.getOrNull(position - 1)?.index,
                nextIndex = entries.getOrNull(position + 1)?.index,
                onClick = { onTrackClick(entry.index) }
            )
        }
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    position: Int,
    previousIndex: Int?,
    nextIndex: Int?,
    onClick: () -> Unit
) {
    val track = entry.track
    val index = entry.index
    val density = LocalDensity.current
    val step = with(density) { 52.dp.toPx() }
    var dragOffset by remember { mutableStateOf(0f) }
    var reorderMenuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(28.dp, 44.dp)
                .clickable { reorderMenuOpen = true }
                .pointerInput(index) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        dragOffset += dragAmount.y
                        if (dragOffset >= step && nextIndex != null) {
                            PlayerController.moveQueueItem(index, nextIndex)
                            dragOffset -= step
                        } else if (dragOffset <= -step && previousIndex != null) {
                            PlayerController.moveQueueItem(index, previousIndex)
                            dragOffset += step
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Menu,
                contentDescription = "Drag to reorder",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            DropdownMenu(
                expanded = reorderMenuOpen,
                onDismissRequest = { reorderMenuOpen = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Move up") },
                    enabled = previousIndex != null,
                    onClick = {
                        reorderMenuOpen = false
                        previousIndex?.let { PlayerController.moveQueueItem(index, it) }
                    }
                )
                DropdownMenuItem(
                    text = { Text("Move down") },
                    enabled = nextIndex != null,
                    onClick = {
                        reorderMenuOpen = false
                        nextIndex?.let { PlayerController.moveQueueItem(index, it) }
                    }
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Row(
            Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("${position + 1}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(track.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    track.displayArtist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = { PlayerController.removeFromQueue(index) }) {
            Icon(Icons.Default.Close, "Remove from queue")
        }
    }
}

/** Globe with a shuffle badge: global shuffle across collections. */
@Composable
fun GlobalShuffleIcon(tint: Color) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .semantics { contentDescription = "Global shuffle" },
        contentAlignment = Alignment.BottomEnd
    ) {
        Icon(
            Icons.Default.Public,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Box(
            modifier = Modifier
                .size(13.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Default.Shuffle,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(10.dp)
            )
        }
    }
}
