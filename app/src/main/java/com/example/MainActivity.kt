package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CompassCalibration
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.CompassCalibration
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ChatTopic
import com.example.data.PreferencesStore
import com.example.data.vault.ChatVaultRepository
import com.example.data.vault.TalkStrangesDatabase
import com.example.ui.screens.AmbientSoundscapeSheet
import com.example.ui.screens.BlindCardComposerSheet
import com.example.ui.screens.ChatEndedScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.CreateGroupSheet
import com.example.ui.screens.GroupMembersSheet
import com.example.ui.screens.GroupVoiceStageSheet
import com.example.ui.screens.GroupsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IcebreakerAndGamesSheet
import com.example.ui.screens.NapkinSketchpadSheet
import com.example.ui.screens.ReconnectScreen
import com.example.ui.screens.ReportAndBlockDialog
import com.example.ui.screens.SearchingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SharedMusicDeckSheet
import com.example.ui.screens.TrustCapsuleSheet
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.TwoStrangersTheme
import com.example.viewmodel.AppDestination
import com.example.viewmodel.StrangersViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val deepLinkGroupCode = intent?.data?.getQueryParameter("group").orEmpty()
        setContent {
            TalkStrangesApp(initialGroupCode = deepLinkGroupCode)
        }
    }
}

@Composable
private fun TalkStrangesApp(initialGroupCode: String = "") {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var prefillReconnectCode by remember { mutableStateOf("") }
    var handledDeepLinkGroup by remember { mutableStateOf(false) }

    val vm: StrangersViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val database = TalkStrangesDatabase.getInstance(app)
                StrangersViewModel(
                    appContext = app,
                    prefsStore = PreferencesStore(app),
                    vaultRepository = ChatVaultRepository(database.chatVaultDao())
                )
            }
        }
    )

    val state by vm.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, vm) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> vm.onAppForegroundChanged(true)
                Lifecycle.Event.ON_STOP -> vm.onAppForegroundChanged(false)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    LaunchedEffect(initialGroupCode, state.relayConnected) {
        if (!handledDeepLinkGroup && initialGroupCode.isNotBlank() && state.relayConnected) {
            handledDeepLinkGroup = true
            vm.openGroupsTab()
            vm.joinGroupByCode(initialGroupCode)
        }
    }

    val showBottomBar = when (state.destination) {
        AppDestination.HOME,
        AppDestination.GROUPS,
        AppDestination.RECONNECT,
        AppDestination.SETTINGS -> true
        AppDestination.VAULT -> state.selectedVaultRoomId == null
        AppDestination.SEARCHING,
        AppDestination.CHAT,
        AppDestination.CHAT_ENDED -> false
    }

    TwoStrangersTheme(darkTheme = state.darkMode) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )
            },
            bottomBar = {
                if (showBottomBar) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.background,
                            tonalElevation = 0.dp
                        ) {
                            val itemColors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            NavigationBarItem(
                                selected = state.destination == AppDestination.HOME,
                                onClick = vm::navigateHome,
                                icon = {
                                    Icon(
                                        imageVector = if (state.destination == AppDestination.HOME) Icons.Rounded.ChatBubble else Icons.Outlined.ChatBubbleOutline,
                                        contentDescription = "Talk",
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                label = { Text("Talk", style = MaterialTheme.typography.labelSmall) },
                                colors = itemColors,
                                modifier = Modifier.testTag("nav_talk")
                            )

                            NavigationBarItem(
                                selected = state.destination == AppDestination.GROUPS,
                                onClick = vm::openGroupsTab,
                                icon = {
                                    Icon(
                                        imageVector = if (state.destination == AppDestination.GROUPS) Icons.Rounded.Groups else Icons.Outlined.Groups,
                                        contentDescription = "Groups",
                                        modifier = Modifier.size(21.dp)
                                    )
                                },
                                label = { Text("Groups", style = MaterialTheme.typography.labelSmall) },
                                colors = itemColors,
                                modifier = Modifier.testTag("nav_groups")
                            )

                            NavigationBarItem(
                                selected = state.destination == AppDestination.RECONNECT,
                                onClick = {
                                    prefillReconnectCode = ""
                                    vm.openReconnect()
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (state.destination == AppDestination.RECONNECT) Icons.Rounded.CompassCalibration else Icons.Outlined.CompassCalibration,
                                        contentDescription = "Find",
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                label = { Text("Find", style = MaterialTheme.typography.labelSmall) },
                                colors = itemColors,
                                modifier = Modifier.testTag("lost_someone_card")
                            )

                            NavigationBarItem(
                                selected = state.destination == AppDestination.VAULT,
                                onClick = { vm.openVault() },
                                icon = {
                                    Icon(
                                        imageVector = if (state.destination == AppDestination.VAULT) Icons.Rounded.Bookmark else Icons.Outlined.BookmarkBorder,
                                        contentDescription = "Saved chats",
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                label = {
                                    val count = state.savedChats.size
                                    Text(
                                        text = if (count > 0) "Saved ($count)" else "Saved",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = itemColors,
                                modifier = Modifier.testTag("home_vault_card")
                            )

                            NavigationBarItem(
                                selected = state.destination == AppDestination.SETTINGS,
                                onClick = vm::openSettings,
                                icon = {
                                    Icon(
                                        imageVector = if (state.destination == AppDestination.SETTINGS) Icons.Rounded.Tune else Icons.Outlined.Tune,
                                        contentDescription = "Preferences",
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                label = { Text("Prefs", style = MaterialTheme.typography.labelSmall) },
                                colors = itemColors,
                                modifier = Modifier.testTag("home_settings_button")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                AnimatedContent(
                    targetState = state.destination,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "app_destination"
                ) { destination ->
                    when (destination) {
                        AppDestination.HOME -> HomeScreen(
                            state = state,
                            onToggleTheme = vm::toggleTheme,
                            onOpenSettings = vm::openSettings,
                            onOpenVault = { vm.openVault() },
                            onOpenReconnect = {
                                prefillReconnectCode = ""
                                vm.openReconnect()
                            },
                            onOpenIcebreakersPreview = vm::openIcebreakerSheet,
                            onSelectRegion = vm::selectRegion,
                            onSelectLanguage = vm::selectLanguage,
                            onSelectTopic = vm::selectTopic,
                            onStartChat = vm::startSearch,
                            onDismissError = vm::clearError
                        )

                        AppDestination.GROUPS -> GroupsScreen(
                            state = state,
                            onBackHome = vm::navigateHome,
                            onToggleTheme = vm::toggleTheme,
                            onUpdateNickname = vm::updateNickname,
                            onResetNickname = vm::clearNickname,
                            onQuickJoin = vm::quickJoinGroup,
                            onOpenCreateGroup = vm::openCreateGroupSheet,
                            onJoinPublicGroup = vm::joinPublicGroup,
                            onJoinByCode = vm::joinGroupByCode,
                            onCancelJoining = vm::cancelGroupJoin,
                            onReturnToActiveGroup = {
                                state.activeRoom?.reconnectCode?.let { vm.joinGroupByCode(it) }
                            },
                            onDismissError = vm::clearError
                        )

                        AppDestination.SEARCHING -> SearchingScreen(
                            state = state,
                            onCancel = vm::cancelSearch
                        )

                        AppDestination.CHAT -> ChatScreen(
                            state = state,
                            currentUserId = state.myAnonId,
                            onDraftChange = vm::onDraftChanged,
                            onSend = { vm.sendMessage() },
                            onSendReaction = vm::sendReaction,
                            onReplyToMessage = vm::startReplyTo,
                            onCancelReply = vm::cancelReply,
                            onToggleSound = vm::toggleSoundEnabled,
                            onOpenIcebreakers = vm::openIcebreakerSheet,
                            onAnswerBlindCard = { cardId -> vm.openBlindCardComposer(cardId) },
                            onUnlockCapsule = { capId -> vm.openTrustCapsuleSheet(capId) },
                            onToggleAmbientMute = vm::toggleLocalAmbientMute,
                            onJoinSharedMusic = vm::joinSharedListening,
                            onToggleMusicPlayPause = vm::toggleSharedMusicPlayPause,
                            onToggleMusicLocalMute = vm::toggleLocalMusicMute,
                            onToggleMusicExpand = vm::toggleMusicVideoExpanded,
                            onOpenMusicDeck = vm::openMusicDeckSheet,
                            onStopSharedMusic = vm::stopSharedMusic,
                            onCueSharedTrack = vm::cueSharedTrack,
                            onYouTubeUserStateChange = vm::onYouTubeUserStateChange,
                            onYouTubeEmbedError = vm::onYouTubeEmbedError,
                            onYouTubeMetaResolved = vm::onYouTubeMetaResolved,
                            onRetryPlayableYouTube = vm::retryPlayableYouTubeVersion,
                            onCopiedFeedback = {
                                scope.launch { snackbarHostState.showSnackbar("Copied to clipboard") }
                            },
                            onNextGamePrompt = vm::nextGamePrompt,
                            onCloseGame = vm::closeMiniGame,
                            onOpenReport = vm::openReportDialog,
                            onOpenGroupMembers = vm::openGroupMembersSheet,
                            onSelectMention = vm::insertMentionIntoDraft,
                            onJoinGroupVoice = vm::joinGroupVoice,
                            onLeaveGroupVoice = vm::leaveGroupVoice,
                            onOpenVoiceStage = vm::openVoiceStageSheet,
                            onSetVoiceMicMode = vm::setVoiceMicMode,
                            onVoiceMicPermissionDenied = vm::onVoiceMicPermissionDenied,
                            onSetVoicePttPressed = vm::setVoicePttPressed,
                            onCycleVoiceAudioRoute = vm::cycleVoiceAudioRoute,
                            onToggleVoiceDeafen = vm::toggleVoiceDeafen,
                            onLeaveChat = { vm.leaveOrNext(findNextImmediately = false) },
                            onNextStranger = { vm.leaveOrNext(findNextImmediately = true) }
                        )

                        AppDestination.CHAT_ENDED -> ChatEndedScreen(
                            summary = state.endedSummary,
                            onFindNext = {
                                if (state.endedSummary?.isGroup == true) {
                                    vm.openGroupsTab()
                                    vm.quickJoinGroup()
                                } else {
                                    vm.startSearch()
                                }
                            },
                            onOpenSavedChat = { roomId -> vm.openVault(roomId) },
                            onReconnectWithCode = { code ->
                                prefillReconnectCode = code
                                vm.openReconnect()
                            },
                            onRejoinGroupWithCode = vm::joinGroupByCode,
                            onBackHome = {
                                if (state.endedSummary?.isGroup == true) {
                                    vm.openGroupsTab()
                                } else {
                                    vm.navigateHome()
                                }
                            },
                            onReport = vm::openReportDialog,
                            onCopiedFeedback = {
                                scope.launch { snackbarHostState.showSnackbar("Code copied") }
                            }
                        )

                        AppDestination.RECONNECT -> ReconnectScreen(
                            state = state,
                            initialCode = prefillReconnectCode,
                            onBack = vm::navigateHome,
                            onStartReconnectMatch = vm::startReconnectMatch
                        )

                        AppDestination.VAULT -> VaultScreen(
                            state = state,
                            onBack = vm::navigateHome,
                            onSelectSession = vm::selectVaultSession,
                            onDeleteSession = vm::deleteVaultSession,
                            onShredAll = vm::shredAllVaultSessions,
                            onReconnectWithCode = { code ->
                                prefillReconnectCode = code
                                vm.openReconnect()
                            },
                            onRejoinGroupWithCode = vm::joinGroupByCode,
                            onCopiedFeedback = {
                                scope.launch { snackbarHostState.showSnackbar("Copied to clipboard") }
                            }
                        )

                        AppDestination.SETTINGS -> SettingsScreen(
                            state = state,
                            onBack = vm::navigateHome,
                            onToggleTheme = vm::toggleTheme,
                            onToggleSound = vm::toggleSoundEnabled,
                            onSelectWallpaper = vm::selectWallpaper,
                            onOpenVault = { vm.openVault() },
                            onShredVault = vm::shredAllVaultSessions,
                            onRotateIdentity = vm::resetAnonymousIdentity,
                            onClearBlocked = vm::clearBlockedUsers,
                            onClearRecentCodes = vm::clearRecentCodes
                        )
                    }
                }
            }
        }

        if (state.showIcebreakerSheet) {
            IcebreakerAndGamesSheet(
                inLiveChat = state.destination == AppDestination.CHAT,
                isGroupChat = state.activeRoom?.isGroup == true,
                peerSketchOpen = state.peerSketchOpen,
                activeAmbientSound = state.activeAmbientSound,
                activeSharedTrackTitle = state.sharedMusic.activeTrack?.title,
                onDismiss = vm::closeIcebreakerSheet,
                onSendIcebreaker = {
                    vm.closeIcebreakerSheet()
                    if (state.destination == AppDestination.CHAT) {
                        vm.sendIcebreaker(it)
                    } else {
                        vm.startSearch()
                    }
                },
                onStartMiniGame = { game ->
                    vm.closeIcebreakerSheet()
                    if (state.destination == AppDestination.CHAT) {
                        vm.startMiniGame(game)
                    } else {
                        vm.selectTopic(ChatTopic.GAMES)
                        vm.startSearch()
                    }
                },
                onOpenMusicDeck = vm::openMusicDeckSheet,
                onOpenBlindCard = { vm.openBlindCardComposer(null) },
                onOpenSketchpad = vm::openSketchpadSheet,
                onOpenAmbient = vm::openAmbientSheet,
                onOpenTrustCapsule = { vm.openTrustCapsuleSheet(null) }
            )
        }

        if (state.showCreateGroupSheet) {
            CreateGroupSheet(
                initialTopic = state.topic,
                onDismiss = vm::closeCreateGroupSheet,
                onCreateGroup = vm::createGroupRoom
            )
        }

        val activeGroupRoom = state.activeRoom?.takeIf { it.isGroup }
        if (state.showGroupMembersSheet && activeGroupRoom != null) {
            GroupMembersSheet(
                room = activeGroupRoom,
                members = state.groupMembers,
                myAnonId = state.myAnonId,
                mutedIds = state.groupMutedIds,
                voteKicks = state.groupVoteKicks,
                voteThreshold = vm.voteKickThreshold(state.groupMembers.size),
                isDarkTheme = state.darkMode,
                onDismiss = vm::closeGroupMembersSheet,
                onCopiedFeedback = {
                    scope.launch { snackbarHostState.showSnackbar("Circle code copied") }
                },
                onMentionMember = vm::insertMentionIntoDraft,
                onToggleMuteMember = vm::toggleMuteGroupMember,
                onHostKickMember = vm::hostKickGroupMember,
                onVoteKickMember = vm::voteKickGroupMember,
                onReportMember = vm::openReportForGroupMember
            )
        }

        if (state.groupVoice.showStageSheet && activeGroupRoom != null) {
            GroupVoiceStageSheet(
                room = activeGroupRoom,
                groupVoice = state.groupVoice,
                myAnonId = state.myAnonId,
                isDarkTheme = state.darkMode,
                availableRoutes = vm.availableVoiceRoutes(),
                onDismiss = vm::closeVoiceStageSheet,
                onJoinVoice = vm::joinGroupVoice,
                onLeaveVoice = vm::leaveGroupVoice,
                onSetMicMode = vm::setVoiceMicMode,
                onMicPermissionDenied = vm::onVoiceMicPermissionDenied,
                onSetPttPressed = vm::setVoicePttPressed,
                onSelectPitchPreset = vm::setVoicePitchPreset,
                onToggleCleanAudio = vm::toggleVoiceCleanAudio,
                onSelectAudioRoute = vm::selectVoiceAudioRoute,
                onToggleDeafen = vm::toggleVoiceDeafen,
                onTogglePeerLocalMute = vm::togglePeerLocalVoiceMute,
                onSetPeerLocalVolume = vm::setPeerLocalVoiceVolume,
                onHostModerateSpeaker = vm::hostModerateVoiceSpeaker
            )
        }

        if (state.showMusicDeckSheet) {
            SharedMusicDeckSheet(
                musicState = state.sharedMusic,
                youtubeSearchResults = state.youtubeSearchResults,
                radioResults = state.radioSearchResults,
                songPreviewResults = state.songPreviewResults,
                isLoadingMusicSearch = state.isMusicSearching,
                musicSearchError = state.musicSearchError,
                onDismiss = vm::closeMusicDeckSheet,
                onSearchOrCueYouTube = vm::searchOrCueYouTube,
                onCueTrack = vm::cueSharedTrack,
                onSearchRadio = vm::searchRadioStations,
                onSearchSongPreviews = vm::searchSongPreviews,
                onStopMusic = vm::stopSharedMusic
            )
        }

        if (state.showBlindCardSheet) {
            val responding = state.respondingBlindCardId?.let { id ->
                state.blindCards.firstOrNull { it.cardId == id }
            }
            BlindCardComposerSheet(
                respondingSession = responding,
                onDismiss = vm::closeBlindCardSheet,
                onSubmit = vm::submitBlindCardAnswer
            )
        }

        if (state.showTrustCapsuleSheet) {
            val unlocking = state.unlockingCapsuleId?.let { id ->
                state.trustCapsules.firstOrNull { it.capsuleId == id }
            }
            TrustCapsuleSheet(
                unlockingSession = unlocking,
                onDismiss = vm::closeTrustCapsuleSheet,
                onSubmit = vm::submitTrustCapsule
            )
        }

        if (state.showSketchpadSheet) {
            NapkinSketchpadSheet(
                strokes = state.sketchStrokes,
                peerSketchOpen = state.peerSketchOpen,
                peerCursor = state.peerSketchCursor,
                isDarkTheme = state.darkMode,
                myAnonId = state.myAnonId,
                onDismiss = vm::closeSketchpadSheet,
                onEmitStroke = vm::emitLocalSketchStroke,
                onClear = vm::clearSketchpad,
                onPinToChat = vm::pinSketchToChat
            )
        }

        if (state.showAmbientSheet) {
            AmbientSoundscapeSheet(
                activeSound = state.activeAmbientSound,
                isLocallyMuted = state.isAmbientMutedLocally,
                onDismiss = vm::closeAmbientSheet,
                onSelectSound = vm::selectAmbientSound,
                onToggleMute = vm::toggleLocalAmbientMute
            )
        }

        if (state.showReportDialog) {
            ReportAndBlockDialog(
                targetAlias = state.reportTargetOverride?.alias,
                isGroupChat = state.activeRoom?.isGroup == true || state.endedSummary?.isGroup == true,
                onDismiss = vm::closeReportDialog,
                onSubmit = vm::submitReport
            )
        }
    }
}
