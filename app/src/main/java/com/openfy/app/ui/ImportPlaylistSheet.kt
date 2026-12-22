package com.openfy.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openfy.app.data.importer.ImportPlaylistUiState
import com.openfy.app.data.importer.ImportSource
import com.openfy.app.data.importer.PlaylistUrlDetector

/**
 * modern modal sheet for importing playlists from Spotify, YouTube, or YouTube Music URLs,
 * or selecting local Spotify export files (ZIP, JSON, CSV, M3U) via the system document picker.
 */
@Composable
fun ImportPlaylistSheet(
    visible: Boolean,
    offlineOnly: Boolean,
    uiState: ImportPlaylistUiState,
    onImportUrl: (String) -> Unit,
    onImportExportUris: (List<Uri>) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onClearState: () -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return

    val clipboard = LocalClipboardManager.current
    var urlInput by rememberSaveable { mutableStateOf("") }
    val detectedSource = remember(urlInput) { PlaylistUrlDetector.detectSource(urlInput) }
    var showExportGuide by rememberSaveable { mutableStateOf(false) }

    val exportPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onImportExportUris(uris)
        }
    }

    LaunchedEffect(visible) {
        if (visible && uiState.success == null && uiState.errorMessage == null && !uiState.loading) {
            urlInput = ""
        }
    }

    val submitUrl = {
        val trimmed = urlInput.trim()
        if (trimmed.isNotEmpty() && !uiState.loading && !offlineOnly) {
            onImportUrl(trimmed)
        }
    }

    OpenfyModalSheet(
        onDismissRequest = {
            if (!uiState.loading) {
                onClearState()
                onDismiss()
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(4.dp))

            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(OpenfyColors.SoftAccentContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                        contentDescription = null,
                        tint = OpenfyColors.BrightHighlight,
                        modifier = Modifier.size(23.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Import playlist",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OpenfyColors.TextPrimary
                    )
                    Text(
                        text = "Paste a Spotify, YouTube, or YouTube Music link",
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary,
                        maxLines = 2
                    )
                }
                OpenfyCircleIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close",
                    enabled = !uiState.loading,
                    onClick = {
                        onClearState()
                        onDismiss()
                    },
                    size = 34.dp,
                    iconSize = 18.dp
                )
            }

            if (offlineOnly) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(OpenfyColors.WarningAmber.copy(alpha = 0.14f))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = null,
                        tint = OpenfyColors.WarningAmber,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Offline Only mode is on. Turn it off to import links, or import a Spotify export file below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextPrimary
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // URL input field
            OpenfyTextField(
                value = urlInput,
                onValueChange = { updated ->
                    urlInput = updated
                    if (uiState.errorMessage != null || uiState.success != null) {
                        onClearState()
                    }
                },
                label = "Playlist link",
                placeholder = "https://open.spotify.com/playlist/...",
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                onDone = submitUrl,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))

            // Detected source badge + Paste from clipboard chip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AnimatedVisibility(
                    visible = detectedSource != null,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    detectedSource?.let { source ->
                        SourceBadgePill(source = source)
                    }
                }
                Spacer(Modifier.weight(1f))
                if (urlInput.isNotEmpty() && !uiState.loading) {
                    OpenfyPillChip(
                        label = "Clear",
                        selected = false,
                        onClick = {
                            urlInput = ""
                            onClearState()
                        },
                        height = 32.dp
                    )
                }
                OpenfyPillChip(
                    label = "Paste",
                    selected = false,
                    leadingIcon = Icons.Rounded.ContentPaste,
                    onClick = {
                        if (!uiState.loading) {
                            val pasted = clipboard.getText()?.text?.trim().orEmpty()
                            if (pasted.isNotEmpty()) {
                                urlInput = pasted
                                if (uiState.errorMessage != null || uiState.success != null) {
                                    onClearState()
                                }
                            }
                        }
                    },
                    height = 32.dp
                )
            }

            // Loading state
            AnimatedVisibility(visible = uiState.loading) {
                Column {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(OpenfyColors.CardSurface)
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.4.dp,
                            color = OpenfyColors.BrightHighlight
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = uiState.statusText?.takeIf { it.isNotBlank() } ?: "Importing playlist...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = OpenfyColors.TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Inline error banner
            AnimatedVisibility(visible = !uiState.loading && !uiState.errorMessage.isNullOrBlank()) {
                Column {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(OpenfyColors.ErrorRed.copy(alpha = 0.14f))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = OpenfyColors.ErrorRed,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = uiState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = OpenfyColors.TextPrimary
                        )
                    }
                }
            }

            // Success summary card
            val success = uiState.success
            AnimatedVisibility(visible = !uiState.loading && success != null) {
                if (success != null) {
                    Column {
                        Spacer(Modifier.height(14.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(OpenfyColors.SoftAccentContainer)
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = OpenfyColors.BrightHighlight,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = success.playlistName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = OpenfyColors.TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val summaryLine = buildString {
                                if (success.updatedExistingPlaylist) {
                                    append("Updated playlist (+${success.addedTracks} new track")
                                    if (success.addedTracks != 1) append("s")
                                    append(")")
                                } else {
                                    append("Imported ${success.addedTracks} track")
                                    if (success.addedTracks != 1) append("s")
                                    append(" from ${success.source.label}")
                                }
                                if (success.matchedLocalTracks > 0) {
                                    append(" · ${success.matchedLocalTracks} matched offline")
                                }
                                if (success.skippedDuplicates > 0) {
                                    append(" · ${success.skippedDuplicates} duplicate")
                                    if (success.skippedDuplicates != 1) append("s")
                                    append(" skipped")
                                }
                            }
                            Text(
                                text = summaryLine,
                                style = MaterialTheme.typography.bodySmall,
                                color = OpenfyColors.TextSecondary
                            )
                            if (!success.partialImportNote.isNullOrBlank()) {
                                Text(
                                    text = success.partialImportNote,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OpenfyColors.WarningAmber
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        OpenfyPrimaryPillButton(
                            text = "Open playlist",
                            icon = Icons.AutoMirrored.Rounded.QueueMusic,
                            onClick = {
                                val targetId = success.playlistId
                                onClearState()
                                onDismiss()
                                onOpenPlaylist(targetId)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Primary Import URL CTA when not showing success state
            if (success == null) {
                Spacer(Modifier.height(16.dp))
                OpenfyPrimaryPillButton(
                    text = if (uiState.loading) "Importing..." else "Import playlist",
                    icon = Icons.Rounded.Download,
                    enabled = !uiState.loading && !offlineOnly && urlInput.isNotBlank(),
                    onClick = submitUrl,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Divider + Spotify export file option
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HorizontalDivider(
                    color = OpenfyColors.HairlineDivider,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "or",
                    style = MaterialTheme.typography.labelMedium,
                    color = OpenfyColors.TextTertiary,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                HorizontalDivider(
                    color = OpenfyColors.HairlineDivider,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))

            OpenfyTonalPillButton(
                text = "Import from Spotify export file",
                icon = Icons.Rounded.FolderOpen,
                enabled = !uiState.loading,
                onClick = { exportPickerLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Supports Spotify data ZIP, Playlist*.json, YourLibrary.json, Exportify CSV, and M3U.",
                style = MaterialTheme.typography.bodySmall,
                color = OpenfyColors.TextTertiary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
            Spacer(Modifier.height(10.dp))
            OpenfyPillChip(
                label = if (showExportGuide) "Hide export guide" else "How to export from Spotify",
                selected = showExportGuide,
                leadingIcon = Icons.Rounded.Info,
                onClick = { showExportGuide = !showExportGuide },
                height = 32.dp
            )
            AnimatedVisibility(visible = showExportGuide) {
                LibraryExportGuideCard(
                    modifier = Modifier.padding(top = 10.dp),
                    finalStep = "Tap \"Import from Spotify export file\" and select the ZIP (or a Playlist*.json / YourLibrary.json inside it)."
                )
            }
            Spacer(Modifier.height(14.dp))
        }
    }
}

@Composable
internal fun LibraryExportGuideCard(
    modifier: Modifier = Modifier,
    finalStep: String
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(OpenfyColors.CardSurface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Get your Spotify data",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = OpenfyColors.TextPrimary
        )
        ExportGuideStep(number = "1", text = "On spotify.com, open Account > Privacy settings > Download your data.")
        ExportGuideStep(number = "2", text = "Request \"Account data\" (playlists and liked songs). Extended streaming history is not needed.")
        ExportGuideStep(number = "3", text = "When Spotify emails your file, download the ZIP to your phone.")
        ExportGuideStep(number = "4", text = finalStep)
        Text(
            text = "Tip: Exportify CSV also works. Openfy reads the file locally and keeps your existing library untouched.",
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary
        )
    }
}

@Composable
private fun ExportGuideStep(number: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .background(OpenfyColors.SoftAccentContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = number,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = OpenfyColors.BrightHighlight
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SourceBadgePill(source: ImportSource) {
    val (bgColor, fgColor) = when (source) {
        ImportSource.EXTERNAL_PLAYLIST -> OpenfyColors.SoftAccentContainer to OpenfyColors.BrightHighlight
        ImportSource.VIDEO_MUSIC_PLAYLIST -> Color(0xFF3A1A22) to Color(0xFFFF6E8A)
        ImportSource.VIDEO_PLAYLIST -> Color(0xFF3A1A1A) to Color(0xFFFF6B6B)
        ImportSource.EXTERNAL_EXPORT -> OpenfyColors.SoftAccentContainer to OpenfyColors.BrightHighlight
    }
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(bgColor)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.MusicNote,
            contentDescription = null,
            tint = fgColor,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = source.label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = fgColor
        )
    }
}
