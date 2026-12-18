@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openspotify.app.R

/** Compact top-right action; highlighted when Offline-only is active. */
@Composable
fun OfflineOnlyToggle(vm: AppViewModel) {
    val enabled by vm.offlineOnly.collectAsState()
    val containerColor by animateColorAsState(
        targetValue = if (enabled) {
            OpenfyColors.InteractiveSurface
        } else {
            OpenfyColors.SoftAccentContainer.copy(alpha = 0.72f)
        },
        animationSpec = tween(durationMillis = 200),
        label = "offline-bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (enabled) {
            OpenfyColors.HairlineDivider
        } else {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
        },
        animationSpec = tween(durationMillis = 200),
        label = "offline-border"
    )
    val iconTint by animateColorAsState(
        targetValue = if (enabled) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.secondary
        },
        animationSpec = tween(durationMillis = 200),
        label = "offline-tint"
    )
    val description = stringResource(
        if (enabled) R.string.cd_offline_only_on else R.string.cd_offline_only_off
    )

    IconButton(onClick = { vm.setOfflineOnly(!enabled) }) {
        Surface(
            modifier = Modifier.size(32.dp),
            shape = CircleShape,
            color = containerColor,
            border = BorderStroke(1.dp, borderColor)
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = enabled,
                    transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(initialScale = 0.85f, animationSpec = tween(180))) togetherWith
                            (fadeOut(tween(140)) + scaleOut(targetScale = 0.85f, animationSpec = tween(140)))
                    },
                    label = "offline-icon"
                ) { isOffline ->
                    Icon(
                        imageVector = if (isOffline) Icons.Default.CloudOff else Icons.Filled.CloudQueue,
                        contentDescription = description,
                        tint = iconTint,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
