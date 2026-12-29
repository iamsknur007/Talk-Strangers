package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mood
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.example.data.AmbientSound
import com.example.data.BlindCardSession
import com.example.data.ChatMessage
import com.example.data.ChatTopic
import com.example.data.MessageKind
import com.example.data.MiniGame
import com.example.data.RitualPayloadCodec
import com.example.data.SharedTrack
import com.example.data.StrangersContent
import com.example.data.TrustCapsuleSession
import com.example.data.WallpaperId
import com.example.viewmodel.StrangersUiState
import com.example.viewmodel.formatDuration

private sealed interface ChatTimelineEntry {
    val key: String
    val createdAtMillis: Long

    data class MessageEntry(val message: ChatMessage) : ChatTimelineEntry {
        override val key: String =
            message.id.ifBlank { "${message.senderId}_${message.createdAtMillis}" }
        override val createdAtMillis: Long = message.createdAtMillis
    }

    data class PendingBlindEntry(val session: BlindCardSession) : ChatTimelineEntry {
        override val key: String = "pending_bc_${session.cardId}"
        override val createdAtMillis: Long = session.createdAtMillis
    }

    data class PendingCapsuleEntry(val session: TrustCapsuleSession) : ChatTimelineEntry {
        override val key: String = "pending_cap_${session.capsuleId}"
        override val createdAtMillis: Long = session.createdAtMillis
    }
}

