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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openspotify.app.data.model.DuplicateChoice

/** Modern bottom sheet shown once per batch when a same-title download already exists. */
@Composable
fun DuplicateChoiceDialog(vm: AppViewModel) {
    val prompt by vm.duplicatePrompt.collectAsState()
    if (prompt == null) return
    var rememberChoice by remember(prompt) { mutableStateOf(false) }
    val titles = prompt!!.titles

    OpenfyModalSheet(onDismissRequest = vm::cancelDuplicatePrompt) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(OpenfyColors.WarningAmber.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryAdd,
                        contentDescription = null,
                        tint = OpenfyColors.WarningAmber,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Already in library",
                        style = MaterialTheme.typography.headlineSmall,
                        color = OpenfyColors.TextPrimary
                    )
                    Text(
                        text = if (titles.size == 1) "\"${titles.first()}\" is already downloaded or queued."
                        else "${titles.size} songs are already downloaded or queued.",
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary
                    )
                }
            }

            if (titles.size > 1) {
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(OpenfyColors.CardSurface)
                        .padding(12.dp)
                ) {
                    Text(
                        text = titles.take(5).joinToString(" · ") + if (titles.size > 5) "…" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(OpenfyColors.CardSurface)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Remember my choice",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = OpenfyColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = rememberChoice,
                    onCheckedChange = { rememberChoice = it },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = OpenfyColors.BrightHighlight,
                        uncheckedThumbColor = OpenfyColors.TextSecondary,
                        uncheckedTrackColor = OpenfyColors.InteractiveSurface,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }

            Spacer(Modifier.height(18.dp))
            OpenfyPrimaryPillButton(
                text = "Replace existing",
                onClick = { vm.resolveDuplicateChoice(DuplicateChoice.REPLACE, rememberChoice) },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OpenfyTonalPillButton(
                    text = "Keep both",
                    onClick = { vm.resolveDuplicateChoice(DuplicateChoice.KEEP, rememberChoice) },
                    modifier = Modifier.weight(1f)
                )
                OpenfyTonalPillButton(
                    text = "Skip duplicate",
                    onClick = { vm.resolveDuplicateChoice(DuplicateChoice.SKIP, rememberChoice) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            OpenfyTonalPillButton(
                text = "Cancel",
                onClick = vm::cancelDuplicatePrompt,
                containerColor = Color.Transparent,
                contentColor = OpenfyColors.TextSecondary,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
        }
    }
}
