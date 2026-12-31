@file:OptIn(ExperimentalLayoutApi::class)

package com.openfy.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openfy.app.data.model.DataSaverMode
import com.openfy.app.data.model.DownloadNetworkMode
import com.openfy.app.data.model.DownloadQuality
import com.openfy.app.data.model.DuplicateChoice
import com.openfy.app.data.model.StreamingQuality
import com.openfy.app.data.update.UpdateUiState
import com.openfy.app.player.PlaybackSettings
import com.openfy.app.player.PlayerController
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/** Modern modern Settings bottom sheet using inline pill pickers instead of dropdown forms. */
@Composable
fun SettingsDialog(vm: AppViewModel) {
    val show by vm.showSettings.collectAsState()
    val pendingSdMoveCount by vm.pendingSdMoveCount.collectAsState()
    if (pendingSdMoveCount > 0) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = vm::dismissPendingSdMove,
            containerColor = OpenfyColors.ElevatedSurface,
            title = { Text("SD card available", color = OpenfyColors.TextPrimary) },
            text = {
                Text(
                    "Move $pendingSdMoveCount downloaded song${if (pendingSdMoveCount == 1) "" else "s"} from Internal storage to your SD card?",
                    color = OpenfyColors.TextSecondary
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = vm::confirmPendingSdMove) {
                    Text("Move to SD", color = OpenfyColors.BrightHighlight)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = vm::dismissPendingSdMove) {
                    Text("Not now", color = OpenfyColors.TextPrimary)
                }
            }
        )
    }

    if (!show) return
    val downloadQuality by vm.downloadQuality.collectAsState()
    val streamingQuality by vm.streamingQuality.collectAsState()
    val dataSaverMode by vm.dataSaverMode.collectAsState()
    val downloadNetworkMode by vm.downloadNetworkMode.collectAsState()
    val duplicateChoice by vm.duplicateChoice.collectAsState()
    val storageOptions by vm.storageOptions.collectAsState()
    val selectedStorageKind by vm.selectedStorageKind.collectAsState()
    val selectedStorageId by vm.selectedStorageId.collectAsState()
    val storageMoveProgress by vm.storageMoveProgress.collectAsState()
    val crossfadeSeconds by PlayerController.crossfadeSeconds.collectAsState()
    val playbackCacheBytes by vm.playbackCacheBytes.collectAsState()
    val autoCheckUpdates by vm.autoCheckUpdates.collectAsState()
    val updateState by vm.updateState.collectAsState()
    val lastUpdateCheckAtMs by vm.lastUpdateCheckAtMs.collectAsState()
    var clearedHistoryNotice by remember { mutableStateOf(false) }
    var showLibraryExportGuide by remember { mutableStateOf(false) }
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.84f).dp
    val exportFilePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            vm.setShowSettings(false)
            vm.importLibraryExportUris(uris)
        }
    }

    LaunchedEffect(show) {
        if (show) {
            clearedHistoryNotice = false
            vm.refreshStorageStats()
        }
    }

    OpenfyModalSheet(onDismissRequest = { vm.setShowSettings(false) }) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineMedium,
                    color = OpenfyColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                OpenfyCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close settings",
                    onClick = { vm.setShowSettings(false) },
                    size = 34.dp,
                    iconSize = 18.dp
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                SettingsGroup(title = "AUDIO QUALITY") {
                    SettingPillRow(
                        title = "Streaming quality",
                        subtitle = "Higher quality uses more mobile data",
                        value = streamingQuality,
                        options = StreamingQuality.values().toList(),
                        label = { it.label },
                        onSelect = vm::setStreamingQuality
                    )
                    HorizontalDivider(color = OpenfyColors.HairlineDivider, modifier = Modifier.padding(vertical = 12.dp))
                    SettingPillRow(
                        title = "Download quality",
                        subtitle = downloadQuality.description,
                        value = downloadQuality,
                        options = DownloadQuality.values().toList(),
                        label = { it.label },
                        onSelect = vm::setDownloadQuality
                    )
                }

                SettingsGroup(title = "PLAYBACK") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Fade between tracks",
                            style = MaterialTheme.typography.titleSmall,
                            color = OpenfyColors.TextPrimary
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (crossfadeSeconds > 0) OpenfyColors.PrimaryAccent.copy(alpha = 0.18f)
                                    else OpenfyColors.InteractiveSurface
                                )
                                .padding(horizontal = 10.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (crossfadeSeconds == 0) "Off" else "${crossfadeSeconds}s",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (crossfadeSeconds > 0) OpenfyColors.BrightHighlight else OpenfyColors.TextSecondary
                            )
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "Smoothly fades out the current track near its end and fades in the next.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    OpenfySlimSlider(
                        value = crossfadeSeconds.toFloat(),
                        onValueChange = { PlayerController.setCrossfadeSeconds(it.roundToInt()) },
                        valueRange = 0f..PlaybackSettings.MAX_CROSSFADE_SECONDS.toFloat(),
                        steps = PlaybackSettings.MAX_CROSSFADE_SECONDS - 1,
                        activeTrackColor = OpenfyColors.BrightHighlight,
                        thumbColor = Color.White,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Off", style = MaterialTheme.typography.labelSmall, color = OpenfyColors.TextTertiary)
                        Text("${PlaybackSettings.MAX_CROSSFADE_SECONDS}s", style = MaterialTheme.typography.labelSmall, color = OpenfyColors.TextTertiary)
                    }
                }

                SettingsGroup(title = "DATA & DOWNLOADS") {
                    SettingPillRow(
                        title = "Low data mode",
                        subtitle = "Reduces preloading and resolving extra songs",
                        value = dataSaverMode,
                        options = DataSaverMode.values().toList(),
                        label = {
                            when (it) {
                                DataSaverMode.OFF -> "Off"
                                DataSaverMode.MOBILE_DATA -> "Cellular"
                                DataSaverMode.WIFI_ONLY -> "Wi-Fi"
                                DataSaverMode.BOTH -> "Always"
                            }
                        },
                        onSelect = vm::setDataSaverMode
                    )
                    HorizontalDivider(color = OpenfyColors.HairlineDivider, modifier = Modifier.padding(vertical = 12.dp))
                    SettingPillRow(
                        title = "Download network",
                        value = downloadNetworkMode,
                        options = DownloadNetworkMode.values().toList(),
                        label = {
                            when (it) {
                                DownloadNetworkMode.WIFI_ONLY -> "Wi-Fi only"
                                DownloadNetworkMode.WIFI_OR_MOBILE -> "Wi-Fi & Cellular"
                            }
                        },
                        onSelect = vm::setDownloadNetworkMode
                    )
                    HorizontalDivider(color = OpenfyColors.HairlineDivider, modifier = Modifier.padding(vertical = 12.dp))
                    val activeOption = storageOptions.firstOrNull {
                        it.id == selectedStorageId || (selectedStorageId.isNullOrBlank() && it.kind == selectedStorageKind)
                    } ?: storageOptions.firstOrNull { it.kind == selectedStorageKind }
                        ?: storageOptions.firstOrNull()
                    if (storageOptions.isNotEmpty()) {
                        val sdUnavailable = selectedStorageKind == com.openfy.app.data.download.DownloadStorageKind.SD_CARD &&
                            storageOptions.none { it.kind == com.openfy.app.data.download.DownloadStorageKind.SD_CARD }
                        Text(
                            text = "Download location",
                            style = MaterialTheme.typography.titleSmall,
                            color = OpenfyColors.TextPrimary
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = when {
                                storageMoveProgress != null -> storageMoveProgress!!
                                sdUnavailable -> "SD card unavailable — falling back to Internal storage"
                                else -> "Switching moves all downloaded songs to the selected storage"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (sdUnavailable) MaterialTheme.colorScheme.error else OpenfyColors.TextSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        storageOptions.forEach { option ->
                            val isSelected = option.id == activeOption?.id
                            val freeLabel = formatSettingsBytes(option.freeBytes)
                            androidx.compose.foundation.layout.Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OpenfyPillChip(
                                    label = "${option.label} · $freeLabel free",
                                    selected = isSelected,
                                    onClick = {
                                        if (!isSelected && storageMoveProgress == null) {
                                            vm.selectDownloadStorage(option)
                                        }
                                    }
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = OpenfyColors.HairlineDivider, modifier = Modifier.padding(vertical = 12.dp))
                    SettingPillRow(
                        title = "Duplicate downloads",
                        subtitle = "When a downloaded song matches an existing title",
                        value = duplicateChoice,
                        options = DuplicateChoice.values().toList(),
                        label = {
                            when (it) {
                                DuplicateChoice.ASK -> "Ask"
                                DuplicateChoice.REPLACE -> "Replace"
                                DuplicateChoice.KEEP -> "Keep both"
                                DuplicateChoice.SKIP -> "Skip"
                            }
                        },
                        onSelect = vm::setDuplicateChoice
                    )
                }

                SettingsGroup(title = "LIBRARY") {
                    MetadataRepairSetting(vm)
                }

                SettingsGroup(title = "IMPORT & MIGRATION") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Import playlist from URL",
                                style = MaterialTheme.typography.titleSmall,
                                color = OpenfyColors.TextPrimary
                            )
                            Text(
                                text = "Spotify, YouTube, or YouTube Music link",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        OpenfyTonalPillButton(
                            text = "Import",
                            icon = Icons.Rounded.Link,
                            onClick = {
                                vm.setShowSettings(false)
                                vm.openImportSheet()
                            }
                        )
                    }
                    HorizontalDivider(color = OpenfyColors.HairlineDivider, modifier = Modifier.padding(vertical = 12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Spotify data export",
                                style = MaterialTheme.typography.titleSmall,
                                color = OpenfyColors.TextPrimary
                            )
                            Text(
                                text = "Import playlists and liked songs from a Spotify export file",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        OpenfyTonalPillButton(
                            text = "Pick file",
                            icon = Icons.Rounded.FolderOpen,
                            onClick = { exportFilePicker.launch(arrayOf("*/*")) }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    OpenfyPillChip(
                        label = if (showLibraryExportGuide) "Hide export guide" else "How to export from Spotify",
                        selected = showLibraryExportGuide,
                        leadingIcon = Icons.Rounded.Info,
                        onClick = { showLibraryExportGuide = !showLibraryExportGuide },
                        height = 32.dp
                    )
                    androidx.compose.animation.AnimatedVisibility(visible = showLibraryExportGuide) {
                        LibraryExportGuideCard(
                            modifier = Modifier.padding(top = 10.dp),
                            finalStep = "Tap \"Pick file\" here and select the ZIP (or a Playlist*.json / YourLibrary.json inside it)."
                        )
                    }
                    HorizontalDivider(color = OpenfyColors.HairlineDivider, modifier = Modifier.padding(vertical = 12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Scan device for exports",
                                style = MaterialTheme.typography.titleSmall,
                                color = OpenfyColors.TextPrimary
                            )
                            Text(
                                text = "Look for Spotify export files already on this device (Downloads/app folders)",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        OpenfyTonalPillButton(
                            text = "Scan",
                            icon = Icons.Rounded.Search,
                            onClick = {
                                vm.setShowSettings(false)
                                vm.scanDeviceForLibraryExports()
                            }
                        )
                    }
                }

                SettingsGroup(title = "STORAGE") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Audio stream cache",
                                style = MaterialTheme.typography.titleSmall,
                                color = OpenfyColors.TextPrimary
                            )
                            Text(
                                text = formatSettingsBytes(playbackCacheBytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.BrightHighlight,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        OpenfyTonalPillButton(
                            text = "Clear",
                            icon = Icons.Rounded.DeleteSweep,
                            onClick = { vm.clearPlaybackCache() },
                            enabled = playbackCacheBytes > 0L
                        )
                    }
                    HorizontalDivider(color = OpenfyColors.HairlineDivider, modifier = Modifier.padding(vertical = 12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Search history",
                                style = MaterialTheme.typography.titleSmall,
                                color = OpenfyColors.TextPrimary
                            )
                            Text(
                                text = if (clearedHistoryNotice) "Cleared" else "Remove recent queries",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (clearedHistoryNotice) OpenfyColors.BrightHighlight else OpenfyColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        OpenfyTonalPillButton(
                            text = "Clear",
                            icon = Icons.Rounded.History,
                            onClick = {
                                vm.clearHistory()
                                clearedHistoryNotice = true
                            },
                            enabled = !clearedHistoryNotice
                        )
                    }
                }

                SettingsGroup(title = "APP UPDATES") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Check for updates automatically",
                                style = MaterialTheme.typography.titleSmall,
                                color = OpenfyColors.TextPrimary
                            )
                            Text(
                                text = "Check GitHub Releases on app startup",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = autoCheckUpdates,
                            onCheckedChange = vm::setAutoCheckUpdates,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.Black,
                                checkedTrackColor = OpenfyColors.BrightHighlight,
                                uncheckedThumbColor = OpenfyColors.TextSecondary,
                                uncheckedTrackColor = OpenfyColors.InteractiveSurface,
                                uncheckedBorderColor = Color.Transparent
                            )
                        )
                    }
                    HorizontalDivider(color = OpenfyColors.HairlineDivider, modifier = Modifier.padding(vertical = 12.dp))
                    val isChecking = updateState is UpdateUiState.Checking
                    val hasPendingUpdate = updateState is UpdateUiState.Available ||
                        updateState is UpdateUiState.Downloading ||
                        updateState is UpdateUiState.Verifying ||
                        updateState is UpdateUiState.ReadyToInstall ||
                        updateState is UpdateUiState.PermissionRequired ||
                        updateState is UpdateUiState.SignatureMismatch
                    val statusSubtitle = when (val st = updateState) {
                        is UpdateUiState.Checking -> "Checking GitHub Releases…"
                        is UpdateUiState.Available -> "Update available: ${st.release.tagName}"
                        is UpdateUiState.Downloading -> {
                            val pct = st.progressFraction?.let { "${(it * 100f).roundToInt()}%" } ?: ""
                            "Downloading ${st.release.tagName} $pct".trim()
                        }
                        is UpdateUiState.Verifying -> "Verifying ${st.release.tagName}…"
                        is UpdateUiState.ReadyToInstall -> "Ready to install ${st.release.tagName}"
                        is UpdateUiState.PermissionRequired -> "Allow installs from this source to finish"
                        is UpdateUiState.SignatureMismatch -> "Signing key mismatch on ${st.release.tagName}"
                        is UpdateUiState.UpToDate -> "You're up to date"
                        is UpdateUiState.Error -> st.message
                        UpdateUiState.Idle -> if (lastUpdateCheckAtMs > 0L) {
                            "Last checked ${DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(lastUpdateCheckAtMs))}"
                        } else {
                            "GitHub Releases (stable only)"
                        }
                    }
                    val statusColor = when (updateState) {
                        is UpdateUiState.Available,
                        is UpdateUiState.Downloading,
                        is UpdateUiState.Verifying,
                        is UpdateUiState.ReadyToInstall,
                        is UpdateUiState.UpToDate -> OpenfyColors.BrightHighlight
                        is UpdateUiState.Error,
                        is UpdateUiState.SignatureMismatch -> OpenfyColors.ErrorRed
                        else -> OpenfyColors.TextSecondary
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Openfy v${vm.installedVersionName}",
                                style = MaterialTheme.typography.titleSmall,
                                color = OpenfyColors.TextPrimary
                            )
                            Text(
                                text = statusSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = statusColor
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        if (hasPendingUpdate) {
                            OpenfyPrimaryPillButton(
                                text = "View",
                                icon = Icons.Rounded.SystemUpdate,
                                onClick = {
                                    vm.setShowSettings(false)
                                    vm.reopenUpdateSheet()
                                }
                            )
                        } else {
                            OpenfyTonalPillButton(
                                text = if (isChecking) "Checking" else "Check",
                                icon = Icons.Rounded.Refresh,
                                enabled = !isChecking,
                                onClick = { vm.checkForUpdatesManual() }
                            )
                        }
                    }
                }

                SettingsGroup(title = "LEGAL") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "Legal & responsible use",
                                style = MaterialTheme.typography.titleSmall,
                                color = OpenfyColors.TextPrimary
                            )
                            Text(
                                text = "Read the copyright notice and user responsibilities",
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        OpenfyTonalPillButton(
                            text = "Read",
                            icon = Icons.Rounded.Info,
                            onClick = vm::openLegalNotice
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun SettingsGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = OpenfyColors.TextTertiary,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(OpenfyColors.CardSurface)
                .padding(16.dp),
            content = content
        )
    }
}

