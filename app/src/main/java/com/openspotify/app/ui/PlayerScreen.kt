@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.openspotify.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import com.openspotify.app.data.lyrics.LrcParser
import com.openspotify.app.data.model.Track
import com.openspotify.app.player.PlaybackSpeedPolicy
import com.openspotify.app.player.PlayerController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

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
    val playbackSpeed by PlayerController.playbackSpeed.collectAsState()
    val sleep by PlayerController.sleepRemainingSeconds.collectAsState()
    val sleepEndOfTrack by PlayerController.sleepEndOfTrack.collectAsState()
    val position by PlayerController.positionMs.collectAsState()
    val duration by PlayerController.durationMs.collectAsState()
    val lyricsState by vm.lyrics.collectAsState()
    val highResArtwork by vm.playerArtwork.collectAsState()
    val userQueuedIds by PlayerController.userQueuedIds.collectAsState()

    val current = queue.getOrNull(index)
    val allUpcoming = remember(queue, index) {
        queue.mapIndexedNotNull { i, track ->
            if (i > index) QueueEntry(track, i) else null
        }
    }
    var showAllUpcoming by remember { mutableStateOf(false) }
    val displayQueue = remember(allUpcoming, userQueuedIds, showAllUpcoming) {
        if (showAllUpcoming) {
            allUpcoming
        } else {
            val userAdded = allUpcoming.filter { it.track.id in userQueuedIds }
            if (userAdded.isNotEmpty()) userAdded else allUpcoming.take(3)
        }
    }

    LaunchedEffect(current?.id) { vm.loadLyrics(current) }
    LaunchedEffect(current?.id) { vm.loadArtwork(current) }

    var menuExpanded by remember { mutableStateOf(false) }
    var speedMenuExpanded by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showSleep by remember { mutableStateOf(false) }
    var showFullLyrics by remember { mutableStateOf(false) }
    var copiedLyrics by remember(current?.id) { mutableStateOf(false) }
    val fullLyricListState = rememberLazyListState()
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    var queueSectionY by remember { mutableIntStateOf(0) }
    val clipboard = LocalClipboardManager.current

    // Non-jittery seek slider state
    var isSeeking by remember(current?.id) { mutableStateOf(false) }
    var dragProgress by remember(current?.id) { mutableFloatStateOf(0f) }
    var pendingSeekTargetMs by remember(current?.id) { mutableStateOf<Long?>(null) }

    LaunchedEffect(position, pendingSeekTargetMs) {
        val target = pendingSeekTargetMs ?: return@LaunchedEffect
        if (abs(position - target) <= 1500L) {
            pendingSeekTargetMs = null
        }
    }
    LaunchedEffect(pendingSeekTargetMs) {
        if (pendingSeekTargetMs != null) {
            delay(1500L)
            pendingSeekTargetMs = null
        }
    }

    val displayedPositionMs = when {
        isSeeking && duration > 0L -> (dragProgress * duration.toFloat()).toLong().coerceIn(0L, duration)
        pendingSeekTargetMs != null -> pendingSeekTargetMs!!
        else -> position
    }
    val sliderValue = when {
        isSeeking -> dragProgress.coerceIn(0f, 1f)
        duration > 0L -> (displayedPositionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }

    val activeLyric = remember(lyricsState.lines, lyricsState.timed, displayedPositionMs) {
        if (!lyricsState.timed || lyricsState.lines.isEmpty()) -1
        else LrcParser.activeLineIndex(lyricsState.lines, displayedPositionMs)
    }

    val artworkScale by animateFloatAsState(
        targetValue = if (playing) 1.0f else 0.94f,
        animationSpec = tween(durationMillis = 260),
        label = "player-artwork-scale"
    )

    Scaffold(
        containerColor = OpenfyColors.Background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = { Text("Now Playing", fontWeight = FontWeight.SemiBold) },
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
                        DropdownMenuItem(
                            text = { Text("Settings") },
                            onClick = { menuExpanded = false; vm.setShowSettings(true) }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to playlist") },
                            enabled = current != null,
                            onClick = {
                                menuExpanded = false
                                if (current != null) showAddToPlaylist = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to queue") },
                            enabled = current != null,
                            onClick = {
                                menuExpanded = false
                                if (current != null) vm.enqueueTrack(current)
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
                                val sleepLabel = when {
                                    sleepEndOfTrack -> "end of track"
                                    sleep > 0 -> "${sleep / 60}m ${sleep % 60}s"
                                    else -> "off"
                                }
                                Text("Sleep timer: $sleepLabel")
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
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to OpenfyColors.PrimaryAccent.copy(alpha = 0.18f),
                            0.32f to OpenfyColors.SoftAccentContainer.copy(alpha = 0.12f),
                            0.62f to OpenfyColors.Background,
                            1.0f to OpenfyColors.Background
                        )
                    )
                )
                .padding(padding)
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
                    .verticalScroll(scrollState)
            ) {
                if (current != null) {
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        TrackArtwork(
                            url = highResArtwork ?: current.thumbnailUrl,
                            size = 280.dp,
                            corner = 16.dp,
                            modifier = Modifier.scale(artworkScale),
                            contentDescription = "Artwork for ${current.displayTitle}"
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                current.displayTitle,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                current.displayArtist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                    Spacer(Modifier.height(44.dp))
                    Text("Nothing playing", style = MaterialTheme.typography.headlineSmall)
                }

                Spacer(Modifier.height(12.dp))
                Slider(
                    value = sliderValue,
                    onValueChange = { value ->
                        isSeeking = true
                        dragProgress = value.coerceIn(0f, 1f)
                    },
                    onValueChangeFinished = {
                        val targetMs = (dragProgress * duration.toFloat()).toLong().coerceAtLeast(0L)
                        isSeeking = false
                        pendingSeekTargetMs = targetMs
                        PlayerController.seekTo(targetMs)
                    },
                    enabled = duration > 0,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        formatTime(displayedPositionMs),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        formatTime(duration),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(14.dp))
                val shuffleTint = ModeTint(shuffle)
                val globalTint = ModeTint(globalShuffle)
                val repeatTint = ModeTint(repeat)
                val sleepActive = sleep > 0L || sleepEndOfTrack
                val sleepTint = if (sleepActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant

                // Primary transport row
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp),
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
                        onClick = { PlayerController.previous() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.SkipPrevious, "Previous", modifier = Modifier.size(34.dp))
                    }
                    Surface(
                        onClick = { PlayerController.playPause() },
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play or pause",
                                modifier = Modifier.size(38.dp),
                                tint = Color.Black
                            )
                        }
                    }
                    IconButton(
                        onClick = { PlayerController.next() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(Icons.Default.SkipNext, "Next", modifier = Modifier.size(34.dp))
                    }
                    IconButton(
                        onClick = { PlayerController.toggleRepeat() },
                        modifier = Modifier.background(ModeBackground(repeat), CircleShape)
                    ) {
                        Icon(Icons.Default.Repeat, "Loop playlist", tint = repeatTint)
                    }
                }

                Spacer(Modifier.height(12.dp))
                // Secondary utility row
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { vm.toggleGlobalShuffle() },
                        modifier = Modifier.background(ModeBackground(globalShuffle), CircleShape)
                    ) {
                        GlobalShuffleIcon(tint = globalTint)
                    }

                    Box {
                        val speedActive = abs(playbackSpeed - PlaybackSpeedPolicy.DEFAULT_SPEED) > 0.01f
                        Surface(
                            onClick = { speedMenuExpanded = true },
                            shape = RoundedCornerShape(50),
                            color = if (speedActive) OpenfyColors.SoftAccentContainer else OpenfyColors.CardSurface,
                            border = BorderStroke(
                                1.dp,
                                if (speedActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f) else OpenfyColors.HairlineDivider
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Speed,
                                    contentDescription = "Playback speed",
                                    tint = if (speedActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    PlaybackSpeedPolicy.formatLabel(playbackSpeed),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (speedActive) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = speedMenuExpanded,
                            onDismissRequest = { speedMenuExpanded = false }
                        ) {
                            listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speedOption ->
                                val selectedSpeed = abs(playbackSpeed - speedOption) < 0.01f
                                DropdownMenuItem(
                                    leadingIcon = {
                                        if (selectedSpeed) {
                                            Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary)
                                        }
                                    },
                                    text = { Text(PlaybackSpeedPolicy.formatLabel(speedOption)) },
                                    onClick = {
                                        speedMenuExpanded = false
                                        PlayerController.setPlaybackSpeed(speedOption)
                                    }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = { showSleep = true },
                        modifier = Modifier.background(ModeBackground(sleepActive), CircleShape)
                    ) {
                        Icon(
                            Icons.Default.Timer,
                            contentDescription = if (sleepActive) "Sleep timer active" else "Set sleep timer",
                            tint = sleepTint
                        )
                    }

                    IconButton(
                        onClick = { if (lyricsState.lines.isNotEmpty()) showFullLyrics = true },
                        enabled = lyricsState.lines.isNotEmpty()
                    ) {
                        Icon(
                            Icons.Default.Lyrics,
                            contentDescription = "Open full screen lyrics",
                            tint = if (lyricsState.lines.isNotEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
                        )
                    }

                    IconButton(
                        onClick = {
                            showAllUpcoming = true
                            coroutineScope.launch {
                                scrollState.animateScrollTo(queueSectionY)
                            }
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = "Jump to queue",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(Modifier.height(18.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = OpenfyColors.CardSurface.copy(alpha = 0.75f)),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, OpenfyColors.HairlineDivider),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Lyrics",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            if (lyricsState.loading) {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            }
                            if (lyricsState.message.isNotBlank()) {
                                TextButton(onClick = { vm.loadLyrics(current, force = true) }) { Text("Retry") }
                            }
                            TextButton(
                                onClick = { showFullLyrics = true },
                                enabled = lyricsState.lines.isNotEmpty()
                            ) { Text("Full screen") }
                        }
                        Spacer(Modifier.height(4.dp))
                        when {
                            lyricsState.lines.isNotEmpty() -> {
                                val last = lyricsState.lines.lastIndex
                                val start = if (activeLyric >= 0) (activeLyric - 1).coerceAtLeast(0) else 0
                                val end = if (activeLyric >= 0) (activeLyric + 4).coerceAtMost(last) else 4.coerceAtMost(last)
                                for (i in start..end) {
                                    val line = lyricsState.lines[i]
                                    val active = lyricsState.timed && i == activeLyric
                                    val lineColor by animateColorAsState(
                                        targetValue = if (active) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                                alpha = if (lyricsState.timed && i < activeLyric) 0.45f else 0.78f
                                            )
                                        },
                                        animationSpec = tween(180),
                                        label = "lyric-preview-$i"
                                    )
                                    Text(
                                        line.text,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(enabled = lyricsState.timed) {
                                                pendingSeekTargetMs = line.timeMs
                                                PlayerController.seekTo(line.timeMs)
                                            }
                                            .padding(vertical = 6.dp, horizontal = 4.dp),
                                        color = lineColor,
                                        style = if (active) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                                if (!lyricsState.timed) {
                                    Spacer(Modifier.height(4.dp))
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
                    }
                }

                Spacer(Modifier.height(18.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onGloballyPositioned { coords ->
                            queueSectionY = coords.positionInParent().y.roundToInt()
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (showAllUpcoming) "Full queue (${allUpcoming.size})" else "Next up (${displayQueue.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (allUpcoming.size > 3 || (!showAllUpcoming && displayQueue.size < allUpcoming.size)) {
                            TextButton(onClick = { showAllUpcoming = !showAllUpcoming }) {
                                Text(if (showAllUpcoming) "Show less" else "Show all (${allUpcoming.size})")
                            }
                        }
                        if (allUpcoming.isNotEmpty()) {
                            IconButton(onClick = { PlayerController.clearUpcomingQueue() }) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = "Clear upcoming")
                            }
                        }
                    }
                    if (displayQueue.isEmpty()) {
                        Text(
                            "No upcoming songs in queue.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        QueueList(displayQueue, Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }

    if (showFullLyrics && lyricsState.lines.isNotEmpty()) {
        LaunchedEffect(activeLyric) {
            if (activeLyric >= 0) {
                fullLyricListState.animateScrollToItem(activeLyric, -180)
            }
        }
        Dialog(
            onDismissRequest = { showFullLyrics = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = OpenfyColors.Background
            ) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    OpenfyColors.SoftAccentContainer.copy(alpha = 0.25f),
                                    OpenfyColors.Background
                                )
                            )
                        )
                        .padding(16.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Lyrics", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            if (current != null) {
                                Text(
                                    "${current.displayTitle} · ${current.displayArtist}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        TextButton(
                            onClick = {
                                val text = lyricsState.lines.joinToString("\n") { it.text }
                                clipboard.setText(AnnotatedString(text))
                                copiedLyrics = true
                            }
                        ) {
                            Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (copiedLyrics) "Copied" else "Copy")
                        }
                        IconButton(onClick = { showFullLyrics = false }) {
                            Icon(Icons.Default.Close, "Close lyrics")
                        }
                    }
                    if (lyricsState.timed) {
                        Text(
                            "Tap any line to jump to that moment",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(
                        state = fullLyricListState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        itemsIndexed(lyricsState.lines) { i, line ->
                            val active = lyricsState.timed && i == activeLyric
                            val lineColor by animateColorAsState(
                                targetValue = if (active) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                        alpha = if (lyricsState.timed && i < activeLyric) 0.45f else 0.82f
                                    )
                                },
                                animationSpec = tween(180),
                                label = "full-lyric-$i"
                            )
                            Text(
                                line.text,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = lyricsState.timed) {
                                        pendingSeekTargetMs = line.timeMs
                                        PlayerController.seekTo(line.timeMs)
                                    }
                                    .padding(vertical = 10.dp, horizontal = 8.dp),
                                color = lineColor,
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
        var customMinutes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSleep = false },
            containerColor = OpenfyColors.ElevatedSurface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Sleep timer", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("End of current track", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Pause automatically when this song finishes",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = sleepEndOfTrack,
                            onCheckedChange = { enabled ->
                                PlayerController.setSleepAtEndOfTrack(enabled)
                                if (enabled) showSleep = false
                            }
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = OpenfyColors.HairlineDivider)
                    Spacer(Modifier.height(12.dp))
                    Text("Presets", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(5L, 10L, 15L, 30L, 45L, 60L).forEach { minutes ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    PlayerController.setSleepTimer(minutes)
                                    showSleep = false
                                },
                                label = { Text("${minutes}m") }
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = customMinutes,
                            onValueChange = { customMinutes = it.filter { c -> c.isDigit() }.take(3) },
                            label = { Text("Custom minutes") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                val mins = customMinutes.toLongOrNull()?.coerceIn(1L, 480L) ?: return@TextButton
                                PlayerController.setSleepTimer(mins)
                                showSleep = false
                            },
                            enabled = (customMinutes.toLongOrNull() ?: 0L) > 0L
                        ) { Text("Set") }
                    }
                    if (sleep > 0L) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { PlayerController.extendSleepTimer(5L) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("+5 minutes (${sleep / 60}m ${sleep % 60}s left)")
                        }
                    }
                }
            },
            confirmButton = {
                if (sleep > 0L || sleepEndOfTrack) {
                    TextButton(onClick = {
                        PlayerController.setSleepTimer(0L)
                        showSleep = false
                    }) { Text("Turn off", color = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = { showSleep = false }) { Text("Close") }
            }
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
    val latestIndex by rememberUpdatedState(index)
    val latestPreviousIndex by rememberUpdatedState(previousIndex)
    val latestNextIndex by rememberUpdatedState(nextIndex)
    val density = LocalDensity.current
    val step = with(density) { 52.dp.toPx() }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var reorderMenuOpen by remember { mutableStateOf(false) }

    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(28.dp, 44.dp)
                .clickable { reorderMenuOpen = true }
                .pointerInput(index) {
                    detectDragGestures(
                        onDragEnd = { dragOffset = 0f },
                        onDragCancel = { dragOffset = 0f }
                    ) { change, dragAmount ->
                        change.consume()
                        dragOffset += dragAmount.y
                        val targetDown = latestNextIndex
                        val targetUp = latestPreviousIndex
                        if (dragOffset >= step && targetDown != null) {
                            PlayerController.moveQueueItem(latestIndex, targetDown)
                            dragOffset -= step
                        } else if (dragOffset <= -step && targetUp != null) {
                            PlayerController.moveQueueItem(latestIndex, targetUp)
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
            Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${position + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(10.dp))
            TrackArtwork(url = track.thumbnailUrl, size = 40.dp, corner = 6.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(track.displayTitle, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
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
