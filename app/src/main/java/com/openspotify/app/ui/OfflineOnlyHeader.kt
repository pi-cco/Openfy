@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Compact top-right action; highlighted when Offline-only is active. */
@Composable
fun OfflineOnlyToggle(vm: AppViewModel) {
    val enabled by vm.offlineOnly.collectAsState()
    IconButton(onClick = { vm.setOfflineOnly(!enabled) }) {
        Box(
            Modifier
                .size(30.dp)
                .background(
                    if (enabled) MaterialTheme.colorScheme.surfaceVariant else androidx.compose.ui.graphics.Color.Transparent,
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (enabled) Icons.Default.CloudOff else Icons.Filled.CloudQueue,
                contentDescription = if (enabled) "Offline only on. Tap to turn off" else "Offline only off. Tap to turn on",
                tint = if (enabled) MaterialTheme.colorScheme.onSurfaceVariant else androidx.compose.ui.graphics.Color(0xFF4CAF50),
                modifier = Modifier.size(19.dp)
            )
        }
    }
}
