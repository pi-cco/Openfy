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
import com.openfy.app.data.metadata.SelectedCreditChange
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
    var creditIds by remember { mutableStateOf(emptySet<String>()) }
    var albumIds by remember { mutableStateOf(emptySet<String>()) }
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
                else append("Choose title and artist or album changes separately. The catalog may list another release of the song.")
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
    val selected = creditIds + albumIds
    AlertDialog(
        onDismissRequest = { if (!saving) close() },
        containerColor = OpenfyColors.ElevatedSurface,
        title = { Text("Review song details", color = OpenfyColors.TextPrimary) },
        text = {
            Column {
                Text(status, color = OpenfyColors.TextSecondary)
                if (!done && !saving && changes.isNotEmpty()) {
                    if (changes.any { it.creditChanged || it.fillsMissingAlbum }) {
                        TextButton(onClick = {
                            creditIds = changes.filter { it.creditChanged }.map { it.after.id }.toSet()
                            albumIds = albumIds + changes.filter { it.fillsMissingAlbum }.map { it.after.id }
                        }) {
                            Text("Select credits and missing albums", color = OpenfyColors.BrightHighlight)
                        }
                    }
                    if (selected.isNotEmpty()) {
                        TextButton(onClick = { creditIds = emptySet(); albumIds = emptySet() }) {
                            Text("Clear selection", color = OpenfyColors.BrightHighlight)
                        }
                    }
                    LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(changes, key = { it.after.id }) { change ->
                            val track = change.after
                            Column {
                                Text(track.displayTitle, color = OpenfyColors.TextPrimary)
                                if (change.creditChanged) {
                                    val old = change.before.map { "${it.title} · ${it.artist}" }.distinct().joinToString("\n")
                                    RepairChoice("Title and artist", old, "${track.title} · ${track.artist}", track.id in creditIds) {
                                        creditIds = if (it) creditIds + track.id else creditIds - track.id
                                    }
                                }
                                if (change.albumChanged) {
                                    val old = change.before.map { it.album ?: "No album" }.distinct().joinToString("\n")
                                    RepairChoice("Album", old, track.album.orEmpty(), track.id in albumIds) {
                                        albumIds = if (it) albumIds + track.id else albumIds - track.id
                                    }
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
                            val applied = vm.metadataRepair.apply(changes.filter { it.after.id in selected }.map {
                                SelectedCreditChange(it, it.after.id in creditIds, it.after.id in albumIds)
                            })
                            PlayerController.refreshCredits(
                                applied.map { it.change.after },
                                applied.filter { it.credits }.map { it.change.after.id }.toSet(),
                                applied.filter { it.album }.map { it.change.after.id }.toSet()
                            )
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

@Composable
private fun RepairChoice(label: String, before: String, after: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(checked, onValueChange = onChecked), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onCheckedChange = null)
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = OpenfyColors.TextPrimary)
            Text(before, style = MaterialTheme.typography.bodySmall, color = OpenfyColors.TextSecondary)
            Text("→ $after", style = MaterialTheme.typography.bodySmall, color = OpenfyColors.TextPrimary)
        }
    }
}
