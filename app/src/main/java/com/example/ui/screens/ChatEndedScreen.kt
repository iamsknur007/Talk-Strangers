package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.viewmodel.EndedSummary
import com.example.viewmodel.formatDuration

@Composable
fun ChatEndedScreen(
    summary: EndedSummary?,
    onFindNext: () -> Unit,
    onOpenSavedChat: (String) -> Unit,
    onReconnectWithCode: (String) -> Unit,
    onRejoinGroupWithCode: (String) -> Unit = {},
    onBackHome: () -> Unit,
    onReport: () -> Unit,
    onCopiedFeedback: () -> Unit,
) {
    BackHandler(onBack = onBackHome)
    val clipboard = LocalClipboardManager.current
    val isGroup = summary?.isGroup == true

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 500.dp)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = when {
                    isGroup -> "You left the circle."
                    summary?.endedByMe == true -> "You ended the chat."
                    else -> "Stranger disconnected."
                },
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onBackground
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = if (isGroup)
                    "A local encrypted transcript of this circle is saved privately on your phone."
                else
                    "A copy of this conversation is saved privately on your phone.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (summary != null) {
                Spacer(Modifier.height(24.dp))

                // Editorial Ticket Block (Crisp Borders, Zero AI Glow)
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = if (isGroup) "CIRCLE CODE" else "RETURN CODE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = summary.returnCode,
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 26.sp,
                                        letterSpacing = 4.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            IconButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(summary.returnCode))
                                    onCopiedFeedback()
                                },
                                modifier = Modifier.testTag("copy_return_code_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.ContentCopy,
                                    contentDescription = "Copy return code",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isGroup)
                                    "${formatDuration(summary.durationSeconds)}  ·  ${summary.messageCount} msgs  ·  Peak ${summary.peakMembers}"
                                else
                                    "${formatDuration(summary.durationSeconds)}  ·  ${summary.messageCount} messages",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = if (isGroup) summary.groupTitle.ifBlank { summary.topic } else summary.topic,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = onFindNext,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .testTag("ended_next_stranger_button")
            ) {
                Text(
                    text = if (isGroup) "Quick-join another circle" else "Talk to someone else",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(Modifier.height(10.dp))

            if (summary != null) {
                OutlinedButton(
                    onClick = { onOpenSavedChat(summary.roomId) },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("ended_open_vault_button")
                ) {
                    Text(
                        text = "View saved transcript",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Spacer(Modifier.height(8.dp))
            }

            if (summary != null && summary.returnCode.length == 6) {
                OutlinedButton(
                    onClick = {
                        if (isGroup) {
                            onRejoinGroupWithCode(summary.returnCode)
                        } else {
                            onReconnectWithCode(summary.returnCode)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("ended_reconnect_button")
                ) {
                    Text(
                        text = if (isGroup)
                            "Rejoin circle #${summary.returnCode}"
                        else
                            "Reconnect with #${summary.returnCode}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.height(12.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(
                    onClick = onBackHome,
                    modifier = Modifier.testTag("ended_home_button")
                ) {
                    Text(
                        text = if (isGroup) "Back to circles" else "Back to lobby",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!isGroup || summary?.peerUid != null) {
                    TextButton(
                        onClick = onReport,
                        modifier = Modifier.testTag("ended_report_button")
                    ) {
                        Text(
                            text = if (isGroup) "Report" else "Report stranger",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}
