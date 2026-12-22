package com.openspotify.app.ui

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
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openspotify.app.data.importer.MigrationProgress
import com.openspotify.app.data.importer.MigrationSummary
import com.openspotify.app.data.importer.SpotifyMigrationDialogState
import com.openspotify.app.data.importer.SpotifyMigrationPlan

/**
 * Modal sheet handling all Spotify migration user states:
 * - First-launch / manual scan detected data confirmation ("Spotify data found")
 * - Interrupted migration resume prompt ("Resume Spotify migration?")
 * - Live progress view with cancellation
 * - Completion summary and error feedback
 */
@Composable
fun SpotifyMigrationDialog(
    state: SpotifyMigrationDialogState,
    onAcceptImport: (SpotifyMigrationPlan) -> Unit,
    onDeclineNotNow: () -> Unit,
    onResumeMigration: (SpotifyMigrationPlan) -> Unit,
    onDismissResume: () -> Unit,
    onCancelMigration: () -> Unit,
    onDone: () -> Unit
) {
    when (state) {
        SpotifyMigrationDialogState.Hidden -> Unit

        is SpotifyMigrationDialogState.PromptDetected -> {
            OpenfyModalSheet(onDismissRequest = onDeclineNotNow) {
                DetectedPromptContent(
                    plan = state.plan,
                    matchedFiles = state.matchedFiles,
                    onAccept = { onAcceptImport(state.plan) },
                    onDecline = onDeclineNotNow
                )
            }
        }

        is SpotifyMigrationDialogState.PromptResume -> {
            OpenfyModalSheet(onDismissRequest = onDismissResume) {
                ResumePromptContent(
                    plan = state.plan,
                    completedLikedCount = state.completedLikedCount,
                    completedPlaylistCount = state.completedPlaylistCount,
                    onResume = { onResumeMigration(state.plan) },
                    onDismiss = onDismissResume
                )
            }
        }

        is SpotifyMigrationDialogState.Running -> {
            OpenfyModalSheet(onDismissRequest = {}) {
                RunningMigrationContent(
                    progress = state.progress,
                    onCancel = onCancelMigration
                )
            }
        }

        is SpotifyMigrationDialogState.Completed -> {
            OpenfyModalSheet(onDismissRequest = onDone) {
                CompletedMigrationContent(
                    summary = state.summary,
                    onDone = onDone
                )
            }
        }

        is SpotifyMigrationDialogState.Error -> {
            OpenfyModalSheet(onDismissRequest = onDone) {
                ErrorMigrationContent(
                    message = state.message,
                    onClose = onDone
                )
            }
        }
    }
}

