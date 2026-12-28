package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ChatLanguage
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.ChatTopic
import com.example.data.MatchAttemptResult
import com.example.data.MessageKind
import com.example.data.MiniGame
import com.example.data.PiiDetector
import com.example.data.PreferencesStore
import com.example.data.RecentCode
import com.example.data.ReconnectRequest
import com.example.data.Region
import com.example.data.ReportReason
import com.example.data.StrangersContent
import com.example.data.StrangersRepository
import com.example.data.ThemeMode
import com.example.data.UserProfile
import com.example.data.WallpaperId
import com.example.data.unwrapFirestoreError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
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
    val searchSeconds: Long = 0L,
    // Chat session
    val activeRoomId: String? = null,
    val activeRoom: ChatRoom? = null,
    val messages: List<ChatMessage> = emptyList(),
    val messageDraft: String = "",
    val piiWarning: String? = null,
    val chatSeconds: Long = 0L,
    val isSending: Boolean = false,
    val isStrangerTyping: Boolean = false,
    // Sheets / dialogs
    val showIcebreakerSheet: Boolean = false,
    val showReportDialog: Boolean = false,
    val endedSummary: EndedSummary? = null,
    // Reconnect
    val myReconnectRequests: List<ReconnectRequest> = emptyList(),
    val isSubmittingReconnect: Boolean = false,
    // Feedback
    val snackbarMessage: String? = null,
    val errorBanner: String? = null,
)

