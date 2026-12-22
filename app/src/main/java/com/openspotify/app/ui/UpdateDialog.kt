@file:OptIn(ExperimentalLayoutApi::class)

package com.openspotify.app.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openspotify.app.data.update.AppRelease
import com.openspotify.app.data.update.UpdateUiState
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Spotify-styled bottom sheet presenting Openfy in-app update availability, changelog, live
 * download progress, integrity verification, Android install permission prompt, signature mismatch
 * warning, and retryable errors.
 */
@Composable
fun UpdateDialog(
    state: UpdateUiState,
    installedVersion: String,
    onDownload: (AppRelease) -> Unit,
    onCancelDownload: () -> Unit,
    onInstall: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onSnooze: () -> Unit,
    onSkipVersion: (AppRelease) -> Unit,
    onRetryCheck: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    if (!state.showSheet) return

    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.86f).dp

    OpenfyModalSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (state) {
                is UpdateUiState.Available -> AvailableContent(
                    release = state.release,
                    installedVersion = installedVersion,
                    onDownload = { onDownload(state.release) },
                    onSnooze = onSnooze,
                    onSkipVersion = { onSkipVersion(state.release) },
                    onOpenReleaseUrl = onOpenReleaseUrl,
                    onDismiss = onDismiss
                )
                is UpdateUiState.Downloading -> DownloadingContent(
                    state = state,
                    installedVersion = installedVersion,
                    onCancelDownload = onCancelDownload,
                    onDismiss = onDismiss
                )
                is UpdateUiState.Verifying -> VerifyingContent(
                    release = state.release,
                    installedVersion = installedVersion,
                    onCancelDownload = onCancelDownload,
                    onDismiss = onDismiss
                )
                is UpdateUiState.ReadyToInstall -> ReadyToInstallContent(
                    state = state,
                    installedVersion = installedVersion,
                    onInstall = onInstall,
                    onSnooze = onSnooze,
                    onDismiss = onDismiss
                )
                is UpdateUiState.PermissionRequired -> PermissionRequiredContent(
                    release = state.release,
                    installedVersion = installedVersion,
                    onRequestInstallPermission = onRequestInstallPermission,
                    onDismiss = onDismiss
                )
                is UpdateUiState.SignatureMismatch -> SignatureMismatchContent(
                    state = state,
                    installedVersion = installedVersion,
                    onOpenReleaseUrl = onOpenReleaseUrl,
                    onDismiss = onDismiss
                )
                is UpdateUiState.Error -> ErrorContent(
                    state = state,
                    installedVersion = installedVersion,
                    onDownload = onDownload,
                    onRetryCheck = onRetryCheck,
                    onOpenReleaseUrl = onOpenReleaseUrl,
                    onDismiss = onDismiss
                )
                UpdateUiState.Idle,
                is UpdateUiState.Checking,
                is UpdateUiState.UpToDate -> Unit
            }
        }
    }
}

@Composable
private fun UpdateSheetHeader(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String? = null,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        listOf(
                            accent.copy(alpha = 0.28f),
                            accent.copy(alpha = 0.10f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                color = OpenfyColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = OpenfyColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        OpenfyCircleIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = "Close update dialog",
            onClick = onDismiss,
            size = 34.dp,
            iconSize = 18.dp
        )
    }
}