@Composable
private fun DetectedPromptContent(
    plan: SpotifyMigrationPlan,
    matchedFiles: List<String>,
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        DialogHeader(
            icon = Icons.Rounded.LibraryMusic,
            iconBg = OpenfyColors.SoftAccentContainer,
            iconTint = OpenfyColors.BrightHighlight,
            title = "Spotify data found",
            subtitle = "Import your Spotify playlists and liked songs into Openfy?"
        )

        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(OpenfyColors.CardSurface)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (plan.playlistCount > 0) {
                    StatBadge(
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        value = "${plan.playlistCount}",
                        label = if (plan.playlistCount == 1) "Playlist" else "Playlists",
                        modifier = Modifier.weight(1f)
                    )
                }
                if (plan.likedSongCount > 0) {
                    StatBadge(
                        icon = Icons.Rounded.Favorite,
                        value = "${plan.likedSongCount}",
                        label = if (plan.likedSongCount == 1) "Liked song" else "Liked songs",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            if (plan.playlists.isNotEmpty()) {
                val preview = plan.playlists.take(4).joinToString(" · ") { it.name } +
                    if (plan.playlists.size > 4) " +${plan.playlists.size - 4} more" else ""
                Text(
                    text = preview,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val sourceCaption = matchedFiles.take(2).joinToString(", ").ifBlank { plan.sourceSummary }
            if (sourceCaption.isNotBlank()) {
                Text(
                    text = "Source: $sourceCaption",
                    style = MaterialTheme.typography.labelMedium,
                    color = OpenfyColors.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "Your existing Openfy library, favourites, and playlists will be kept untouched.",
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary
        )

        Spacer(Modifier.height(18.dp))
        OpenfyPrimaryPillButton(
            text = "Import",
            icon = Icons.Rounded.Download,
            onClick = onAccept,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OpenfyTonalPillButton(
            text = "Not now",
            onClick = onDecline,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ResumePromptContent(
    plan: SpotifyMigrationPlan,
    completedLikedCount: Int,
    completedPlaylistCount: Int,
    onResume: () -> Unit,
    onDismiss: () -> Unit
) {
    val remainingPlaylists = (plan.playlistCount - completedPlaylistCount).coerceAtLeast(0)
    val remainingLiked = (plan.likedSongCount - completedLikedCount).coerceAtLeast(0)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        DialogHeader(
            icon = Icons.Rounded.Refresh,
            iconBg = OpenfyColors.WarningAmber.copy(alpha = 0.16f),
            iconTint = OpenfyColors.WarningAmber,
            title = "Resume Spotify migration?",
            subtitle = "A previous import stopped before completing. Pick up right where it left off."
        )

        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(OpenfyColors.CardSurface)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (plan.playlistCount > 0) {
                Text(
                    text = "Playlists remaining: $remainingPlaylists of ${plan.playlistCount}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenfyColors.TextPrimary
                )
            }
            if (plan.likedSongCount > 0) {
                Text(
                    text = "Liked songs remaining: $remainingLiked of ${plan.likedSongCount}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OpenfyColors.TextPrimary
                )
            }
            Text(
                text = "Already imported playlists and liked songs won't be duplicated.",
                style = MaterialTheme.typography.bodySmall,
                color = OpenfyColors.TextSecondary
            )
        }

        Spacer(Modifier.height(18.dp))
        OpenfyPrimaryPillButton(
            text = "Resume",
            icon = Icons.Rounded.Refresh,
            onClick = onResume,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(8.dp))
        OpenfyTonalPillButton(
            text = "Dismiss",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun RunningMigrationContent(
    progress: MigrationProgress,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        DialogHeader(
            icon = Icons.Rounded.LibraryMusic,
            iconBg = OpenfyColors.SoftAccentContainer,
            iconTint = OpenfyColors.BrightHighlight,
            title = "Importing Spotify library",
            subtitle = progress.stageLabel.ifBlank { "Preparing migration..." }
        )

        Spacer(Modifier.height(18.dp))
        LinearProgressIndicator(
            progress = { progress.fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape),
            color = OpenfyColors.BrightHighlight,
            trackColor = OpenfyColors.InteractiveSurface
        )

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatBadge(
                icon = Icons.AutoMirrored.Rounded.QueueMusic,
                value = "${progress.importedPlaylists}",
                label = "Playlists",
                modifier = Modifier.weight(1f)
            )
            StatBadge(
                icon = Icons.Rounded.Favorite,
                value = "${progress.importedLikedSongs}",
                label = "Liked songs",
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(18.dp))
        OpenfyTonalPillButton(
            text = "Cancel",
            onClick = onCancel,
            containerColor = OpenfyColors.ErrorRed.copy(alpha = 0.14f),
            contentColor = OpenfyColors.ErrorRed,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun CompletedMigrationContent(
    summary: MigrationSummary,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        DialogHeader(
            icon = Icons.Rounded.CheckCircle,
            iconBg = OpenfyColors.SoftAccentContainer,
            iconTint = OpenfyColors.BrightHighlight,
            title = if (summary.cancelled) "Migration paused" else "Migration complete",
            subtitle = if (summary.cancelled) {
                "Your progress was saved and can be resumed later."
            } else {
                "Your Spotify library is ready in Openfy."
            }
        )

        Spacer(Modifier.height(16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(OpenfyColors.CardSurface)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val totalPlaylists = summary.playlistsCreated + summary.playlistsUpdated
            if (totalPlaylists > 0) {
                val detail = buildString {
                    append("$totalPlaylists playlist")
                    if (totalPlaylists != 1) append("s")
                    append(" (${summary.playlistTracksAdded} track")
                    if (summary.playlistTracksAdded != 1) append("s")
                    append(" added)")
                }
                SummaryRow(label = "Playlists", value = detail)
            }
            if (summary.likedSongsAdded > 0 || summary.likedSongsSkipped > 0) {
                SummaryRow(
                    label = "Liked songs",
                    value = "${summary.likedSongsAdded} added"
                )
            }
            if (summary.localLibraryMatches > 0) {
                SummaryRow(
                    label = "Matched offline",
                    value = "${summary.localLibraryMatches} already downloaded"
                )
            }
            val totalSkipped = summary.likedSongsSkipped + summary.playlistTracksSkipped
            if (totalSkipped > 0) {
                SummaryRow(
                    label = "Skipped duplicates",
                    value = "$totalSkipped"
                )
            }
            if (summary.warnings.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                summary.warnings.take(2).forEach { warning ->
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.WarningAmber
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        OpenfyPrimaryPillButton(
            text = "Done",
            onClick = onDone,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun ErrorMigrationContent(
    message: String,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
    ) {
        Spacer(Modifier.height(6.dp))
        DialogHeader(
            icon = Icons.Rounded.ErrorOutline,
            iconBg = OpenfyColors.ErrorRed.copy(alpha = 0.14f),
            iconTint = OpenfyColors.ErrorRed,
            title = "Couldn't import Spotify data",
            subtitle = message
        )
        Spacer(Modifier.height(18.dp))
        OpenfyPrimaryPillButton(
            text = "Close",
            onClick = onClose,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun DialogHeader(
    icon: ImageVector,
    iconBg: Color,
    iconTint: Color,
    title: String,
    subtitle: String
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(iconBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = OpenfyColors.TextPrimary
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun StatBadge(
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(OpenfyColors.InteractiveSurface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = OpenfyColors.BrightHighlight,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = OpenfyColors.TextPrimary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = OpenfyColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = OpenfyColors.TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = OpenfyColors.TextPrimary
        )
    }
}
