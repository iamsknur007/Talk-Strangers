package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ChatMessage
import com.example.data.MessageKind
import com.example.data.SavedChatSummary
import com.example.viewmodel.StrangersUiState
import com.example.viewmodel.formatDuration
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun VaultScreen(
    state: StrangersUiState,
    onBack: () -> Unit,
    onSelectSession: (String?) -> Unit,
    onDeleteSession: (String) -> Unit,
    onShredAll: () -> Unit,
    onReconnectWithCode: (String) -> Unit,
    onRejoinGroupWithCode: (String) -> Unit = {},
    onCopiedFeedback: () -> Unit,
) {
    val activeSession = remember(state.savedChats, state.selectedVaultRoomId) {
        state.savedChats.firstOrNull { it.roomId == state.selectedVaultRoomId }
    }

    BackHandler {
        if (activeSession != null) {
            onSelectSession(null)
        } else {
            onBack()
        }
    }

    if (activeSession != null) {
        VaultSessionDetailView(
            session = activeSession,
            messages = state.selectedVaultMessages,
            currentUserId = state.myAnonId,
            isDarkTheme = state.darkMode,
            onBack = { onSelectSession(null) },
            onDelete = { onDeleteSession(activeSession.roomId) },
            onReconnect = {
                if (activeSession.isGroup) {
                    onRejoinGroupWithCode(activeSession.returnCode)
                } else {
                    onReconnectWithCode(activeSession.returnCode)
                }
            },
            onCopiedFeedback = onCopiedFeedback
        )
    } else {
        VaultSessionsListView(
            sessions = state.savedChats,
            onOpenSession = { onSelectSession(it) },
            onDeleteSession = onDeleteSession,
            onShredAll = onShredAll,
            onReconnectWithCode = onReconnectWithCode,
            onRejoinGroupWithCode = onRejoinGroupWithCode
        )
    }
}

@Composable
private fun VaultSessionsListView(
    sessions: List<SavedChatSummary>,
    onOpenSession: (String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onShredAll: () -> Unit,
    onReconnectWithCode: (String) -> Unit,
    onRejoinGroupWithCode: (String) -> Unit,
) {
    var confirmShredAll by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
                .padding(horizontal = 22.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = "Saved chats.",
                    style = MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )

                if (sessions.isNotEmpty()) {
                    TextButton(
                        onClick = { confirmShredAll = true },
                        modifier = Modifier.testTag("vault_shred_all_button")
                    ) {
                        Text("Clear all", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            Text(
                text = "Encrypted on your phone in local SQL storage. Nothing is stored in the cloud.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(20.dp))

            if (sessions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "No saved conversations yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Past chats appear here automatically so you can revisit messages or copy Return Codes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                ) {
                    LazyColumn(modifier = Modifier.fillMaxWidth()) {
                        items(sessions, key = { it.roomId }) { session ->
                            val dateStr = remember(session.updatedAtMillis) {
                                SimpleDateFormat("MMM d · HH:mm", Locale.getDefault())
                                    .format(Date(session.updatedAtMillis))
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenSession(session.roomId) }
                                    .testTag("vault_session_${session.roomId}")
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = "#${session.returnCode}",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            if (session.isGroup) {
                                                Spacer(Modifier.width(6.dp))
                                                Surface(
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                    shape = RoundedCornerShape(5.dp)
                                                ) {
                                                    Text(
                                                        text = "GROUP",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.SemiBold
                                                        ),
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = if (session.isGroup)
                                                    session.groupTitle.ifBlank { session.topic.label }
                                                else
                                                    session.topic.label,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = dateStr,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Spacer(Modifier.height(6.dp))

                                    Text(
                                        text = session.lastMessagePreview.ifBlank { "No messages exchanged" },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    Spacer(Modifier.height(6.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (session.isGroup)
                                                "${session.messageCount} msgs · ${formatDuration(session.durationSeconds)} · Peak ${session.peakMembers}"
                                            else
                                                "${session.messageCount} msgs · ${formatDuration(session.durationSeconds)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (session.returnCode.length == 6) {
                                                TextButton(
                                                    onClick = {
                                                        if (session.isGroup) {
                                                            onRejoinGroupWithCode(session.returnCode)
                                                        } else {
                                                            onReconnectWithCode(session.returnCode)
                                                        }
                                                    }
                                                ) {
                                                    Text(
                                                        text = if (session.isGroup) "Rejoin" else "Reconnect",
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                            }
                                            IconButton(
                                                onClick = { onDeleteSession(session.roomId) },
                                                modifier = Modifier.testTag("delete_vault_${session.roomId}")
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "Delete conversation",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmShredAll) {
        AlertDialog(
            onDismissRequest = { confirmShredAll = false },
            title = { Text("Clear all saved chats?") },
            text = {
                Text("This permanently removes every saved conversation from your phone's local storage.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmShredAll = false
                        onShredAll()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Clear all")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmShredAll = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun VaultSessionDetailView(
    session: SavedChatSummary,
    messages: List<ChatMessage>,
    currentUserId: String,
    isDarkTheme: Boolean,
    onBack: () -> Unit,
    onDelete: () -> Unit,
    onReconnect: () -> Unit,
    onCopiedFeedback: () -> Unit,
) {
    val clipboard = LocalClipboardManager.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 560.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("vault_detail_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (session.isGroup)
                            "${session.groupTitle.ifBlank { "Stranger Circle" }} · #${session.returnCode}"
                        else
                            "Stranger · #${session.returnCode}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (session.isGroup)
                            "${session.topic.label} · Peak ${session.peakMembers} · Saved on device"
                        else
                            "${session.topic.label} · Saved on device",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(session.returnCode))
                        onCopiedFeedback()
                    }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy return code",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete conversation",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)

            val savedAliases = remember(messages, session.isGroup) {
                if (!session.isGroup) emptyList()
                else messages.map { it.senderAlias }.filter { it.isNotBlank() }.distinct()
            }

            LazyColumn(
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                itemsIndexed(messages, key = { _, it -> it.id }) { idx, msg ->
                    val prev = messages.getOrNull(idx - 1)
                    val showSenderHeader = session.isGroup &&
                        !msg.isMine &&
                        MessageKind.fromRaw(msg.kind) != MessageKind.SYSTEM &&
                        (prev == null ||
                            MessageKind.fromRaw(prev.kind) == MessageKind.SYSTEM ||
                            prev.senderId != msg.senderId)
                    ChatBubble(
                        message = msg,
                        isMine = msg.isMine,
                        isDarkTheme = isDarkTheme,
                        currentUserId = currentUserId,
                        isGroupChat = session.isGroup,
                        showSenderHeader = showSenderHeader,
                        knownAliases = savedAliases,
                        onCopyNote = { note ->
                            clipboard.setText(AnnotatedString(note))
                            onCopiedFeedback()
                        }
                    )
                }
            }

            if (session.returnCode.length == 6) {
                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                Box(modifier = Modifier.padding(16.dp)) {
                    OutlinedButton(
                        onClick = onReconnect,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("vault_detail_reconnect_button")
                    ) {
                        Text(
                            text = if (session.isGroup)
                                "Rejoin circle #${session.returnCode}"
                            else
                                "Reconnect using #${session.returnCode}",
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }
        }
    }
}
