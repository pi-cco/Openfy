package com.openspotify.app.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.openspotify.app.data.download.DownloadQueueManager
import com.openspotify.app.data.model.DownloadState

/** Compact download status for the top bar, placed immediately left of the cloud toggle. */
@Composable
fun DownloadStatusControl(vm: AppViewModel, modifier: Modifier = Modifier) {
    val queue by vm.downloadQueue.collectAsState()
    if (queue.isEmpty()) return
    val active = queue.filter {
        it.state == DownloadState.QUEUED || it.state == DownloadState.DOWNLOADING || DownloadQueueManager.isRetryPending(it.id)
    }
    val done = queue.count { it.state == DownloadState.DONE }
    val total = queue.size.coerceAtLeast(1)
    val overallProgress = queue.sumOf { item ->
        when {
            item.state == DownloadState.DONE -> 100L
            item.totalBytes > 0 -> ((item.bytesDownloaded * 100) / item.totalBytes).coerceIn(0, 100)
            item.state == DownloadState.DOWNLOADING -> 2L
            else -> 0L
        }
    }.toFloat() / (total * 100f)

    var showDialog by remember { mutableStateOf(false) }
    val transition = rememberInfiniteTransition(label = "dlhero")
    val offsetY by transition.animateFloat(
        initialValue = -3f, targetValue = 3f,
        animationSpec = infiniteRepeatable(tween(550, easing = LinearEasing), RepeatMode.Reverse),
        label = "dlhero-y"
    )

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.96f),
        tonalElevation = 2.dp,
        modifier = modifier.clickable { showDialog = true }
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.TopEnd) {
                Icon(
                    Icons.Default.Download,
                    contentDescription = "Downloads",
                    tint = if (active.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp).offset { IntOffset(0, if (active.isNotEmpty()) offsetY.toInt() else 0) }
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
                        Text("${active.size}", style = MaterialTheme.typography.labelSmall, color = Color.Black)
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                LinearProgressIndicator(
                    progress = { overallProgress.coerceIn(0f, 1f) },
                    modifier = Modifier.width(40.dp).height(3.dp).clip(RoundedCornerShape(2.dp)),
                    trackColor = MaterialTheme.colorScheme.surface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "$done/$total",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (active.isNotEmpty()) "Downloading ${active.size} songs" else "Downloads") },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { overallProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                    )
                    Spacer(Modifier.height(6.dp))
                    val speed = active.sumOf { it.bytesPerSecond }
                    Text(
                        if (speed > 0) "$done/$total done • ${formatBytesPerSec(speed)}" else "$done/$total done",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(queue, key = { it.id }) { item ->
                            val pct = if (item.totalBytes > 0) ((item.bytesDownloaded.toFloat() / item.totalBytes.toFloat())).coerceIn(0f, 1f) else null
                            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                        Text(item.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (item.state == DownloadState.FAILED || item.state == DownloadState.CANCELLED) {
                                        IconButton(onClick = { vm.retryDownload(item.id) }, modifier = Modifier.size(32.dp)) {
                                            Icon(Icons.Default.Refresh, contentDescription = "Retry download")
                                        }
                                    }
                                    IconButton(
                                        onClick = {
                                            if (item.state == DownloadState.QUEUED ||
                                                item.state == DownloadState.DOWNLOADING ||
                                                DownloadQueueManager.isRetryPending(item.id)
                                            ) vm.cancelDownload(item.id) else vm.dismissDownload(item.id)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = if (item.state == DownloadState.FAILED || item.state == DownloadState.CANCELLED) "Dismiss" else "Cancel")
                                    }
                                }
                                Spacer(Modifier.height(4.dp))
                                if (item.state == DownloadState.DOWNLOADING || item.state == DownloadState.QUEUED) {
                                    if (pct != null) {
                                        LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)))
                                    } else {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)))
                                    }
                                }
                                val status = when (item.state) {
                                    DownloadState.QUEUED -> "Queued"
                                    DownloadState.DOWNLOADING -> if (pct != null) "${(pct * 100).toInt()}%" + if (item.bytesPerSecond > 0) " • ${formatBytesPerSec(item.bytesPerSecond)}" else "" else "Downloading…"
                                    DownloadState.DONE -> "Completed"
                                    DownloadState.FAILED -> item.message.ifBlank { "Failed" }
                                    DownloadState.CANCELLED -> "Cancelled"
                                }
                                Text(status, style = MaterialTheme.typography.labelSmall, color = if (item.state == DownloadState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (active.isNotEmpty()) TextButton(onClick = { vm.cancelAllDownloads() }) { Text("Stop all") }
                else TextButton(onClick = { vm.clearFinishedDownloads(); showDialog = false }) { Text("Clear") }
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