@Composable
private fun <T> SettingPillRow(
    title: String,
    value: T,
    options: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    subtitle: String? = null
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = OpenfyColors.TextPrimary
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = OpenfyColors.TextSecondary
            )
        }
        Spacer(Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val compactPad = if (options.size >= 4) 11.dp else 14.dp
            options.forEach { option ->
                OpenfyPillChip(
                    label = label(option),
                    selected = option == value,
                    onClick = { onSelect(option) },
                    height = 33.dp,
                    horizontalPadding = compactPad
                )
            }
        }
    }
}

private fun formatSettingsBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 KB"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> "%.1f KB".format(bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    else -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
}

/** Circular header overflow button launching a clean bottom sheet with Audio output & Settings. */
@Composable
fun TopBarMenu(
    vm: AppViewModel,
    overMedia: Boolean = false,
    extraActions: List<SheetAction> = emptyList()
) {
    val context = LocalContext.current
    var expanded by remember { mutableStateOf(false) }

    OpenfyCircleIconButton(
        icon = Icons.Rounded.MoreHoriz,
        contentDescription = "More options",
        onClick = { expanded = true },
        containerColor = if (overMedia) Color.Black.copy(alpha = 0.48f) else OpenfyColors.SubtleGlass,
        contentColor = Color.White
    )

    if (expanded) {
        OpenfyModalSheet(onDismissRequest = { expanded = false }) {
            Spacer(Modifier.height(4.dp))
            extraActions.forEach { action ->
                SheetActionRow(
                    action = action.copy(onClick = {
                        expanded = false
                        action.onClick()
                    })
                )
            }
            if (extraActions.isNotEmpty()) {
                HorizontalDivider(
                    color = OpenfyColors.HairlineDivider,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                )
            }
            SheetActionRow(
                SheetAction(
                    label = "Audio output",
                    subtitle = "Switch headphones or speakers",
                    icon = Icons.Rounded.Speaker,
                    onClick = {
                        expanded = false
                        launchAudioOutputPicker(context)
                    }
                )
            )
            SheetActionRow(
                SheetAction(
                    label = "Settings",
                    subtitle = "Quality, crossfade, downloads & cache",
                    icon = Icons.Rounded.Settings,
                    onClick = {
                        expanded = false
                        vm.setShowSettings(true)
                    }
                )
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}