class StrangersViewModel(
    private val repository: StrangersRepository,
    private val prefsStore: PreferencesStore,
    val currentUserId: String,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StrangersUiState())
    val uiState: StateFlow<StrangersUiState> = _uiState.asStateFlow()

    private var ticketListenerJob: Job? = null
    private var roomListenerJob: Job? = null
    private var messagesListenerJob: Job? = null
    private var timerJob: Job? = null
    private var typingResetJob: Job? = null
    private var lastTypingSent = false

    private var latestProfile: UserProfile? = null

    init {
        observeLocalPrefs()
        observeRemoteProfile()
        observeMyReconnectRequests()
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
                        recentCodes = prefs.recentCodes
                    )
                }
                repository.ensureProfile(
                    region = prefs.region,
                    language = prefs.language,
                    themeMode = if (prefs.darkMode) ThemeMode.DARK else ThemeMode.LIGHT,
                    wallpaper = prefs.wallpaper
                )
            }
        }
    }

    private fun observeRemoteProfile() {
        viewModelScope.launch {
            repository.observeProfile(currentUserId)
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    Log.w(TAG, "Profile stream error", root)
                }
                .collect { profile ->
                    latestProfile = profile
                    if (profile != null) {
                        _uiState.update {
                            it.copy(
                                totalChats = profile.totalChats,
                                blockedUids = profile.blockedUids
                            )
                        }
                    }
                }
        }
    }

    private fun observeMyReconnectRequests() {
        viewModelScope.launch {
            repository.observeMyReconnectRequests(currentUserId)
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    Log.w(TAG, "Reconnect list error", root)
                    _uiState.update { it.copy(errorBanner = root.message ?: "Failed to load reconnect requests") }
                }
                .collect { requests ->
                    _uiState.update { it.copy(myReconnectRequests = requests) }
                }
        }
    }

    // --- Navigation ---
    fun navigateHome() {
        if (_uiState.value.destination == AppDestination.SEARCHING) {
            cancelSearch()
            return
        }
        _uiState.update { it.copy(destination = AppDestination.HOME, errorBanner = null) }
    }

    fun openReconnect() {
        _uiState.update { it.copy(destination = AppDestination.RECONNECT, errorBanner = null) }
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
        viewModelScope.launch {
            prefsStore.setDarkMode(nextDark)
            repository.updateProfilePreferences(themeMode = if (nextDark) ThemeMode.DARK else ThemeMode.LIGHT)
        }
    }

    fun selectRegion(region: Region) {
        _uiState.update { it.copy(region = region) }
        viewModelScope.launch {
            prefsStore.setRegion(region)
            repository.updateProfilePreferences(region = region)
        }
    }

    fun selectLanguage(language: ChatLanguage) {
        _uiState.update { it.copy(language = language) }
        viewModelScope.launch {
            prefsStore.setLanguage(language)
            repository.updateProfilePreferences(language = language)
        }
    }

    fun selectTopic(topic: ChatTopic) {
        _uiState.update { it.copy(topic = topic) }
        viewModelScope.launch { prefsStore.setTopic(topic) }
    }

    fun selectWallpaper(wallpaper: WallpaperId) {
        _uiState.update { it.copy(wallpaper = wallpaper) }
        viewModelScope.launch {
            prefsStore.setWallpaper(wallpaper)
            repository.updateProfilePreferences(wallpaper = wallpaper)
        }
    }

    fun clearBlockedUsers() {
        viewModelScope.launch {
            repository.clearBlockedUsers()
                .onSuccess { _uiState.update { it.copy(snackbarMessage = "Blocked list cleared") } }
                .onFailure { _uiState.update { it.copy(snackbarMessage = "Could not clear blocked list") } }
        }
    }

    fun clearRecentCodes() {
        viewModelScope.launch {
            prefsStore.clearRecentCodes()
            _uiState.update { it.copy(snackbarMessage = "Local Return Codes cleared") }
        }
    }

    // --- Matchmaking ---
    fun startSearch() {
        val state = _uiState.value
        stopSessionListeners()
        _uiState.update {
            it.copy(
                destination = AppDestination.SEARCHING,
                activeTicketId = null,
                activeTicketCode = null,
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

        viewModelScope.launch {
            val result = repository.findOrEnqueue(
                region = state.region,
                language = state.language,
                topic = state.topic,
                blockedUids = state.blockedUids.toSet()
            )
            result.onSuccess { match ->
                when (match) {
                    is MatchAttemptResult.Matched -> {
                        enterRoom(match.roomId)
                    }
                    is MatchAttemptResult.Waiting -> {
                        _uiState.update {
                            it.copy(
                                activeTicketId = match.ticketId,
                                activeTicketCode = match.ticketCode
                            )
                        }
                        listenToTicket(match.ticketId)
                    }
                }
            }.onFailure { err ->
                timerJob?.cancel()
                _uiState.update {
                    it.copy(
                        destination = AppDestination.HOME,
                        errorBanner = err.localizedMessage ?: "Couldn't start matchmaking. Please check your connection."
                    )
                }
            }
        }
    }

    private fun listenToTicket(ticketId: String) {
        ticketListenerJob?.cancel()
        ticketListenerJob = viewModelScope.launch {
            repository.observeTicket(ticketId)
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    Log.w(TAG, "Ticket listener error", root)
                }
                .collect { ticket ->
                    if (ticket == null) return@collect
                    if (ticket.status == "MATCHED" && !ticket.roomId.isNullOrBlank()) {
                        val roomId = ticket.roomId
                        // Clean up matched ticket silently
                        viewModelScope.launch { repository.cancelAndDeleteTicket(ticketId) }
                        enterRoom(roomId)
                    }
                }
        }
    }

    fun cancelSearch() {
        val ticketId = _uiState.value.activeTicketId
        ticketListenerJob?.cancel()
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                destination = AppDestination.HOME,
                activeTicketId = null,
                activeTicketCode = null,
                searchSeconds = 0L
            )
        }
        if (!ticketId.isNullOrBlank()) {
            viewModelScope.launch { repository.cancelAndDeleteTicket(ticketId) }
        }
    }

    // --- Active Chat Room ---
    private fun enterRoom(roomId: String) {
        ticketListenerJob?.cancel()
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT,
                activeTicketId = null,
                activeTicketCode = null,
                activeRoomId = roomId,
                messages = emptyList(),
                chatSeconds = 0L,
                isStrangerTyping = false
            )
        }
        startChatTimer()
        viewModelScope.launch { repository.incrementTotalChats() }

        roomListenerJob?.cancel()
        roomListenerJob = viewModelScope.launch {
            repository.observeRoom(roomId)
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    Log.w(TAG, "Room listener error", root)
                }
                .collect { room ->
                    if (room == null) return@collect
                    val strangerTyping = !room.typingUid.isNullOrBlank() && room.typingUid != currentUserId
                    _uiState.update {
                        it.copy(
                            activeRoom = room,
                            isStrangerTyping = strangerTyping
                        )
                    }
                    if (room.status == "ENDED" && _uiState.value.destination == AppDestination.CHAT) {
                        transitionToEnded(room, endedByMe = room.endedBy == currentUserId)
                    }
                }
        }

        messagesListenerJob?.cancel()
        messagesListenerJob = viewModelScope.launch {
            repository.observeMessages(roomId, currentUserId)
                .catch { error ->
                    val root = error.unwrapFirestoreError()
                    Log.w(TAG, "Messages listener error", root)
                }
                .collect { list ->
                    _uiState.update { it.copy(messages = list) }
                }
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
        val roomId = _uiState.value.activeRoomId ?: return
        val shouldType = clipped.isNotBlank()
        if (shouldType && !lastTypingSent) {
            lastTypingSent = true
            viewModelScope.launch { repository.setTyping(roomId, true) }
        }
        typingResetJob?.cancel()
        if (shouldType) {
            typingResetJob = viewModelScope.launch {
                delay(2800L)
                lastTypingSent = false
                repository.setTyping(roomId, false)
            }
        } else if (lastTypingSent) {
            lastTypingSent = false
            viewModelScope.launch { repository.setTyping(roomId, false) }
        }
    }

    fun sendMessage(overrideText: String? = null, kind: MessageKind = MessageKind.TEXT) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        val roomId = state.activeRoomId ?: return
        val text = (overrideText ?: state.messageDraft).trim()
        if (text.isEmpty() || room.status != "ACTIVE") return

        if (overrideText == null) {
            _uiState.update { it.copy(messageDraft = "", piiWarning = null, isSending = true) }
        } else {
            _uiState.update { it.copy(isSending = true) }
        }
        lastTypingSent = false
        typingResetJob?.cancel()

        viewModelScope.launch {
            val result = repository.sendMessage(
                roomId = roomId,
                participantUids = room.participantUids,
                text = text,
                kind = kind
            )
            _uiState.update { it.copy(isSending = false) }
            result.onFailure { err ->
                _uiState.update {
                    it.copy(snackbarMessage = err.localizedMessage ?: "Failed to send message")
                }
            }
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
        val roomId = _uiState.value.activeRoomId ?: return
        _uiState.update { it.copy(showIcebreakerSheet = false) }
        viewModelScope.launch {
            repository.updateMiniGame(roomId, game, 0L)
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
    }

    fun nextGamePrompt() {
        val room = _uiState.value.activeRoom ?: return
        val roomId = _uiState.value.activeRoomId ?: return
        val game = MiniGame.fromRaw(room.activeGame)
        val deck = StrangersContent.gamePrompts[game].orEmpty()
        if (deck.isEmpty()) return
        val nextIdx = (room.gamePromptIndex + 1L) % deck.size.toLong()
        viewModelScope.launch {
            repository.updateMiniGame(roomId, game, nextIdx)
            sendMessage(
                overrideText = "${game.emoji} ${deck[nextIdx.toInt()]}",
                kind = MessageKind.GAME_PROMPT
            )
        }
    }

    fun closeMiniGame() {
        val roomId = _uiState.value.activeRoomId ?: return
        viewModelScope.launch { repository.updateMiniGame(roomId, MiniGame.NONE, 0L) }
    }

    fun leaveOrNext(findNextImmediately: Boolean) {
        val room = _uiState.value.activeRoom
        val roomId = _uiState.value.activeRoomId
        if (room == null || roomId == null) {
            if (findNextImmediately) startSearch() else navigateHome()
            return
        }
        viewModelScope.launch {
            repository.endRoom(roomId)
            if (findNextImmediately) {
                saveLocalReturnCode(room)
                repository.wipeRoomZeroHistory(roomId, currentUserId)
                startSearch()
            } else {
                transitionToEnded(room, endedByMe = true)
            }
        }
    }

    private fun transitionToEnded(room: ChatRoom, endedByMe: Boolean) {
        val roomId = _uiState.value.activeRoomId ?: room.id
        val state = _uiState.value
        val peerUid = room.participantUids.firstOrNull { it != currentUserId }
        val summary = EndedSummary(
            roomId = roomId,
            returnCode = room.reconnectCode,
            topic = ChatTopic.fromRaw(room.topic).label,
            durationSeconds = state.chatSeconds,
            messageCount = state.messages.size,
            endedByMe = endedByMe,
            peerUid = peerUid
        )
        stopSessionListeners()
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT_ENDED,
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
            // Zero-history wipe of messages & ended room
            repository.wipeRoomZeroHistory(roomId, currentUserId)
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
        val room = _uiState.value.activeRoom
        val roomId = _uiState.value.activeRoomId ?: _uiState.value.endedSummary?.roomId ?: ""
        val peerUid = room?.participantUids?.firstOrNull { it != currentUserId }
            ?: _uiState.value.endedSummary?.peerUid

        _uiState.update { it.copy(showReportDialog = false) }
        viewModelScope.launch {
            repository.submitReport(roomId, peerUid, reason, details)
                .onSuccess {
                    _uiState.update { it.copy(snackbarMessage = "Report submitted. Thank you for keeping Talk Stranges safe.") }
                }
                .onFailure {
                    _uiState.update { it.copy(snackbarMessage = "Could not submit report right now.") }
                }
            if (alsoBlockAndLeave && !peerUid.isNullOrBlank()) {
                repository.blockPeer(peerUid)
                if (_uiState.value.destination == AppDestination.CHAT) {
                    leaveOrNext(findNextImmediately = true)
                }
            }
        }
    }

    // --- Reconnect Requests ---
    fun submitReconnectRequest(code: String, note: String) {
        _uiState.update { it.copy(isSubmittingReconnect = true, errorBanner = null) }
        viewModelScope.launch {
            val res = repository.submitReconnectRequest(code, note)
            _uiState.update { it.copy(isSubmittingReconnect = false) }
            res.onSuccess {
                _uiState.update { it.copy(snackbarMessage = "Reconnect request sent for code ${code.uppercase()}") }
            }.onFailure { err ->
                _uiState.update { it.copy(errorBanner = err.localizedMessage ?: "Couldn't send reconnect request") }
            }
        }
    }

    fun closeReconnectRequest(requestId: String) {
        viewModelScope.launch {
            repository.closeReconnectRequest(requestId)
                .onSuccess { _uiState.update { it.copy(snackbarMessage = "Request closed") } }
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

    fun stopSessionListeners() {
        ticketListenerJob?.cancel()
        roomListenerJob?.cancel()
        messagesListenerJob?.cancel()
        timerJob?.cancel()
        typingResetJob?.cancel()
        lastTypingSent = false
    }

    override fun onCleared() {
        super.onCleared()
        stopSessionListeners()
        // If user closes app mid-search, clean up ticket safely
        val ticketId = _uiState.value.activeTicketId
        if (!ticketId.isNullOrBlank()) {
            // Best-effort handled during explicit cancel/sign-out
        }
    }

    private companion object {
        const val TAG = "StrangersVM"
    }
}

fun formatDuration(seconds: Long): String {
    val mins = seconds / 60L
    val secs = seconds % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}
