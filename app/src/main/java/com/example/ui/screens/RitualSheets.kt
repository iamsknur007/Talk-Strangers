package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AmbientSound
import com.example.data.BlindCardSession
import com.example.data.CodeGenerator
import com.example.data.PeerSketchCursor
import com.example.data.SketchColor
import com.example.data.SketchStroke
import com.example.data.SketchWidth
import com.example.data.StrangersContent
import com.example.data.TrustCapsuleSession
import com.example.ui.theme.EditorialSerifFamily
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlindCardComposerSheet(
    respondingSession: BlindCardSession?,
    onDismiss: () -> Unit,
    onSubmit: (prompt: String, answer: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val prompts = remember { StrangersContent.blindCardPrompts }
    var promptIdx by remember { mutableIntStateOf(0) }
    var promptText by remember(respondingSession?.cardId) {
        mutableStateOf(respondingSession?.prompt ?: prompts.first())
    }
    var answerText by remember(respondingSession?.cardId) { mutableStateOf("") }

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
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (respondingSession == null) "Blind Simultaneous Card" else "Reveal Blind Card",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = EditorialSerifFamily,
                        fontSize = 26.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "Both of you answer in secret. Neither side can read the other's answer until both submit.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))

            if (respondingSession == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "QUESTION",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(
                        onClick = {
                            promptIdx = (promptIdx + 1) % prompts.size
                            promptText = prompts[promptIdx]
                        },
                        modifier = Modifier.testTag("blind_card_shuffle_prompt")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Shuffle prompt", style = MaterialTheme.typography.labelSmall)
                    }
                }

                OutlinedTextField(
                    value = promptText,
                    onValueChange = { promptText = it.take(240) },
                    maxLines = 3,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("blind_card_prompt_input")
                )
            } else {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = respondingSession.prompt,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "YOUR SECRET ANSWER",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))

            OutlinedTextField(
                value = answerText,
                onValueChange = { answerText = it.take(500) },
                placeholder = { Text("Write honestly — stays sealed until both submit…") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("blind_card_answer_input")
            )

            Spacer(Modifier.height(18.dp))

            val canSubmit = promptText.isNotBlank() && answerText.isNotBlank()
            Button(
                onClick = { onSubmit(promptText, answerText) },
                enabled = canSubmit,
                shape = RoundedCornerShape(11.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("blind_card_submit_button")
            ) {
                Text(
                    text = if (respondingSession == null) "Seal & send blind card" else "Seal & reveal both answers",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrustCapsuleSheet(
    unlockingSession: TrustCapsuleSession?,
    onDismiss: () -> Unit,
    onSubmit: (label: String, note: String) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val presets = remember { StrangersContent.capsuleLabelPresets }
    var labelText by remember(unlockingSession?.capsuleId) {
        mutableStateOf(unlockingSession?.label ?: presets.first())
    }
    var noteText by remember(unlockingSession?.capsuleId) { mutableStateOf("") }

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
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (unlockingSession == null) "Mutual Trust Capsule" else "Unlock Trust Capsule",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = EditorialSerifFamily,
                        fontSize = 26.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = if (unlockingSession == null)
                    "Seal a song, social handle, or parting note. Your decryption key stays on your device until both of you choose to unlock."
                else
                    "Unlock \"${unlockingSession.label}\" together. You can include a reciprocal keepsake or leave it blank.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))

            if (unlockingSession == null) {
                Text(
                    text = "CAPSULE LABEL",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    presets.forEach { preset ->
                        val selected = labelText.equals(preset, ignoreCase = true)
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { labelText = preset }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            ) {
                                Text(
                                    text = preset.substringBefore(" "),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it.take(80) },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("capsule_label_input")
                )

                Spacer(Modifier.height(14.dp))
            }

            Text(
                text = if (unlockingSession == null) "SEALED KEEPSAKE NOTE" else "RECIPROCAL KEEPSAKE (OPTIONAL)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it.take(500) },
                placeholder = {
                    Text(
                        if (unlockingSession == null)
                            "e.g. Listen to 'Tomake Chai' tonight — or @handle"
                        else
                            "Add your handle, song, or parting note (optional)…"
                    )
                },
                minLines = 3,
                maxLines = 4,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("capsule_note_input")
            )

            Spacer(Modifier.height(18.dp))

            val canSubmit = unlockingSession != null || noteText.isNotBlank()
            Button(
                onClick = { onSubmit(labelText, noteText) },
                enabled = canSubmit,
                shape = RoundedCornerShape(11.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.onBackground,
                    contentColor = MaterialTheme.colorScheme.background
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("capsule_submit_button")
            ) {
                Text(
                    text = if (unlockingSession == null) "Seal & drop capsule" else "Confirm mutual unlock",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NapkinSketchpadSheet(
    strokes: List<SketchStroke>,
    peerSketchOpen: Boolean,
    peerCursor: PeerSketchCursor?,
    isDarkTheme: Boolean,
    myAnonId: String,
    onDismiss: () -> Unit,
    onEmitStroke: (SketchStroke, Boolean) -> Unit,
    onClear: () -> Unit,
    onPinToChat: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedColor by remember { mutableStateOf(SketchColor.INK) }
    var selectedWidth by remember { mutableStateOf(SketchWidth.FINE) }
    var activeStrokeId by remember { mutableStateOf<String?>(null) }
    val activePoints = remember { mutableStateListOf<Int>() }
    var lastBroadcastMs by remember { mutableLongStateOf(0L) }

    val paper = napkinPaperColor(isDarkTheme)
    val rule = napkinRuleColor(isDarkTheme)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live Napkin Sketchpad",
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = EditorialSerifFamily,
                            fontSize = 25.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (peerSketchOpen) MaterialTheme.colorScheme.secondary
                                    else MaterialTheme.colorScheme.outline
                                )
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (peerCursor != null)
                                "Stranger is sketching live…"
                            else if (peerSketchOpen)
                                "Stranger has the napkin open"
                            else
                                "Strokes sync live as you draw",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close sketchpad",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // 4:3 Responsive Paper Canvas
            Surface(
                color = paper,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .testTag("live_napkin_canvas")
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(selectedColor, selectedWidth) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    if (size.width <= 0 || size.height <= 0) return@detectDragGestures
                                    val sid = CodeGenerator.strokeId()
                                    activeStrokeId = sid
                                    activePoints.clear()
                                    val nx = ((offset.x / size.width) * 1000f).toInt().coerceIn(0, 1000)
                                    val ny = ((offset.y / size.height) * 1000f).toInt().coerceIn(0, 1000)
                                    activePoints.add(nx)
                                    activePoints.add(ny)
                                    lastBroadcastMs = System.currentTimeMillis()
                                    onEmitStroke(
                                        SketchStroke(
                                            id = sid,
                                            authorId = myAnonId,
                                            color = selectedColor,
                                            width = selectedWidth,
                                            points = activePoints.toList()
                                        ),
                                        false
                                    )
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val sid = activeStrokeId ?: return@detectDragGestures
                                    if (size.width <= 0 || size.height <= 0) return@detectDragGestures
                                    val nx = ((change.position.x / size.width) * 1000f).toInt().coerceIn(0, 1000)
                                    val ny = ((change.position.y / size.height) * 1000f).toInt().coerceIn(0, 1000)
                                    val count = activePoints.size
                                    val shouldAppend = if (count >= 2 && count < 480) {
                                        val lx = activePoints[count - 2]
                                        val ly = activePoints[count - 1]
                                        (abs(nx - lx) + abs(ny - ly)) >= 6
                                    } else count < 2
                                    if (shouldAppend) {
                                        activePoints.add(nx)
                                        activePoints.add(ny)
                                        val now = System.currentTimeMillis()
                                        if (now - lastBroadcastMs >= 85L) {
                                            lastBroadcastMs = now
                                            onEmitStroke(
                                                SketchStroke(
                                                    id = sid,
                                                    authorId = myAnonId,
                                                    color = selectedColor,
                                                    width = selectedWidth,
                                                    points = activePoints.toList()
                                                ),
                                                false
                                            )
                                        }
                                    }
                                },
                                onDragEnd = {
                                    val sid = activeStrokeId
                                    if (sid != null && activePoints.size >= 2) {
                                        onEmitStroke(
                                            SketchStroke(
                                                id = sid,
                                                authorId = myAnonId,
                                                color = selectedColor,
                                                width = selectedWidth,
                                                points = activePoints.toList()
                                            ),
                                            true
                                        )
                                    }
                                    activeStrokeId = null
                                    activePoints.clear()
                                },
                                onDragCancel = {
                                    activeStrokeId = null
                                    activePoints.clear()
                                }
                            )
                        }
                ) {
                    val step = size.height / 5f
                    for (i in 1..4) {
                        val y = step * i
                        drawLine(
                            color = rule,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1f
                        )
                    }

                    val activeId = activeStrokeId
                    val renderList = if (activeId != null && activePoints.size >= 2) {
                        val live = SketchStroke(
                            id = activeId,
                            authorId = myAnonId,
                            color = selectedColor,
                            width = selectedWidth,
                            points = activePoints.toList()
                        )
                        strokes.filterNot { it.id == activeId } + live
                    } else {
                        strokes
                    }

                    drawNormalizedStrokes(strokes = renderList, isDarkTheme = isDarkTheme)

                    if (peerCursor != null) {
                        val cx = (peerCursor.x / 1000f) * size.width
                        val cy = (peerCursor.y / 1000f) * size.height
                        val cursorInk = sketchInkColor(peerCursor.color, isDarkTheme)
                        drawCircle(color = cursorInk.copy(alpha = 0.25f), radius = 12f, center = Offset(cx, cy))
                        drawCircle(color = cursorInk, radius = 4.5f, center = Offset(cx, cy))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Editorial Ink & Nib Controls (All >= 48.dp touch targets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SketchColor.entries.forEach { tone ->
                        val isSelected = selectedColor == tone
                        val swatchColor = sketchInkColor(tone, isDarkTheme)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { selectedColor = tone }
                                .testTag("sketch_color_${tone.name.lowercase()}")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(if (isSelected) 26.dp else 20.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape
                                    )
                            )
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SketchWidth.entries.forEach { nib ->
                        val isSelected = selectedWidth == nib
                        Surface(
                            color = if (isSelected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedWidth = nib }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Text(
                                    text = if (nib == SketchWidth.FINE) "Fine" else "Bold",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onClear,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("sketch_clear_button")
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.onBackground)
                }

                Button(
                    onClick = onPinToChat,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.onBackground,
                        contentColor = MaterialTheme.colorScheme.background
                    ),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("sketch_pin_button")
                ) {
                    Text("Pin to conversation", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AmbientSoundscapeSheet(
    activeSound: AmbientSound,
    isLocallyMuted: Boolean,
    onDismiss: () -> Unit,
    onSelectSound: (AmbientSound) -> Unit,
    onToggleMute: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val ordered = remember {
        listOf(AmbientSound.RAIN, AmbientSound.TRAIN, AmbientSound.VINYL, AmbientSound.NONE)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Synced Soundscapes",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = EditorialSerifFamily,
                        fontSize = 26.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "Synthesized live on both devices so you and your stranger share the same quiet late-night atmosphere.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(Modifier.height(16.dp))

            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    ordered.forEachIndexed { index, sound ->
                        val selected = sound == activeSound
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectSound(sound) }
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                                .testTag("ambient_option_${sound.name.lowercase()}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = sound.title,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = sound.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = if (selected) "LIVE" else "Tune",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                            )
                        }
                        if (index < ordered.lastIndex) {
                            HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }

            if (activeSound != AmbientSound.NONE) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(
                    onClick = onToggleMute,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("ambient_sheet_mute_toggle")
                ) {
                    Text(
                        text = if (isLocallyMuted) "Unmute on my phone" else "Mute on my phone only",
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
            }
        }
    }
}
