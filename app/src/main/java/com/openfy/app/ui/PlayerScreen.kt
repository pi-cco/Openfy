@file:OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)

package com.openfy.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import com.openfy.app.data.lyrics.LrcParser
import com.openfy.app.data.model.Track
import com.openfy.app.player.PlaybackSpeedPolicy
import com.openfy.app.player.PlayerController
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
    val buffering by PlayerController.isBuffering.collectAsState()
    val resolving by PlayerController.isResolving.collectAsState()
    val playbackError by PlayerController.playbackError.collectAsState()
    val isBusy = buffering || resolving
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
            if (userAdded.isNotEmpty()) userAdded else allUpcoming.take(4)
        }
    }

    LaunchedEffect(current?.id) { vm.loadLyrics(current) }
    LaunchedEffect(current?.id) { vm.loadArtwork(current) }

    var showOptionsSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showAddToPlaylist by remember { mutableStateOf(false) }
    var showSleepSheet by remember { mutableStateOf(false) }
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
        if (abs(position - target) <= 1500L) pendingSeekTargetMs = null
    }
    LaunchedEffect(pendingSeekTargetMs) {
        if (pendingSeekTargetMs != null) {
            delay(1500L)
            pendingSeekTargetMs = null
        }
    }

    val effectiveDurationMs = when {
        duration > 0L -> duration
        (current?.durationSeconds ?: 0L) > 0L -> current!!.durationSeconds * 1000L
        else -> 0L
    }
    val displayedPositionMs = when {
        isSeeking && effectiveDurationMs > 0L -> (dragProgress * effectiveDurationMs.toFloat()).toLong().coerceIn(0L, effectiveDurationMs)
        pendingSeekTargetMs != null -> pendingSeekTargetMs!!
        else -> position
    }
    val sliderValue = when {
        isSeeking -> dragProgress.coerceIn(0f, 1f)
        effectiveDurationMs > 0L -> (displayedPositionMs.toFloat() / effectiveDurationMs.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }

    val activeLyric = remember(lyricsState.lines, lyricsState.timed, displayedPositionMs) {
        if (!lyricsState.timed || lyricsState.lines.isEmpty()) -1
        else LrcParser.activeLineIndex(lyricsState.lines, displayedPositionMs)
    }

    val artworkUrl = highResArtwork ?: current?.thumbnailUrl
    // Prefer the already-cached thumbnail seed so PlayerScreen opens immediately in the MiniPlayer's hue.
    val accent = rememberArtworkAccentColor(current?.thumbnailUrl ?: highResArtwork, fallback = OpenfyColors.PrimaryAccent)
    val backdropTop = accent.toPlayerBackdropTop()
    val backdropMid = accent.toPlayerBackdropMid()
    val lyricsTint = accent.toLyricsCardTint()

    val artworkScale by animateFloatAsState(
        targetValue = if (playing) 1.0f else 0.90f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "player-artwork-scale"
    )

    val playingFromSubtitle = remember(current?.album, current?.artist, current?.title) {
        val title = current?.displayTitle.orEmpty()
        val album = current?.album?.takeIf {
            it.isNotBlank() &&
                !it.equals("Uncategorized", ignoreCase = true) &&
                !it.equals(title, ignoreCase = true)
        }
        album ?: current?.displayArtist ?: "Openfy"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to backdropTop,
                        0.42f to backdropMid,
                        0.78f to OpenfyColors.Background,
                        1.0f to OpenfyColors.Background
                    )
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            // Centered modern dismissible header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var totalDragY = 0f
                        detectVerticalDragGestures(
                            onDragStart = { totalDragY = 0f },
                            onDragEnd = {
                                if (totalDragY > 90f) nav.popBackStack()
                                totalDragY = 0f
                            },
                            onDragCancel = { totalDragY = 0f }
                        ) { change, dragAmount ->
                            if (dragAmount > 0f) {
                                change.consume()
                                totalDragY += dragAmount
                            }
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .padding(top = 8.dp, bottom = 2.dp)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.24f))
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { nav.popBackStack() }, modifier = Modifier.size(42.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Close player",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "PLAYING FROM",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                letterSpacing = 1.2.sp
                            ),
                            color = Color.White.copy(alpha = 0.62f),
                            maxLines = 1
                        )
                        Text(
                            text = playingFromSubtitle,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SleepTimerStatus()
                    IconButton(onClick = { showOptionsSheet = true }, modifier = Modifier.size(42.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.MoreHoriz,
                            contentDescription = "More options",
                            tint = Color.White,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }

            if (current == null) {
                OpenfyEmptyState(
                    icon = Icons.Rounded.MusicNote,
                    title = "Nothing playing",
                    subtitle = "Pick any track from Home, Search, or your Library to start listening.",
                    modifier = Modifier.navigationBarsPadding()
                )
                return@Column
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = 24.dp)
                    .navigationBarsPadding()
            ) {
                Spacer(Modifier.height(14.dp))

                // Hero artwork with diffused shadow, spring play/pause scale & horizontal swipe to change track
                val swipeThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
                var artworkDragX by remember(current.id) { mutableFloatStateOf(0f) }
                val animatedArtworkOffsetX by animateFloatAsState(
                    targetValue = artworkDragX,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "player-art-swipe-x"
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(current.id) {
                            var totalDrag = 0f
                            detectHorizontalDragGestures(
                                onDragStart = { totalDrag = 0f },
                                onHorizontalDrag = { _, dragAmount ->
                                    totalDrag += dragAmount
                                    artworkDragX = (totalDrag * 0.45f).coerceIn(-160f, 160f)
                                },
                                onDragEnd = {
                                    when {
                                        totalDrag <= -swipeThresholdPx -> PlayerController.next()
                                        totalDrag >= swipeThresholdPx -> PlayerController.previous()
                                    }
                                    totalDrag = 0f
                                    artworkDragX = 0f
                                },
                                onDragCancel = {
                                    totalDrag = 0f
                                    artworkDragX = 0f
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = current to artworkUrl,
                        contentKey = { it.first.id },
                        transitionSpec = {
                            (fadeIn(tween(260)) + scaleIn(initialScale = 0.94f, animationSpec = tween(260))) togetherWith
                                (fadeOut(tween(180)) + scaleOut(targetScale = 0.96f, animationSpec = tween(180)))
                        },
                        label = "player-art-swap"
                    ) { (visibleTrack, visibleArt) ->
                        val artShape = RoundedCornerShape(16.dp)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 420.dp)
                                .aspectRatio(1f)
                                .graphicsLayer {
                                    translationX = animatedArtworkOffsetX
                                    scaleX = artworkScale
                                    scaleY = artworkScale
                                }
                                .shadow(
                                    elevation = 30.dp,
                                    shape = artShape,
                                    ambientColor = accent.copy(alpha = 0.45f),
                                    spotColor = Color.Black.copy(alpha = 0.88f)
                                )
                                .clip(artShape)
                        ) {
                            TrackArtwork(
                                url = visibleArt ?: visibleTrack.thumbnailUrl,
                                fallbackUrl = visibleTrack.thumbnailUrl,
                                size = 420.dp,
                                corner = 16.dp,
                                modifier = Modifier.fillMaxSize(),
                                contentDescription = "Artwork for ${visibleTrack.displayTitle}"
                            )
                        }
                    }
                }

                Spacer(Modifier.height(28.dp))

                // Title (smooth marquee), clickable artist, bouncy heart
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = current.displayTitle,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            0.0f to Color.Black,
                                            0.88f to Color.Black,
                                            1.0f to Color.Transparent
                                        ),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                                .basicMarquee()
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = current.displayArtist,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable {
                                    if (current.displayArtist != "Unknown artist") {
                                        nav.openArtist(current.displayArtist)
                                    }
                                }
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    val isFavorite = current.id in favoriteIds
                    val favScale by animateFloatAsState(
                        targetValue = if (isFavorite) 1.08f else 1.0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "player-fav-scale"
                    )
                    IconButton(
                        onClick = { vm.toggleFavorite(current) },
                        modifier = Modifier.size(46.dp)
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = if (isFavorite) "Remove favorite" else "Add favorite",
                            tint = if (isFavorite) OpenfyColors.BrightHighlight else Color.White.copy(alpha = 0.82f),
                            modifier = Modifier
                                .size(28.dp)
                                .graphicsLayer {
                                    scaleX = favScale
                                    scaleY = favScale
                                }
                        )
                    }
                }

                if (!playbackError.isNullOrBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(OpenfyColors.ErrorRed.copy(alpha = 0.16f))
                            .border(0.75.dp, OpenfyColors.ErrorRed.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = playbackError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { PlayerController.playPause() }) {
                            Text("Retry", color = OpenfyColors.BrightHighlight, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Sleek playback scrubber
                OpenfySlimSlider(
                    value = sliderValue,
                    onValueChange = { value ->
                        isSeeking = true
                        dragProgress = value.coerceIn(0f, 1f)
                    },
                    onValueChangeFinished = {
                        val targetMs = (dragProgress * effectiveDurationMs.toFloat()).toLong().coerceAtLeast(0L)
                        isSeeking = false
                        pendingSeekTargetMs = targetMs
                        PlayerController.seekTo(targetMs)
                    },
                    enabled = duration > 0,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = formatTime(displayedPositionMs),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.62f)
                    )
                    Text(
                        text = if (effectiveDurationMs > 0L) formatTime(effectiveDurationMs) else "--:--",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.62f)
                    )
                }

                Spacer(Modifier.height(16.dp))

                // Primary transport row — signature white 68dp play FAB + active green dots
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TransportModeButton(
                        active = shuffle,
                        onClick = { PlayerController.toggleShuffle() }
                    ) { tint ->
                        Icon(Icons.Rounded.Shuffle, "Shuffle collection", tint = tint, modifier = Modifier.size(25.dp))
                    }
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .pressableScale(0.86f) { PlayerController.previous() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, "Previous", tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                    OpenfyPlayFab(
                        onClick = { PlayerController.playPause() },
                        playing = playing,
                        loading = isBusy,
                        size = 68.dp,
                        containerColor = Color.White,
                        contentColor = Color.Black,
                        elevation = 16.dp,
                        contentDescription = "Play or pause"
                    )
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .pressableScale(0.86f) { PlayerController.next() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                    TransportModeButton(
                        active = repeat,
                        onClick = { PlayerController.toggleRepeat() }
                    ) { tint ->
                        Icon(Icons.Rounded.Repeat, "Loop playlist", tint = tint, modifier = Modifier.size(25.dp))
                    }
                }

                Spacer(Modifier.height(22.dp))

                // Secondary utility row
                val sleepActive = sleep > 0L || sleepEndOfTrack
                val speedActive = abs(playbackSpeed - PlaybackSpeedPolicy.DEFAULT_SPEED) > 0.01f
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AudioOutputPickerButton(contentColor = Color.White.copy(alpha = 0.78f))
                    TransportModeButton(
                        active = globalShuffle,
                        onClick = { vm.toggleGlobalShuffle() }
                    ) { tint ->
                        GlobalShuffleIcon(tint = tint)
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(if (speedActive) OpenfyColors.PrimaryAccent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.10f))
                            .clickable { showSpeedSheet = true }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = PlaybackSpeedPolicy.formatLabel(playbackSpeed),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = if (speedActive) OpenfyColors.BrightHighlight else Color.White
                        )
                    }
                    TransportModeButton(
                        active = sleepActive,
                        onClick = { showSleepSheet = true }
                    ) { tint ->
                        Icon(
                            Icons.Rounded.Timer,
                            contentDescription = if (sleepActive) "Sleep timer active" else "Set sleep timer",
                            tint = tint,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            showAllUpcoming = true
                            coroutineScope.launch { scrollState.animateScrollTo(queueSectionY) }
                        }
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Jump to queue",
                            tint = Color.White.copy(alpha = 0.78f),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(Modifier.height(28.dp))

                // Vibrant modern tinted Lyrics card
                val lyricsShape = RoundedCornerShape(22.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(16.dp, lyricsShape)
                        .clip(lyricsShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(lyricsTint, lyricsTint.toDarkSurfaceTint(0.35f))
                            )
                        )
                        .border(0.75.dp, Color.White.copy(alpha = 0.12f), lyricsShape)
                        .clickable(enabled = lyricsState.lines.isNotEmpty()) { showFullLyrics = true }
                        .padding(18.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Lyrics",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        if (lyricsState.loading) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        }
                        if (lyricsState.message.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.28f))
                                    .clickable { vm.loadLyrics(current, force = true) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text("Retry", style = MaterialTheme.typography.labelMedium, color = Color.White)
                            }
                        }
                        if (lyricsState.lines.isNotEmpty()) {
                            Spacer(Modifier.width(8.dp))
                            OpenfyCircleIconButton(
                                icon = Icons.Rounded.OpenInFull,
                                contentDescription = "Open full screen lyrics",
                                onClick = { showFullLyrics = true },
                                size = 34.dp,
                                iconSize = 16.dp,
                                containerColor = Color.Black.copy(alpha = 0.28f),
                                contentColor = Color.White
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    when {
                        lyricsState.lines.isNotEmpty() -> {
                            val last = lyricsState.lines.lastIndex
                            val start = if (activeLyric >= 0) (activeLyric - 1).coerceAtLeast(0) else 0
                            val end = if (activeLyric >= 0) (activeLyric + 4).coerceAtMost(last) else 4.coerceAtMost(last)
                            for (i in start..end) {
                                key(i) {
                                    val line = lyricsState.lines[i]
                                    val active = lyricsState.timed && i == activeLyric
                                    val lineColor by animateColorAsState(
                                        targetValue = when {
                                            active -> Color.White
                                            lyricsState.timed && i < activeLyric -> Color.White.copy(alpha = 0.42f)
                                            else -> Color.White.copy(alpha = 0.68f)
                                        },
                                        animationSpec = tween(200),
                                        label = "lyric-preview-$i"
                                    )
                                    Text(
                                        text = line.text,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(enabled = lyricsState.timed) {
                                                pendingSeekTargetMs = line.timeMs
                                                PlayerController.seekTo(line.timeMs)
                                            }
                                            .padding(vertical = 6.dp),
                                        color = lineColor,
                                        style = if (active) {
                                            MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 25.sp)
                                        } else {
                                            MaterialTheme.typography.titleMedium.copy(fontSize = 16.5.sp, lineHeight = 23.sp)
                                        },
                                        fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Bold
                                    )
                                }
                            }
                            if (!lyricsState.timed) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Plain lyrics · not synced",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.56f)
                                )
                            }
                        }
                        lyricsState.loading -> Text(
                            text = "Loading lyrics…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.72f)
                        )
                        lyricsState.message.isNotBlank() -> Text(
                            text = lyricsState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        else -> Text(
                            text = "No lyrics available for this song.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.70f)
                        )
                    }
                }

                Spacer(Modifier.height(26.dp))

                // Queue section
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
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = if (showAllUpcoming) "Up next" else "Next in queue",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White
                            )
                            Text(
                                text = "${allUpcoming.size} upcoming",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                        }
                        if (allUpcoming.size > 4 || (!showAllUpcoming && displayQueue.size < allUpcoming.size)) {
                            OpenfyPillChip(
                                label = if (showAllUpcoming) "Show less" else "Show all",
                                selected = false,
                                onClick = { showAllUpcoming = !showAllUpcoming },
                                height = 32.dp
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        if (allUpcoming.isNotEmpty()) {
                            OpenfyCircleIconButton(
                                icon = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear upcoming",
                                onClick = { PlayerController.clearUpcomingQueue() },
                                size = 34.dp,
                                iconSize = 18.dp
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (displayQueue.isEmpty()) {
                        Text(
                            text = "Queue is empty.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OpenfyColors.TextSecondary,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                    } else {
                        QueueList(displayQueue, Modifier.fillMaxWidth())
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
    }

    if (showOptionsSheet) {
        val sleepLabel = when {
            sleepEndOfTrack -> "End of track"
            sleep > 0 -> "${sleep / 60}m ${sleep % 60}s left"
            else -> "Off"
        }
        TrackOptionsSheet(
            title = current?.displayTitle ?: "Openfy",
            subtitle = current?.displayArtist ?: "",
            artworkUrl = artworkUrl,
            actions = buildList {
                if (current != null) {
                    add(SheetAction("Start song radio", Icons.Rounded.Headphones) { vm.startSongRadio(current) })
                    add(SheetAction("Add to playlist", Icons.AutoMirrored.Rounded.PlaylistAdd) { showAddToPlaylist = true })
                    add(SheetAction("Add to queue", Icons.AutoMirrored.Rounded.PlaylistPlay) { vm.enqueueTrack(current) })
                    if (current.sourceUrl != null && current.localPath == null) {
                        add(SheetAction("Download", Icons.Rounded.Download) { vm.downloadTrack(current) })
                    }
                    if (current.displayArtist != "Unknown artist") {
                        add(SheetAction("Go to artist", Icons.Rounded.Person) {
                            nav.openArtist(current.displayArtist)
                        })
                    }
                }
                add(
                    SheetAction(
                        label = "Playback speed",
                        subtitle = PlaybackSpeedPolicy.formatLabel(playbackSpeed),
                        icon = Icons.Rounded.Speed
                    ) { showSpeedSheet = true }
                )
                add(
                    SheetAction(
                        label = "Sleep timer",
                        subtitle = sleepLabel,
                        icon = Icons.Rounded.Timer
                    ) { showSleepSheet = true }
                )
                add(
                    SheetAction(
                        label = "Autoplay scope",
                        subtitle = recommendationScope.label,
                        icon = Icons.Rounded.AutoAwesome
                    ) { PlayerController.toggleRecommendationScope() }
                )
                add(SheetAction("Settings", Icons.Rounded.Settings) { vm.setShowSettings(true) })
                if (current?.localPath != null) {
                    add(
                        SheetAction(
                            label = "Delete from device",
                            icon = Icons.Rounded.Delete,
                            destructive = true
                        ) { showDeleteConfirm = true }
                    )
                }
            },
            onDismiss = { showOptionsSheet = false }
        )
    }

    if (showDeleteConfirm && current != null) {
        val targetTrack = current
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = OpenfyColors.ElevatedSurface,
            title = { Text("Delete \"${targetTrack.displayTitle}\"?", color = OpenfyColors.TextPrimary) },
            text = {
                Text(
                    "This removes the downloaded audio file from your device and skips to the next song.",
                    color = OpenfyColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    vm.deleteCurrentTrack(targetTrack)
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Cancel", color = OpenfyColors.TextPrimary)
                }
            }
        )
    }

    if (showSpeedSheet) {
        OpenfyModalSheet(onDismissRequest = { showSpeedSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(6.dp))
                Text("Playback speed", style = MaterialTheme.typography.headlineSmall, color = OpenfyColors.TextPrimary)
                Spacer(Modifier.height(14.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speedOption ->
                        val selectedSpeed = abs(playbackSpeed - speedOption) < 0.01f
                        OpenfyPillChip(
                            label = PlaybackSpeedPolicy.formatLabel(speedOption),
                            selected = selectedSpeed,
                            height = 40.dp,
                            onClick = {
                                PlayerController.setPlaybackSpeed(speedOption)
                                showSpeedSheet = false
                            }
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }

    if (showFullLyrics && lyricsState.lines.isNotEmpty() && current != null) {
        val lyricScrollOffsetPx = with(LocalDensity.current) { -80.dp.roundToPx() }
        LaunchedEffect(activeLyric) {
            if (activeLyric >= 0) {
                fullLyricListState.animateScrollToItem(activeLyric, lyricScrollOffsetPx)
            }
        }
        Dialog(
            onDismissRequest = { showFullLyrics = false },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to lyricsTint,
                                0.65f to backdropMid,
                                1.0f to OpenfyColors.Background
                            )
                        )
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArtwork(url = artworkUrl, size = 40.dp, corner = 8.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = current.displayTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = current.displayArtist,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.28f))
                            .clickable {
                                val text = lyricsState.lines.joinToString("\n") { it.text }
                                clipboard.setText(AnnotatedString(text))
                                copiedLyrics = true
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.ContentCopy, null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (copiedLyrics) "Copied" else "Copy",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    OpenfyCircleIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Close lyrics",
                        onClick = { showFullLyrics = false },
                        size = 36.dp,
                        iconSize = 18.dp,
                        containerColor = Color.Black.copy(alpha = 0.28f),
                        contentColor = Color.White
                    )
                }

                LazyColumn(
                    state = fullLyricListState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(lyricsState.lines) { i, line ->
                        val active = lyricsState.timed && i == activeLyric
                        val lineColor by animateColorAsState(
                            targetValue = when {
                                active -> Color.White
                                lyricsState.timed && i < activeLyric -> Color.White.copy(alpha = 0.36f)
                                else -> Color.White.copy(alpha = 0.62f)
                            },
                            animationSpec = tween(200),
                            label = "full-lyric-$i"
                        )
                        Text(
                            text = line.text,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = lyricsState.timed) {
                                    pendingSeekTargetMs = line.timeMs
                                    PlayerController.seekTo(line.timeMs)
                                }
                                .padding(vertical = 8.dp),
                            color = lineColor,
                            style = if (active) {
                                MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, lineHeight = 33.sp)
                            } else {
                                MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp, lineHeight = 27.sp)
                            },
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.Bold
                        )
                    }
                }

                // Compact live playback footer inside full-screen lyrics
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    OpenfySlimSlider(
                        value = sliderValue,
                        onValueChange = { value ->
                            isSeeking = true
                            dragProgress = value.coerceIn(0f, 1f)
                        },
                        onValueChangeFinished = {
                            val targetMs = (dragProgress * effectiveDurationMs.toFloat()).toLong().coerceAtLeast(0L)
                            isSeeking = false
                            pendingSeekTargetMs = targetMs
                            PlayerController.seekTo(targetMs)
                        },
                        enabled = duration > 0,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OpenfyPlayFab(
                        onClick = { PlayerController.playPause() },
                        playing = playing,
                        size = 54.dp,
                        containerColor = Color.White,
                        contentColor = Color.Black,
                        elevation = 10.dp
                    )
                }
            }
        }
    }

    if (showAddToPlaylist && current != null) {
        AddToPlaylistDialog(vm, current, onDismiss = { showAddToPlaylist = false })
    }

    if (showSleepSheet) {
        var customMinutes by remember { mutableStateOf("") }
        OpenfyModalSheet(onDismissRequest = { showSleepSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(6.dp))
                Text("Sleep timer", style = MaterialTheme.typography.headlineSmall, color = OpenfyColors.TextPrimary)
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(OpenfyColors.CardSurface)
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("End of track", style = MaterialTheme.typography.titleSmall, color = OpenfyColors.TextPrimary)
                        Text(
                            text = "Pause automatically when this song ends",
                            style = MaterialTheme.typography.bodySmall,
                            color = OpenfyColors.TextSecondary
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = sleepEndOfTrack,
                        onCheckedChange = { enabled ->
                            PlayerController.setSleepAtEndOfTrack(enabled)
                            if (enabled) showSleepSheet = false
                        },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.Black,
                            checkedTrackColor = OpenfyColors.BrightHighlight,
                            uncheckedThumbColor = OpenfyColors.TextSecondary,
                            uncheckedTrackColor = OpenfyColors.InteractiveSurface,
                            uncheckedBorderColor = Color.Transparent
                        )
                    )
                }
                Spacer(Modifier.height(16.dp))
                Text("PRESETS", style = MaterialTheme.typography.labelSmall, color = OpenfyColors.TextTertiary)
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5L, 10L, 15L, 30L, 45L, 60L).forEach { minutes ->
                        OpenfyPillChip(
                            label = "$minutes min",
                            selected = false,
                            height = 38.dp,
                            onClick = {
                                PlayerController.setSleepTimer(minutes)
                                showSleepSheet = false
                            }
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OpenfyTextField(
                        value = customMinutes,
                        onValueChange = { customMinutes = it.filter { c -> c.isDigit() }.take(3) },
                        label = "Custom minutes",
                        placeholder = "e.g. 20",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(1f)
                    )
                    OpenfyPrimaryPillButton(
                        text = "Set",
                        enabled = (customMinutes.toLongOrNull() ?: 0L) > 0L,
                        onClick = {
                            val mins = customMinutes.toLongOrNull()?.coerceIn(1L, 480L) ?: return@OpenfyPrimaryPillButton
                            PlayerController.setSleepTimer(mins)
                            showSleepSheet = false
                        },
                        modifier = Modifier.height(48.dp)
                    )
                }
                if (sleep > 0L || sleepEndOfTrack) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (sleep > 0L) {
                            OpenfyTonalPillButton(
                                text = "+5 min (${sleep / 60}m ${sleep % 60}s)",
                                onClick = { PlayerController.extendSleepTimer(5L) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        OpenfyTonalPillButton(
                            text = "Turn off",
                            containerColor = OpenfyColors.ErrorRed.copy(alpha = 0.16f),
                            contentColor = OpenfyColors.ErrorRed,
                            onClick = {
                                PlayerController.setSleepTimer(0L)
                                showSleepSheet = false
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun TransportModeButton(
    active: Boolean,
    onClick: () -> Unit,
    content: @Composable (Color) -> Unit
) {
    val tint by animateColorAsState(
        targetValue = if (active) OpenfyColors.BrightHighlight else Color.White.copy(alpha = 0.72f),
        animationSpec = tween(180),
        label = "transport-tint"
    )
    val dotScale by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "transport-dot"
    )
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content(tint)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 3.dp)
                .size(4.5.dp)
                .graphicsLayer {
                    scaleX = dotScale
                    scaleY = dotScale
                    alpha = dotScale
                }
                .clip(CircleShape)
                .background(OpenfyColors.BrightHighlight)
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
    var sheetEntry by remember { mutableStateOf<Triple<QueueEntry, Int?, Int?>?>(null) }

    Column(modifier) {
        entries.forEachIndexed { position, entry ->
            val occurrenceKey = "${entry.track.id}#${entries.take(position).count { it.track.id == entry.track.id }}"
            val prev = entries.getOrNull(position - 1)?.index
            val next = entries.getOrNull(position + 1)?.index
            key(occurrenceKey) {
                QueueRow(
                    entry = entry,
                    rowKey = occurrenceKey,
                    position = position,
                    previousIndex = prev,
                    nextIndex = next,
                    onClick = { onTrackClick(entry.index) },
                    onOpenReorder = { sheetEntry = Triple(entry, prev, next) }
                )
            }
        }
    }

    sheetEntry?.let { (entry, prev, next) ->
        TrackOptionsSheet(
            title = entry.track.displayTitle,
            subtitle = entry.track.displayArtist,
            artworkUrl = entry.track.thumbnailUrl,
            actions = buildList {
                add(
                    SheetAction(
                        label = "Move up",
                        icon = Icons.Rounded.KeyboardArrowUp,
                        enabled = prev != null
                    ) { prev?.let { PlayerController.moveQueueItem(entry.index, it) } }
                )
                add(
                    SheetAction(
                        label = "Move down",
                        icon = Icons.Rounded.KeyboardArrowDown,
                        enabled = next != null
                    ) { next?.let { PlayerController.moveQueueItem(entry.index, it) } }
                )
                add(
                    SheetAction(
                        label = "Remove from queue",
                        icon = Icons.Rounded.Delete,
                        destructive = true
                    ) { PlayerController.removeFromQueue(entry.index) }
                )
            },
            onDismiss = { sheetEntry = null }
        )
    }
}

@Composable
private fun QueueRow(
    entry: QueueEntry,
    rowKey: String,
    position: Int,
    previousIndex: Int?,
    nextIndex: Int?,
    onClick: () -> Unit,
    onOpenReorder: () -> Unit
) {
    val track = entry.track
    val index = entry.index
    val latestIndex by rememberUpdatedState(index)
    val latestPreviousIndex by rememberUpdatedState(previousIndex)
    val latestNextIndex by rememberUpdatedState(nextIndex)
    val density = LocalDensity.current
    val step = with(density) { 54.dp.toPx() }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${position + 1}",
            style = MaterialTheme.typography.labelMedium,
            color = OpenfyColors.TextTertiary,
            modifier = Modifier.width(22.dp),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.width(8.dp))
        TrackArtwork(url = track.thumbnailUrl, size = 46.dp, corner = 8.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = track.displayTitle,
                style = MaterialTheme.typography.titleSmall,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = track.displayArtist,
                style = MaterialTheme.typography.bodySmall,
                color = OpenfyColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = { PlayerController.removeFromQueue(index) },
            modifier = Modifier.size(34.dp)
        ) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Remove from queue",
                tint = OpenfyColors.TextTertiary,
                modifier = Modifier.size(18.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(34.dp, 44.dp)
                .clickable(onClick = onOpenReorder)
                .pointerInput(rowKey) {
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
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "Drag to reorder",
                tint = OpenfyColors.TextSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/** Globe with a shuffle badge: global shuffle across collections. */
@Composable
fun GlobalShuffleIcon(tint: Color) {
    Box(
        modifier = Modifier
            .size(25.dp)
            .semantics { contentDescription = "Global shuffle" },
        contentAlignment = Alignment.BottomEnd
    ) {
        Icon(
            imageVector = Icons.Rounded.Public,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(23.dp)
        )
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(OpenfyColors.Background),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(9.dp)
            )
        }
    }
}
