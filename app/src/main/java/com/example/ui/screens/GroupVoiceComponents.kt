package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.HearingDisabled
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.ChatRoom
import com.example.data.GroupVoiceState
import com.example.data.MAX_GROUP_VOICE_SPEAKERS
import com.example.data.VoiceAudioRoute
import com.example.data.VoiceMicMode
import com.example.data.VoiceModAction
import com.example.data.VoiceParticipant
import com.example.data.VoicePitchPreset
import com.example.data.VoiceRole
import com.example.ui.theme.EditorialSerifFamily
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.memberHueColor
import kotlin.math.roundToInt

/**
 * Opt-in Circle Voice bar pinned inside Group Circle chats (never rendered in 1-on-1 chats).
 * Joining voice enters Listen-Only mode with zero microphone permission; RECORD_AUDIO is requested
 * strictly when the user explicitly activates Open Mic or presses Hold-to-Talk.
 */
@Composable
fun CircleVoiceBar(
    groupVoice: GroupVoiceState,
    isDarkTheme: Boolean,
    onJoinVoice: () -> Unit,
    onLeaveVoice: () -> Unit,
    onOpenStageSheet: () -> Unit,
    onSetMicMode: (VoiceMicMode, Boolean) -> Unit,
    onMicPermissionDenied: () -> Unit,
    onSetPttPressed: (Boolean, Boolean) -> Unit,
    onCycleAudioRoute: () -> Unit,
    onToggleDeafen: () -> Unit,
) {
    val context = LocalContext.current
    var pendingMicAction by remember { mutableStateOf<VoiceMicMode?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingMicAction
        pendingMicAction = null
        if (granted) {
            when (action) {
                VoiceMicMode.OPEN_MIC -> onSetMicMode(VoiceMicMode.OPEN_MIC, true)
                VoiceMicMode.PUSH_TO_TALK -> onSetMicMode(VoiceMicMode.PUSH_TO_TALK, true)
                else -> Unit
            }
        } else {
            onMicPermissionDenied()
        }
    }

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    val sortedParticipants = remember(groupVoice.participants) {
        groupVoice.participants.values.sortedWith(
            compareByDescending<VoiceParticipant> { it.isSpeaking }
                .thenByDescending { it.role == VoiceRole.SPEAKER }
                .thenBy { it.alias }
        )
    }

    val totalInVoice = sortedParticipants.size
    val activeSpeakerCount = groupVoice.activeSpeakerCount

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .testTag("circle_voice_bar")
    ) {
        if (!groupVoice.inVoice) {
            // --- Idle Opt-In Bar (Listen-First, Zero Mic Permission Needed) ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenStageSheet)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag("voice_open_stage_button")
                ) {
                    if (sortedParticipants.isNotEmpty()) {
                        VoiceAvatarCluster(
                            participants = sortedParticipants.take(4),
                            isDarkTheme = isDarkTheme
                        )
                    } else {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.GraphicEq,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.voice_bar_idle_title),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (totalInVoice > 0) {
                                Spacer(Modifier.width(6.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        text = "$totalInVoice LIVE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        ),
                                        color = MaterialTheme.colorScheme.secondary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        val speakingNow = sortedParticipants.firstOrNull { it.isSpeaking }
                        val subtitleText = when {
                            speakingNow != null -> "${speakingNow.alias} is speaking · Tap to listen"
                            totalInVoice > 0 -> "$activeSpeakerCount/$MAX_GROUP_VOICE_SPEAKERS speakers · ${groupVoice.listenerCount} listening"
                            else -> stringResource(R.string.voice_bar_idle_subtitle)
                        }
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (speakingNow != null)
                                MaterialTheme.colorScheme.secondary
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Button(
                    onClick = onJoinVoice,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("voice_join_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Headphones,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.voice_join_action),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        } else {
            // --- Active Voice Stage Strip (Open Mic, Tactile Hold-to-Talk, Route & Stage Drawer) ---
            val isOpenMic = groupVoice.myRole == VoiceRole.SPEAKER && groupVoice.myMicMode == VoiceMicMode.OPEN_MIC
            val isPttActive = groupVoice.isPttPressed

            val pttBgColor by animateColorAsState(
                targetValue = if (isPttActive)
                    MaterialTheme.colorScheme.secondary
                else
                    MaterialTheme.colorScheme.surfaceContainerHigh,
                label = "ptt_bg_color"
            )
            val pttFgColor by animateColorAsState(
                targetValue = if (isPttActive)
                    MaterialTheme.colorScheme.onSecondary
                else
                    MaterialTheme.colorScheme.onSurface,
                label = "ptt_fg_color"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Tap speaker cluster to open full Voice Stage sheet
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onOpenStageSheet)
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                        .testTag("voice_open_stage_button")
                ) {
                    VoiceAvatarCluster(
                        participants = sortedParticipants.take(3),
                        isDarkTheme = isDarkTheme
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$activeSpeakerCount/$MAX_GROUP_VOICE_SPEAKERS",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (groupVoice.myPitchPreset != VoicePitchPreset.NATURAL) {
                                Spacer(Modifier.width(5.dp))
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(5.dp)
                                ) {
                                    Text(
                                        text = "DISGUISE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Icon(
                                imageVector = Icons.Outlined.ExpandMore,
                                contentDescription = "Open voice stage controls",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        val statusLine = when {
                            groupVoice.isDeafened -> "Deafened"
                            isPttActive -> stringResource(R.string.voice_releasing_active)
                            isOpenMic && groupVoice.isMySpeaking -> "Speaking live"
                            isOpenMic -> "Open mic on"
                            groupVoice.mutedByHost -> "Muted by host"
                            else -> "Listen-only"
                        }
                        Text(
                            text = statusLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isPttActive || (isOpenMic && groupVoice.isMySpeaking))
                                MaterialTheme.colorScheme.secondary
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Open Mic Toggle IconButton (>= 48.dp touch target)
                IconButton(
                    onClick = {
                        if (isOpenMic) {
                            onSetMicMode(VoiceMicMode.MUTED, true)
                        } else if (hasRecordAudioPermission()) {
                            onSetMicMode(VoiceMicMode.OPEN_MIC, true)
                        } else {
                            pendingMicAction = VoiceMicMode.OPEN_MIC
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    modifier = Modifier.testTag("voice_mic_toggle_button")
                ) {
                    Icon(
                        imageVector = if (isOpenMic) Icons.Rounded.Mic else Icons.Rounded.MicOff,
                        contentDescription = if (isOpenMic) "Mute open microphone" else "Turn on open microphone",
                        tint = if (isOpenMic)
                            MaterialTheme.colorScheme.secondary
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Tactile Hold-to-Talk (PTT) Button (>= 48.dp height)
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(pttBgColor)
                        .border(
                            width = 1.dp,
                            color = if (isPttActive)
                                MaterialTheme.colorScheme.secondary
                            else
                                MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .semantics {
                            role = Role.Button
                            contentDescription = "Hold to talk push to talk"
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                if (hasRecordAudioPermission()) {
                                    onSetPttPressed(true, true)
                                    try {
                                        waitForUpOrCancellation()
                                    } finally {
                                        onSetPttPressed(false, true)
                                    }
                                } else {
                                    waitForUpOrCancellation()
                                    pendingMicAction = VoiceMicMode.PUSH_TO_TALK
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                        .padding(horizontal = 12.dp)
                        .testTag("voice_ptt_hold_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = pttFgColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (isPttActive) "Live" else stringResource(R.string.voice_hold_short),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = pttFgColor
                        )
                    }
                }

                // Audio Route / Deafen Quick Toggle (>= 48.dp touch target)
                IconButton(
                    onClick = {
                        if (groupVoice.isDeafened) {
                            onToggleDeafen()
                        } else {
                            onCycleAudioRoute()
                        }
                    },
                    modifier = Modifier.testTag("voice_route_button")
                ) {
                    Icon(
                        imageVector = when {
                            groupVoice.isDeafened -> Icons.Outlined.HearingDisabled
                            groupVoice.audioRoute == VoiceAudioRoute.EARPIECE -> Icons.Outlined.PhoneInTalk
                            groupVoice.audioRoute == VoiceAudioRoute.HEADSET -> Icons.Outlined.Headphones
                            else -> Icons.AutoMirrored.Rounded.VolumeUp
                        },
                        contentDescription = "Switch voice audio output (${groupVoice.audioRoute.label})",
                        tint = if (groupVoice.isDeafened)
                            MaterialTheme.colorScheme.error
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Leave Voice Stage IconButton (>= 48.dp touch target)
                IconButton(
                    onClick = onLeaveVoice,
                    modifier = Modifier.testTag("voice_leave_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CallEnd,
                        contentDescription = stringResource(R.string.voice_leave_action),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
    }
}

@Composable
private fun VoiceAvatarCluster(
    participants: List<VoiceParticipant>,
    isDarkTheme: Boolean,
) {
    val count = participants.size.coerceAtLeast(1)
    val clusterWidth = (22 * (count - 1) + 34).dp
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .width(clusterWidth)
            .height(36.dp)
    ) {
        participants.forEachIndexed { idx, p ->
            VoiceAvatarOrb(
                participant = p,
                isDarkTheme = isDarkTheme,
                orbSize = 32.dp,
                modifier = Modifier.offset(x = (idx * 22).dp)
            )
        }
    }
}

@Composable
private fun VoiceAvatarOrb(
    participant: VoiceParticipant,
    isDarkTheme: Boolean,
    orbSize: Dp = 40.dp,
    modifier: Modifier = Modifier,
) {
    val hue = memberHueColor(participant.colorIndex, isDarkTheme)
    val ringScale by animateFloatAsState(
        targetValue = if (participant.isSpeaking) {
            1.08f + (participant.audioLevel.coerceIn(0f, 1f) * 0.16f)
        } else {
            1.0f
        },
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "voice_ring_scale"
    )
    val initial = participant.alias.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?"

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(orbSize + 6.dp)
    ) {
        if (participant.isSpeaking) {
            Box(
                modifier = Modifier
                    .size(orbSize + 4.dp)
                    .scale(ringScale)
                    .clip(CircleShape)
                    .border(2.dp, hue.copy(alpha = 0.85f), CircleShape)
                    .background(hue.copy(alpha = 0.16f))
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(orbSize)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(
                    width = if (participant.isSpeaking) 2.dp else 1.dp,
                    color = if (participant.isSpeaking) hue else MaterialTheme.colorScheme.outlineVariant,
                    shape = CircleShape
                )
        ) {
            Text(
                text = initial,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = hue
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GroupVoiceStageSheet(
    room: ChatRoom,
    groupVoice: GroupVoiceState,
    myAnonId: String,
    isDarkTheme: Boolean,
    availableRoutes: List<VoiceAudioRoute>,
    onDismiss: () -> Unit,
    onJoinVoice: () -> Unit,
    onLeaveVoice: () -> Unit,
    onSetMicMode: (VoiceMicMode, Boolean) -> Unit,
    onMicPermissionDenied: () -> Unit,
    onSetPttPressed: (Boolean, Boolean) -> Unit,
    onSelectPitchPreset: (VoicePitchPreset) -> Unit,
    onToggleCleanAudio: () -> Unit,
    onSelectAudioRoute: (VoiceAudioRoute) -> Unit,
    onToggleDeafen: () -> Unit,
    onTogglePeerLocalMute: (String) -> Unit,
    onSetPeerLocalVolume: (String, Float) -> Unit,
    onHostModerateSpeaker: (String, VoiceModAction) -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isMeHost = room.hostId == myAnonId
    var pendingMicAction by remember { mutableStateOf<VoiceMicMode?>(null) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingMicAction
        pendingMicAction = null
        if (granted) {
            when (action) {
                VoiceMicMode.OPEN_MIC -> onSetMicMode(VoiceMicMode.OPEN_MIC, true)
                VoiceMicMode.PUSH_TO_TALK -> onSetMicMode(VoiceMicMode.PUSH_TO_TALK, true)
                else -> Unit
            }
        } else {
            onMicPermissionDenied()
        }
    }

    fun hasRecordAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

    val speakers = remember(groupVoice.participants) {
        groupVoice.participants.values
            .filter { it.role == VoiceRole.SPEAKER }
            .sortedWith(compareByDescending<VoiceParticipant> { it.isSpeaking }.thenBy { it.alias })
    }
    val listeners = remember(groupVoice.participants) {
        groupVoice.participants.values
            .filter { it.role == VoiceRole.LISTENER }
            .sortedBy { it.alias }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
                .testTag("group_voice_stage_sheet")
        ) {
            // --- Header ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.voice_stage_title),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = EditorialSerifFamily,
                            fontSize = 28.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.voice_stage_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(10.dp))
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "${speakers.size}/$MAX_GROUP_VOICE_SPEAKERS LIVE",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // --- Audio Output Route & Deafen Controls ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val routes = availableRoutes.ifEmpty { listOf(VoiceAudioRoute.SPEAKER) }
                routes.forEach { route ->
                    val selected = !groupVoice.isDeafened && groupVoice.audioRoute == route
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (groupVoice.isDeafened) onToggleDeafen()
                            onSelectAudioRoute(route)
                        },
                        label = { Text(route.label) },
                        leadingIcon = {
                            Icon(
                                imageVector = when (route) {
                                    VoiceAudioRoute.EARPIECE -> Icons.Outlined.PhoneInTalk
                                    VoiceAudioRoute.HEADSET -> Icons.Outlined.Headphones
                                    VoiceAudioRoute.SPEAKER -> Icons.AutoMirrored.Rounded.VolumeUp
                                },
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("voice_route_chip_${route.name.lowercase()}")
                    )
                }

                FilterChip(
                    selected = groupVoice.isDeafened,
                    onClick = onToggleDeafen,
                    label = { Text(if (groupVoice.isDeafened) "Deafened" else "Deafen") },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.HearingDisabled,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("voice_sheet_deafen_button")
                )
            }

            Spacer(Modifier.height(18.dp))

            // --- Active Speakers Stage (Up to 6) ---
            Text(
                text = "${stringResource(R.string.voice_speakers_header)} (${speakers.size}/$MAX_GROUP_VOICE_SPEAKERS)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))

            if (speakers.isEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.RecordVoiceOver,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = "Stage is quiet right now. Switch to Open Mic or Hold to Speak whenever you're ready.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    speakers.forEach { sp ->
                        val isMe = sp.anonId == myAnonId
                        val isPeerHost = sp.anonId == room.hostId
                        val isLocallyMuted = sp.anonId in groupVoice.locallyMutedPeers
                        val peerVol = groupVoice.localPeerVolumes[sp.anonId] ?: 1.0f

                        SpeakerStageCard(
                            participant = sp,
                            isMe = isMe,
                            isPeerHost = isPeerHost,
                            canHostModerate = isMeHost && !isMe,
                            isLocallyMuted = isLocallyMuted,
                            localVolume = peerVol,
                            isDarkTheme = isDarkTheme,
                            onToggleLocalMute = { onTogglePeerLocalMute(sp.anonId) },
                            onLocalVolumeChange = { v -> onSetPeerLocalVolume(sp.anonId, v) },
                            onHostMuteMic = { onHostModerateSpeaker(sp.anonId, VoiceModAction.MUTE_MIC) },
                            onHostDemote = { onHostModerateSpeaker(sp.anonId, VoiceModAction.DEMOTE_LISTENER) }
                        )
                    }
                }
            }

            // --- Listeners Section (Unlimited up to 12) ---
            if (listeners.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Text(
                    text = "${stringResource(R.string.voice_listeners_header)} (${listeners.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    listeners.forEach { lst ->
                        val hue = memberHueColor(lst.colorIndex, isDarkTheme)
                        val isMe = lst.anonId == myAnonId
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(hue)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isMe) "${lst.alias} (You)" else lst.alias,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(16.dp))

            // --- Speaking Mode Selector ---
            Text(
                text = stringResource(R.string.voice_mode_header),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VoiceMicMode.entries.forEach { mode ->
                    val selected = groupVoice.inVoice && groupVoice.myMicMode == mode
                    FilterChip(
                        selected = selected,
                        onClick = {
                            if (mode == VoiceMicMode.MUTED) {
                                onSetMicMode(VoiceMicMode.MUTED, true)
                            } else if (hasRecordAudioPermission()) {
                                onSetMicMode(mode, true)
                            } else {
                                pendingMicAction = mode
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        label = {
                            Text(
                                text = mode.label,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("voice_mode_${mode.name.lowercase()}")
                    )
                }
            }

            // Large Tactile Hold-to-Speak Bar inside Sheet
            if (groupVoice.inVoice) {
                Spacer(Modifier.height(10.dp))
                val isPttActive = groupVoice.isPttPressed
                val barBg by animateColorAsState(
                    targetValue = if (isPttActive)
                        MaterialTheme.colorScheme.secondary
                    else
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                    label = "sheet_ptt_bg"
                )
                val barFg by animateColorAsState(
                    targetValue = if (isPttActive)
                        MaterialTheme.colorScheme.onSecondary
                    else
                        MaterialTheme.colorScheme.onSurface,
                    label = "sheet_ptt_fg"
                )

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(barBg)
                        .border(
                            width = 1.dp,
                            color = if (isPttActive)
                                MaterialTheme.colorScheme.secondary
                            else
                                MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(12.dp)
                        )
                        .semantics {
                            role = Role.Button
                            contentDescription = "Hold to speak push to talk"
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                if (hasRecordAudioPermission()) {
                                    onSetPttPressed(true, true)
                                    try {
                                        waitForUpOrCancellation()
                                    } finally {
                                        onSetPttPressed(false, true)
                                    }
                                } else {
                                    waitForUpOrCancellation()
                                    pendingMicAction = VoiceMicMode.PUSH_TO_TALK
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                        .testTag("voice_sheet_ptt_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = barFg,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isPttActive)
                                stringResource(R.string.voice_releasing_active)
                            else
                                stringResource(R.string.voice_hold_to_speak),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = barFg
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // --- Anonymous Client-Side Voice Pitch Disguise Filter ---
            Text(
                text = stringResource(R.string.voice_disguise_header),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VoicePitchPreset.entries.forEach { preset ->
                    val selected = groupVoice.myPitchPreset == preset
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectPitchPreset(preset) },
                        label = {
                            Text(
                                text = preset.shortLabel,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("voice_pitch_${preset.name.lowercase()}")
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // --- Clean Mic DSP Toggle ---
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onToggleCleanAudio)
                    .testTag("voice_clean_mic_toggle")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.voice_dsp_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.voice_dsp_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = groupVoice.cleanAudioEnabled,
                        onCheckedChange = { onToggleCleanAudio() }
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // --- Primary Join / Leave Voice CTA ---
            if (!groupVoice.inVoice) {
                Button(
                    onClick = onJoinVoice,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("voice_sheet_join_leave_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Headphones,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.voice_join_listen_cta),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            } else {
                OutlinedButton(
                    onClick = onLeaveVoice,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("voice_sheet_join_leave_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CallEnd,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.voice_leave_action),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeakerStageCard(
    participant: VoiceParticipant,
    isMe: Boolean,
    isPeerHost: Boolean,
    canHostModerate: Boolean,
    isLocallyMuted: Boolean,
    localVolume: Float,
    isDarkTheme: Boolean,
    onToggleLocalMute: () -> Unit,
    onLocalVolumeChange: (Float) -> Unit,
    onHostMuteMic: () -> Unit,
    onHostDemote: () -> Unit,
) {
    val hue = memberHueColor(participant.colorIndex, isDarkTheme)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (participant.isSpeaking) hue.copy(alpha = 0.75f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_speaker_card_${participant.anonId}")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VoiceAvatarOrb(
                    participant = participant,
                    isDarkTheme = isDarkTheme,
                    orbSize = 40.dp
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (isMe) "${participant.alias} (You)" else participant.alias,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = hue,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isPeerHost) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(5.dp)
                            ) {
                                Text(
                                    text = "HOST",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (participant.pitchPreset != VoicePitchPreset.NATURAL) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(5.dp)
                            ) {
                                Text(
                                    text = "DISGUISE",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    val subStatus = when {
                        isLocallyMuted -> "Muted for you"
                        participant.isSpeaking -> "Speaking live"
                        participant.mutedByHost -> "Muted by host"
                        participant.micMode == VoiceMicMode.PUSH_TO_TALK -> "Push-to-Talk ready"
                        participant.micMode == VoiceMicMode.OPEN_MIC -> "Open Mic"
                        else -> "Mic muted"
                    }
                    Text(
                        text = subStatus,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (participant.isSpeaking && !isLocallyMuted)
                            MaterialTheme.colorScheme.secondary
                        else
                            MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (!isMe) {
                    IconButton(
                        onClick = onToggleLocalMute,
                        modifier = Modifier.testTag("voice_peer_mute_${participant.anonId}")
                    ) {
                        Icon(
                            imageVector = if (isLocallyMuted)
                                Icons.AutoMirrored.Rounded.VolumeOff
                            else
                                Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = if (isLocallyMuted)
                                "Unmute ${participant.alias} locally"
                            else
                                "Mute ${participant.alias} locally",
                            tint = if (isLocallyMuted)
                                MaterialTheme.colorScheme.error
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Per-Peer Local Volume Slider (0% - 150%) for Remote Speakers
            if (!isMe) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${(if (isLocallyMuted) 0 else (localVolume * 100f).roundToInt())}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(42.dp)
                    )
                    Slider(
                        value = if (isLocallyMuted) 0f else localVolume,
                        onValueChange = onLocalVolumeChange,
                        valueRange = 0f..1.5f,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("voice_peer_volume_${participant.anonId}")
                    )
                }
            }

            // Host Moderation Actions (Mute Mic / Move to Listener)
            if (canHostModerate) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(
                        onClick = onHostMuteMic,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("voice_host_mute_${participant.anonId}")
                    ) {
                        Text(
                            text = stringResource(R.string.voice_host_mute_mic),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = onHostDemote,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("voice_host_demote_${participant.anonId}")
                    ) {
                        Text(
                            text = stringResource(R.string.voice_host_to_listener),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}
