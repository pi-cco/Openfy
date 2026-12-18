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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.openspotify.app.data.download.DownloadQueueManager
import com.openspotify.app.data.model.DownloadProgressSummary
import com.openspotify.app.data.model.DownloadState

/** Compact download status for the top bar, placed immediately left of the cloud toggle. */
@Composable
fun DownloadStatusControl(vm: AppViewModel, modifier: Modifier = Modifier) {
    val queue by vm.downloadQueue.collectAsState()
    val active = queue.filter {
        it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING || DownloadQueueManager.isRetryPending(it.id)
    }
    val summary = DownloadProgressSummary.from(queue)
    val animatedSummaryProgress by animateFloatAsState(
        targetValue = summary.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 220),
        label = "dl-summary-progress"
    )

    var showDialog by remember { mutableStateOf(false) }
    val transition = rememberInfiniteTransition(label = "dlhero")
    val offsetY by transition.animateFloat(
        initialValue = -2.5f,
        targetValue = 2.5f,
        animationSpec = infiniteRepeatable(tween(550, easing = LinearEasing), RepeatMode.Reverse),
        label = "dlhero-y"
    )

    AnimatedVisibility(
        visible = queue.isNotEmpty(),
        enter = fadeIn(tween(180)) + expandHorizontally(tween(180)),
        exit = fadeOut(tween(150)) + shrinkHorizontally(tween(150))
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = OpenfyColors.CardSurface.copy(alpha = 0.96f),
            border = BorderStroke(
                1.dp,
                if (active.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                else OpenfyColors.HairlineDivider
            ),
            tonalElevation = 2.dp,
            modifier = modifier
                .padding(end = 4.dp)
                .clickable { showDialog = true }
        ) {
            Column(
                Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = "Downloads",
                            tint = if (active.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .size(19.dp)
                                .offset { IntOffset(0, if (active.isNotEmpty()) offsetY.toInt() else 0) }
                        )
                        if (active.isNotEmpty()) {
                            Box(
                                Modifier
                                    .offset(x = 7.dp, y = (-6).dp)
                                    .sizeIn(minWidth = 16.dp, minHeight = 16.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary)
                                    .padding(horizontal = 3.dp, vertical = 1.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "${active.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.Black,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${summary.completed}/${summary.total}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { animatedSummaryProgress },
                    modifier = Modifier
                        .width(64.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = Color.White.copy(alpha = 0.12f)
                )
            }
        }
    }

    if (showDialog && queue.isNotEmpty()) {
        val visibleItems = queue.filterNot { it.state == DownloadState.DONE }
        val totalSpeed = active.sumOf { it.bytesPerSecond }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            containerColor = OpenfyColors.ElevatedSurface,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    if (active.isNotEmpty()) "Downloading ${active.size} song${if (active.size == 1) "" else "s"}" else "Downloads",
                    style = MaterialTheme.typography.titleLarge
                )
            },
            text = {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "${summary.completed}/${summary.total} done",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (totalSpeed > 0L) {
                            Surface(
                                color = OpenfyColors.SoftAccentContainer,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = formatBytesPerSec(totalSpeed),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { animatedSummaryProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.White.copy(alpha = 0.12f)
                    )
                    Spacer(Modifier.height(12.dp))
                    if (visibleItems.isEmpty()) {
                        Text(
                            "All downloads finished.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(visibleItems, key = { it.id }) { item ->
                                val pct = if (item.totalBytes > 0) {
                                    (item.bytesDownloaded.toFloat() / item.totalBytes.toFloat()).coerceIn(0f, 1f)
                                } else null
                                val retryPending = DownloadQueueManager.isRetryPending(item.id)
                                val stateLabel = when {
                                    retryPending && item.state == DownloadState.QUEUED -> "Retry pending"
                                    item.state == DownloadState.QUEUED -> "Queued"
                                    item.state == DownloadState.DOWNLOADING -> "Downloading"
                                    item.state == DownloadState.DONE -> "Completed"
                                    item.state == DownloadState.FAILED -> item.message.ifBlank { "Failed" }
                                    item.state == DownloadState.CANCELLED -> "Cancelled"
                                    else -> "Queued"
                                }
                                val stateColor = when (item.state) {
                                    DownloadState.DOWNLOADING -> MaterialTheme.colorScheme.primary
                                    DownloadState.FAILED -> MaterialTheme.colorScheme.error
                                    DownloadState.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
                                    DownloadState.DONE -> MaterialTheme.colorScheme.primary
                                    DownloadState.QUEUED -> if (retryPending) Color(0xFFFFB74D) else MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = OpenfyColors.CardSurface),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, OpenfyColors.HairlineDivider)
                                ) {
                                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            TrackArtwork(url = item.thumbnailUrl, size = 40.dp, corner = 6.dp)
                                            Spacer(Modifier.width(10.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(
                                                    item.title,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    item.artist,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (item.state == DownloadState.FAILED || item.state == DownloadState.CANCELLED) {
                                                IconButton(
                                                    onClick = { vm.retryDownload(item.id) },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(Icons.Default.Refresh, contentDescription = "Retry download")
                                                }
                                            }
                                            IconButton(
                                                onClick = {
                                                    if (item.state == DownloadState.QUEUED ||
                                                        item.state == DownloadState.DOWNLOADING ||
                                                        retryPending
                                                    ) {
                                                        vm.cancelDownload(item.id)
                                                    } else {
                                                        vm.dismissDownload(item.id)
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = if (item.state == DownloadState.FAILED || item.state == DownloadState.CANCELLED) {
                                                        "Dismiss"
                                                    } else {
                                                        "Cancel"
                                                    }
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        if (item.state == DownloadState.DOWNLOADING || item.state == DownloadState.QUEUED) {
                                            if (pct != null) {
                                                LinearProgressIndicator(
                                                    progress = { pct },
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(4.dp)
                                                        .clip(RoundedCornerShape(2.dp)),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    trackColor = Color.White.copy(alpha = 0.10f)
                                                )
                                            } else {
                                                LinearProgressIndicator(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(4.dp)
                                                        .clip(RoundedCornerShape(2.dp)),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    trackColor = Color.White.copy(alpha = 0.10f)
                                                )
                                            }
                                            Spacer(Modifier.height(6.dp))
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = stateLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = stateColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (pct != null && item.state == DownloadState.DOWNLOADING) {
                                                Surface(
                                                    color = OpenfyColors.InteractiveSurface,
                                                    shape = RoundedCornerShape(50)
                                                ) {
                                                    Text(
                                                        text = "${(pct * 100).toInt()}%",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            if (item.bytesPerSecond > 0L && item.state == DownloadState.DOWNLOADING) {
                                                Surface(
                                                    color = OpenfyColors.SoftAccentContainer,
                                                    shape = RoundedCornerShape(50)
                                                ) {
                                                    Text(
                                                        text = formatBytesPerSec(item.bytesPerSecond),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (active.isNotEmpty()) {
                    TextButton(onClick = { vm.cancelAllDownloads() }) {
                        Text("Stop all", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    TextButton(onClick = { vm.clearFinishedDownloads(); showDialog = false }) {
                        Text("Clear")
                    }
                }
            },
            dismissButton = { TextButton(onClick = { showDialog = false }) { Text("Close") } }
        )
    }
}

private fun formatBytesPerSec(bytesPerSecond: Long): String {
    if (bytesPerSecond <= 0) return ""
    val kb = bytesPerSecond / 1024.0
    val mb = kb / 1024.0
    return if (mb >= 1) "%.1f MB/s".format(mb) else "%.0f KB/s".format(kb)
}