@Composable
fun ChatScreen(
    state: StrangersUiState,
    currentUserId: String,
    onDraftChange: (String) -> Unit,
    onSend: () -> Unit,
    onSendReaction: (String) -> Unit,
    onReplyToMessage: (ChatMessage) -> Unit = {},
    onCancelReply: () -> Unit = {},
    onToggleSound: () -> Unit = {},
    onOpenIcebreakers: () -> Unit,
    onAnswerBlindCard: (String) -> Unit,
    onUnlockCapsule: (String) -> Unit,
    onToggleAmbientMute: () -> Unit,
    onJoinSharedMusic: () -> Unit,
    onToggleMusicPlayPause: () -> Unit,
    onToggleMusicLocalMute: () -> Unit,
    onToggleMusicExpand: () -> Unit,
    onOpenMusicDeck: () -> Unit,
    onStopSharedMusic: () -> Unit,
    onCueSharedTrack: (SharedTrack) -> Unit,
    onYouTubeUserStateChange: (Boolean, Double) -> Unit,
    onYouTubeEmbedError: (Int) -> Unit,
    onYouTubeMetaResolved: (String, String, String) -> Unit,
    onRetryPlayableYouTube: () -> Unit = {},
    onCopiedFeedback: () -> Unit,
    onNextGamePrompt: () -> Unit,
    onCloseGame: () -> Unit,
    onOpenReport: () -> Unit,
    onLeaveChat: () -> Unit,
    onNextStranger: () -> Unit,
) {
    BackHandler(onBack = onLeaveChat)

    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val room = state.activeRoom
    val activeGame = MiniGame.fromRaw(room?.activeGame)
    var showReactionBar by remember { mutableStateOf(false) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(highlightedMessageId) {
        if (highlightedMessageId != null) {
            delay(1300L)
            highlightedMessageId = null
        }
    }

    val timelineEntries = remember(state.messages, state.blindCards, state.trustCapsules) {
        buildList {
            state.messages.forEach { add(ChatTimelineEntry.MessageEntry(it)) }
            state.blindCards.filter { !it.isRevealed }.forEach {
                add(ChatTimelineEntry.PendingBlindEntry(it))
            }
            state.trustCapsules.filter { !it.isUnlocked }.forEach {
                add(ChatTimelineEntry.PendingCapsuleEntry(it))
            }
        }.sortedBy { it.createdAtMillis }
    }

    val (lastMineId, lastSeenMineId) = remember(
        state.messages,
        currentUserId,
        state.peerLastSeenTs,
        state.peerLastSeenMessageId
    ) {
        var latestMine = ""
        var latestSeenMine = ""
        state.messages.forEach { msg ->
            val kind = MessageKind.fromRaw(msg.kind)
            val isStandardChat = kind == MessageKind.TEXT ||
                kind == MessageKind.ICEBREAKER ||
                kind == MessageKind.GAME_PROMPT ||
                kind == MessageKind.REACTION
            val mine = msg.isMine || msg.senderId == currentUserId
            if (mine && isStandardChat) {
                latestMine = msg.id
                val seen = (state.peerLastSeenMessageId.isNotBlank() && msg.id == state.peerLastSeenMessageId) ||
                    (state.peerLastSeenTs > 0L && msg.createdAtMillis <= state.peerLastSeenTs)
                if (seen) {
                    latestSeenMine = msg.id
                }
            }
        }
        latestMine to latestSeenMine
    }

    LaunchedEffect(timelineEntries.size, state.isStrangerTyping) {
        val target = (timelineEntries.size + if (state.isStrangerTyping) 1 else 0)
        if (target >= 0) {
            listState.animateScrollToItem(target)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        ChatWallpaperBackground(wallpaper = state.wallpaper)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // --- Clean Flat Editorial Top Bar ---
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onLeaveChat,
                            modifier = Modifier.testTag("chat_leave_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Leave conversation",
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondary)
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = "Stranger",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                if (room != null && room.reconnectCode.length == 6) {
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "#${room.reconnectCode}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            val ambientTag = if (state.activeAmbientSound != AmbientSound.NONE) {
                                if (state.isAmbientMutedLocally) " · ${state.activeAmbientSound.shortLabel} (muted)"
                                else " · ${state.activeAmbientSound.shortLabel}"
                            } else ""
                            Text(
                                text = if (state.isStrangerTyping)
                                    "typing…"
                                else
                                    "${formatDuration(state.chatSeconds)} · ${ChatTopic.fromRaw(room?.topic).label}$ambientTag",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.isStrangerTyping) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (state.activeAmbientSound != AmbientSound.NONE) {
                            IconButton(
                                onClick = onToggleAmbientMute,
                                modifier = Modifier.testTag("chat_ambient_mute_button")
                            ) {
                                Icon(
                                    imageVector = if (state.isAmbientMutedLocally)
                                        Icons.AutoMirrored.Rounded.VolumeOff
                                    else
                                        Icons.Outlined.GraphicEq,
                                    contentDescription = if (state.isAmbientMutedLocally)
                                        "Unmute room soundscape"
                                    else
                                        "Mute room soundscape",
                                    tint = if (state.isAmbientMutedLocally)
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    else
                                        MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        IconButton(
                            onClick = onToggleSound,
                            modifier = Modifier.testTag("chat_sound_toggle_button")
                        ) {
                            Icon(
                                imageVector = if (state.soundEnabled)
                                    Icons.Outlined.NotificationsActive
                                else
                                    Icons.Outlined.NotificationsOff,
                                contentDescription = if (state.soundEnabled)
                                    "Mute notification sounds"
                                else
                                    "Enable notification sounds",
                                tint = if (state.soundEnabled)
                                    MaterialTheme.colorScheme.secondary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        IconButton(
                            onClick = onOpenReport,
                            modifier = Modifier.testTag("chat_report_button")
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Flag,
                                contentDescription = "Report stranger",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        TextButton(
                            onClick = onNextStranger,
                            modifier = Modifier.testTag("chat_next_button")
                        ) {
                            Text(
                                text = "Next",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            // --- Slim Top Now Playing Bar (Free Co-DJ YouTube, Live Radio & Song Previews) ---
            SharedNowPlayingBar(
                musicState = state.sharedMusic,
                onJoinListening = onJoinSharedMusic,
                onTogglePlayPause = onToggleMusicPlayPause,
                onToggleLocalMute = onToggleMusicLocalMute,
                onToggleExpand = onToggleMusicExpand,
                onOpenMusicDeck = onOpenMusicDeck,
                onStopMusic = onStopSharedMusic,
                onYouTubeUserStateChange = onYouTubeUserStateChange,
                onYouTubeEmbedError = onYouTubeEmbedError,
                onYouTubeMetaResolved = onYouTubeMetaResolved,
                onRetryPlayableYouTube = onRetryPlayableYouTube
            )

            // --- Pinned Game Prompt Strip ---
            AnimatedVisibility(
                visible = activeGame != MiniGame.NONE,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val deck = StrangersContent.gamePrompts[activeGame].orEmpty()
                val idx = ((room?.gamePromptIndex ?: 0L).toInt()).coerceIn(0, (deck.size - 1).coerceAtLeast(0))
                val promptText = deck.getOrNull(idx).orEmpty()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeGame.title.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = promptText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2
                            )
                        }
                        TextButton(
                            onClick = onNextGamePrompt,
                            modifier = Modifier.testTag("next_game_prompt_button")
                        ) {
                            Text("Next", color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(
                            onClick = onCloseGame,
                            modifier = Modifier.testTag("close_game_banner_button")
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Close game",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            // --- Conversation & Shared Ritual Stream ---
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                item(key = "connected_note") {
                    Text(
                        text = "Connected anonymously. Tap + for blind cards, live napkin sketch, soundscapes, or starter prompts.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    )
                }

                items(
                    items = timelineEntries,
                    key = { it.key }
                ) { entry ->
                    when (entry) {
                        is ChatTimelineEntry.MessageEntry -> {
                            val msg = entry.message
                            val isMine = msg.isMine || msg.senderId == currentUserId
                            val receiptStatus = remember(
                                msg.id,
                                isMine,
                                lastMineId,
                                lastSeenMineId,
                                state.peerSeenAtMillis,
                                state.chatSeconds
                            ) {
                                when {
                                    !isMine -> null
                                    lastSeenMineId.isNotBlank() && msg.id == lastSeenMineId ->
                                        InstagramReceiptStatus(
                                            isSeen = true,
                                            label = formatInstagramSeenLabel(state.peerSeenAtMillis)
                                        )
                                    lastMineId.isNotBlank() && msg.id == lastMineId && msg.id != lastSeenMineId ->
                                        InstagramReceiptStatus(
                                            isSeen = false,
                                            label = "Sent"
                                        )
                                    else -> null
                                }
                            }
                            ChatBubble(
                                message = msg,
                                isMine = isMine,
                                isDarkTheme = state.darkMode,
                                currentUserId = currentUserId,
                                isHighlighted = highlightedMessageId == msg.id,
                                receiptStatus = receiptStatus,
                                onReplyClick = { onReplyToMessage(msg) },
                                onQuotedMessageClick = { targetId ->
                                    val targetIdx = timelineEntries.indexOfFirst {
                                        it is ChatTimelineEntry.MessageEntry && it.message.id == targetId
                                    }
                                    if (targetIdx >= 0) {
                                        highlightedMessageId = targetId
                                        coroutineScope.launch {
                                            // +1 accounts for the "connected_note" header item
                                            listState.animateScrollToItem(targetIdx + 1)
                                        }
                                    }
                                },
                                onCopyNote = { note ->
                                    clipboard.setText(AnnotatedString(note))
                                    onCopiedFeedback()
                                },
                                onPlaySharedTrack = onCueSharedTrack
                            )
                        }
                        is ChatTimelineEntry.PendingBlindEntry -> {
                            PendingBlindCardView(
                                session = entry.session,
                                onAnswerClick = { onAnswerBlindCard(entry.session.cardId) }
                            )
                        }
                        is ChatTimelineEntry.PendingCapsuleEntry -> {
                            PendingTrustCapsuleView(
                                session = entry.session,
                                onUnlockClick = { onUnlockCapsule(entry.session.capsuleId) }
                            )
                        }
                    }
                }

                if (state.isStrangerTyping) {
                    item(key = "typing_indicator") {
                        TypingDotsBubble()
                    }
                }
            }

            // --- Optional Toggleable Quick Reactions ---
            AnimatedVisibility(visible = showReactionBar) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        StrangersContent.quickReactions.forEach { emoji ->
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        onSendReaction(emoji)
                                        showReactionBar = false
                                    }
                            ) {
                                Text(text = emoji, fontSize = 20.sp)
                            }
                        }
                    }
                }
            }

            // --- Inline PII Safety Notice ---
            AnimatedVisibility(visible = state.piiWarning != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Text(
                        text = state.piiWarning.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }

            // --- Active Reply Preview Banner (Instagram DM style) ---
            AnimatedVisibility(
                visible = state.replyingTo != null,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val target = state.replyingTo
                if (target != null) {
                    val targetIsMine = target.isMine || target.senderId == currentUserId
                    val replySnippet = remember(target.kind, target.text) {
                        RitualPayloadCodec.humanPreviewFor(target.kind, target.text)
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column {
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(3.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (targetIsMine) "Replying to yourself" else "Replying to Stranger",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = replySnippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = onCancelReply,
                                    modifier = Modifier.testTag("cancel_reply_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Cancel reply",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // --- Clean Minimalist Composer ---
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Box {
                            IconButton(
                                onClick = onOpenIcebreakers,
                                modifier = Modifier.testTag("chat_icebreaker_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Shared rituals, questions, and games",
                                    tint = if (state.peerSketchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            if (state.peerSketchOpen) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(top = 10.dp, end = 10.dp)
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.secondary)
                                )
                            }
                        }

                        IconButton(
                            onClick = { showReactionBar = !showReactionBar }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Mood,
                                contentDescription = "Quick reactions",
                                tint = if (showReactionBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        OutlinedTextField(
                            value = state.messageDraft,
                            onValueChange = onDraftChange,
                            placeholder = {
                                Text(
                                    text = if (state.replyingTo != null) "Write a reply…" else "Message…",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            maxLines = 4,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.outline,
                                unfocusedBorderColor = Color.Transparent,
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            ),
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Send
                            ),
                            keyboardActions = KeyboardActions(onSend = { onSend() }),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("chat_message_input")
                        )

                        Spacer(Modifier.width(6.dp))

                        val canSend = state.messageDraft.isNotBlank() && !state.isSending
                        IconButton(
                            onClick = onSend,
                            enabled = canSend,
                            modifier = Modifier.testTag("chat_send_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send",
                                tint = if (canSend) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

data class InstagramReceiptStatus(
    val isSeen: Boolean,
    val label: String,
)

private fun formatInstagramSeenLabel(seenAtMillis: Long): String {
    if (seenAtMillis <= 0L) return "Seen"
    val diffSec = ((System.currentTimeMillis() - seenAtMillis).coerceAtLeast(0L)) / 1000L
    return when {
        diffSec < 45L -> "Seen just now"
        diffSec < 3600L -> "Seen ${diffSec / 60L}m ago"
        else -> "Seen ${diffSec / 3600L}h ago"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChatBubble(
    message: ChatMessage,
    isMine: Boolean,
    isDarkTheme: Boolean,
    onCopyNote: (String) -> Unit,
    onPlaySharedTrack: ((SharedTrack) -> Unit)? = null,
    currentUserId: String = "",
    isHighlighted: Boolean = false,
    receiptStatus: InstagramReceiptStatus? = null,
    onReplyClick: (() -> Unit)? = null,
    onQuotedMessageClick: ((String) -> Unit)? = null,
) {
    val kind = MessageKind.fromRaw(message.kind)

    when (kind) {
        MessageKind.BLIND_CARD -> {
            val payload = remember(message.text) { RitualPayloadCodec.decodeBlindCard(message.text) }
            if (payload != null) {
                RevealedBlindCardView(payload = payload)
                return
            }
        }

        MessageKind.TRUST_CAPSULE -> {
            val payload = remember(message.text) { RitualPayloadCodec.decodeTrustCapsule(message.text) }
            if (payload != null) {
                UnlockedTrustCapsuleView(payload = payload, onCopyNote = onCopyNote)
                return
            }
        }

        MessageKind.NAPKIN_SKETCH -> {
            val strokes = remember(message.text) { RitualPayloadCodec.decodeNapkinSketch(message.text) }
            if (strokes.isNotEmpty()) {
                NapkinSketchCardView(strokes = strokes, isDarkTheme = isDarkTheme)
                return
            }
        }

        MessageKind.SHARED_TRACK -> {
            val track = remember(message.text) { RitualPayloadCodec.decodeSharedTrack(message.text) }
            if (track != null) {
                SharedTrackCardView(
                    track = track,
                    onPlayTogether = onPlaySharedTrack,
                    onCopyLink = onCopyNote
                )
                return
            }
        }

        else -> Unit
    }

    var dragOffsetPx by remember { mutableFloatStateOf(0f) }
    val swipeModifier = if (onReplyClick != null) {
        Modifier
            .offset { IntOffset(dragOffsetPx.roundToInt(), 0) }
            .pointerInput(message.id) {
                var triggered = false
                detectHorizontalDragGestures(
                    onDragStart = { triggered = false },
                    onDragEnd = { dragOffsetPx = 0f },
                    onDragCancel = { dragOffsetPx = 0f },
                    onHorizontalDrag = { change, dragAmount ->
                        val next = if (isMine) {
                            (dragOffsetPx + dragAmount).coerceIn(-120f, 0f)
                        } else {
                            (dragOffsetPx + dragAmount).coerceIn(0f, 120f)
                        }
                        dragOffsetPx = next
                        if (!triggered && kotlin.math.abs(next) >= 72f) {
                            triggered = true
                            change.consume()
                            onReplyClick()
                        }
                    }
                )
            }
    } else {
        Modifier
    }

    val horizontalAlign = if (isMine) Alignment.End else Alignment.Start
    val rowArrangement = if (isMine) Arrangement.End else Arrangement.Start

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (isHighlighted) {
                    Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                        .padding(vertical = 4.dp, horizontal = 4.dp)
                } else {
                    Modifier
                }
            ),
        horizontalAlignment = horizontalAlign
    ) {
        // --- Quoted Reply Context Above Message Bubble ---
        val quote = message.replyTo
        if (quote != null && quote.text.isNotBlank()) {
            val caption = remember(isMine, quote.senderId, currentUserId) {
                when {
                    currentUserId.isBlank() -> "Replied"
                    isMine && quote.senderId == currentUserId -> "You replied to yourself"
                    isMine -> "You replied to Stranger"
                    quote.senderId == currentUserId -> "Stranger replied to you"
                    else -> "Stranger replied"
                }
            }
            Column(
                horizontalAlignment = horizontalAlign,
                modifier = Modifier.padding(bottom = 4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = caption,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.9f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .widthIn(max = 264.dp)
                        .then(
                            if (onQuotedMessageClick != null && quote.id.isNotBlank()) {
                                Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onQuotedMessageClick(quote.id) }
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.5.dp)
                                .height(18.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.75f))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = quote.text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // --- Message Bubble + Accessible 48dp Reply Action ---
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(swipeModifier),
            horizontalArrangement = rowArrangement,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isMine && onReplyClick != null) {
                IconButton(
                    onClick = onReplyClick,
                    modifier = Modifier.testTag("reply_btn_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = "Reply to message",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            when (kind) {
                MessageKind.REACTION -> {
                    Text(
                        text = message.text,
                        fontSize = 32.sp,
                        modifier = Modifier
                            .then(
                                if (onReplyClick != null) {
                                    Modifier.combinedClickable(
                                        onClick = {},
                                        onLongClick = onReplyClick,
                                        onDoubleClick = onReplyClick
                                    )
                                } else Modifier
                            )
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }

                MessageKind.ICEBREAKER, MessageKind.GAME_PROMPT -> {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .widthIn(max = 286.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .then(
                                if (onReplyClick != null) {
                                    Modifier.combinedClickable(
                                        onClick = {},
                                        onLongClick = onReplyClick,
                                        onDoubleClick = onReplyClick
                                    )
                                } else Modifier
                            )
                    ) {
                        Row(modifier = Modifier.padding(12.dp)) {
                            Box(
                                modifier = Modifier
                                    .width(3.dp)
                                    .height(38.dp)
                                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = if (kind == MessageKind.ICEBREAKER) "Prompt" else "Game",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = message.text,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                else -> {
                    val bubbleShape = RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 14.dp,
                        bottomStart = if (isMine) 14.dp else 3.dp,
                        bottomEnd = if (isMine) 3.dp else 14.dp
                    )
                    Surface(
                        color = if (isMine) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
                        border = if (isMine) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        shape = bubbleShape,
                        modifier = Modifier
                            .widthIn(max = 276.dp)
                            .clip(bubbleShape)
                            .then(
                                if (onReplyClick != null) {
                                    Modifier.combinedClickable(
                                        onClick = {},
                                        onLongClick = {
                                            onReplyClick()
                                        },
                                        onDoubleClick = {
                                            onReplyClick()
                                        }
                                    )
                                } else Modifier
                            )
                    ) {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                            color = if (isMine) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            if (!isMine && onReplyClick != null) {
                IconButton(
                    onClick = onReplyClick,
                    modifier = Modifier.testTag("reply_btn_${message.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Reply,
                        contentDescription = "Reply to stranger's message",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // --- Instagram DM Style Sent / Seen Status Under Outgoing Bubble ---
        if (isMine && receiptStatus != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .padding(top = 3.dp, end = 4.dp)
                    .testTag("ig_receipt_${if (receiptStatus.isSeen) "seen" else "sent"}")
            ) {
                if (receiptStatus.isSeen) {
                    Icon(
                        imageVector = Icons.Outlined.Visibility,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(12.dp)
                    )
                }
                Text(
                    text = receiptStatus.label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (receiptStatus.isSeen) FontWeight.Medium else FontWeight.Normal
                    ),
                    color = if (receiptStatus.isSeen)
                        MaterialTheme.colorScheme.secondary
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun TypingDotsBubble() {
    val transition = rememberInfiniteTransition(label = "typing")
    val alpha1 by transition.animateFloat(0.25f, 1f, infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "d1")
    val alpha2 by transition.animateFloat(0.25f, 1f, infiniteRepeatable(tween(550, delayMillis = 140), RepeatMode.Reverse), label = "d2")
    val alpha3 by transition.animateFloat(0.25f, 1f, infiniteRepeatable(tween(550, delayMillis = 280), RepeatMode.Reverse), label = "d3")

    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 3.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf(alpha1, alpha2, alpha3).forEach { a ->
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .alpha(a)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }
    }
}

@Composable
private fun ChatWallpaperBackground(wallpaper: WallpaperId) {
    val accent = MaterialTheme.colorScheme.primary
    val bg = MaterialTheme.colorScheme.background

    when (wallpaper) {
        WallpaperId.EMERALD_GLOW -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(accent.copy(alpha = 0.08f), bg),
                            radius = 900f
                        )
                    )
            )
        }
        WallpaperId.DHAKA_RAIN -> {
            val drops = remember {
                List(22) { i ->
                    Triple((i * 37 % 100) / 100f, (i * 53 % 100) / 100f, 16f + (i % 4) * 8f)
                }
            }
            val transition = rememberInfiniteTransition(label = "rain")
            val progress by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(4200), RepeatMode.Restart),
                label = "rain_prog"
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                val color = accent.copy(alpha = 0.09f)
                drops.forEach { (fx, fy, len) ->
                    val y = ((fy + progress) % 1f) * size.height
                    val x = fx * size.width
                    drawLine(
                        color = color,
                        start = Offset(x, y),
                        end = Offset(x - 4f, y + len),
                        strokeWidth = 1.5f
                    )
                }
            }
        }
        WallpaperId.OBSIDIAN, WallpaperId.MINIMAL -> {
            Box(modifier = Modifier.fillMaxSize())
        }
    }
}
