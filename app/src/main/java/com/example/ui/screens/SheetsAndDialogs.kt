package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Headphones
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.AmbientSound
import com.example.data.MiniGame
import com.example.data.ReportReason
import com.example.data.StrangersContent
import com.example.ui.theme.EditorialSerifFamily
import com.example.ui.theme.HindSiliguriFamily

private const val GAMES_MODE_KEY = "__GAMES__"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IcebreakerAndGamesSheet(
    inLiveChat: Boolean,
    isGroupChat: Boolean = false,
    peerSketchOpen: Boolean,
    activeAmbientSound: AmbientSound,
    activeSharedTrackTitle: String?,
    onDismiss: () -> Unit,
    onSendIcebreaker: (String) -> Unit,
    onStartMiniGame: (MiniGame) -> Unit,
    onOpenMusicDeck: () -> Unit,
    onOpenBlindCard: () -> Unit,
    onOpenSketchpad: () -> Unit,
    onOpenAmbient: () -> Unit,
    onOpenTrustCapsule: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val packNames = remember { StrangersContent.icebreakerPacks.keys.toList() }
    var selectedMode by remember { mutableStateOf(packNames.first()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 32.dp)
        ) {
            // --- Clean Bold Editorial Header ---
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (inLiveChat) "Together." else "Starters.",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = EditorialSerifFamily,
                        fontSize = 30.sp,
                        lineHeight = 34.sp
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close tray",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (inLiveChat) {
                Spacer(Modifier.height(12.dp))

                // --- Hero Co-Listening Banner (Clean, Seamless, Bold) ---
                val isMusicLive = !activeSharedTrackTitle.isNullOrBlank()
                Surface(
                    color = if (isMusicLive)
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    else
                        MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        1.dp,
                        if (isMusicLive)
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        else
                            MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onOpenMusicDeck)
                        .testTag("tray_open_music_deck")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 68.dp)
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isMusicLive)
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                                    else
                                        MaterialTheme.colorScheme.surfaceContainer
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Headphones,
                                contentDescription = null,
                                tint = if (isMusicLive)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }

                        Spacer(Modifier.width(14.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Listen together",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (isMusicLive) {
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.secondary)
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (isMusicLive)
                                    activeSharedTrackTitle.orEmpty()
                                else
                                    "YouTube · Live radio · Full songs",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isMusicLive)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Spacer(Modifier.width(10.dp))

                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = if (isMusicLive)
                                MaterialTheme.colorScheme.primary
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))

                // --- Minimal Bento Tiles (Group-safe rituals in Circles, full 2x2 in 1-on-1) ---
                val ambientLive = activeAmbientSound != AmbientSound.NONE
                if (isGroupChat) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RitualBentoTile(
                            icon = Icons.Outlined.Draw,
                            title = "Napkin",
                            meta = if (peerSketchOpen) "Circle drawing" else "Live sketch",
                            isLive = peerSketchOpen,
                            testTag = "tray_open_sketchpad",
                            onClick = onOpenSketchpad,
                            modifier = Modifier.weight(1f)
                        )
                        RitualBentoTile(
                            icon = Icons.Outlined.GraphicEq,
                            title = "Atmosphere",
                            meta = if (ambientLive) activeAmbientSound.shortLabel else "Rain & vinyl",
                            isLive = ambientLive,
                            testTag = "tray_open_ambient",
                            onClick = onOpenAmbient,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RitualBentoTile(
                            icon = Icons.Outlined.VisibilityOff,
                            title = "Blind Q&A",
                            meta = "Reveal together",
                            isLive = false,
                            testTag = "tray_open_blind_card",
                            onClick = onOpenBlindCard,
                            modifier = Modifier.weight(1f)
                        )
                        RitualBentoTile(
                            icon = Icons.Outlined.Draw,
                            title = "Napkin",
                            meta = if (peerSketchOpen) "Peer drawing" else "Live sketch",
                            isLive = peerSketchOpen,
                            testTag = "tray_open_sketchpad",
                            onClick = onOpenSketchpad,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RitualBentoTile(
                            icon = Icons.Outlined.GraphicEq,
                            title = "Atmosphere",
                            meta = if (ambientLive) activeAmbientSound.shortLabel else "Rain & vinyl",
                            isLive = ambientLive,
                            testTag = "tray_open_ambient",
                            onClick = onOpenAmbient,
                            modifier = Modifier.weight(1f)
                        )
                        RitualBentoTile(
                            icon = Icons.Outlined.Lock,
                            title = "Capsule",
                            meta = "Mutual unlock",
                            isLive = false,
                            testTag = "tray_open_capsule",
                            onClick = onOpenTrustCapsule,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(Modifier.height(26.dp))
            } else {
                Spacer(Modifier.height(10.dp))
            }

            // --- Single Unified Seamless Pill Strip (Replaces Double-Stacked Tabs) ---
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                packNames.forEachIndexed { idx, pack ->
                    ModeFilterPill(
                        label = pack,
                        selected = selectedMode == pack,
                        onClick = { selectedMode = pack },
                        modifier = if (idx == 0) Modifier.testTag("sheet_tab_icebreakers") else Modifier
                    )
                }
                ModeFilterPill(
                    label = "Games",
                    selected = selectedMode == GAMES_MODE_KEY,
                    leadingIcon = Icons.Outlined.Casino,
                    onClick = { selectedMode = GAMES_MODE_KEY },
                    modifier = Modifier.testTag("sheet_tab_games")
                )
            }

            Spacer(Modifier.height(16.dp))

            if (selectedMode != GAMES_MODE_KEY) {
                // --- Seamless Unboxed Prompt List (Generous Air, No Outer Cage, No Repeated "Send" Text) ---
                val prompts = StrangersContent.icebreakerPacks[selectedMode].orEmpty()
                Column(modifier = Modifier.fillMaxWidth()) {
                    prompts.forEachIndexed { index, prompt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSendIcebreaker(prompt) }
                                .padding(horizontal = 4.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontFamily = if (selectedMode == "Bangla")
                                        HindSiliguriFamily
                                    else
                                        MaterialTheme.typography.bodyLarge.fontFamily,
                                    lineHeight = 23.sp
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(14.dp))
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                contentDescription = "Send prompt",
                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        if (index < prompts.lastIndex) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            } else {
                // --- Bold 2-Column Mini-Games Grid ---
                val games = remember { MiniGame.entries.filter { it != MiniGame.NONE } }
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    games.chunked(2).forEach { rowGames ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowGames.forEach { game ->
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable { onStartMiniGame(game) }
                                        .testTag("start_game_${game.name.lowercase()}")
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 92.dp)
                                            .padding(16.dp),
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = game.title,
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = game.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            if (rowGames.size == 1) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RitualBentoTile(
    icon: ImageVector,
    title: String,
    meta: String,
    isLive: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isLive)
                MaterialTheme.colorScheme.secondary.copy(alpha = 0.5f)
            else
                MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .padding(horizontal = 15.dp, vertical = 13.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isLive)
                        MaterialTheme.colorScheme.secondary
                    else
                        MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(19.dp)
                )
                if (isLive) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isLive)
                        MaterialTheme.colorScheme.secondary
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ModeFilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
) {
    Surface(
        color = if (selected)
            MaterialTheme.colorScheme.onBackground
        else
            MaterialTheme.colorScheme.surface,
        shape = CircleShape,
        border = if (selected)
            null
        else
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .height(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (selected)
                        MaterialTheme.colorScheme.background
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = if (selected)
                    MaterialTheme.colorScheme.background
                else
                    MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ReportAndBlockDialog(
    targetAlias: String? = null,
    isGroupChat: Boolean = false,
    onDismiss: () -> Unit,
    onSubmit: (ReportReason, String, Boolean) -> Unit,
) {
    var selectedReason by remember { mutableStateOf(ReportReason.HARASSMENT) }
    var details by remember { mutableStateOf("") }
    var alsoBlock by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when {
                    !targetAlias.isNullOrBlank() -> "Report $targetAlias"
                    isGroupChat -> "Report circle"
                    else -> "Report stranger"
                },
                style = MaterialTheme.typography.headlineSmall
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                ReportReason.entries.forEach { reason ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { selectedReason = reason }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedReason == reason,
                            onClick = { selectedReason = reason }
                        )
                        Text(
                            text = reason.label,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(400) },
                    label = { Text("Note (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(4.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { alsoBlock = !alsoBlock },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = alsoBlock,
                        onCheckedChange = { alsoBlock = it }
                    )
                    Text(
                        text = when {
                            !targetAlias.isNullOrBlank() -> "Block $targetAlias on this device"
                            isGroupChat -> "Leave circle after reporting"
                            else -> "Block & move to next person"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(selectedReason, details, alsoBlock) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_report_button")
            ) {
                Text("Report")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
