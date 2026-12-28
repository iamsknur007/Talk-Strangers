package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChatLanguage
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.ChatTopic
import com.example.data.CodeGenerator
import com.example.data.MessageKind
import com.example.data.MiniGame
import com.example.data.PiiDetector
import com.example.data.PreferencesStore
import com.example.data.RecentCode
import com.example.data.Region
import com.example.data.ReportReason
import com.example.data.SavedChatSummary
import com.example.data.StrangersContent
import com.example.data.WallpaperId
import com.example.data.relay.LiveRelayEngine
import com.example.data.relay.RelayEvent
import com.example.data.vault.ChatVaultRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AppDestination {
    HOME,
    SEARCHING,
    CHAT,
    CHAT_ENDED,
    RECONNECT,
    VAULT,
    SETTINGS,
}

data class EndedSummary(
    val roomId: String,
    val returnCode: String,
    val topic: String,
    val durationSeconds: Long,
    val messageCount: Int,
    val endedByMe: Boolean,
    val peerUid: String?,
)

data class StrangersUiState(
    val destination: AppDestination = AppDestination.HOME,
    val myAnonId: String = "",
    val relayConnected: Boolean = false,
    val darkMode: Boolean = true,
    val region: Region = Region.BANGLADESH,
    val language: ChatLanguage = ChatLanguage.BOTH,
    val topic: ChatTopic = ChatTopic.ANY,
    val wallpaper: WallpaperId = WallpaperId.OBSIDIAN,
    val totalChats: Long = 0L,
    val blockedUids: List<String> = emptyList(),
    val recentCodes: List<RecentCode> = emptyList(),
    // Matchmaking
    val activeTicketId: String? = null,
    val activeTicketCode: String? = null,
    val activeReconnectCode: String? = null,
    val searchSeconds: Long = 0L,
    // Active chat session
    val activeRoomId: String? = null,
    val activeRoom: ChatRoom? = null,
    val messages: List<ChatMessage> = emptyList(),
    val messageDraft: String = "",
    val piiWarning: String? = null,
    val chatSeconds: Long = 0L,
    val isSending: Boolean = false,
    val isStrangerTyping: Boolean = false,
    // Phone Secure SQL Vault
    val savedChats: List<SavedChatSummary> = emptyList(),
    val selectedVaultRoomId: String? = null,
    val selectedVaultMessages: List<ChatMessage> = emptyList(),
    // Sheets / dialogs
    val showIcebreakerSheet: Boolean = false,
    val showReportDialog: Boolean = false,
    val endedSummary: EndedSummary? = null,
    // Feedback
    val snackbarMessage: String? = null,
    val errorBanner: String? = null,
)

