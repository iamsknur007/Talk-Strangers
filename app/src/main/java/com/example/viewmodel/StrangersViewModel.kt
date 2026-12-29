package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AmbientSound
import com.example.data.BlindCardSession
import com.example.data.ChatLanguage
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.ChatTopic
import com.example.data.CodeGenerator
import com.example.data.MessageKind
import com.example.data.MiniGame
import com.example.data.PeerSketchCursor
import com.example.data.PiiDetector
import com.example.data.PreferencesStore
import com.example.data.RecentCode
import com.example.data.Region
import com.example.data.ReportReason
import com.example.data.RevealedBlindCardPayload
import com.example.data.RitualPayloadCodec
import com.example.data.SavedChatSummary
import com.example.data.SketchStroke
import com.example.data.StrangersContent
import com.example.data.TrustCapsuleSession
import com.example.data.UnlockedCapsulePayload
import com.example.data.WallpaperId
import com.example.data.audio.AmbientSoundEngine
import com.example.data.relay.LiveRelayEngine
import com.example.data.relay.RelayEvent
import com.example.data.relay.TransportCrypto
import com.example.data.vault.ChatVaultRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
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
    // Live Shared Rituals (In-memory until revealed/pinned)
    val blindCards: List<BlindCardSession> = emptyList(),
    val trustCapsules: List<TrustCapsuleSession> = emptyList(),
    val sketchStrokes: List<SketchStroke> = emptyList(),
    val peerSketchOpen: Boolean = false,
    val peerSketchCursor: PeerSketchCursor? = null,
    val activeAmbientSound: AmbientSound = AmbientSound.NONE,
    val ambientChangedByPeer: Boolean = false,
    val isAmbientMutedLocally: Boolean = false,
    // Phone Secure SQL Vault
    val savedChats: List<SavedChatSummary> = emptyList(),
    val selectedVaultRoomId: String? = null,
    val selectedVaultMessages: List<ChatMessage> = emptyList(),
    // Sheets / dialogs
    val showIcebreakerSheet: Boolean = false,
    val showBlindCardSheet: Boolean = false,
    val respondingBlindCardId: String? = null,
    val showTrustCapsuleSheet: Boolean = false,
    val unlockingCapsuleId: String? = null,
    val showSketchpadSheet: Boolean = false,
    val showAmbientSheet: Boolean = false,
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

    private val ambientEngine = AmbientSoundEngine()
    private val sentBlindReveals = HashSet<String>()
    private val sentCapsuleOpens = HashSet<String>()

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

    private fun resetRoomRitualMemory() {
        ambientEngine.updateState(AmbientSound.NONE, muted = false)
        sentBlindReveals.clear()
        sentCapsuleOpens.clear()
    }

    private fun handleRelayEvent(event: RelayEvent) {
        when (event) {
            is RelayEvent.Matched -> {
                enterRoom(event.room)
            }
            is RelayEvent.MessageReceived -> {
                val room = _uiState.value.activeRoom ?: return
                if (event.message.roomId != room.id) return
                val updatedList = (_uiState.value.messages + event.message)
                    .distinctBy { it.id }
                    .sortedBy { it.createdAtMillis }
                val isPinnedSketch = MessageKind.fromRaw(event.message.kind) == MessageKind.NAPKIN_SKETCH
                _uiState.update {
                    it.copy(
                        messages = updatedList,
                        isStrangerTyping = false,
                        sketchStrokes = if (isPinnedSketch) emptyList() else it.sketchStrokes,
                        peerSketchCursor = if (isPinnedSketch) null else it.peerSketchCursor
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
            is RelayEvent.BlindCommitReceived -> {
                if (_uiState.value.activeRoom == null) return
                _uiState.update { st ->
                    val existing = st.blindCards.firstOrNull { it.cardId == event.cardId }
                    val updated = if (existing == null) {
                        st.blindCards + BlindCardSession(
                            cardId = event.cardId,
                            prompt = event.prompt.ifBlank { "Blind question" },
                            initiatedByMe = false,
                            createdAtMillis = event.createdAtMillis,
                            peerSealedEnvelope = event.sealedEnvelope
                        )
                    } else {
                        st.blindCards.map {
                            if (it.cardId == event.cardId) {
                                it.copy(
                                    prompt = if (it.prompt.isBlank()) event.prompt else it.prompt,
                                    peerSealedEnvelope = event.sealedEnvelope
                                )
                            } else it
                        }
                    }
                    st.copy(blindCards = updated)
                }
                reconcileBlindCard(event.cardId)
            }
            is RelayEvent.BlindRevealReceived -> {
                if (_uiState.value.activeRoom == null) return
                _uiState.update { st ->
                    val exists = st.blindCards.any { it.cardId == event.cardId }
                    val updated = if (exists) {
                        st.blindCards.map {
                            if (it.cardId == event.cardId) it.copy(peerRevealKeyBase64 = event.revealKeyBase64) else it
                        }
                    } else {
                        st.blindCards + BlindCardSession(
                            cardId = event.cardId,
                            prompt = "",
                            initiatedByMe = false,
                            createdAtMillis = System.currentTimeMillis(),
                            peerRevealKeyBase64 = event.revealKeyBase64
                        )
                    }
                    st.copy(blindCards = updated)
                }
                reconcileBlindCard(event.cardId)
            }
            is RelayEvent.CapsuleOfferReceived -> {
                if (_uiState.value.activeRoom == null) return
                _uiState.update { st ->
                    val existing = st.trustCapsules.firstOrNull { it.capsuleId == event.capsuleId }
                    val updated = if (existing == null) {
                        st.trustCapsules + TrustCapsuleSession(
                            capsuleId = event.capsuleId,
                            label = event.label.ifBlank { "Midnight keepsake" },
                            initiatedByMe = false,
                            createdAtMillis = event.createdAtMillis,
                            peerSealedEnvelope = event.sealedEnvelope
                        )
                    } else {
                        st.trustCapsules.map {
                            if (it.capsuleId == event.capsuleId) {
                                it.copy(
                                    label = if (it.label.isBlank()) event.label else it.label,
                                    peerSealedEnvelope = event.sealedEnvelope
                                )
                            } else it
                        }
                    }
                    st.copy(trustCapsules = updated)
                }
                reconcileTrustCapsule(event.capsuleId)
            }
            is RelayEvent.CapsuleUnlockReceived -> {
                if (_uiState.value.activeRoom == null) return
                _uiState.update { st ->
                    val exists = st.trustCapsules.any { it.capsuleId == event.capsuleId }
                    val updated = if (exists) {
                        st.trustCapsules.map {
                            if (it.capsuleId == event.capsuleId) it.copy(peerSealedEnvelope = event.sealedEnvelope) else it
                        }
                    } else {
                        st.trustCapsules + TrustCapsuleSession(
                            capsuleId = event.capsuleId,
                            label = "Midnight keepsake",
                            initiatedByMe = false,
                            createdAtMillis = System.currentTimeMillis(),
                            peerSealedEnvelope = event.sealedEnvelope
                        )
                    }
                    st.copy(trustCapsules = updated)
                }
                reconcileTrustCapsule(event.capsuleId)
            }
            is RelayEvent.CapsuleOpenReceived -> {
                if (_uiState.value.activeRoom == null) return
                _uiState.update { st ->
                    val updated = st.trustCapsules.map {
                        if (it.capsuleId == event.capsuleId) it.copy(peerRevealKeyBase64 = event.revealKeyBase64) else it
                    }
                    st.copy(trustCapsules = updated)
                }
                reconcileTrustCapsule(event.capsuleId)
            }
            is RelayEvent.SketchOpenedByPeer -> {
                if (_uiState.value.activeRoom == null) return
                _uiState.update { st ->
                    st.copy(
                        peerSketchOpen = event.isOpen,
                        snackbarMessage = if (event.isOpen && !st.showSketchpadSheet)
                            "Stranger opened the napkin sketchpad — tap + to draw together"
                        else st.snackbarMessage
                    )
                }
            }
            is RelayEvent.SketchStrokeReceived -> {
                if (_uiState.value.activeRoom == null) return
                val pts = event.stroke.points
                val lastX = if (pts.size >= 2) pts[pts.size - 2] else 500
                val lastY = if (pts.size >= 2) pts[pts.size - 1] else 500
                _uiState.update { st ->
                    val exists = st.sketchStrokes.any { it.id == event.stroke.id }
                    val nextStrokes = if (exists) {
                        st.sketchStrokes.map { if (it.id == event.stroke.id) event.stroke else it }
                    } else {
                        st.sketchStrokes + event.stroke
                    }
                    st.copy(
                        peerSketchOpen = true,
                        sketchStrokes = nextStrokes,
                        peerSketchCursor = if (event.done) null else PeerSketchCursor(
                            x = lastX,
                            y = lastY,
                            color = event.stroke.color,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                }
            }
            is RelayEvent.SketchClearedByPeer -> {
                if (_uiState.value.activeRoom == null) return
                _uiState.update { it.copy(sketchStrokes = emptyList(), peerSketchCursor = null) }
            }
            is RelayEvent.AmbientSynced -> {
                if (_uiState.value.activeRoom == null) return
                val muted = _uiState.value.isAmbientMutedLocally
                ambientEngine.updateState(event.sound, muted = muted)
                _uiState.update {
                    it.copy(
                        activeAmbientSound = event.sound,
                        ambientChangedByPeer = true,
                        snackbarMessage = if (event.sound == AmbientSound.NONE)
                            "Stranger turned off the room soundscape"
                        else
                            "Stranger tuned the room to ${event.sound.title}"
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

    // --- Commit-Reveal Reconciliation & Vault Archival ---

    private fun reconcileBlindCard(cardId: String) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        var card = state.blindCards.firstOrNull { it.cardId == cardId } ?: return

        if (card.hasMyCommit && card.hasPeerCommit && !card.myRevealKeyBase64.isNullOrBlank()) {
            if (sentBlindReveals.add(cardId)) {
                relayEngine?.sendBlindReveal(cardId, card.myRevealKeyBase64)
            }
        }

        if (card.peerAnswerPlain.isNullOrBlank() &&
            !card.peerSealedEnvelope.isNullOrBlank() &&
            !card.peerRevealKeyBase64.isNullOrBlank()
        ) {
            val decryptedJson = TransportCrypto.decryptPacket(card.peerRevealKeyBase64, card.peerSealedEnvelope)
            val peerAns = decryptedJson?.let {
                runCatching { JSONObject(it).optString("answer") }.getOrNull()
            }
            if (!peerAns.isNullOrBlank()) {
                card = card.copy(peerAnswerPlain = peerAns)
            }
        }

        val shouldArchive = card.isRevealed && !card.isArchivedToVault
        if (shouldArchive) {
            card = card.copy(isArchivedToVault = true)
        }

        val finalCard = card
        _uiState.update { st ->
            st.copy(
                blindCards = st.blindCards.map { if (it.cardId == cardId) finalCard else it }
            )
        }

        if (shouldArchive) {
            val payloadJson = RitualPayloadCodec.encodeBlindCard(
                RevealedBlindCardPayload(
                    cardId = finalCard.cardId,
                    prompt = finalCard.prompt,
                    mine = finalCard.myAnswerPlain.orEmpty(),
                    theirs = finalCard.peerAnswerPlain.orEmpty()
                )
            )
            val revealedMsg = ChatMessage(
                id = finalCard.cardId,
                roomId = room.id,
                senderId = state.myAnonId,
                isMine = finalCard.initiatedByMe,
                text = payloadJson,
                kind = MessageKind.BLIND_CARD.name,
                createdAtMillis = finalCard.createdAtMillis
            )
            val updatedMessages = (_uiState.value.messages + revealedMsg)
                .distinctBy { it.id }
                .sortedBy { it.createdAtMillis }
            _uiState.update { it.copy(messages = updatedMessages) }
            viewModelScope.launch {
                vaultRepository.saveEncryptedMessage(
                    room = room,
                    message = revealedMsg,
                    totalMessageCount = updatedMessages.size,
                    durationSeconds = _uiState.value.chatSeconds
                )
            }
        }
    }

    private fun reconcileTrustCapsule(capsuleId: String) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        var cap = state.trustCapsules.firstOrNull { it.capsuleId == capsuleId } ?: return

        if (cap.hasMyUnlock && cap.hasPeerUnlock && !cap.myRevealKeyBase64.isNullOrBlank()) {
            if (sentCapsuleOpens.add(capsuleId)) {
                relayEngine?.sendCapsuleOpen(capsuleId, cap.myRevealKeyBase64)
            }
        }

        if (cap.peerNotePlain.isNullOrBlank() &&
            !cap.peerSealedEnvelope.isNullOrBlank() &&
            !cap.peerRevealKeyBase64.isNullOrBlank()
        ) {
            val decryptedJson = TransportCrypto.decryptPacket(cap.peerRevealKeyBase64, cap.peerSealedEnvelope)
            val peerNote = decryptedJson?.let {
                runCatching { JSONObject(it).optString("note") }.getOrNull()
            }
            if (!peerNote.isNullOrBlank()) {
                cap = cap.copy(peerNotePlain = peerNote)
            }
        }

        val shouldArchive = cap.isUnlocked && !cap.isArchivedToVault
        if (shouldArchive) {
            cap = cap.copy(isArchivedToVault = true)
        }

        val finalCap = cap
        _uiState.update { st ->
            st.copy(
                trustCapsules = st.trustCapsules.map { if (it.capsuleId == capsuleId) finalCap else it }
            )
        }

        if (shouldArchive) {
            val payloadJson = RitualPayloadCodec.encodeTrustCapsule(
                UnlockedCapsulePayload(
                    capsuleId = finalCap.capsuleId,
                    label = finalCap.label,
                    mine = finalCap.myNotePlain.orEmpty(),
                    theirs = finalCap.peerNotePlain.orEmpty()
                )
            )
            val unlockedMsg = ChatMessage(
                id = finalCap.capsuleId,
                roomId = room.id,
                senderId = state.myAnonId,
                isMine = finalCap.initiatedByMe,
                text = payloadJson,
                kind = MessageKind.TRUST_CAPSULE.name,
                createdAtMillis = finalCap.createdAtMillis
            )
            val updatedMessages = (_uiState.value.messages + unlockedMsg)
                .distinctBy { it.id }
                .sortedBy { it.createdAtMillis }
            _uiState.update {
                it.copy(
                    messages = updatedMessages,
                    snackbarMessage = "Mutual Trust Capsule unlocked & saved"
                )
            }
            viewModelScope.launch {
                vaultRepository.saveEncryptedMessage(
                    room = room,
                    message = unlockedMsg,
                    totalMessageCount = updatedMessages.size,
                    durationSeconds = _uiState.value.chatSeconds
                )
            }
        }
    }

    // --- Shared Ritual Actions ---

    fun openBlindCardComposer(respondingCardId: String? = null) {
        _uiState.update {
            it.copy(
                showIcebreakerSheet = false,
                showBlindCardSheet = true,
                respondingBlindCardId = respondingCardId
            )
        }
    }

    fun closeBlindCardSheet() {
        _uiState.update { it.copy(showBlindCardSheet = false, respondingBlindCardId = null) }
    }

    fun submitBlindCardAnswer(promptInput: String, answerInput: String) {
        val state = _uiState.value
        val engine = relayEngine ?: return
        if (state.activeRoom == null) return
        val cleanAnswer = answerInput.trim().take(500)
        if (cleanAnswer.isEmpty()) return

        val targetCardId = state.respondingBlindCardId
        val existing = targetCardId?.let { id -> state.blindCards.firstOrNull { it.cardId == id } }
        val cardId = existing?.cardId ?: CodeGenerator.blindCardId()
        val cleanPrompt = (existing?.prompt ?: promptInput).trim().take(240)
        if (cleanPrompt.isEmpty()) return

        val oneTimeKey = CodeGenerator.generateRoomKeyBase64()
        val secretJson = JSONObject().put("answer", cleanAnswer).toString()
        val sealedEnv = TransportCrypto.encryptPacket(oneTimeKey, secretJson)
        val ts = existing?.createdAtMillis ?: System.currentTimeMillis()

        val sent = engine.sendBlindCommit(
            cardId = cardId,
            prompt = cleanPrompt,
            sealedEnvelope = sealedEnv,
            createdAtMillis = ts
        )
        if (!sent) {
            _uiState.update { it.copy(snackbarMessage = "Reconnecting to live relay… try again") }
            return
        }

        _uiState.update { st ->
            val updated = if (existing == null) {
                st.blindCards + BlindCardSession(
                    cardId = cardId,
                    prompt = cleanPrompt,
                    initiatedByMe = true,
                    createdAtMillis = ts,
                    myAnswerPlain = cleanAnswer,
                    mySealedEnvelope = sealedEnv,
                    myRevealKeyBase64 = oneTimeKey
                )
            } else {
                st.blindCards.map {
                    if (it.cardId == cardId) {
                        it.copy(
                            myAnswerPlain = cleanAnswer,
                            mySealedEnvelope = sealedEnv,
                            myRevealKeyBase64 = oneTimeKey
                        )
                    } else it
                }
            }
            st.copy(
                blindCards = updated,
                showBlindCardSheet = false,
                respondingBlindCardId = null
            )
        }
        reconcileBlindCard(cardId)
    }

    fun openTrustCapsuleSheet(unlockingCapsuleId: String? = null) {
        _uiState.update {
            it.copy(
                showIcebreakerSheet = false,
                showTrustCapsuleSheet = true,
                unlockingCapsuleId = unlockingCapsuleId
            )
        }
    }

    fun closeTrustCapsuleSheet() {
        _uiState.update { it.copy(showTrustCapsuleSheet = false, unlockingCapsuleId = null) }
    }

    fun submitTrustCapsule(labelInput: String, noteInput: String) {
        val state = _uiState.value
        val engine = relayEngine ?: return
        if (state.activeRoom == null) return

        val targetId = state.unlockingCapsuleId
        val existing = targetId?.let { id -> state.trustCapsules.firstOrNull { it.capsuleId == id } }

        val cleanNote = if (existing != null) {
            noteInput.trim().take(500).ifBlank { "Unlocked together" }
        } else {
            noteInput.trim().take(500)
        }
        if (cleanNote.isEmpty()) return

        val capsuleId = existing?.capsuleId ?: CodeGenerator.capsuleId()
        val cleanLabel = (existing?.label ?: labelInput).trim().take(80).ifBlank { "Midnight keepsake" }

        val oneTimeKey = CodeGenerator.generateRoomKeyBase64()
        val secretJson = JSONObject().put("note", cleanNote).toString()
        val sealedEnv = TransportCrypto.encryptPacket(oneTimeKey, secretJson)
        val ts = existing?.createdAtMillis ?: System.currentTimeMillis()

        val sent = if (existing == null) {
            engine.sendCapsuleOffer(
                capsuleId = capsuleId,
                label = cleanLabel,
                sealedEnvelope = sealedEnv,
                createdAtMillis = ts
            )
        } else {
            engine.sendCapsuleUnlock(
                capsuleId = capsuleId,
                sealedEnvelope = sealedEnv
            )
        }

        if (!sent) {
            _uiState.update { it.copy(snackbarMessage = "Reconnecting to live relay… try again") }
            return
        }

        _uiState.update { st ->
            val updated = if (existing == null) {
                st.trustCapsules + TrustCapsuleSession(
                    capsuleId = capsuleId,
                    label = cleanLabel,
                    initiatedByMe = true,
                    createdAtMillis = ts,
                    myNotePlain = cleanNote,
                    mySealedEnvelope = sealedEnv,
                    myRevealKeyBase64 = oneTimeKey
                )
            } else {
                st.trustCapsules.map {
                    if (it.capsuleId == capsuleId) {
                        it.copy(
                            myNotePlain = cleanNote,
                            mySealedEnvelope = sealedEnv,
                            myRevealKeyBase64 = oneTimeKey
                        )
                    } else it
                }
            }
            st.copy(
                trustCapsules = updated,
                showTrustCapsuleSheet = false,
                unlockingCapsuleId = null
            )
        }
        reconcileTrustCapsule(capsuleId)
    }

    fun openSketchpadSheet() {
        _uiState.update {
            it.copy(
                showIcebreakerSheet = false,
                showSketchpadSheet = true
            )
        }
        relayEngine?.sendSketchOpenState(true)
    }

    fun closeSketchpadSheet() {
        _uiState.update { it.copy(showSketchpadSheet = false) }
        relayEngine?.sendSketchOpenState(false)
    }

    fun emitLocalSketchStroke(stroke: SketchStroke, done: Boolean) {
        if (stroke.points.size < 2) return
        _uiState.update { st ->
            val exists = st.sketchStrokes.any { it.id == stroke.id }
            val next = if (exists) {
                st.sketchStrokes.map { if (it.id == stroke.id) stroke else it }
            } else {
                st.sketchStrokes + stroke
            }
            st.copy(sketchStrokes = next)
        }
        relayEngine?.sendSketchStroke(stroke, done)
    }

    fun clearSketchpad() {
        _uiState.update { it.copy(sketchStrokes = emptyList(), peerSketchCursor = null) }
        relayEngine?.sendSketchClear()
    }

    fun pinSketchToChat() {
        val strokes = _uiState.value.sketchStrokes
        if (strokes.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Sketch something on the napkin first") }
            return
        }
        val sketchJson = RitualPayloadCodec.encodeNapkinSketch(CodeGenerator.sketchId(), strokes)
        sendMessage(overrideText = sketchJson, kind = MessageKind.NAPKIN_SKETCH)
        _uiState.update {
            it.copy(
                sketchStrokes = emptyList(),
                peerSketchCursor = null,
                showSketchpadSheet = false,
                snackbarMessage = "Napkin sketch pinned to chat & saved"
            )
        }
        relayEngine?.sendSketchClear()
        relayEngine?.sendSketchOpenState(false)
    }

    fun openAmbientSheet() {
        _uiState.update {
            it.copy(
                showIcebreakerSheet = false,
                showAmbientSheet = true
            )
        }
    }

    fun closeAmbientSheet() {
        _uiState.update { it.copy(showAmbientSheet = false) }
    }

    fun selectAmbientSound(sound: AmbientSound) {
        ambientEngine.updateState(sound, muted = false)
        relayEngine?.sendAmbientSync(sound)
        _uiState.update {
            it.copy(
                activeAmbientSound = sound,
                ambientChangedByPeer = false,
                isAmbientMutedLocally = false,
                showAmbientSheet = false,
                snackbarMessage = if (sound == AmbientSound.NONE)
                    "Room soundscape turned off"
                else
                    "Synced room to ${sound.title}"
            )
        }
    }

    fun toggleLocalAmbientMute() {
        val state = _uiState.value
        if (state.activeAmbientSound == AmbientSound.NONE) {
            openAmbientSheet()
            return
        }
        val nextMuted = !state.isAmbientMutedLocally
        ambientEngine.updateState(state.activeAmbientSound, muted = nextMuted)
        _uiState.update { it.copy(isAmbientMutedLocally = nextMuted) }
    }

    // --- Navigation ---
    fun navigateHome() {
        if (_uiState.value.destination == AppDestination.SEARCHING) {
            cancelSearch()
            return
        }
        resetRoomRitualMemory()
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
        resetRoomRitualMemory()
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
                blindCards = emptyList(),
                trustCapsules = emptyList(),
                sketchStrokes = emptyList(),
                peerSketchOpen = false,
                peerSketchCursor = null,
                activeAmbientSound = AmbientSound.NONE,
                ambientChangedByPeer = false,
                isAmbientMutedLocally = false,
                messageDraft = "",
                piiWarning = null,
                searchSeconds = 0L,
                chatSeconds = 0L,
                endedSummary = null,
                errorBanner = null,
                showIcebreakerSheet = false,
                showBlindCardSheet = false,
                respondingBlindCardId = null,
                showTrustCapsuleSheet = false,
                unlockingCapsuleId = null,
                showSketchpadSheet = false,
                showAmbientSheet = false,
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
        resetRoomRitualMemory()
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
                blindCards = emptyList(),
                trustCapsules = emptyList(),
                sketchStrokes = emptyList(),
                peerSketchOpen = false,
                peerSketchCursor = null,
                activeAmbientSound = AmbientSound.NONE,
                ambientChangedByPeer = false,
                isAmbientMutedLocally = false,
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
        resetRoomRitualMemory()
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
                blindCards = emptyList(),
                trustCapsules = emptyList(),
                sketchStrokes = emptyList(),
                peerSketchOpen = false,
                peerSketchCursor = null,
                activeAmbientSound = AmbientSound.NONE,
                ambientChangedByPeer = false,
                isAmbientMutedLocally = false,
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

        val updatedList = (state.messages + msg)
            .distinctBy { it.id }
            .sortedBy { it.createdAtMillis }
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
                    overrideText = "${game.title}: $prompt",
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
            overrideText = deck[nextIdx.toInt()],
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
        resetRoomRitualMemory()
        if (room == null) {
            if (findNextImmediately) startSearch() else navigateHome()
            return
        }
        relayEngine?.leaveRoom()
        if (findNextImmediately) {
            val duration = _uiState.value.chatSeconds
            val msgs = _uiState.value.messages
            val lastMsg = msgs.lastOrNull()
            viewModelScope.launch {
                saveLocalReturnCode(room)
                vaultRepository.updateSessionDuration(
                    roomId = room.id,
                    durationSeconds = duration,
                    messageCount = msgs.size,
                    lastMessageText = lastMsg?.text.orEmpty(),
                    lastMessageKind = lastMsg?.kind ?: MessageKind.TEXT.name
                )
            }
            startSearch()
        } else {
            transitionToEnded(room, endedByMe = true)
        }
    }

    private fun transitionToEnded(room: ChatRoom, endedByMe: Boolean) {
        resetRoomRitualMemory()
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
        val lastMsg = state.messages.lastOrNull()
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT_ENDED,
                activeRoom = null,
                activeRoomId = null,
                blindCards = emptyList(),
                trustCapsules = emptyList(),
                sketchStrokes = emptyList(),
                peerSketchOpen = false,
                peerSketchCursor = null,
                activeAmbientSound = AmbientSound.NONE,
                ambientChangedByPeer = false,
                isAmbientMutedLocally = false,
                endedSummary = summary,
                isStrangerTyping = false,
                showIcebreakerSheet = false,
                showBlindCardSheet = false,
                respondingBlindCardId = null,
                showTrustCapsuleSheet = false,
                unlockingCapsuleId = null,
                showSketchpadSheet = false,
                showAmbientSheet = false,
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
                lastMessageText = lastMsg?.text.orEmpty(),
                lastMessageKind = lastMsg?.kind ?: MessageKind.TEXT.name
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
        ambientEngine.release()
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
