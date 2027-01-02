package com.openfy.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

@Composable
internal fun MetadataRepairSetting(vm: AppViewModel) {
    val enabled by vm.automaticMetadataRepair.collectAsState()
    val result by vm.metadataRepairResult.collectAsState()
    val pause by vm.metadataRepairPause.collectAsState()
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(enabled, role = Role.Switch, onValueChange = vm::setAutomaticMetadataRepair),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Automatically correct song details", style = MaterialTheme.typography.titleSmall, color = OpenfyColors.TextPrimary)
            Text(
                "Check saved song IDs, titles and artist names online. Apply verified corrections while Openfy is open.",
                style = MaterialTheme.typography.bodySmall,
                color = OpenfyColors.TextSecondary
            )
            if (enabled) {
                val pauseLabel = when (pause) {
                    MetadataRepairPause.OFFLINE -> "Paused while Offline only is on"
                    MetadataRepairPause.LOW_DATA -> "Paused while Low data is active"
                    MetadataRepairPause.NO_CONNECTION -> "Waiting for a connection"
                    MetadataRepairPause.DISABLED, null -> null
                }
                val status = pauseLabel ?: result?.let { progress ->
                    val counts = "${progress.updated} updated · ${progress.skipped} skipped"
                    when {
                        progress.lookupFailed -> "$counts · Some lookups will retry"
                        progress.checked < progress.total -> "Checked ${progress.checked} of ${progress.total} · $counts"
                        else -> counts
                    }
                } ?: "Waiting to check saved songs"
                Text(status, style = MaterialTheme.typography.bodySmall, color = OpenfyColors.TextSecondary)
            }
        }
        Switch(checked = enabled, onCheckedChange = null)
    }
}