class StrangersViewModel(
    private val prefsStore: PreferencesStore,
    private val vaultRepository: ChatVaultRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StrangersUiState())
    val uiState: StateFlow<StrangersUiState> = _uiState.asStateFlow()

    private var relayEngine: LiveRelayEngine? = null
    private var timerJob: Job? = null
    private var typingResetJob: Job? = null
    private var vaultMessagesJob: Job? = null
    private var lastTypingSent = false

    init {
        observeLocalPrefs()
        observeEncryptedVault()
        bootstrapRelay()
    }

    private fun bootstrapRelay() {
        viewModelScope.launch {
            val anonId = prefsStore.getOrCreateAnonId()
            _uiState.update { it.copy(myAnonId = anonId) }
            connectRelayWithId(anonId)
        }
    }

    private fun connectRelayWithId(anonId: String) {
        relayEngine?.shutdown()
        val engine = LiveRelayEngine(scope = viewModelScope, myAnonId = anonId)
        relayEngine = engine

        viewModelScope.launch {
            engine.isConnected.collect { connected ->
                _uiState.update { it.copy(relayConnected = connected) }
            }
        }
        viewModelScope.launch {
            engine.events.collect { event ->
                handleRelayEvent(event)
            }
        }
    }

    private fun observeLocalPrefs() {
        viewModelScope.launch {
            prefsStore.prefsFlow.collect { prefs ->
                _uiState.update { state ->
                    state.copy(
                        darkMode = prefs.darkMode,
                        region = prefs.region,
                        language = prefs.language,
                        topic = prefs.topic,
                        wallpaper = prefs.wallpaper,
                        totalChats = prefs.totalChats,
                        blockedUids = prefs.blockedIds,
                        recentCodes = prefs.recentCodes
                    )
                }
            }
        }
    }

    private fun observeEncryptedVault() {
        viewModelScope.launch {
            vaultRepository.savedSessions.collect { sessions ->
                _uiState.update { it.copy(savedChats = sessions) }
            }
        }
    }

    private fun handleRelayEvent(event: RelayEvent) {
        when (event) {
            is RelayEvent.Matched -> {
                enterRoom(event.room)
            }
            is RelayEvent.MessageReceived -> {
                val room = _uiState.value.activeRoom ?: return
                if (event.message.roomId != room.id) return
                val updatedList = (_uiState.value.messages + event.message).distinctBy { it.id }
                _uiState.update {
                    it.copy(
                        messages = updatedList,
                        isStrangerTyping = false
                    )
                }
                viewModelScope.launch {
                    vaultRepository.saveEncryptedMessage(
                        room = room,
                        message = event.message,
                        totalMessageCount = updatedList.size,
                        durationSeconds = _uiState.value.chatSeconds
                    )
                }
            }
            is RelayEvent.PeerTyping -> {
                _uiState.update { it.copy(isStrangerTyping = event.isTyping) }
            }
            is RelayEvent.GameUpdated -> {
                val room = _uiState.value.activeRoom ?: return
                _uiState.update {
                    it.copy(
                        activeRoom = room.copy(
                            activeGame = event.game.name,
                            gamePromptIndex = event.promptIndex
                        )
                    )
                }
            }
            is RelayEvent.PeerLeft -> {
                val room = _uiState.value.activeRoom ?: return
                if (room.id == event.roomId && _uiState.value.destination == AppDestination.CHAT) {
                    transitionToEnded(room, endedByMe = false)
                }
            }
        }
    }

    // --- Navigation ---
    fun navigateHome() {
        if (_uiState.value.destination == AppDestination.SEARCHING) {
            cancelSearch()
            return
        }
        vaultMessagesJob?.cancel()
        _uiState.update {
            it.copy(
                destination = AppDestination.HOME,
                selectedVaultRoomId = null,
                selectedVaultMessages = emptyList(),
                errorBanner = null
            )
        }
    }

    fun openReconnect() {
        _uiState.update { it.copy(destination = AppDestination.RECONNECT, errorBanner = null) }
    }

    fun openVault(initialRoomId: String? = null) {
        _uiState.update {
            it.copy(
                destination = AppDestination.VAULT,
                selectedVaultRoomId = initialRoomId,
                selectedVaultMessages = emptyList(),
                errorBanner = null
            )
        }
        if (!initialRoomId.isNullOrBlank()) {
            selectVaultSession(initialRoomId)
        }
    }

    fun selectVaultSession(roomId: String?) {
        vaultMessagesJob?.cancel()
        if (roomId.isNullOrBlank()) {
            _uiState.update { it.copy(selectedVaultRoomId = null, selectedVaultMessages = emptyList()) }
            return
        }
        _uiState.update { it.copy(selectedVaultRoomId = roomId, selectedVaultMessages = emptyList()) }
        vaultMessagesJob = viewModelScope.launch {
            vaultRepository.observeSessionMessages(roomId).collect { msgs ->
                _uiState.update { it.copy(selectedVaultMessages = msgs) }
            }
        }
    }

    fun deleteVaultSession(roomId: String) {
        viewModelScope.launch {
            vaultRepository.deleteSession(roomId)
            if (_uiState.value.selectedVaultRoomId == roomId) {
                selectVaultSession(null)
            }
            _uiState.update { it.copy(snackbarMessage = "Encrypted chat deleted from SQL vault") }
        }
    }

    fun shredAllVaultSessions() {
        viewModelScope.launch {
            vaultRepository.shredAllSessions()
            selectVaultSession(null)
            _uiState.update { it.copy(snackbarMessage = "Phone Secure SQL Vault wiped clean") }
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(destination = AppDestination.SETTINGS, errorBanner = null) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun clearError() {
        _uiState.update { it.copy(errorBanner = null) }
    }

    // --- Preferences ---
    fun toggleTheme() {
        val nextDark = !_uiState.value.darkMode
        _uiState.update { it.copy(darkMode = nextDark) }
        viewModelScope.launch { prefsStore.setDarkMode(nextDark) }
    }

    fun selectRegion(region: Region) {
        _uiState.update { it.copy(region = region) }
        viewModelScope.launch { prefsStore.setRegion(region) }
    }

    fun selectLanguage(language: ChatLanguage) {
        _uiState.update { it.copy(language = language) }
        viewModelScope.launch { prefsStore.setLanguage(language) }
    }

    fun selectTopic(topic: ChatTopic) {
        _uiState.update { it.copy(topic = topic) }
        viewModelScope.launch { prefsStore.setTopic(topic) }
    }

    fun selectWallpaper(wallpaper: WallpaperId) {
        _uiState.update { it.copy(wallpaper = wallpaper) }
        viewModelScope.launch { prefsStore.setWallpaper(wallpaper) }
    }

    fun clearBlockedUsers() {
        viewModelScope.launch {
            prefsStore.clearBlockedPeers()
            _uiState.update { it.copy(snackbarMessage = "Blocked list cleared") }
        }
    }

    fun clearRecentCodes() {
        viewModelScope.launch {
            prefsStore.clearRecentCodes()
            _uiState.update { it.copy(snackbarMessage = "Local Return Codes cleared") }
        }
    }

    fun resetAnonymousIdentity() {
        viewModelScope.launch {
            val freshId = prefsStore.rotateAnonId()
            _uiState.update {
                it.copy(
                    myAnonId = freshId,
                    snackbarMessage = "Fresh anonymous device session generated"
                )
            }
            connectRelayWithId(freshId)
        }
    }

    // --- Matchmaking (Zero Signup) ---
    fun startSearch() {
        val state = _uiState.value
        val engine = relayEngine ?: return
        timerJob?.cancel()
        val ticketId = CodeGenerator.ticketId()
        val ticketCode = CodeGenerator.ticketCode()

        _uiState.update {
            it.copy(
                destination = AppDestination.SEARCHING,
                activeTicketId = ticketId,
                activeTicketCode = ticketCode,
                activeReconnectCode = null,
                activeRoomId = null,
                activeRoom = null,
                messages = emptyList(),
                messageDraft = "",
                piiWarning = null,
                searchSeconds = 0L,
                chatSeconds = 0L,
                endedSummary = null,
                errorBanner = null,
                showIcebreakerSheet = false,
                showReportDialog = false
            )
        }
        startSearchTimer()
        engine.startLobbySearch(
            ticketId = ticketId,
            region = state.region,
            language = state.language,
            topic = state.topic,
            blockedIds = state.blockedUids.toSet()
        )
    }

    fun startReconnectMatch(rawCode: String, note: String) {
        val cleanCode = CodeGenerator.normalizeCode(rawCode)
        if (cleanCode.length != 6) {
            _uiState.update { it.copy(errorBanner = "Enter a valid 6-character Return Code") }
            return
        }
        val state = _uiState.value
        val engine = relayEngine ?: return
        timerJob?.cancel()
        val ticketId = CodeGenerator.ticketId()

        _uiState.update {
            it.copy(
                destination = AppDestination.SEARCHING,
                activeTicketId = ticketId,
                activeTicketCode = cleanCode,
                activeReconnectCode = cleanCode,
                activeRoomId = null,
                activeRoom = null,
                messages = emptyList(),
                messageDraft = "",
                piiWarning = null,
                searchSeconds = 0L,
                chatSeconds = 0L,
                endedSummary = null,
                errorBanner = null
            )
        }
        startSearchTimer()
        engine.startReconnectSearch(
            ticketId = ticketId,
            returnCode = cleanCode,
            note = note,
            region = state.region,
            language = state.language,
            topic = state.topic,
            blockedIds = state.blockedUids.toSet()
        )
    }

    fun cancelSearch() {
        relayEngine?.cancelSearch()
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                destination = AppDestination.HOME,
                activeTicketId = null,
                activeTicketCode = null,
                activeReconnectCode = null,
                searchSeconds = 0L
            )
        }
    }

    // --- Active Chat Room ---
    private fun enterRoom(room: ChatRoom) {
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT,
                activeTicketId = null,
                activeTicketCode = null,
                activeReconnectCode = null,
                activeRoomId = room.id,
                activeRoom = room,
                messages = emptyList(),
                chatSeconds = 0L,
                isStrangerTyping = false
            )
        }
        startChatTimer()
        viewModelScope.launch {
            prefsStore.incrementTotalChats()
            vaultRepository.ensureSessionSaved(room)
        }
    }

    fun onDraftChanged(text: String) {
        val clipped = text.take(1000)
        _uiState.update {
            it.copy(
                messageDraft = clipped,
                piiWarning = PiiDetector.warningFor(clipped)
            )
        }
        val engine = relayEngine ?: return
        if (_uiState.value.activeRoom == null) return
        val shouldType = clipped.isNotBlank()
        if (shouldType && !lastTypingSent) {
            lastTypingSent = true
            engine.sendTyping(true)
        }
        typingResetJob?.cancel()
        if (shouldType) {
            typingResetJob = viewModelScope.launch {
                delay(2800L)
                lastTypingSent = false
                engine.sendTyping(false)
            }
        } else if (lastTypingSent) {
            lastTypingSent = false
            engine.sendTyping(false)
        }
    }

    fun sendMessage(overrideText: String? = null, kind: MessageKind = MessageKind.TEXT) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        val engine = relayEngine ?: return
        val text = (overrideText ?: state.messageDraft).trim()
        if (text.isEmpty() || room.status != "ACTIVE") return

        if (overrideText == null) {
            _uiState.update { it.copy(messageDraft = "", piiWarning = null) }
        }
        lastTypingSent = false
        typingResetJob?.cancel()

        val msg = ChatMessage(
            id = CodeGenerator.messageId(),
            roomId = room.id,
            senderId = state.myAnonId,
            isMine = true,
            text = text,
            kind = kind.name,
            createdAtMillis = System.currentTimeMillis()
        )

        val sent = engine.sendEncryptedChatMessage(msg)
        if (!sent) {
            _uiState.update {
                it.copy(snackbarMessage = "Reconnecting to live relay… try again in a second")
            }
            return
        }

        val updatedList = (state.messages + msg).distinctBy { it.id }
        _uiState.update { it.copy(messages = updatedList) }

        viewModelScope.launch {
            vaultRepository.saveEncryptedMessage(
                room = room,
                message = msg,
                totalMessageCount = updatedList.size,
                durationSeconds = _uiState.value.chatSeconds
            )
        }
    }

    fun sendReaction(emoji: String) {
        sendMessage(overrideText = emoji, kind = MessageKind.REACTION)
    }

    fun openIcebreakerSheet() {
        _uiState.update { it.copy(showIcebreakerSheet = true) }
    }

    fun closeIcebreakerSheet() {
        _uiState.update { it.copy(showIcebreakerSheet = false) }
    }

    fun sendIcebreaker(question: String) {
        _uiState.update { it.copy(showIcebreakerSheet = false) }
        sendMessage(overrideText = question, kind = MessageKind.ICEBREAKER)
    }

    fun startMiniGame(game: MiniGame) {
        val room = _uiState.value.activeRoom ?: return
        _uiState.update {
            it.copy(
                showIcebreakerSheet = false,
                activeRoom = room.copy(activeGame = game.name, gamePromptIndex = 0L)
            )
        }
        relayEngine?.sendGameUpdate(game, 0L)
        if (game != MiniGame.NONE) {
            val prompt = StrangersContent.gamePrompts[game]?.firstOrNull()
            if (prompt != null) {
                sendMessage(
                    overrideText = "${game.emoji} ${game.title}: $prompt",
                    kind = MessageKind.GAME_PROMPT
                )
            }
        }
    }

    fun nextGamePrompt() {
        val room = _uiState.value.activeRoom ?: return
        val game = MiniGame.fromRaw(room.activeGame)
        val deck = StrangersContent.gamePrompts[game].orEmpty()
        if (deck.isEmpty()) return
        val nextIdx = (room.gamePromptIndex + 1L) % deck.size.toLong()
        _uiState.update {
            it.copy(activeRoom = room.copy(gamePromptIndex = nextIdx))
        }
        relayEngine?.sendGameUpdate(game, nextIdx)
        sendMessage(
            overrideText = "${game.emoji} ${deck[nextIdx.toInt()]}",
            kind = MessageKind.GAME_PROMPT
        )
    }

    fun closeMiniGame() {
        val room = _uiState.value.activeRoom ?: return
        _uiState.update {
            it.copy(activeRoom = room.copy(activeGame = MiniGame.NONE.name, gamePromptIndex = 0L))
        }
        relayEngine?.sendGameUpdate(MiniGame.NONE, 0L)
    }

    fun leaveOrNext(findNextImmediately: Boolean) {
        val room = _uiState.value.activeRoom
        if (room == null) {
            if (findNextImmediately) startSearch() else navigateHome()
            return
        }
        relayEngine?.leaveRoom()
        if (findNextImmediately) {
            val duration = _uiState.value.chatSeconds
            val msgs = _uiState.value.messages
            viewModelScope.launch {
                saveLocalReturnCode(room)
                vaultRepository.updateSessionDuration(
                    roomId = room.id,
                    durationSeconds = duration,
                    messageCount = msgs.size,
                    lastMessageText = msgs.lastOrNull()?.text.orEmpty()
                )
            }
            startSearch()
        } else {
            transitionToEnded(room, endedByMe = true)
        }
    }

    private fun transitionToEnded(room: ChatRoom, endedByMe: Boolean) {
        timerJob?.cancel()
        typingResetJob?.cancel()
        lastTypingSent = false
        val state = _uiState.value
        val peerUid = room.participantUids.firstOrNull { it != state.myAnonId }
        val summary = EndedSummary(
            roomId = room.id,
            returnCode = room.reconnectCode,
            topic = ChatTopic.fromRaw(room.topic).label,
            durationSeconds = state.chatSeconds,
            messageCount = state.messages.size,
            endedByMe = endedByMe,
            peerUid = peerUid
        )
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT_ENDED,
                activeRoom = null,
                activeRoomId = null,
                endedSummary = summary,
                isStrangerTyping = false,
                showIcebreakerSheet = false,
                showReportDialog = false,
                messageDraft = "",
                piiWarning = null
            )
        }
        viewModelScope.launch {
            saveLocalReturnCode(room)
            vaultRepository.updateSessionDuration(
                roomId = room.id,
                durationSeconds = summary.durationSeconds,
                messageCount = summary.messageCount,
                lastMessageText = state.messages.lastOrNull()?.text.orEmpty()
            )
        }
    }

    private suspend fun saveLocalReturnCode(room: ChatRoom) {
        if (room.reconnectCode.length == 6) {
            val formattedTime = SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date())
            prefsStore.addRecentCode(
                code = room.reconnectCode,
                topic = ChatTopic.fromRaw(room.topic).label,
                timestampLabel = formattedTime
            )
        }
    }

    // --- Safety Report & Block ---
    fun openReportDialog() {
        _uiState.update { it.copy(showReportDialog = true) }
    }

    fun closeReportDialog() {
        _uiState.update { it.copy(showReportDialog = false) }
    }

    fun submitReport(reason: ReportReason, details: String, alsoBlockAndLeave: Boolean) {
        val state = _uiState.value
        val peerUid = state.activeRoom?.participantUids?.firstOrNull { it != state.myAnonId }
            ?: state.endedSummary?.peerUid

        _uiState.update {
            it.copy(
                showReportDialog = false,
                snackbarMessage = "Safety report logged (${reason.label}). Peer blocked on this device."
            )
        }
        viewModelScope.launch {
            if (!peerUid.isNullOrBlank()) {
                prefsStore.addBlockedPeer(peerUid)
            }
            if (alsoBlockAndLeave && _uiState.value.destination == AppDestination.CHAT) {
                leaveOrNext(findNextImmediately = true)
            }
        }
    }

    // --- Timers & Teardown ---
    private fun startSearchTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _uiState.update { it.copy(searchSeconds = it.searchSeconds + 1L) }
            }
        }
    }

    private fun startChatTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (true) {
                delay(1000L)
                _uiState.update { it.copy(chatSeconds = it.chatSeconds + 1L) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        timerJob?.cancel()
        typingResetJob?.cancel()
        vaultMessagesJob?.cancel()
        relayEngine?.shutdown()
    }
}

fun formatDuration(seconds: Long): String {
    val mins = seconds / 60L
    val secs = seconds % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
