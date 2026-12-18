package com.openspotify.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openspotify.app.data.model.DataSaverMode
import com.openspotify.app.data.model.DownloadNetworkMode
import com.openspotify.app.data.model.DownloadQuality
import com.openspotify.app.data.model.DuplicateChoice
import com.openspotify.app.data.model.StreamingQuality
import com.openspotify.app.player.PlaybackSettings
import com.openspotify.app.player.PlayerController
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(vm: AppViewModel) {
    val show by vm.showSettings.collectAsState()
    if (!show) return
    val downloadQuality by vm.downloadQuality.collectAsState()
    val streamingQuality by vm.streamingQuality.collectAsState()
    val dataSaverMode by vm.dataSaverMode.collectAsState()
    val downloadNetworkMode by vm.downloadNetworkMode.collectAsState()
    val duplicateChoice by vm.duplicateChoice.collectAsState()
    val crossfadeSeconds by PlayerController.crossfadeSeconds.collectAsState()
    val playbackCacheBytes by vm.playbackCacheBytes.collectAsState()
    var clearedHistoryNotice by remember { mutableStateOf(false) }

    LaunchedEffect(show) {
        if (show) {
            clearedHistoryNotice = false
            vm.refreshStorageStats()
        }
    }

    AlertDialog(
        onDismissRequest = { vm.setShowSettings(false) },
        containerColor = OpenfyColors.ElevatedSurface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                "Settings",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Download quality", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                EnumDropdown(
                    value = downloadQuality,
                    options = DownloadQuality.values().toList(),
                    label = { it.menuLabel },
                    onSelect = { vm.setDownloadQuality(it) }
                )

                Spacer(Modifier.height(14.dp))
                Text("Streaming quality", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                EnumDropdown(
                    value = streamingQuality,
                    options = StreamingQuality.values().toList(),
                    label = { it.label },
                    onSelect = { vm.setStreamingQuality(it) }
                )

                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Fade between tracks", style = MaterialTheme.typography.labelLarge)
                    Text(
                        if (crossfadeSeconds == 0) "Off" else "$crossfadeSeconds sec",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    "Fades the current track out near its end and fades the next one in. Tracks do not overlap.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = crossfadeSeconds.toFloat(),
                    onValueChange = { PlayerController.setCrossfadeSeconds(it.roundToInt()) },
                    valueRange = 0f..PlaybackSettings.MAX_CROSSFADE_SECONDS.toFloat(),
                    steps = PlaybackSettings.MAX_CROSSFADE_SECONDS - 1
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Off", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${PlaybackSettings.MAX_CROSSFADE_SECONDS} sec", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Spacer(Modifier.height(14.dp))
                Text("Low data mode", style = MaterialTheme.typography.labelLarge)
                Text(
                    "Reduce preloading/resolving extra songs when the selected network type is used.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                EnumDropdown(
                    value = dataSaverMode,
                    options = DataSaverMode.values().toList(),
                    label = { it.label },
                    onSelect = { vm.setDataSaverMode(it) }
                )

                Spacer(Modifier.height(14.dp))
                Text("Downloads", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                EnumDropdown(
                    value = downloadNetworkMode,
                    options = DownloadNetworkMode.values().toList(),
                    label = { it.label },
                    onSelect = { vm.setDownloadNetworkMode(it) }
                )

                Spacer(Modifier.height(14.dp))
                Text("Duplicate downloads", style = MaterialTheme.typography.labelLarge)
                Text(
                    "What to do when a downloaded song is already in the library.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                EnumDropdown(
                    value = duplicateChoice,
                    options = DuplicateChoice.values().toList(),
                    label = { it.label },
                    onSelect = { vm.setDuplicateChoice(it) }
                )

                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = OpenfyColors.HairlineDivider)
                Spacer(Modifier.height(14.dp))
                Text("Storage & Cache", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = OpenfyColors.CardSurface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, OpenfyColors.HairlineDivider)
                ) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Audio stream cache",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                formatSettingsBytes(playbackCacheBytes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { vm.clearPlaybackCache() },
                            enabled = playbackCacheBytes > 0L,
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, OpenfyColors.HairlineDivider)
                        ) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Clear audio cache")
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        vm.clearHistory()
                        clearedHistoryNotice = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, OpenfyColors.HairlineDivider)
                ) {
                    Icon(Icons.Default.History, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (clearedHistoryNotice) "Search history cleared" else "Clear search history")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.setShowSettings(false) }) { Text("Done") }
        }
    )
}

private fun formatSettingsBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 KB"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> EnumDropdown(value: T, options: List<T>, label: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
        OutlinedTextField(
            value = label(value),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(label(option)) },
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}


@Composable
fun TopBarMenu(
    vm: AppViewModel,
    extraContent: @Composable (closeMenu: () -> Unit) -> Unit = {}
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Default.MoreVert, contentDescription = "More options")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            extraContent { expanded = false }
            DropdownMenuItem(
                text = { Text("Settings") },
                onClick = {
                    expanded = false
                    vm.setShowSettings(true)
                }
            )
        }
    }
}
