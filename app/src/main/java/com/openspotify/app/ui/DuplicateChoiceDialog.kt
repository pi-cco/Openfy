@file:OptIn(ExperimentalMaterial3Api::class)

package com.openspotify.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.openspotify.app.data.model.DuplicateChoice

/** Shown once per batch so the user decides what a same-title download means. */
@Composable
fun DuplicateChoiceDialog(vm: AppViewModel) {
    val prompt by vm.duplicatePrompt.collectAsState()
    if (prompt == null) return
    var remember by remember(prompt) { mutableStateOf(false) }
    val titles = prompt!!.titles

    AlertDialog(
        onDismissRequest = vm::cancelDuplicatePrompt,
        title = { Text("Song already in library") },
        text = {
            Column {
                Text(
                    if (titles.size == 1) "\"${titles.first()}\" is already downloaded." else
                        "${titles.size} songs with these titles are already downloaded:",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (titles.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        titles.take(5).joinToString(", ") + if (titles.size > 5) "…" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text("What should happen to these downloads?", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = remember, onCheckedChange = { remember = it })
                    Spacer(Modifier.width(4.dp))
                    Text("Remember my choice", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { vm.resolveDuplicateChoice(DuplicateChoice.REPLACE, remember) }) {
                Text("Replace")
            }
        },
        dismissButton = {
            Column {
                TextButton(onClick = { vm.resolveDuplicateChoice(DuplicateChoice.KEEP, remember) }) {
                    Text("Keep both")
                }
                TextButton(onClick = { vm.resolveDuplicateChoice(DuplicateChoice.SKIP, remember) }) {
                    Text("Skip duplicate")
                }
                TextButton(onClick = vm::cancelDuplicatePrompt) { Text("Cancel") }
            }
        }
    )
}
