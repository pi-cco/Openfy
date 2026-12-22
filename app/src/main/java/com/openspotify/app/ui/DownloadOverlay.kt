package com.openspotify.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openspotify.app.data.download.DownloadFailurePolicy
import com.openspotify.app.data.download.DownloadQueueManager
import com.openspotify.app.data.download.DownloadQueuePolicy
import com.openspotify.app.data.model.DownloadProgressSummary
import com.openspotify.app.data.model.DownloadState

/** Compact pill download status control opening a modern bottom sheet. */
@Composable
fun DownloadStatusControl(vm: AppViewModel, modifier: Modifier = Modifier) {
    val queue by vm.downloadQueue.collectAsState()
    val active = remember(queue) {
        DownloadQueuePolicy.activeItems(queue) { id -> DownloadQueueManager.isRetryPending(id) }
    }
    val failures = remember(queue) { DownloadQueuePolicy.failedItems(queue) }
    val visibleItems = remember(queue) { DownloadQueuePolicy.visibleSheetItems(queue) }
    val summary = remember(queue) { DownloadProgressSummary.from(queue) }
    val animatedSummaryProgress by animateFloatAsState(
        targetValue = summary.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "dl-summary-progress"
    )
    var showSheet by remember { mutableStateOf(false) }

    LaunchedEffect(queue.isEmpty()) {
        if (queue.isEmpty()) showSheet = false
    }
    val sheetVisible = DownloadQueuePolicy.shouldShowSheet(queue, showSheet)
    val bannerVisible = remember(queue, sheetVisible) {
        DownloadQueuePolicy.shouldShowBanner(
            queue = queue,
            sheetOpen = sheetVisible,
            isRetryPending = { id -> DownloadQueueManager.isRetryPending(id) }
        )
    }

    AnimatedVisibility(
        visible = bannerVisible,
        enter = fadeIn(tween(180)) + expandHorizontally(tween(180)),
        exit = fadeOut(tween(150)) + shrinkHorizontally(tween(150))
    ) {
        val isActive = active.isNotEmpty()
        val hasFailures = failures.isNotEmpty()
        val interactionSource = remember { MutableInteractionSource() }
        Row(
            modifier = modifier
                .height(38.dp)
                .clip(CircleShape)
                .background(
                    when {
                        isActive -> OpenfyColors.PrimaryAccent.copy(alpha = 0.18f)
                        hasFailures -> OpenfyColors.ErrorRed.copy(alpha = 0.16f)
                        else -> OpenfyColors.SubtleGlass
                    }
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = { showSheet = true }
                )
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                when {
                    isActive -> {
                        CircularProgressIndicator(
                            progress = { animatedSummaryProgress.coerceAtLeast(0.08f) },
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.2.dp,
                            strokeCap = StrokeCap.Round,
                            color = OpenfyColors.BrightHighlight,
                            trackColor = Color.White.copy(alpha = 0.16f)
                        )
                        BouncingDownloadArrow()
                    }
                    hasFailures -> {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = "Download failed",
                            tint = OpenfyColors.ErrorRed,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Downloads",
                            tint = OpenfyColors.BrightHighlight,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = when {
                    isActive -> "${active.size}"
                    hasFailures -> "${failures.size}"
                    else -> "${summary.completed}"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (isActive || hasFailures) {
                    if (isActive) OpenfyColors.BrightHighlight else OpenfyColors.ErrorRed
                } else {
                    OpenfyColors.TextPrimary
                },
                maxLines = 1,
                softWrap = false
            )
        }
    }

    if (sheetVisible) {
        val totalSpeed = active.sumOf { it.bytesPerSecond }
        OpenfyModalSheet(onDismissRequest = { showSheet = false }) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = if (active.isNotEmpty()) {
                                "Downloading ${UiTextPolicy.songs(active.size)}"
                            } else {
                                "Downloads"
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = OpenfyColors.TextPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "${summary.completed} of ${summary.total} completed",
                            style = MaterialTheme.typography.bodySmall,
                            color = OpenfyColors.TextSecondary
                        )
                    }
                    if (totalSpeed > 0L) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(OpenfyColors.PrimaryAccent.copy(alpha = 0.18f))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = formatBytesPerSec(totalSpeed),
                                style = MaterialTheme.typography.labelMedium,
                                color = OpenfyColors.BrightHighlight,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedSummaryProgress)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(OpenfyColors.BrightHighlight)
                    )
                }
                Spacer(Modifier.height(16.dp))

                if (visibleItems.isEmpty()) {
                    Text(
                        text = "All downloads finished cleanly.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenfyColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(visibleItems, key = { it.id }) { item ->
                            val pct = if (item.totalBytes > 0) {
                                (item.bytesDownloaded.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                            } else null
                            val retryPending = item.retryPending || DownloadQueueManager.isRetryPending(item.id)
                            val stateLabel = when {
                                retryPending && item.state == DownloadState.QUEUED -> "Retry pending"
                                item.state == DownloadState.QUEUED -> "Queued"
                                item.state == DownloadState.DOWNLOADING -> "Downloading"
                                item.state == DownloadState.DONE -> "Completed"
                                item.state == DownloadState.FAILED -> item.message.ifBlank {
                                    DownloadFailurePolicy.REASON_GENERIC
                                }
                                item.state == DownloadState.CANCELLED -> "Cancelled"
                                else -> "Queued"
                            }
                            val stateColor = when (item.state) {
                                DownloadState.DOWNLOADING -> OpenfyColors.BrightHighlight
                                DownloadState.FAILED -> OpenfyColors.ErrorRed
                                DownloadState.CANCELLED -> OpenfyColors.TextSecondary
                                DownloadState.DONE -> OpenfyColors.BrightHighlight
                                DownloadState.QUEUED -> if (retryPending) OpenfyColors.WarningAmber else OpenfyColors.TextSecondary
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(OpenfyColors.CardSurface)
                                    .padding(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    TrackArtwork(url = item.thumbnailUrl, size = 44.dp, corner = 8.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = OpenfyColors.TextPrimary
                                        )
                                        Text(
                                            text = item.artist,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = OpenfyColors.TextSecondary
                                        )
                                    }
                                    if (item.state == DownloadState.FAILED || item.state == DownloadState.CANCELLED) {
                                        IconButton(
                                            onClick = { vm.retryDownload(item.id) },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Refresh,
                                                contentDescription = "Retry download",
                                                tint = OpenfyColors.TextPrimary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            if (item.state == DownloadState.QUEUED ||
                                                item.state == DownloadState.DOWNLOADING
                                            ) {
                                                vm.cancelDownload(item.id)
                                            } else {
                                                vm.dismissDownload(item.id)
                                            }
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = if (item.state == DownloadState.FAILED || item.state == DownloadState.CANCELLED) {
                                                "Dismiss"
                                            } else {
                                                "Cancel"
                                            },
                                            tint = OpenfyColors.TextSecondary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                                if (item.state == DownloadState.DOWNLOADING || item.state == DownloadState.QUEUED) {
                                    Spacer(Modifier.height(10.dp))
                                    if (pct != null) {
                                        LinearProgressIndicator(
                                            progress = { pct },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.5.dp)
                                                .clip(CircleShape),
                                            color = OpenfyColors.BrightHighlight,
                                            trackColor = Color.White.copy(alpha = 0.10f)
                                        )
                                    } else {
                                        LinearProgressIndicator(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.5.dp)
                                                .clip(CircleShape),
                                            color = OpenfyColors.BrightHighlight,
                                            trackColor = Color.White.copy(alpha = 0.10f)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    ScrollingStatusText(
                                        text = stateLabel,
                                        color = stateColor,
                                        animateOverflow = item.state == DownloadState.FAILED,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (pct != null && item.state == DownloadState.DOWNLOADING) {
                                        Text(
                                            text = "${(pct * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = OpenfyColors.TextPrimary
                                        )
                                    }
                                    if (item.bytesPerSecond > 0L && item.state == DownloadState.DOWNLOADING) {
                                        Text(
                                            text = formatBytesPerSec(item.bytesPerSecond),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = OpenfyColors.BrightHighlight
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (active.isNotEmpty()) {
                        OpenfyTonalPillButton(
                            text = "Stop all",
                            onClick = { vm.cancelAllDownloads() },
                            containerColor = OpenfyColors.ErrorRed.copy(alpha = 0.16f),
                            contentColor = OpenfyColors.ErrorRed,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        OpenfyTonalPillButton(
                            text = "Clear list",
                            onClick = { vm.clearFinishedDownloads(); showSheet = false },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OpenfyPrimaryPillButton(
                        text = "Done",
                        onClick = { showSheet = false },
                        containerColor = Color.White,
                        contentColor = Color.Black,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

/**
 * Static single-line status text for short states, and a horizontally scrolling
 * marquee for long failure messages so the full reason stays readable without
 * pushing the retry/dismiss actions out of view.
 */
@Composable
private fun ScrollingStatusText(
    text: String,
    color: Color,
    animateOverflow: Boolean,
    modifier: Modifier = Modifier
) {
    if (!animateOverflow) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier
        )
        return
    }

    var containerWidthPx by remember { mutableStateOf(0) }
    var textWidthPx by remember(text) { mutableStateOf(0) }
    val overflows = containerWidthPx > 0 && textWidthPx > containerWidthPx
    val transition = rememberInfiniteTransition(label = "dl-status-marquee")
    val progress = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dl-status-marquee-progress"
    )

    Box(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { containerWidthPx = it.width }
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = color,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
            onTextLayout = { layout ->
                val measuredWidth = layout.size.width
                if (measuredWidth > 0 && measuredWidth != textWidthPx) {
                    textWidthPx = measuredWidth
                }
            },
            modifier = Modifier
                .wrapContentWidth(align = Alignment.Start, unbounded = true)
                .graphicsLayer {
                    val p = progress.value
                    val fraction = when {
                        p < 0.12f -> 0f
                        p > 0.88f -> 1f
                        else -> (p - 0.12f) / 0.76f
                    }
                    translationX = if (overflows) {
                        -((textWidthPx - containerWidthPx).coerceAtLeast(0).toFloat() * fraction)
                    } else {
                        0f
                    }
                }
        )
    }
}

@Composable
private fun BouncingDownloadArrow() {
    val transition = rememberInfiniteTransition(label = "dlhero")
    val offsetY by transition.animateFloat(
        initialValue = -1.5f,
        targetValue = 1.5f,
        animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse),
        label = "dlhero-y"
    )
    Icon(
        imageVector = Icons.Rounded.ArrowDownward,
        contentDescription = "Downloads",
        tint = OpenfyColors.BrightHighlight,
        modifier = Modifier
            .size(13.dp)
            .graphicsLayer { translationY = offsetY * density }
    )
}

private fun formatBytesPerSec(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0) return ""
    val kb = bytesPerSecond / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1) "%.1f MB/s".format(mb) else "%.0f KB/s".format(kb)
}
