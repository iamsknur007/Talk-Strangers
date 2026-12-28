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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.ChatTopic
import com.example.data.PreferencesStore
import com.example.data.vault.ChatVaultRepository
import com.example.data.vault.TalkStrangesDatabase
import com.example.ui.screens.ChatEndedScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IcebreakerAndGamesSheet
import com.example.ui.screens.ReconnectScreen
import com.example.ui.screens.ReportAndBlockDialog
import com.example.ui.screens.SearchingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.VaultScreen
import com.example.ui.theme.TwoStrangersTheme
import com.example.viewmodel.AppDestination
import com.example.viewmodel.StrangersViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TalkStrangesApp()
        }
    }
}

@Composable
private fun TalkStrangesApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var prefillReconnectCode by remember { mutableStateOf("") }

    val vm: StrangersViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val database = TalkStrangesDatabase.getInstance(app)
                StrangersViewModel(
                    prefsStore = PreferencesStore(app),
                    vaultRepository = ChatVaultRepository(database.chatVaultDao())
                )
            }
        }
    )

    val state by vm.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    TwoStrangersTheme(darkTheme = state.darkMode) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = state.destination,
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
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
                        onOpenIcebreakers = vm::openIcebreakerSheet,
                        onNextGamePrompt = vm::nextGamePrompt,
                        onCloseGame = vm::closeMiniGame,
                        onOpenReport = vm::openReportDialog,
                        onLeaveChat = { vm.leaveOrNext(findNextImmediately = false) },
                        onNextStranger = { vm.leaveOrNext(findNextImmediately = true) }
                    )

                    AppDestination.CHAT_ENDED -> ChatEndedScreen(
                        summary = state.endedSummary,
                        onFindNext = vm::startSearch,
                        onOpenSavedChat = { roomId -> vm.openVault(roomId) },
                        onReconnectWithCode = { code ->
                            prefillReconnectCode = code
                            vm.openReconnect()
                        },
                        onBackHome = vm::navigateHome,
                        onReport = vm::openReportDialog,
                        onCopiedFeedback = {
                            scope.launch { snackbarHostState.showSnackbar("Return Code copied") }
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
                        onCopiedFeedback = {
                            scope.launch { snackbarHostState.showSnackbar("Return Code copied") }
                        }
                    )

                    AppDestination.SETTINGS -> SettingsScreen(
                        state = state,
                        onBack = vm::navigateHome,
                        onToggleTheme = vm::toggleTheme,
                        onSelectWallpaper = vm::selectWallpaper,
                        onOpenVault = { vm.openVault() },
                        onShredVault = vm::shredAllVaultSessions,
                        onRotateIdentity = vm::resetAnonymousIdentity,
                        onClearBlocked = vm::clearBlockedUsers,
                        onClearRecentCodes = vm::clearRecentCodes
                    )
                }
            }

            if (state.showIcebreakerSheet) {
                IcebreakerAndGamesSheet(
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
                    }
                )
            }

            if (state.showReportDialog) {
                ReportAndBlockDialog(
                    onDismiss = vm::closeReportDialog,
                    onSubmit = vm::submitReport
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 12.dp, start = 16.dp, end = 16.dp)
            )
        }
    }
}
