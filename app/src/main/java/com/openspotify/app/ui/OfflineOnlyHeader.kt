package com.openspotify.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openspotify.app.R

/** Compact header action; expands into a crisp amber pill when Offline-only is active. */
@Composable
fun OfflineOnlyToggle(vm: AppViewModel, modifier: Modifier = Modifier) {
    val enabled by vm.offlineOnly.collectAsState()
    val bg by animateColorAsState(
        targetValue = if (enabled) OpenfyColors.WarningAmber.copy(alpha = 0.20f) else OpenfyColors.SubtleGlass,
        animationSpec = tween(200),
        label = "offline-bg"
    )
    val fg by animateColorAsState(
        targetValue = if (enabled) OpenfyColors.WarningAmber else OpenfyColors.TextSecondary,
        animationSpec = tween(200),
        label = "offline-fg"
    )
    val description = stringResource(
        if (enabled) R.string.cd_offline_only_on else R.string.cd_offline_only_off
    )
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .height(38.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Switch,
                onClick = { vm.setOfflineOnly(!enabled) }
            )
            .padding(horizontal = if (enabled) 12.dp else 9.dp)
            .semantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedContent(
            targetState = enabled,
            transitionSpec = {
                (fadeIn(tween(160)) + scaleIn(initialScale = 0.8f, animationSpec = tween(160))) togetherWith
                    (fadeOut(tween(130)) + scaleOut(targetScale = 0.8f, animationSpec = tween(130)))
            },
            label = "offline-icon"
        ) { isOffline ->
            Icon(
                imageVector = if (isOffline) Icons.Rounded.CloudOff else Icons.Rounded.CloudDone,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(19.dp)
            )
        }
        AnimatedVisibility(
            visible = enabled,
            enter = fadeIn(tween(160)) + expandHorizontally(tween(180)),
            exit = fadeOut(tween(120)) + shrinkHorizontally(tween(160))
        ) {
            Row {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Offline",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = fg,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