@Composable
private fun VersionAndMetadataStrip(
    installedVersion: String,
    release: AppRelease,
    sha256Verified: Boolean = false
) {
    val cleanInstalled = installedVersion.trim().removePrefix("v").removePrefix("V")
    val publishedLabel = remember(release.publishedAt) { formatPublishedDate(release.publishedAt) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MetadataBadge(
                text = "v$cleanInstalled",
                containerColor = OpenfyColors.InteractiveSurface,
                contentColor = OpenfyColors.TextSecondary
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = OpenfyColors.TextTertiary,
                modifier = Modifier.size(16.dp)
            )
            MetadataBadge(
                text = release.version.displayTag,
                containerColor = OpenfyColors.SoftAccentContainer,
                contentColor = OpenfyColors.BrightHighlight
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (release.apkAsset.sizeBytes > 0L) {
                MetadataBadge(
                    text = formatUpdateBytes(release.apkAsset.sizeBytes),
                    containerColor = OpenfyColors.CardSurface,
                    contentColor = OpenfyColors.TextSecondary
                )
            }
            if (publishedLabel != null) {
                MetadataBadge(
                    text = publishedLabel,
                    icon = Icons.Rounded.Schedule,
                    containerColor = OpenfyColors.CardSurface,
                    contentColor = OpenfyColors.TextSecondary
                )
            }
            when {
                sha256Verified -> MetadataBadge(
                    text = "SHA-256 verified",
                    icon = Icons.Rounded.VerifiedUser,
                    containerColor = OpenfyColors.SoftAccentContainer,
                    contentColor = OpenfyColors.BrightHighlight
                )
                release.expectedSha256 != null -> MetadataBadge(
                    text = "SHA-256 check",
                    icon = Icons.Rounded.VerifiedUser,
                    containerColor = OpenfyColors.PrimaryAccent.copy(alpha = 0.14f),
                    contentColor = OpenfyColors.BrightHighlight
                )
                else -> MetadataBadge(
                    text = "Signature check",
                    icon = Icons.Rounded.Security,
                    containerColor = OpenfyColors.CardSurface,
                    contentColor = OpenfyColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun MetadataBadge(
    text: String,
    containerColor: Color,
    contentColor: Color,
    icon: ImageVector? = null
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1
        )
    }
}

@Composable
private fun AvailableContent(
    release: AppRelease,
    installedVersion: String,
    onDownload: () -> Unit,
    onSnooze: () -> Unit,
    onSkipVersion: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    UpdateSheetHeader(
        icon = Icons.Rounded.SystemUpdate,
        accent = OpenfyColors.BrightHighlight,
        title = "Update available",
        subtitle = release.title.takeIf { it.isNotBlank() && !it.equals(release.tagName, ignoreCase = true) },
        onDismiss = onDismiss
    )

    VersionAndMetadataStrip(
        installedVersion = installedVersion,
        release = release
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(OpenfyColors.CardSurface)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "WHAT'S NEW",
                style = MaterialTheme.typography.labelSmall,
                color = OpenfyColors.TextTertiary
            )
            if (release.htmlUrl.isNotBlank()) {
                OpenfyPillChip(
                    label = "GitHub",
                    selected = false,
                    leadingIcon = Icons.AutoMirrored.Rounded.OpenInNew,
                    height = 28.dp,
                    horizontalPadding = 10.dp,
                    onClick = { onOpenReleaseUrl(release.htmlUrl) }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp, max = 240.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ReleaseChangelogMarkdown(markdown = release.changelog)
        }
    }

    OpenfyPrimaryPillButton(
        text = "Download update",
        icon = Icons.Rounded.Download,
        onClick = onDownload,
        modifier = Modifier.fillMaxWidth()
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OpenfyTonalPillButton(
            text = "Later",
            onClick = onSnooze,
            modifier = Modifier.weight(1f)
        )
        OpenfyTonalPillButton(
            text = "Skip version",
            onClick = onSkipVersion,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun DownloadingContent(
    state: UpdateUiState.Downloading,
    installedVersion: String,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    UpdateSheetHeader(
        icon = Icons.Rounded.Download,
        accent = OpenfyColors.BrightHighlight,
        title = "Downloading update",
        subtitle = state.release.version.displayTag,
        onDismiss = onDismiss
    )

    VersionAndMetadataStrip(
        installedVersion = installedVersion,
        release = state.release
    )

    val rawFraction = state.progressFraction
    val animatedFraction by animateFloatAsState(
        targetValue = rawFraction ?: 0f,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "update-download-progress"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(OpenfyColors.CardSurface)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (rawFraction != null) "${(rawFraction * 100f).roundToInt()}%" else "Downloading...",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = OpenfyColors.BrightHighlight
            )
            if (state.bytesPerSecond > 0L) {
                Text(
                    text = "${formatUpdateBytes(state.bytesPerSecond)}/s",
                    style = MaterialTheme.typography.labelMedium,
                    color = OpenfyColors.TextSecondary
                )
            }
        }

        if (rawFraction != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape)
                    .background(OpenfyColors.InteractiveSurface)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(animatedFraction.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(OpenfyColors.BrightHighlight)
                )
            }
        } else {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = OpenfyColors.BrightHighlight,
                trackColor = OpenfyColors.InteractiveSurface
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (state.totalBytes > 0L) {
                    "${formatUpdateBytes(state.bytesDownloaded)} / ${formatUpdateBytes(state.totalBytes)}"
                } else {
                    formatUpdateBytes(state.bytesDownloaded)
                },
                style = MaterialTheme.typography.labelMedium,
                color = OpenfyColors.TextSecondary
            )
            Text(
                text = state.release.apkAsset.name,
                style = MaterialTheme.typography.labelSmall,
                color = OpenfyColors.TextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp)
            )
        }

        Text(
            text = "You can hide this sheet — Openfy will keep downloading in the background.",
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        OpenfyTonalPillButton(
            text = "Hide",
            onClick = onDismiss,
            modifier = Modifier.weight(1f)
        )
        OpenfyTonalPillButton(
            text = "Cancel",
            icon = Icons.Rounded.Close,
            containerColor = OpenfyColors.ErrorRed.copy(alpha = 0.14f),
            contentColor = OpenfyColors.ErrorRed,
            onClick = onCancelDownload,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun VerifyingContent(
    release: AppRelease,
    installedVersion: String,
    onCancelDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    UpdateSheetHeader(
        icon = Icons.Rounded.VerifiedUser,
        accent = OpenfyColors.BrightHighlight,
        title = "Verifying update",
        subtitle = release.version.displayTag,
        onDismiss = onDismiss
    )

    VersionAndMetadataStrip(
        installedVersion = installedVersion,
        release = release
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(OpenfyColors.CardSurface)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(28.dp),
            strokeWidth = 3.dp,
            color = OpenfyColors.BrightHighlight,
            trackColor = OpenfyColors.InteractiveSurface
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Checking package integrity",
                style = MaterialTheme.typography.titleSmall,
                color = OpenfyColors.TextPrimary
            )
            Text(
                text = "Verifying SHA-256 digest and APK signing certificate...",
                style = MaterialTheme.typography.bodySmall,
                color = OpenfyColors.TextSecondary
            )
        }
    }

    OpenfyTonalPillButton(
        text = "Cancel",
        onClick = onCancelDownload,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ReadyToInstallContent(
    state: UpdateUiState.ReadyToInstall,
    installedVersion: String,
    onInstall: () -> Unit,
    onSnooze: () -> Unit,
    onDismiss: () -> Unit
) {
    UpdateSheetHeader(
        icon = Icons.Rounded.CheckCircle,
        accent = OpenfyColors.BrightHighlight,
        title = "Ready to install",
        subtitle = state.release.version.displayTag,
        onDismiss = onDismiss
    )

    VersionAndMetadataStrip(
        installedVersion = installedVersion,
        release = state.release,
        sha256Verified = state.sha256Verified
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(OpenfyColors.SoftAccentContainer.copy(alpha = 0.55f))
            .border(
                width = 1.dp,
                color = OpenfyColors.PrimaryAccent.copy(alpha = 0.28f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = if (state.sha256Verified) {
                "Verified with SHA-256 & signing certificate"
            } else {
                "Verified with Openfy signing certificate"
            },
            style = MaterialTheme.typography.titleSmall,
            color = OpenfyColors.BrightHighlight
        )
        Text(
            text = "Tap Install update below to open Android's installer and finish upgrading Openfy.",
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary
        )
    }

    OpenfyPrimaryPillButton(
        text = "Install update",
        icon = Icons.Rounded.SystemUpdate,
        onClick = onInstall,
        modifier = Modifier.fillMaxWidth()
    )

    OpenfyTonalPillButton(
        text = "Later",
        onClick = onSnooze,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun PermissionRequiredContent(
    release: AppRelease,
    installedVersion: String,
    onRequestInstallPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    UpdateSheetHeader(
        icon = Icons.Rounded.Security,
        accent = OpenfyColors.WarningAmber,
        title = "Allow app installs",
        subtitle = "One-time Android permission",
        onDismiss = onDismiss
    )

    VersionAndMetadataStrip(
        installedVersion = installedVersion,
        release = release
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(OpenfyColors.WarningAmber.copy(alpha = 0.10f))
            .border(
                width = 1.dp,
                color = OpenfyColors.WarningAmber.copy(alpha = 0.26f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Enable \"Allow from this source\"",
            style = MaterialTheme.typography.titleSmall,
            color = OpenfyColors.WarningAmber
        )
        Text(
            text = "Android requires your permission before Openfy can hand off APK updates to the system installer. Enable the toggle in Settings, then return to install ${release.version.displayTag}.",
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary
        )
    }

    OpenfyPrimaryPillButton(
        text = "Allow in Settings",
        icon = Icons.Rounded.Settings,
        onClick = onRequestInstallPermission,
        modifier = Modifier.fillMaxWidth()
    )

    OpenfyTonalPillButton(
        text = "Not now",
        onClick = onDismiss,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SignatureMismatchContent(
    state: UpdateUiState.SignatureMismatch,
    installedVersion: String,
    onOpenReleaseUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    UpdateSheetHeader(
        icon = Icons.Rounded.Warning,
        accent = OpenfyColors.ErrorRed,
        title = "Signing key mismatch",
        subtitle = state.release.version.displayTag,
        onDismiss = onDismiss
    )

    VersionAndMetadataStrip(
        installedVersion = installedVersion,
        release = state.release
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(OpenfyColors.ErrorRed.copy(alpha = 0.10f))
            .border(
                width = 1.dp,
                color = OpenfyColors.ErrorRed.copy(alpha = 0.28f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Installation blocked for your security",
            style = MaterialTheme.typography.titleSmall,
            color = OpenfyColors.ErrorRed
        )
        Text(
            text = "This APK is signed with a different certificate than your installed Openfy build. Android cannot install it over the existing app without uninstalling first.",
            style = MaterialTheme.typography.bodySmall,
            color = OpenfyColors.TextSecondary
        )
        HorizontalDivider(color = OpenfyColors.HairlineDivider)
        FingerprintRow(label = "Installed", value = state.installedFingerprint)
        FingerprintRow(label = "Downloaded", value = state.downloadedFingerprint)
    }

    if (state.release.htmlUrl.isNotBlank()) {
        OpenfyPrimaryPillButton(
            text = "Open on GitHub",
            icon = Icons.AutoMirrored.Rounded.OpenInNew,
            containerColor = OpenfyColors.InteractiveSurfaceBright,
            contentColor = OpenfyColors.TextPrimary,
            onClick = { onOpenReleaseUrl(state.release.htmlUrl) },
            modifier = Modifier.fillMaxWidth()
        )
    }

    OpenfyTonalPillButton(
        text = "Dismiss",
        onClick = onDismiss,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun FingerprintRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label.uppercase(Locale.ROOT),
            style = MaterialTheme.typography.labelSmall,
            color = OpenfyColors.TextTertiary
        )
        Text(
            text = abbreviateFingerprint(value),
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.5.sp
            ),
            color = OpenfyColors.TextPrimary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ErrorContent(
    state: UpdateUiState.Error,
    installedVersion: String,
    onDownload: (AppRelease) -> Unit,
    onRetryCheck: () -> Unit,
    onOpenReleaseUrl: (String) -> Unit,
    onDismiss: () -> Unit
) {
    UpdateSheetHeader(
        icon = Icons.Rounded.ErrorOutline,
        accent = OpenfyColors.ErrorRed,
        title = if (state.release != null) "Update failed" else "Check failed",
        subtitle = state.release?.version?.displayTag,
        onDismiss = onDismiss
    )

    if (state.release != null) {
        VersionAndMetadataStrip(
            installedVersion = installedVersion,
            release = state.release
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(OpenfyColors.CardSurface)
            .border(
                width = 1.dp,
                color = OpenfyColors.ErrorRed.copy(alpha = 0.24f),
                shape = RoundedCornerShape(18.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = state.message,
            style = MaterialTheme.typography.bodyMedium,
            color = OpenfyColors.TextPrimary
        )
        if (state.canResume) {
            Text(
                text = "Your partial download was saved so you can resume right where it stopped.",
                style = MaterialTheme.typography.bodySmall,
                color = OpenfyColors.TextSecondary
            )
        }
    }

    if (state.release != null) {
        OpenfyPrimaryPillButton(
            text = if (state.canResume) "Resume download" else "Retry download",
            icon = Icons.Rounded.Refresh,
            onClick = { onDownload(state.release) },
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        OpenfyPrimaryPillButton(
            text = "Try again",
            icon = Icons.Rounded.Refresh,
            onClick = onRetryCheck,
            modifier = Modifier.fillMaxWidth()
        )
    }

    val releaseUrl = state.release?.htmlUrl.orEmpty()
    if (releaseUrl.isNotBlank()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OpenfyTonalPillButton(
                text = "GitHub",
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                onClick = { onOpenReleaseUrl(releaseUrl) },
                modifier = Modifier.weight(1f)
            )
            OpenfyTonalPillButton(
                text = "Close",
                onClick = onDismiss,
                modifier = Modifier.weight(1f)
            )
        }
    } else {
        OpenfyTonalPillButton(
            text = "Close",
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ReleaseChangelogMarkdown(markdown: String) {
    val lines = remember(markdown) {
        markdown.replace("\r\n", "\n")
            .trim()
            .lines()
    }
    if (lines.isEmpty() || lines.all { it.isBlank() }) {
        Text(
            text = "Bug fixes and performance improvements.",
            style = MaterialTheme.typography.bodyMedium,
            color = OpenfyColors.TextSecondary
        )
        return
    }

    lines.forEach { rawLine ->
        val trimmed = rawLine.trim()
        when {
            trimmed.isEmpty() -> Spacer(Modifier.height(2.dp))
            trimmed == "---" || trimmed == "***" -> HorizontalDivider(
                color = OpenfyColors.HairlineDivider,
                modifier = Modifier.padding(vertical = 4.dp)
            )
            trimmed.startsWith("### ") -> Text(
                text = parseInlineMarkdown(trimmed.removePrefix("### ").trim()),
                style = MaterialTheme.typography.titleSmall,
                color = OpenfyColors.TextPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
            trimmed.startsWith("## ") -> Text(
                text = parseInlineMarkdown(trimmed.removePrefix("## ").trim()),
                style = MaterialTheme.typography.titleMedium,
                color = OpenfyColors.TextPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
            trimmed.startsWith("# ") -> Text(
                text = parseInlineMarkdown(trimmed.removePrefix("# ").trim()),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = OpenfyColors.TextPrimary,
                modifier = Modifier.padding(top = 4.dp)
            )
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                val bulletText = trimmed.substring(2).trim()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 7.dp, end = 9.dp)
                            .size(5.dp)
                            .clip(CircleShape)
                            .background(OpenfyColors.BrightHighlight)
                    )
                    Text(
                        text = parseInlineMarkdown(bulletText),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenfyColors.TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            else -> {
                val numberedMatch = NUMBERED_LIST_REGEX.matchEntire(trimmed)
                if (numberedMatch != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "${numberedMatch.groupValues[1]}.",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = OpenfyColors.BrightHighlight,
                            modifier = Modifier.padding(top = 2.dp, end = 8.dp)
                        )
                        Text(
                            text = parseInlineMarkdown(numberedMatch.groupValues[2].trim()),
                            style = MaterialTheme.typography.bodyMedium,
                            color = OpenfyColors.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Text(
                        text = parseInlineMarkdown(trimmed),
                        style = MaterialTheme.typography.bodyMedium,
                        color = OpenfyColors.TextSecondary
                    )
                }
            }
        }
    }
}

private val NUMBERED_LIST_REGEX = Regex("^(\\d+)\\.\\s+(.+)$")
private val MARKDOWN_LINK_REGEX = Regex("\\[([^\\]]+)]\\(([^)]+)\\)")

private fun parseInlineMarkdown(raw: String): AnnotatedString {
    val withoutLinks = MARKDOWN_LINK_REGEX.replace(raw) { it.groupValues[1] }
    return buildAnnotatedString {
        var i = 0
        val n = withoutLinks.length
        while (i < n) {
            if (i + 1 < n && withoutLinks[i] == '*' && withoutLinks[i + 1] == '*') {
                val end = withoutLinks.indexOf("**", startIndex = i + 2)
                if (end > i + 2) {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Bold,
                            color = OpenfyColors.TextPrimary
                        )
                    ) {
                        append(withoutLinks.substring(i + 2, end))
                    }
                    i = end + 2
                    continue
                }
            }
            if (withoutLinks[i] == '`') {
                val end = withoutLinks.indexOf('`', startIndex = i + 1)
                if (end > i + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = OpenfyColors.InteractiveSurface,
                            color = OpenfyColors.TextPrimary
                        )
                    ) {
                        append(withoutLinks.substring(i + 1, end))
                    }
                    i = end + 1
                    continue
                }
            }
            append(withoutLinks[i])
            i++
        }
    }
}

private fun formatUpdateBytes(bytes: Long): String = when {
    bytes <= 0L -> "0 B"
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    bytes < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
}

private fun formatPublishedDate(publishedAt: String): String? {
    val trimmed = publishedAt.trim()
    if (trimmed.isEmpty()) return null
    return runCatching {
        val date = Instant.parse(trimmed).atZone(ZoneId.systemDefault()).toLocalDate()
        DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US).format(date)
    }.getOrNull()
}

private fun abbreviateFingerprint(fingerprint: String): String {
    val clean = fingerprint.trim()
    if (clean.length <= 35) return clean
    return "${clean.take(20)}...${clean.takeLast(11)}"
}
