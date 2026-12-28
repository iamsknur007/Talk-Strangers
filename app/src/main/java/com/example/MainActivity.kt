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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.auth.GoogleVerifyBottomSheet
import com.example.auth.attemptAutoSignIn
import com.example.auth.signOut
import com.example.data.ChatTopic
import com.example.data.LocalPrefs
import com.example.data.PreferencesStore
import com.example.data.StrangersRepository
import com.example.ui.screens.ChatEndedScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IcebreakerAndGamesSheet
import com.example.ui.screens.ReconnectScreen
import com.example.ui.screens.ReportAndBlockDialog
import com.example.ui.screens.SearchingScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.TwoStrangersTheme
import com.example.viewmodel.AppDestination
import com.example.viewmodel.StrangersUiState
import com.example.viewmodel.StrangersViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class PendingAuthAction {
    START_CHAT,
    OPEN_RECONNECT,
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            AppRoot()
        }
    }
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val prefsStore = remember(context) { PreferencesStore(context) }
    val localPrefs by prefsStore.prefsFlow.collectAsStateWithLifecycle(
        initialValue = LocalPrefs()
    )

    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var pendingAction by remember { mutableStateOf<PendingAuthAction?>(null) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    TwoStrangersTheme(darkTheme = localPrefs.darkMode) {
        val user = currentUser
        if (user == null) {
            UnauthenticatedLobby(
                localPrefs = localPrefs,
                prefsStore = prefsStore,
                onAuthenticatedWithAction = { action ->
                    pendingAction = action
                    currentUser = Firebase.auth.currentUser
                }
            )
        } else {
            val uid = user.uid
            key(uid) {
                AuthenticatedApp(
                    currentUserId = uid,
                    prefsStore = prefsStore,
                    initialAction = pendingAction,
                    onConsumeInitialAction = { pendingAction = null }
                )
            }
        }
    }
}

@Composable
private fun UnauthenticatedLobby(
    localPrefs: LocalPrefs,
    prefsStore: PreferencesStore,
    onAuthenticatedWithAction: (PendingAuthAction?) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    var showSettings by remember { mutableStateOf(false) }
    var showIcebreakerPreview by remember { mutableStateOf(false) }
    var verifyPromptAction by remember { mutableStateOf<PendingAuthAction?>(null) }

    LaunchedEffect(Unit) {
        attemptAutoSignIn(
            context = context,
            credentialManager = credentialManager,
            onAuthSuccess = { onAuthenticatedWithAction(null) },
            onUnauthenticated = {},
            scope = scope
        )
    }

    val previewState = remember(localPrefs) {
        StrangersUiState(
            darkMode = localPrefs.darkMode,
            region = localPrefs.region,
            language = localPrefs.language,
            topic = localPrefs.topic,
            wallpaper = localPrefs.wallpaper,
            recentCodes = localPrefs.recentCodes,
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (showSettings) {
            SettingsScreen(
                state = previewState,
                isSignedIn = false,
                onSignInSuccess = { onAuthenticatedWithAction(null) },
                onBack = { showSettings = false },
                onToggleTheme = { scope.launch { prefsStore.setDarkMode(!localPrefs.darkMode) } },
                onSelectWallpaper = { wp -> scope.launch { prefsStore.setWallpaper(wp) } },
                onClearBlocked = {},
                onClearRecentCodes = {
                    scope.launch {
                        prefsStore.clearRecentCodes()
                        snackbarHostState.showSnackbar("Local Return Codes cleared")
                    }
                },
                onSignOut = {}
            )
        } else {
            HomeScreen(
                state = previewState,
                isSignedIn = false,
                onSignInSuccess = { onAuthenticatedWithAction(null) },
                onToggleTheme = { scope.launch { prefsStore.setDarkMode(!localPrefs.darkMode) } },
                onOpenSettings = { showSettings = true },
                onOpenReconnect = { verifyPromptAction = PendingAuthAction.OPEN_RECONNECT },
                onOpenIcebreakersPreview = { showIcebreakerPreview = true },
                onSelectRegion = { r -> scope.launch { prefsStore.setRegion(r) } },
                onSelectLanguage = { l -> scope.launch { prefsStore.setLanguage(l) } },
                onSelectTopic = { t -> scope.launch { prefsStore.setTopic(t) } },
                onStartChat = { verifyPromptAction = PendingAuthAction.START_CHAT },
                onDismissError = {}
            )
        }

        if (showIcebreakerPreview) {
            IcebreakerAndGamesSheet(
                onDismiss = { showIcebreakerPreview = false },
                onSendIcebreaker = {
                    showIcebreakerPreview = false
                    verifyPromptAction = PendingAuthAction.START_CHAT
                },
                onStartMiniGame = {
                    showIcebreakerPreview = false
                    scope.launch { prefsStore.setTopic(ChatTopic.GAMES) }
                    verifyPromptAction = PendingAuthAction.START_CHAT
                }
            )
        }

        val activePrompt = verifyPromptAction
        if (activePrompt != null) {
            GoogleVerifyBottomSheet(
                title = if (activePrompt == PendingAuthAction.START_CHAT)
                    "Ready to meet a stranger?"
                else
                    "Reconnect with Return Code",
                subtitle = "One-tap Google verification keeps bots out of live chats. Strangers never see your name, email, or photo — only \"Stranger\".",
                onDismiss = { verifyPromptAction = null },
                onAuthSuccess = {
                    val actionToRun = activePrompt
                    verifyPromptAction = null
                    onAuthenticatedWithAction(actionToRun)
                }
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

@Composable
private fun AuthenticatedApp(
    currentUserId: String,
    prefsStore: PreferencesStore,
    initialAction: PendingAuthAction? = null,
    onConsumeInitialAction: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }
    var prefillReconnectCode by remember { mutableStateOf("") }

    val vm: StrangersViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                StrangersViewModel(
                    repository = StrangersRepository(db),
                    prefsStore = prefsStore,
                    currentUserId = currentUserId
                )
            }
        }
    )

    LaunchedEffect(currentUserId, initialAction) {
        when (initialAction) {
            PendingAuthAction.START_CHAT -> {
                onConsumeInitialAction()
                vm.startSearch()
            }
            PendingAuthAction.OPEN_RECONNECT -> {
                onConsumeInitialAction()
                vm.openReconnect()
            }
            null -> Unit
        }
    }

    val state by vm.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = state.destination,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
            label = "app_destination"
        ) { destination ->
            when (destination) {
                AppDestination.HOME -> HomeScreen(
                    state = state,
                    isSignedIn = true,
                    onToggleTheme = vm::toggleTheme,
                    onOpenSettings = vm::openSettings,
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
                    currentUserId = currentUserId,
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
                    onSubmitRequest = vm::submitReconnectRequest,
                    onCloseRequest = vm::closeReconnectRequest
                )

                AppDestination.SETTINGS -> SettingsScreen(
                    state = state,
                    isSignedIn = true,
                    onBack = vm::navigateHome,
                    onToggleTheme = vm::toggleTheme,
                    onSelectWallpaper = vm::selectWallpaper,
                    onClearBlocked = vm::clearBlockedUsers,
                    onClearRecentCodes = vm::clearRecentCodes,
                    onSignOut = {
                        vm.stopSessionListeners()
                        signOut(credentialManager, scope)
                    }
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
