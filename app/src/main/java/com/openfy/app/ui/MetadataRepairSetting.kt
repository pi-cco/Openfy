package com.openfy.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.openfy.app.data.metadata.CreditReview
import com.openfy.app.player.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun MetadataRepairSetting(vm: AppViewModel) {
    val offline by vm.offlineOnly.collectAsState()
    var reviewing by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Repair song details", style = MaterialTheme.typography.titleSmall, color = OpenfyColors.TextPrimary)
            Text(
                if (offline) "Turn off Offline only to check the catalog."
                else "Check source IDs online. Review changes before saving. Audio files stay on your device.",
                style = MaterialTheme.typography.bodySmall, color = OpenfyColors.TextSecondary
            )
        }
        OpenfyTonalPillButton("Scan", onClick = { reviewing = true }, enabled = !offline)
    }
    if (reviewing && !offline) CreditReviewDialog(vm) { reviewing = false }
}

@Composable
private fun CreditReviewDialog(vm: AppViewModel, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var review by remember { mutableStateOf<CreditReview?>(null) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var status by remember { mutableStateOf("Checking saved songs…") }
    var done by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        try {
            val result = vm.metadataRepair.scan { checked, total ->
                status = "Checked $checked of $total songs with a source ID"
            }
            val count = result.changes.size
            status = buildString {
                append("Checked ${result.checked} of ${result.total} songs with a source ID. ")
                if (result.failures > 0) append("${result.failures} lookups failed. ")
                if (count == 0) append("No verified changes found.")
                else append("Select changes to apply across downloads, playlists and favourites.")
            }
            review = result
            done = count == 0
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = "Could not check the library. Your songs are unchanged."
            done = true
        }
    }
    val changes = review?.changes.orEmpty()
    AlertDialog(
        onDismissRequest = { if (!saving) close() },
        containerColor = OpenfyColors.ElevatedSurface,
        title = { Text("Review song details", color = OpenfyColors.TextPrimary) },
        text = {
            Column {
                Text(status, color = OpenfyColors.TextSecondary)
                if (!done && !saving && changes.isNotEmpty()) {
                    TextButton(onClick = {
                        selected = if (selected.size == changes.size) emptySet() else changes.map { it.after.id }.toSet()
                    }) {
                        Text(if (selected.size == changes.size) "Clear selection" else "Select all", color = OpenfyColors.BrightHighlight)
                    }
                    LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(changes, key = { it.after.id }) { change ->
                            val track = change.after
                            val checked = track.id in selected
                            Row(Modifier.fillMaxWidth().toggleable(checked) {
                                selected = if (it) selected + track.id else selected - track.id
                            }, verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked, onCheckedChange = null)
                                Column(Modifier.weight(1f)) {
                                    for (old in change.before) {
                                        Text(listOfNotNull(old.title, old.artist, old.album).joinToString(" · "),
                                            style = MaterialTheme.typography.bodySmall, color = OpenfyColors.TextSecondary)
                                    }
                                    Text("→ " + listOfNotNull(track.title, track.artist, track.album).joinToString(" · "),
                                        color = OpenfyColors.TextPrimary)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (!done && !saving && changes.isNotEmpty()) {
                TextButton(enabled = selected.isNotEmpty(), onClick = {
                    saving = true
                    status = "Saving changes…"
                    scope.launch {
                        try {
                            val applied = vm.metadataRepair.apply(changes.filter { it.after.id in selected })
                            PlayerController.refreshCredits(applied)
                            status = "Updated ${applied.size} of ${selected.size} selected songs." +
                                if (applied.size < selected.size) " Songs that changed during review were skipped." else ""
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            status = "Could not save changes. Please try again."
                        } finally {
                            saving = false
                            done = true
                        }
                    }
                }) { Text("Apply (${selected.size})") }
            }
        },
        dismissButton = {
            if (!saving) TextButton(onClick = close) { Text(if (done) "Done" else "Cancel", color = OpenfyColors.TextPrimary) }
        }
    )
}
