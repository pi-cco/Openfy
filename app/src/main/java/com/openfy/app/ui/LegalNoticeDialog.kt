package com.openfy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openfy.app.data.legal.LegalNoticePolicy

/**
 * Blocking first-launch legal notice. Acceptance is persisted by [LegalNoticePolicy]; declining
 * closes the app so no feature can be used without acknowledging the notice.
 */
@Composable
fun LegalNoticeDialog(
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    OpenfyModalSheet(onDismissRequest = {}) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(OpenfyColors.WarningAmber.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Gavel,
                        contentDescription = null,
                        tint = OpenfyColors.WarningAmber,
                        modifier = Modifier.size(23.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = LegalNoticePolicy.TITLE,
                        style = MaterialTheme.typography.headlineSmall,
                        color = OpenfyColors.TextPrimary
                    )
                    Text(
                        text = "Please read before using Openfy",
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(16.dp))
                    .background(OpenfyColors.CardSurface)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Any use is your responsibility — all responsibility declined",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = OpenfyColors.TextPrimary
                )
                LegalNoticePolicy.BULLETS.forEach { bullet ->
                    Text(
                        text = bullet,
                        style = MaterialTheme.typography.bodySmall,
                        color = OpenfyColors.TextSecondary
                    )
                }
                Text(
                    text = LegalNoticePolicy.FOOTER,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = OpenfyColors.TextPrimary
                )
            }

            Spacer(Modifier.height(16.dp))
            OpenfyPrimaryPillButton(
                text = "I understand & accept",
                onClick = onAccept,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            OpenfyTonalPillButton(
                text = "Exit",
                onClick = onDecline,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}
