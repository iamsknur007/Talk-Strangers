package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AmbientSound
import com.example.data.BlindCardSession
import com.example.data.ChatLanguage
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.ChatTopic
import com.example.data.CodeGenerator
import com.example.data.GroupMember
import com.example.data.GroupRoomSummary
import com.example.data.GroupSeenEntry
import com.example.data.GroupVoiceState
import com.example.data.MAX_GROUP_VOICE_SPEAKERS
import com.example.data.MemberAliasPalette
import com.example.data.MessageKind
import com.example.data.MiniGame
import com.example.data.MusicSourceType
import com.example.data.MusicSyncAction
import com.example.data.PeerSketchCursor
import com.example.data.PiiDetector
import com.example.data.PreferencesStore
import com.example.data.RecentCode
import com.example.data.Region
import com.example.data.ReplyQuote
import com.example.data.ReportReason
import com.example.data.RevealedBlindCardPayload
import com.example.data.RitualPayloadCodec
import com.example.data.SavedChatSummary
import com.example.data.SharedMusicState
import com.example.data.SharedTrack
import com.example.data.SketchStroke
import com.example.data.StrangersContent
import com.example.data.TrustCapsuleSession
import com.example.data.UnlockedCapsulePayload
import com.example.data.VoiceAudioRoute
import com.example.data.VoiceMicMode
import com.example.data.VoiceModAction
import com.example.data.VoiceParticipant
import com.example.data.VoicePitchPreset
import com.example.data.VoiceRole
import com.example.data.WallpaperId
import com.example.data.YouTubeUrlParser
import com.example.data.audio.AmbientSoundEngine
import com.example.data.audio.ChatSoundEngine
import com.example.data.audio.GroupVoiceEngine
import com.example.data.audio.MusicDiscoveryRepository
import com.example.data.audio.StreamAudioPlayer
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

enum class AppDestination {
    HOME,
    GROUPS,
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
    val isGroup: Boolean = false,
    val groupTitle: String = "",
    val peakMembers: Int = 2,
)

data class StrangersUiState(
    val destination: AppDestination = AppDestination.HOME,
    val myAnonId: String = "",
    val nickname: String = "",
    val relayConnected: Boolean = false,
    val darkMode: Boolean = true,
    val soundEnabled: Boolean = true,
    val isAppInForeground: Boolean = true,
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
    // Group Directory & Active Circle Roster
    val publicGroups: List<GroupRoomSummary> = emptyList(),
    val groupMembers: List<GroupMember> = emptyList(),
    val groupBannedIds: Set<String> = emptySet(),
    val groupMutedIds: Set<String> = emptySet(),
    val groupVoteKicks: Map<String, Set<String>> = emptyMap(),
    val groupSeenByPeer: Map<String, GroupSeenEntry> = emptyMap(),
    val groupTypingPeers: Map<String, String> = emptyMap(),
    val groupMusicListeners: Set<String> = emptySet(),
    val groupVoice: GroupVoiceState = GroupVoiceState(),
    val isJoiningGroup: Boolean = false,
    val joiningGroupLabel: String? = null,
    val showCreateGroupSheet: Boolean = false,
    val showGroupMembersSheet: Boolean = false,
    val reportTargetOverride: GroupMember? = null,
    // Active chat session
    val activeRoomId: String? = null,
    val activeRoom: ChatRoom? = null,
    val messages: List<ChatMessage> = emptyList(),
    val replyingTo: ChatMessage? = null,
    val peerLastSeenTs: Long = 0L,
    val peerLastSeenMessageId: String = "",
    val peerSeenAtMillis: Long = 0L,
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
    // Shared Listening Room (Free Full-Length YouTube, Live Radio & Full Audio Tracks)
    val sharedMusic: SharedMusicState = SharedMusicState(),
    val showMusicDeckSheet: Boolean = false,
    val youtubeSearchResults: List<SharedTrack> = emptyList(),
    val radioSearchResults: List<SharedTrack> = emptyList(),
    val songPreviewResults: List<SharedTrack> = emptyList(),
    val isMusicSearching: Boolean = false,
    val musicSearchError: String? = null,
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
    appContext: Context,
    private val prefsStore: PreferencesStore,
    private val vaultRepository: ChatVaultRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StrangersUiState())
    val uiState: StateFlow<StrangersUiState> = _uiState.asStateFlow()

    private val ambientEngine = AmbientSoundEngine()
    private val chatSoundEngine = ChatSoundEngine()
    private val musicDiscovery = MusicDiscoveryRepository()
    private val streamAudioPlayer = StreamAudioPlayer(
        onTrackEnded = {
            viewModelScope.launch {
                onNativePreviewEnded()
            }
        },
        onStreamError = { errMsg ->
            viewModelScope.launch {
                _uiState.update { it.copy(snackbarMessage = errMsg) }
            }
        }
    )

    @Volatile
    private var voiceSeqCounter: Int = 0
    private var voiceDuckJob: Job? = null
    private var pttReleaseJob: Job? = null

    private val groupVoiceEngine = GroupVoiceEngine(
        context = appContext,
        onEncodedVoiceFrame = { adpcmBytes, _ ->
            val cur = _uiState.value
            if (cur.activeRoom?.isGroup == true && cur.groupVoice.inVoice && cur.groupVoice.myRole == VoiceRole.SPEAKER) {
                val seq = (++voiceSeqCounter) and 0x7FFFFFFF
                val disguised = cur.groupVoice.myPitchPreset != VoicePitchPreset.NATURAL
                relayEngine?.publishEncryptedVoiceFrame(seq = seq, disguised = disguised, adpcmBytes = adpcmBytes)
                noteVoiceActivityForDucking()
            }
        },
        onLocalSpeakingChanged = { speaking, level ->
            var shouldBroadcastState = false
            _uiState.update { st ->
                val gv = st.groupVoice
                if (!gv.inVoice) return@update st
                if (gv.isMySpeaking != speaking) {
                    shouldBroadcastState = true
                }
                val selfEntry = gv.participants[st.myAnonId]
                val updatedMap = if (selfEntry != null) {
                    gv.participants + (
                        st.myAnonId to selfEntry.copy(
                            isSpeaking = speaking,
                            audioLevel = level,
                            updatedAtMillis = System.currentTimeMillis()
                        )
                    )
                } else gv.participants
                st.copy(
                    groupVoice = gv.copy(
                        isMySpeaking = speaking,
                        myAudioLevel = level,
                        participants = updatedMap
                    )
                )
            }
            if (speaking) {
                noteVoiceActivityForDucking()
            }
            if (shouldBroadcastState) {
                viewModelScope.launch {
                    broadcastMyVoiceState()
                }
            }
        },
        onPeerLevelsUpdated = { levels ->
            val hasSpeech = levels.values.any { it > 0.02f }
            if (hasSpeech) {
                noteVoiceActivityForDucking()
            }
            _uiState.update { st ->
                val gv = st.groupVoice
                if (!gv.inVoice || gv.participants.isEmpty()) return@update st
                var changed = false
                val nextMap = gv.participants.mapValues { (peerId, p) ->
                    if (peerId == st.myAnonId) {
                        p
                    } else {
                        val lv = levels[peerId] ?: 0f
                        val spk = lv > 0.02f && p.role == VoiceRole.SPEAKER && !p.mutedByHost && peerId !in gv.locallyMutedPeers
                        if (p.isSpeaking != spk || kotlin.math.abs(p.audioLevel - lv) > 0.02f) {
                            changed = true
                            p.copy(isSpeaking = spk, audioLevel = lv)
                        } else {
                            p
                        }
                    }
                }
                if (!changed) st else st.copy(groupVoice = gv.copy(participants = nextMap))
            }
        }
    )

    private val sentBlindReveals = HashSet<String>()
    private val sentCapsuleOpens = HashSet<String>()
    private val attemptedEmbedFallbacks = HashSet<String>()
    private var musicSessionOptedIn = false
    private var lastRemoteMusicSyncMs = 0L
    private var lastAckedIncomingTs = 0L

    private var relayEngine: LiveRelayEngine? = null
    private var timerJob: Job? = null
    private var typingResetJob: Job? = null
    private var vaultMessagesJob: Job? = null
    private var musicSearchJob: Job? = null
    private var directoryPruneJob: Job? = null
    private var groupLifecycleJob: Job? = null
    private var lastTypingSent = false

    init {
        observeLocalPrefs()
        observeEncryptedVault()
        bootstrapRelay()
        startDirectoryPruneLoop()
    }

    private fun startDirectoryPruneLoop() {
        directoryPruneJob?.cancel()
        directoryPruneJob = viewModelScope.launch {
            while (isActive) {
                delay(3000L)
                val cutoff = System.currentTimeMillis() - 11_500L
                _uiState.update { st ->
                    val filtered = st.publicGroups.filter {
                        it.lastSeenMillis >= cutoff && !st.blockedUids.contains(it.hostId)
                    }
                    if (filtered.size == st.publicGroups.size) st else st.copy(publicGroups = filtered)
                }
            }
        }
    }

    fun myResolvedAlias(state: StrangersUiState = _uiState.value): String =
        MemberAliasPalette.resolveAlias(state.myAnonId, state.nickname)

    fun myColorIndex(state: StrangersUiState = _uiState.value): Int =
        MemberAliasPalette.colorIndexForAnonId(state.myAnonId)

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
                    val nextNick = prefs.nickname
                    val nextAlias = MemberAliasPalette.resolveAlias(state.myAnonId, nextNick)
                    val updatedMembers = if (state.activeRoom?.isGroup == true) {
                        state.groupMembers.map {
                            if (it.anonId == state.myAnonId) it.copy(alias = nextAlias) else it
                        }
                    } else state.groupMembers
                    state.copy(
                        nickname = nextNick,
                        groupMembers = updatedMembers,
                        darkMode = prefs.darkMode,
                        soundEnabled = prefs.soundEnabled,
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
        groupLifecycleJob?.cancel()
        groupLifecycleJob = null
        teardownGroupVoiceSession()
        ambientEngine.updateState(AmbientSound.NONE, muted = false, ducked = false)
        streamAudioPlayer.stop()
        musicSearchJob?.cancel()
        musicSessionOptedIn = false
        lastRemoteMusicSyncMs = 0L
        lastAckedIncomingTs = 0L
        sentBlindReveals.clear()
        sentCapsuleOpens.clear()
        attemptedEmbedFallbacks.clear()
    }

    private fun teardownGroupVoiceSession() {
        voiceDuckJob?.cancel()
        voiceDuckJob = null
        pttReleaseJob?.cancel()
        pttReleaseJob = null
        relayEngine?.setGroupVoiceSubscription(false)
        groupVoiceEngine.leaveSession()
        _uiState.update { st ->
            val prev = st.groupVoice
            st.copy(
                groupVoice = GroupVoiceState(
                    myPitchPreset = prev.myPitchPreset,
                    cleanAudioEnabled = prev.cleanAudioEnabled,
                    audioRoute = prev.audioRoute
                )
            )
        }
    }

    private fun noteVoiceActivityForDucking() {
        val cur = _uiState.value.groupVoice
        if (!cur.inVoice || cur.isDeafened) return
        var newlyDucked = false
        if (!cur.isMusicDuckedByVoice) {
            _uiState.update { st ->
                if (!st.groupVoice.inVoice || st.groupVoice.isDeafened) st
                else {
                    newlyDucked = true
                    st.copy(groupVoice = st.groupVoice.copy(isMusicDuckedByVoice = true))
                }
            }
        }
        if (newlyDucked) {
            viewModelScope.launch { refreshAudioEngines() }
        }
        voiceDuckJob?.cancel()
        voiceDuckJob = viewModelScope.launch {
            delay(650L)
            _uiState.update { st ->
                if (!st.groupVoice.isMusicDuckedByVoice) st
                else st.copy(groupVoice = st.groupVoice.copy(isMusicDuckedByVoice = false))
            }
            refreshAudioEngines()
        }
    }

    private fun refreshAudioEngines() {
        val st = _uiState.value
        val music = st.sharedMusic
        val track = music.activeTrack
        val voiceDucked = st.groupVoice.inVoice && st.groupVoice.isMusicDuckedByVoice && !st.groupVoice.isDeafened
        val musicAudible = track != null &&
            music.hasJoinedListening &&
            music.isPlaying &&
            !music.isLocallyMuted &&
            music.embedErrorCode == null

        ambientEngine.updateState(
            sound = st.activeAmbientSound,
            muted = st.isAmbientMutedLocally,
            ducked = musicAudible || voiceDucked
        )

        if (track != null && music.hasJoinedListening && track.sourceType != MusicSourceType.YOUTUBE) {
            streamAudioPlayer.syncState(
                track = track,
                shouldPlay = music.isPlaying,
                targetPositionSec = music.currentEstimatedPositionSec(),
                muted = music.isLocallyMuted,
                ducked = voiceDucked
            )
        } else {
            streamAudioPlayer.stop()
        }
    }

    private fun handleRelayEvent(event: RelayEvent) {
        when (event) {
            is RelayEvent.Matched -> {
                if (_uiState.value.soundEnabled) {
                    chatSoundEngine.playMatchChime()
                }
                enterRoom(event.room)
            }
            is RelayEvent.MessageReceived -> {
                val curState = _uiState.value
                val room = curState.activeRoom ?: return
                if (event.message.roomId != room.id) return
                if (room.isGroup) {
                    val sid = event.message.senderId
                    if (sid in curState.groupMutedIds || sid in curState.blockedUids || sid in curState.groupBannedIds) {
                        return
                    }
                }
                val alreadyExists = curState.messages.any { it.id == event.message.id }
                val updatedList = (curState.messages + event.message)
                    .distinctBy { it.id }
                    .sortedBy { it.createdAtMillis }
                val isPinnedSketch = MessageKind.fromRaw(event.message.kind) == MessageKind.NAPKIN_SKETCH
                _uiState.update { st ->
                    val nextMembers = if (room.isGroup && event.message.senderAlias.isNotBlank()) {
                        val now = System.currentTimeMillis()
                        val exists = st.groupMembers.any { it.anonId == event.message.senderId }
                        if (exists) {
                            st.groupMembers.map {
                                if (it.anonId == event.message.senderId) {
                                    it.copy(
                                        alias = event.message.senderAlias,
                                        colorIndex = event.message.senderColorIndex,
                                        lastHeartbeatMillis = now
                                    )
                                } else it
                            }
                        } else {
                            st.groupMembers + GroupMember(
                                anonId = event.message.senderId,
                                alias = event.message.senderAlias,
                                colorIndex = event.message.senderColorIndex,
                                joinedAtMillis = now,
                                lastHeartbeatMillis = now,
                                isHost = event.message.senderId == room.hostId
                            )
                        }
                    } else st.groupMembers

                    st.copy(
                        messages = updatedList,
                        groupMembers = nextMembers,
                        isStrangerTyping = if (room.isGroup) (st.groupTypingPeers - event.message.senderId).isNotEmpty() else false,
                        groupTypingPeers = if (room.isGroup) (st.groupTypingPeers - event.message.senderId) else st.groupTypingPeers,
                        sketchStrokes = if (isPinnedSketch) emptyList() else st.sketchStrokes,
                        peerSketchCursor = if (isPinnedSketch) null else st.peerSketchCursor
                    )
                }
                if (!alreadyExists && _uiState.value.soundEnabled) {
                    val myAlias = myResolvedAlias()
                    val mentionedMe = room.isGroup && (
                        curState.myAnonId in event.message.mentions ||
                            event.message.text.contains("@$myAlias", ignoreCase = true)
                        )
                    if (mentionedMe) {
                        chatSoundEngine.playMentionChime()
                    } else {
                        chatSoundEngine.playIncomingChime()
                    }
                }
                markLatestIncomingSeenIfVisible()
                viewModelScope.launch {
                    vaultRepository.saveEncryptedMessage(
                        room = _uiState.value.activeRoom ?: room,
                        message = event.message,
                        totalMessageCount = updatedList.size,
                        durationSeconds = _uiState.value.chatSeconds
                    )
                }
            }
            is RelayEvent.PeerSeenReceived -> {
                if (_uiState.value.activeRoom == null) return
                _uiState.update { st ->
                    st.copy(
                        peerLastSeenTs = maxOf(st.peerLastSeenTs, event.seenUpToTs),
                        peerLastSeenMessageId = event.messageId.ifBlank { st.peerLastSeenMessageId },
                        peerSeenAtMillis = event.seenAtMs
                    )
                }
            }
            is RelayEvent.PeerTyping -> {
                _uiState.update { it.copy(isStrangerTyping = event.isTyping) }
            }
            is RelayEvent.GroupBeaconReceived -> {
                _uiState.update { st ->
                    if (st.blockedUids.contains(event.summary.hostId)) return@update st
                    val others = st.publicGroups.filterNot { it.roomId == event.summary.roomId }
                    val merged = (listOf(event.summary) + others)
                        .sortedWith(
                            compareByDescending<GroupRoomSummary> { it.topic == st.topic && st.topic != ChatTopic.ANY }
                                .thenByDescending { it.region == st.region }
                                .thenByDescending { it.memberCount < it.maxMembers }
                                .thenByDescending { it.memberCount }
                                .thenByDescending { it.lastSeenMillis }
                        )
                        .take(40)
                    st.copy(publicGroups = merged)
                }
            }
            is RelayEvent.GroupBeaconClosed -> {
                _uiState.update { st ->
                    st.copy(publicGroups = st.publicGroups.filterNot { it.roomId == event.roomId })
                }
            }
            is RelayEvent.GroupJoinRequestReceived -> {
                handleIncomingGroupJoinRequest(event)
            }
            is RelayEvent.GroupJoined -> {
                if (_uiState.value.soundEnabled) {
                    chatSoundEngine.playMatchChime()
                }
                enterGroupRoom(
                    room = event.room,
                    members = event.members,
                    bannedIds = event.bannedIds,
                    initialAmbient = event.initialAmbient,
                    initialMusic = event.initialMusic,
                    initialVoiceStates = event.initialVoiceStates
                )
            }
            is RelayEvent.GroupJoinRejected -> {
                val msg = when (event.reason) {
                    "FULL" -> "That circle just filled up — join another or start a fresh one."
                    "BANNED" -> "You cannot rejoin this circle."
                    else -> "Could not join that circle right now."
                }
                _uiState.update {
                    it.copy(
                        isJoiningGroup = false,
                        joiningGroupLabel = null,
                        errorBanner = msg,
                        snackbarMessage = msg
                    )
                }
            }
            is RelayEvent.GroupJoinTimedOut -> {
                val st = _uiState.value
                if (event.fallbackCreate) {
                    _uiState.update { it.copy(isJoiningGroup = false, joiningGroupLabel = null) }
                    createGroupRoom(
                        title = "",
                        isPublic = true,
                        maxMembers = 8,
                        topic = st.topic
                    )
                } else {
                    _uiState.update {
                        it.copy(
                            isJoiningGroup = false,
                            joiningGroupLabel = null,
                            snackbarMessage = "No active circle responded for that code right now"
                        )
                    }
                }
            }
            is RelayEvent.GroupMemberJoined -> {
                handleGroupMemberJoined(event.member)
            }
            is RelayEvent.GroupHeartbeatReceived -> {
                handleGroupHeartbeat(
                    member = event.member,
                    listeningMusic = event.listeningMusic,
                    voiceJoined = event.voiceJoined,
                    voiceParticipant = event.voiceParticipant
                )
            }
            is RelayEvent.GroupMemberLeft -> {
                handleGroupMemberLeft(event.senderId, event.alias)
            }
            is RelayEvent.GroupSeenReceived -> {
                val room = _uiState.value.activeRoom ?: return
                if (!room.isGroup) return
                _uiState.update { st ->
                    val prev = st.groupSeenByPeer[event.senderId]
                    val nextTs = maxOf(prev?.seenUpToTs ?: 0L, event.seenUpToTs)
                    val entry = GroupSeenEntry(
                        peerId = event.senderId,
                        alias = event.senderAlias,
                        seenUpToTs = nextTs,
                        seenAtMillis = event.seenAtMs
                    )
                    st.copy(groupSeenByPeer = st.groupSeenByPeer + (event.senderId to entry))
                }
            }
            is RelayEvent.GroupPeerTyping -> {
                val room = _uiState.value.activeRoom ?: return
                if (!room.isGroup) return
                if (event.senderId in _uiState.value.groupMutedIds || event.senderId in _uiState.value.blockedUids) return
                _uiState.update { st ->
                    val nextMap = if (event.isTyping) {
                        st.groupTypingPeers + (event.senderId to event.senderAlias)
                    } else {
                        st.groupTypingPeers - event.senderId
                    }
                    st.copy(
                        groupTypingPeers = nextMap,
                        isStrangerTyping = nextMap.isNotEmpty()
                    )
                }
            }
            is RelayEvent.GroupModKickReceived -> {
                handleGroupModKick(event)
            }
            is RelayEvent.GroupVoteKickReceived -> {
                handleGroupVoteKick(event)
            }
            is RelayEvent.GroupVoiceStateReceived -> {
                handleRemoteVoiceState(event)
            }
            is RelayEvent.GroupVoiceModReceived -> {
                handleRemoteVoiceMod(event)
            }
            is RelayEvent.GroupVoiceFrameReceived -> {
                handleRemoteVoiceFrame(event)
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
                refreshAudioEngines()
            }
            is RelayEvent.MusicSyncReceived -> {
                if (_uiState.value.activeRoom == null) return
                lastRemoteMusicSyncMs = System.currentTimeMillis()
                when (event.action) {
                    MusicSyncAction.STOP -> {
                        _uiState.update { st ->
                            st.copy(
                                sharedMusic = SharedMusicState(),
                                snackbarMessage = if (st.sharedMusic.activeTrack != null)
                                    "Stranger ended the shared listening session"
                                else st.snackbarMessage
                            )
                        }
                        refreshAudioEngines()
                    }
                    MusicSyncAction.CUE -> {
                        val incomingTrack = event.track ?: return
                        val autoJoined = musicSessionOptedIn
                        _uiState.update { st ->
                            st.copy(
                                sharedMusic = SharedMusicState(
                                    activeTrack = incomingTrack,
                                    isPlaying = event.isPlaying,
                                    anchorPositionSec = event.positionSec,
                                    anchorEpochMs = event.updatedAtMs,
                                    initiatedByMe = false,
                                    hasJoinedListening = autoJoined,
                                    peerListening = true,
                                    isLocallyMuted = st.sharedMusic.isLocallyMuted,
                                    isExpanded = st.sharedMusic.isExpanded && incomingTrack.sourceType == MusicSourceType.YOUTUBE,
                                    embedErrorCode = null,
                                    commandNonce = st.sharedMusic.commandNonce + 1L
                                )
                            )
                        }
                        if (autoJoined) {
                            relayEngine?.sendMusicJoin(true)
                        }
                        refreshAudioEngines()
                    }
                    MusicSyncAction.PLAY, MusicSyncAction.PAUSE, MusicSyncAction.SEEK -> {
                        _uiState.update { st ->
                            val curTrack = event.track ?: st.sharedMusic.activeTrack ?: return
                            st.copy(
                                sharedMusic = st.sharedMusic.copy(
                                    activeTrack = curTrack,
                                    isPlaying = event.isPlaying,
                                    anchorPositionSec = event.positionSec,
                                    anchorEpochMs = event.updatedAtMs,
                                    peerListening = true,
                                    commandNonce = st.sharedMusic.commandNonce + 1L
                                )
                            )
                        }
                        refreshAudioEngines()
                    }
                }
            }
            is RelayEvent.MusicJoinReceived -> {
                if (_uiState.value.activeRoom == null) return
                _uiState.update { st ->
                    if (st.sharedMusic.activeTrack == null) st
                    else {
                        val nextListeners = if (event.joined) {
                            st.groupMusicListeners + event.senderId
                        } else {
                            st.groupMusicListeners - event.senderId
                        }
                        val count = if (st.activeRoom?.isGroup == true) {
                            (if (st.sharedMusic.hasJoinedListening) 1 else 0) +
                                nextListeners.count { id -> id != st.myAnonId && st.groupMembers.any { it.anonId == id } }
                        } else 0
                        st.copy(
                            groupMusicListeners = nextListeners,
                            sharedMusic = st.sharedMusic.copy(
                                peerListening = if (st.activeRoom?.isGroup == true) nextListeners.isNotEmpty() else event.joined,
                                listenerCount = count
                            ),
                            snackbarMessage = if (event.joined && !st.sharedMusic.peerListening)
                                if (st.activeRoom?.isGroup == true) "A circle member tuned into the track"
                                else "Stranger tuned into the track with you"
                            else st.snackbarMessage
                        )
                    }
                }
                val cur = _uiState.value.sharedMusic
                val track = cur.activeTrack
                if (event.joined && track != null && cur.hasJoinedListening && track.sourceType != MusicSourceType.RADIO) {
                    val livePos = currentLiveMusicPositionSec()
                    val now = System.currentTimeMillis()
                    relayEngine?.sendMusicSync(
                        action = MusicSyncAction.SEEK,
                        track = track,
                        isPlaying = cur.isPlaying,
                        positionSec = livePos,
                        updatedAtMs = now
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
        refreshAudioEngines()
    }

    fun toggleLocalAmbientMute() {
        val state = _uiState.value
        if (state.activeAmbientSound == AmbientSound.NONE) {
            openAmbientSheet()
            return
        }
        val nextMuted = !state.isAmbientMutedLocally
        _uiState.update { it.copy(isAmbientMutedLocally = nextMuted) }
        refreshAudioEngines()
    }

    // --- Shared Listening Room (Free Co-DJ YouTube, Live Radio & Song Previews) ---

    fun openMusicDeckSheet() {
        _uiState.update {
            it.copy(
                showIcebreakerSheet = false,
                showMusicDeckSheet = true,
                musicSearchError = null
            )
        }
    }

    fun closeMusicDeckSheet() {
        _uiState.update {
            it.copy(
                showMusicDeckSheet = false,
                musicSearchError = null
            )
        }
    }

    fun searchOrCueYouTube(rawInput: String) {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        if (YouTubeUrlParser.extractVideoId(trimmed) != null) {
            cueYouTubeUrl(trimmed)
            return
        }
        musicSearchJob?.cancel()
        _uiState.update { it.copy(isMusicSearching = true, musicSearchError = null) }
        musicSearchJob = viewModelScope.launch {
            val results = musicDiscovery.searchYouTubeSongs(trimmed)
            _uiState.update {
                it.copy(
                    isMusicSearching = false,
                    youtubeSearchResults = results,
                    musicSearchError = if (results.isEmpty())
                        "Couldn't reach YouTube search right now — paste any YouTube link or try Full Songs"
                    else null
                )
            }
        }
    }

    fun cueYouTubeUrl(rawUrl: String) {
        if (_uiState.value.activeRoom == null) return
        musicSearchJob?.cancel()
        _uiState.update { it.copy(isMusicSearching = true, musicSearchError = null) }
        musicSearchJob = viewModelScope.launch {
            val resolved = musicDiscovery.resolveYouTubeUrl(rawUrl)
            if (resolved == null) {
                _uiState.update {
                    it.copy(
                        isMusicSearching = false,
                        musicSearchError = "Enter a song name to search or paste a valid YouTube link"
                    )
                }
            } else {
                _uiState.update { it.copy(isMusicSearching = false, musicSearchError = null) }
                cueSharedTrack(resolved)
            }
        }
    }

    fun searchRadioStations(query: String) {
        musicSearchJob?.cancel()
        _uiState.update { it.copy(isMusicSearching = true, musicSearchError = null) }
        musicSearchJob = viewModelScope.launch {
            val results = musicDiscovery.searchRadioStations(query)
            _uiState.update {
                it.copy(
                    isMusicSearching = false,
                    radioSearchResults = results,
                    musicSearchError = if (results.isEmpty()) "No HTTPS radio streams matched \"$query\"" else null
                )
            }
        }
    }

    fun searchSongPreviews(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        musicSearchJob?.cancel()
        _uiState.update { it.copy(isMusicSearching = true, musicSearchError = null) }
        musicSearchJob = viewModelScope.launch {
            val results = musicDiscovery.searchFullAudioTracks(trimmed)
            _uiState.update {
                it.copy(
                    isMusicSearching = false,
                    songPreviewResults = results,
                    musicSearchError = if (results.isEmpty())
                        "No full-length audio streams matched \"$trimmed\" — search any song in the YouTube tab!"
                    else null
                )
            }
        }
    }

    fun cueSharedTrack(track: SharedTrack) {
        val state = _uiState.value
        val engine = relayEngine ?: return
        if (state.activeRoom == null) return

        val freshTrack = track.copy(trackId = CodeGenerator.trackId())
        val now = System.currentTimeMillis()
        musicSessionOptedIn = true

        val sent = engine.sendMusicSync(
            action = MusicSyncAction.CUE,
            track = freshTrack,
            isPlaying = true,
            positionSec = 0.0,
            updatedAtMs = now
        )
        if (!sent) {
            _uiState.update { it.copy(snackbarMessage = "Reconnecting to live relay… try again") }
            return
        }
        engine.sendMusicJoin(true)

        _uiState.update { st ->
            st.copy(
                sharedMusic = SharedMusicState(
                    activeTrack = freshTrack,
                    isPlaying = true,
                    anchorPositionSec = 0.0,
                    anchorEpochMs = now,
                    initiatedByMe = true,
                    hasJoinedListening = true,
                    peerListening = st.sharedMusic.peerListening,
                    isLocallyMuted = false,
                    isExpanded = st.sharedMusic.isExpanded && freshTrack.sourceType == MusicSourceType.YOUTUBE,
                    embedErrorCode = null,
                    commandNonce = st.sharedMusic.commandNonce + 1L
                ),
                showMusicDeckSheet = false,
                musicSearchError = null
            )
        }
        refreshAudioEngines()

        // Drop encrypted metadata-only keepsake card into chat & local vault (zero audio bytes saved)
        val keepsakeJson = RitualPayloadCodec.encodeSharedTrack(freshTrack)
        sendMessage(overrideText = keepsakeJson, kind = MessageKind.SHARED_TRACK)
    }

    fun joinSharedListening() {
        val cur = _uiState.value.sharedMusic
        if (cur.activeTrack == null) return
        musicSessionOptedIn = true
        _uiState.update { st ->
            st.copy(
                sharedMusic = st.sharedMusic.copy(
                    hasJoinedListening = true,
                    isLocallyMuted = false,
                    commandNonce = st.sharedMusic.commandNonce + 1L
                )
            )
        }
        relayEngine?.sendMusicJoin(true)
        refreshAudioEngines()
    }

    private fun currentLiveMusicPositionSec(): Double {
        val cur = _uiState.value.sharedMusic
        val track = cur.activeTrack ?: return 0.0
        return when (track.sourceType) {
            MusicSourceType.RADIO -> 0.0
            MusicSourceType.PREVIEW -> {
                val nativeSec = streamAudioPlayer.currentPositionSec()
                if (nativeSec > 0.1) nativeSec else cur.currentEstimatedPositionSec()
            }
            MusicSourceType.YOUTUBE -> cur.currentEstimatedPositionSec()
        }
    }

    fun toggleSharedMusicPlayPause() {
        val cur = _uiState.value.sharedMusic
        val track = cur.activeTrack ?: return
        val nextPlaying = !cur.isPlaying
        val pos = currentLiveMusicPositionSec()
        val now = System.currentTimeMillis()

        _uiState.update { st ->
            st.copy(
                sharedMusic = st.sharedMusic.copy(
                    isPlaying = nextPlaying,
                    anchorPositionSec = pos,
                    anchorEpochMs = now,
                    commandNonce = st.sharedMusic.commandNonce + 1L
                )
            )
        }
        relayEngine?.sendMusicSync(
            action = if (nextPlaying) MusicSyncAction.PLAY else MusicSyncAction.PAUSE,
            track = track,
            isPlaying = nextPlaying,
            positionSec = pos,
            updatedAtMs = now
        )
        refreshAudioEngines()
    }

    fun toggleLocalMusicMute() {
        val cur = _uiState.value.sharedMusic
        if (cur.activeTrack == null) return
        val nextMuted = !cur.isLocallyMuted
        _uiState.update { st ->
            st.copy(
                sharedMusic = st.sharedMusic.copy(
                    isLocallyMuted = nextMuted,
                    commandNonce = st.sharedMusic.commandNonce + 1L
                )
            )
        }
        refreshAudioEngines()
    }

    fun toggleMusicVideoExpanded() {
        _uiState.update { st ->
            st.copy(
                sharedMusic = st.sharedMusic.copy(isExpanded = !st.sharedMusic.isExpanded)
            )
        }
    }

    fun stopSharedMusic() {
        val cur = _uiState.value.sharedMusic
        val wasJoined = cur.hasJoinedListening
        _uiState.update { st ->
            st.copy(
                sharedMusic = SharedMusicState(),
                showMusicDeckSheet = false
            )
        }
        refreshAudioEngines()
        if (wasJoined) {
            relayEngine?.sendMusicSync(
                action = MusicSyncAction.STOP,
                track = null,
                isPlaying = false,
                positionSec = 0.0
            )
        } else {
            relayEngine?.sendMusicJoin(false)
        }
    }

    fun onYouTubeUserStateChange(isPlaying: Boolean, positionSec: Double) {
        val now = System.currentTimeMillis()
        if (now - lastRemoteMusicSyncMs < 950L) return
        val cur = _uiState.value.sharedMusic
        val track = cur.activeTrack ?: return
        if (track.sourceType != MusicSourceType.YOUTUBE || !cur.hasJoinedListening) return

        val drift = kotlin.math.abs(cur.currentEstimatedPositionSec(now) - positionSec)
        if (cur.isPlaying == isPlaying && drift < 2.5) return

        _uiState.update { st ->
            st.copy(
                sharedMusic = st.sharedMusic.copy(
                    isPlaying = isPlaying,
                    anchorPositionSec = positionSec,
                    anchorEpochMs = now
                )
            )
        }
        val action = when {
            cur.isPlaying != isPlaying -> if (isPlaying) MusicSyncAction.PLAY else MusicSyncAction.PAUSE
            else -> MusicSyncAction.SEEK
        }
        relayEngine?.sendMusicSync(
            action = action,
            track = track,
            isPlaying = isPlaying,
            positionSec = positionSec,
            updatedAtMs = now
        )
        refreshAudioEngines()
    }

    fun onYouTubeEmbedError(errorCode: Int) {
        val cur = _uiState.value.sharedMusic
        val blockedTrack = cur.activeTrack
        if (blockedTrack == null || blockedTrack.sourceType != MusicSourceType.YOUTUBE) return

        val isRestriction = errorCode == 101 || errorCode == 150
        val shouldAutoHeal = isRestriction &&
            (cur.initiatedByMe || !cur.peerListening) &&
            attemptedEmbedFallbacks.add(blockedTrack.mediaRef)

        if (shouldAutoHeal) {
            viewModelScope.launch {
                val alt = musicDiscovery.findPlayableYouTubeAlternative(blockedTrack)
                if (alt != null && _uiState.value.sharedMusic.activeTrack?.mediaRef == blockedTrack.mediaRef) {
                    swapToPlayableYouTubeTrack(alt)
                } else {
                    markYouTubeEmbedBlocked(errorCode)
                }
            }
            return
        }

        markYouTubeEmbedBlocked(errorCode)
    }

    fun retryPlayableYouTubeVersion() {
        val blockedTrack = _uiState.value.sharedMusic.activeTrack ?: return
        if (blockedTrack.sourceType != MusicSourceType.YOUTUBE) return
        viewModelScope.launch {
            _uiState.update { it.copy(snackbarMessage = "Finding embed-ready full audio version…") }
            val alt = musicDiscovery.findPlayableYouTubeAlternative(blockedTrack)
            if (alt != null) {
                attemptedEmbedFallbacks.add(alt.mediaRef)
                swapToPlayableYouTubeTrack(alt)
            } else {
                _uiState.update {
                    it.copy(snackbarMessage = "No alternate embed found — search another version in YouTube deck")
                }
                openMusicDeckSheet()
            }
        }
    }

    private fun swapToPlayableYouTubeTrack(playable: SharedTrack) {
        val engine = relayEngine ?: return
        if (_uiState.value.activeRoom == null) return
        val freshTrack = playable.copy(trackId = CodeGenerator.trackId())
        val now = System.currentTimeMillis()
        musicSessionOptedIn = true

        engine.sendMusicSync(
            action = MusicSyncAction.CUE,
            track = freshTrack,
            isPlaying = true,
            positionSec = 0.0,
            updatedAtMs = now
        )
        engine.sendMusicJoin(true)

        _uiState.update { st ->
            st.copy(
                sharedMusic = st.sharedMusic.copy(
                    activeTrack = freshTrack,
                    isPlaying = true,
                    anchorPositionSec = 0.0,
                    anchorEpochMs = now,
                    hasJoinedListening = true,
                    embedErrorCode = null,
                    commandNonce = st.sharedMusic.commandNonce + 1L
                ),
                snackbarMessage = "Switched to playable full-song audio version"
            )
        }
        refreshAudioEngines()
    }

    private fun markYouTubeEmbedBlocked(errorCode: Int) {
        _uiState.update { st ->
            if (st.sharedMusic.activeTrack?.sourceType != MusicSourceType.YOUTUBE) st
            else st.copy(
                sharedMusic = st.sharedMusic.copy(
                    embedErrorCode = errorCode,
                    isPlaying = false
                )
            )
        }
        refreshAudioEngines()
    }

    fun onYouTubeMetaResolved(videoId: String, title: String, author: String) {
        _uiState.update { st ->
            val curTrack = st.sharedMusic.activeTrack ?: return@update st
            if (curTrack.sourceType != MusicSourceType.YOUTUBE || curTrack.mediaRef != videoId) return@update st
            if (curTrack.title != "YouTube Music Session") return@update st
            st.copy(
                sharedMusic = st.sharedMusic.copy(
                    activeTrack = curTrack.copy(
                        title = title.take(160),
                        artist = author.ifBlank { "YouTube" }.take(120)
                    )
                )
            )
        }
    }

    private fun onNativePreviewEnded() {
        _uiState.update { st ->
            val track = st.sharedMusic.activeTrack ?: return@update st
            if (track.sourceType != MusicSourceType.PREVIEW) return@update st
            st.copy(
                sharedMusic = st.sharedMusic.copy(
                    isPlaying = false,
                    anchorPositionSec = 0.0,
                    anchorEpochMs = System.currentTimeMillis()
                )
            )
        }
        refreshAudioEngines()
    }

    // --- Navigation ---
    fun navigateHome() {
        if (_uiState.value.destination == AppDestination.SEARCHING) {
            cancelSearch()
            return
        }
        relayEngine?.cancelGroupJoinHandshake()
        resetRoomRitualMemory()
        vaultMessagesJob?.cancel()
        _uiState.update {
            it.copy(
                destination = AppDestination.HOME,
                isJoiningGroup = false,
                joiningGroupLabel = null,
                selectedVaultRoomId = null,
                selectedVaultMessages = emptyList(),
                errorBanner = null
            )
        }
    }

    fun openGroupsTab() {
        if (_uiState.value.destination == AppDestination.SEARCHING) {
            relayEngine?.cancelSearch()
            timerJob?.cancel()
        }
        vaultMessagesJob?.cancel()
        _uiState.update {
            it.copy(
                destination = AppDestination.GROUPS,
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

    fun toggleSoundEnabled() {
        val nextSound = !_uiState.value.soundEnabled
        _uiState.update {
            it.copy(
                soundEnabled = nextSound,
                snackbarMessage = if (nextSound) "Notification sounds turned on" else "Notification sounds muted"
            )
        }
        if (nextSound) {
            chatSoundEngine.playOutgoingTick()
        }
        viewModelScope.launch { prefsStore.setSoundEnabled(nextSound) }
    }

    fun onAppForegroundChanged(inForeground: Boolean) {
        _uiState.update { it.copy(isAppInForeground = inForeground) }
        if (inForeground) {
            markLatestIncomingSeenIfVisible()
        }
    }

    fun startReplyTo(message: ChatMessage) {
        val kind = MessageKind.fromRaw(message.kind)
        if (kind == MessageKind.SYSTEM) return
        _uiState.update { it.copy(replyingTo = message) }
    }

    fun cancelReply() {
        _uiState.update { it.copy(replyingTo = null) }
    }

    private fun markLatestIncomingSeenIfVisible() {
        val state = _uiState.value
        val engine = relayEngine ?: return
        val room = state.activeRoom ?: return
        if (state.destination != AppDestination.CHAT || !state.isAppInForeground) {
            return
        }
        val latestIncoming = state.messages.lastOrNull {
            !it.isMine &&
                it.senderId != state.myAnonId &&
                MessageKind.fromRaw(it.kind) != MessageKind.SYSTEM
        } ?: return
        val ts = latestIncoming.createdAtMillis
        if (ts <= lastAckedIncomingTs) return
        lastAckedIncomingTs = ts
        val now = System.currentTimeMillis()
        if (room.isGroup) {
            engine.sendGroupSeen(
                senderAlias = myResolvedAlias(state),
                messageId = latestIncoming.id,
                seenUpToTs = ts,
                seenAtMs = now
            )
        } else {
            engine.sendMessageSeen(
                messageId = latestIncoming.id,
                seenUpToTs = ts,
                seenAtMs = now
            )
        }
    }

    fun updateNickname(raw: String) {
        val clean = MemberAliasPalette.sanitizeNickname(raw)
        _uiState.update { st ->
            val nextAlias = MemberAliasPalette.resolveAlias(st.myAnonId, clean)
            val updatedMembers = if (st.activeRoom?.isGroup == true) {
                st.groupMembers.map {
                    if (it.anonId == st.myAnonId) it.copy(alias = nextAlias) else it
                }
            } else st.groupMembers
            st.copy(nickname = clean, groupMembers = updatedMembers)
        }
        viewModelScope.launch { prefsStore.setNickname(clean) }
    }

    fun clearNickname() {
        updateNickname("")
        _uiState.update {
            it.copy(snackbarMessage = "Using auto alias: ${MemberAliasPalette.autoAliasForAnonId(it.myAnonId)}")
        }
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
                replyingTo = null,
                peerLastSeenTs = 0L,
                peerLastSeenMessageId = "",
                peerSeenAtMillis = 0L,
                blindCards = emptyList(),
                trustCapsules = emptyList(),
                sketchStrokes = emptyList(),
                peerSketchOpen = false,
                peerSketchCursor = null,
                activeAmbientSound = AmbientSound.NONE,
                ambientChangedByPeer = false,
                isAmbientMutedLocally = false,
                sharedMusic = SharedMusicState(),
                showMusicDeckSheet = false,
                musicSearchError = null,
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
                replyingTo = null,
                peerLastSeenTs = 0L,
                peerLastSeenMessageId = "",
                peerSeenAtMillis = 0L,
                blindCards = emptyList(),
                trustCapsules = emptyList(),
                sketchStrokes = emptyList(),
                peerSketchOpen = false,
                peerSketchCursor = null,
                activeAmbientSound = AmbientSound.NONE,
                ambientChangedByPeer = false,
                isAmbientMutedLocally = false,
                sharedMusic = SharedMusicState(),
                showMusicDeckSheet = false,
                musicSearchError = null,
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

    // --- Active Chat Room & Stranger Group Circles ---
    private fun enterRoom(room: ChatRoom) {
        resetRoomRitualMemory()
        timerJob?.cancel()
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT,
                activeTicketId = null,
                activeTicketCode = null,
                activeReconnectCode = null,
                isJoiningGroup = false,
                joiningGroupLabel = null,
                groupMembers = emptyList(),
                groupBannedIds = emptySet(),
                groupMutedIds = emptySet(),
                groupVoteKicks = emptyMap(),
                groupSeenByPeer = emptyMap(),
                groupTypingPeers = emptyMap(),
                groupMusicListeners = emptySet(),
                showCreateGroupSheet = false,
                showGroupMembersSheet = false,
                reportTargetOverride = null,
                activeRoomId = room.id,
                activeRoom = room,
                messages = emptyList(),
                replyingTo = null,
                peerLastSeenTs = 0L,
                peerLastSeenMessageId = "",
                peerSeenAtMillis = 0L,
                blindCards = emptyList(),
                trustCapsules = emptyList(),
                sketchStrokes = emptyList(),
                peerSketchOpen = false,
                peerSketchCursor = null,
                activeAmbientSound = AmbientSound.NONE,
                ambientChangedByPeer = false,
                isAmbientMutedLocally = false,
                sharedMusic = SharedMusicState(),
                showMusicDeckSheet = false,
                musicSearchError = null,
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

    // --- Group Circle Actions & Lifecycle ---

    fun openCreateGroupSheet() {
        _uiState.update { it.copy(showCreateGroupSheet = true, errorBanner = null) }
    }

    fun closeCreateGroupSheet() {
        _uiState.update { it.copy(showCreateGroupSheet = false) }
    }

    fun openGroupMembersSheet() {
        if (_uiState.value.activeRoom?.isGroup == true) {
            _uiState.update { it.copy(showGroupMembersSheet = true) }
        }
    }

    fun closeGroupMembersSheet() {
        _uiState.update { it.copy(showGroupMembersSheet = false) }
    }

    fun createGroupRoom(
        title: String,
        isPublic: Boolean,
        maxMembers: Int,
        topic: ChatTopic,
    ) {
        val state = _uiState.value
        val engine = relayEngine ?: return
        val now = System.currentTimeMillis()
        val roomCode = CodeGenerator.returnCode()
        val cleanMax = maxMembers.coerceIn(3, 12)
        val cleanTitle = MemberAliasPalette.sanitizeGroupTitle(title, topic)
        val myAlias = myResolvedAlias(state)
        val myColor = myColorIndex(state)

        val selfMember = GroupMember(
            anonId = state.myAnonId,
            alias = myAlias,
            colorIndex = myColor,
            joinedAtMillis = now,
            lastHeartbeatMillis = now,
            isHost = true
        )

        val room = ChatRoom(
            id = CodeGenerator.groupRoomId(),
            participantUids = listOf(state.myAnonId),
            status = "ACTIVE",
            region = state.region.name,
            language = state.language.name,
            topic = topic.name,
            reconnectCode = roomCode,
            roomKeyBase64 = CodeGenerator.generateRoomKeyBase64(),
            createdAtMillis = now,
            isGroup = true,
            title = cleanTitle,
            isPublic = isPublic,
            maxMembers = cleanMax,
            hostId = state.myAnonId,
            peakMembers = 1
        )

        engine.hostCreateGroupRoom(room)
        if (state.soundEnabled) {
            chatSoundEngine.playMatchChime()
        }
        enterGroupRoom(
            room = room,
            members = listOf(selfMember),
            bannedIds = emptySet(),
            initialAmbient = AmbientSound.NONE,
            initialMusic = null
        )
        if (isPublic) {
            engine.publishPublicGroupBeacon(
                room = room,
                hostAlias = myAlias,
                memberCount = 1,
                activeMusicTitle = ""
            )
            // Also mirror our own public circle in local directory when viewing Groups later
            val summary = GroupRoomSummary(
                roomId = room.id,
                groupCode = room.reconnectCode,
                title = room.title,
                region = state.region,
                language = state.language,
                topic = topic,
                hostId = state.myAnonId,
                hostAlias = myAlias,
                maxMembers = cleanMax,
                memberCount = 1
            )
            _uiState.update { st ->
                st.copy(publicGroups = listOf(summary) + st.publicGroups.filterNot { it.roomId == room.id })
            }
        }
    }

    fun quickJoinGroup() {
        val state = _uiState.value
        val engine = relayEngine ?: return
        if (state.isJoiningGroup) return
        val cutoff = System.currentTimeMillis() - 11_500L
        val openRooms = state.publicGroups.filter { g ->
            g.lastSeenMillis >= cutoff &&
                g.memberCount < g.maxMembers &&
                !state.blockedUids.contains(g.hostId)
        }
        val candidate = openRooms.firstOrNull { g ->
            val regionOk = state.region == g.region || state.region == Region.GLOBAL || g.region == Region.GLOBAL
            val langOk = state.language == ChatLanguage.BOTH || g.language == ChatLanguage.BOTH || state.language == g.language
            val topicOk = state.topic == ChatTopic.ANY || g.topic == state.topic
            regionOk && langOk && topicOk
        } ?: openRooms.firstOrNull()

        if (candidate != null) {
            _uiState.update {
                it.copy(
                    isJoiningGroup = true,
                    joiningGroupLabel = "Joining ${candidate.title} (#${candidate.groupCode})…",
                    errorBanner = null
                )
            }
            engine.requestJoinPublicGroup(
                summary = candidate,
                myAlias = myResolvedAlias(state),
                myColorIndex = myColorIndex(state),
                fallbackCreate = true
            )
        } else {
            createGroupRoom(
                title = "",
                isPublic = true,
                maxMembers = 8,
                topic = state.topic
            )
        }
    }

    fun joinPublicGroup(summary: GroupRoomSummary) {
        val state = _uiState.value
        val engine = relayEngine ?: return
        if (state.isJoiningGroup) return
        if (summary.memberCount >= summary.maxMembers) {
            _uiState.update { it.copy(snackbarMessage = "That circle is full (${summary.memberCount}/${summary.maxMembers})") }
            return
        }
        _uiState.update {
            it.copy(
                isJoiningGroup = true,
                joiningGroupLabel = "Joining ${summary.title} (#${summary.groupCode})…",
                errorBanner = null
            )
        }
        engine.requestJoinPublicGroup(
            summary = summary,
            myAlias = myResolvedAlias(state),
            myColorIndex = myColorIndex(state),
            fallbackCreate = false
        )
    }

    fun joinGroupByCode(rawCode: String) {
        val cleanCode = CodeGenerator.normalizeCode(rawCode)
        if (cleanCode.length != 6) {
            _uiState.update { it.copy(errorBanner = "Enter a valid 6-character Circle Code") }
            return
        }
        val state = _uiState.value
        val engine = relayEngine ?: return
        val activeRoom = state.activeRoom
        if (activeRoom != null && activeRoom.isGroup && activeRoom.reconnectCode == cleanCode) {
            _uiState.update { it.copy(destination = AppDestination.CHAT) }
            return
        }
        val knownPublic = state.publicGroups.firstOrNull { it.groupCode == cleanCode }
        _uiState.update {
            it.copy(
                destination = if (it.destination == AppDestination.CHAT) it.destination else AppDestination.GROUPS,
                isJoiningGroup = true,
                joiningGroupLabel = "Connecting to circle #$cleanCode…",
                errorBanner = null
            )
        }
        engine.requestJoinGroupByCode(
            code = cleanCode,
            myAlias = myResolvedAlias(state),
            myColorIndex = myColorIndex(state),
            knownHostId = knownPublic?.hostId,
            knownRoomId = knownPublic?.roomId
        )
    }

    fun cancelGroupJoin() {
        relayEngine?.cancelGroupJoinHandshake()
        _uiState.update {
            it.copy(
                isJoiningGroup = false,
                joiningGroupLabel = null
            )
        }
    }

    private fun enterGroupRoom(
        room: ChatRoom,
        members: List<GroupMember>,
        bannedIds: Set<String>,
        initialAmbient: AmbientSound,
        initialMusic: RelayEvent.MusicSyncReceived?,
        initialVoiceStates: List<VoiceParticipant> = emptyList(),
    ) {
        resetRoomRitualMemory()
        timerJob?.cancel()

        val initialSharedMusic = if (initialMusic?.track != null) {
            SharedMusicState(
                activeTrack = initialMusic.track,
                isPlaying = initialMusic.isPlaying,
                anchorPositionSec = initialMusic.positionSec,
                anchorEpochMs = initialMusic.updatedAtMs,
                initiatedByMe = false,
                hasJoinedListening = false,
                peerListening = true,
                listenerCount = 1
            )
        } else {
            SharedMusicState()
        }

        val initialVoiceMap = initialVoiceStates
            .filter { it.anonId.isNotBlank() && it.anonId !in bannedIds }
            .associateBy { it.anonId }

        val welcomeSystemMsg = ChatMessage(
            id = CodeGenerator.messageId(),
            roomId = room.id,
            senderId = "system",
            isMine = false,
            text = if (room.hostId == _uiState.value.myAnonId)
                "Circle \"${room.title}\" is live · Share code #${room.reconnectCode} (up to ${room.maxMembers} people)"
            else
                "Joined \"${room.title}\" (#${room.reconnectCode}) as ${myResolvedAlias()}",
            kind = MessageKind.SYSTEM.name,
            createdAtMillis = System.currentTimeMillis()
        )

        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT,
                activeTicketId = null,
                activeTicketCode = null,
                activeReconnectCode = null,
                isJoiningGroup = false,
                joiningGroupLabel = null,
                showCreateGroupSheet = false,
                showGroupMembersSheet = false,
                reportTargetOverride = null,
                activeRoomId = room.id,
                activeRoom = room.copy(peakMembers = maxOf(room.peakMembers, members.size)),
                groupMembers = members,
                groupBannedIds = bannedIds,
                groupMutedIds = emptySet(),
                groupVoteKicks = emptyMap(),
                groupSeenByPeer = emptyMap(),
                groupTypingPeers = emptyMap(),
                groupMusicListeners = if (initialMusic?.track != null && room.hostId.isNotBlank()) setOf(room.hostId) else emptySet(),
                groupVoice = it.groupVoice.copy(
                    inVoice = false,
                    myRole = VoiceRole.LISTENER,
                    myMicMode = VoiceMicMode.MUTED,
                    isPttPressed = false,
                    isDeafened = false,
                    mutedByHost = false,
                    myAudioLevel = 0f,
                    isMySpeaking = false,
                    isMusicDuckedByVoice = false,
                    participants = initialVoiceMap,
                    localPeerVolumes = emptyMap(),
                    locallyMutedPeers = emptySet(),
                    showStageSheet = false
                ),
                messages = listOf(welcomeSystemMsg),
                replyingTo = null,
                peerLastSeenTs = 0L,
                peerLastSeenMessageId = "",
                peerSeenAtMillis = 0L,
                blindCards = emptyList(),
                trustCapsules = emptyList(),
                sketchStrokes = emptyList(),
                peerSketchOpen = false,
                peerSketchCursor = null,
                activeAmbientSound = initialAmbient,
                ambientChangedByPeer = initialAmbient != AmbientSound.NONE,
                isAmbientMutedLocally = false,
                sharedMusic = initialSharedMusic,
                showMusicDeckSheet = false,
                musicSearchError = null,
                chatSeconds = 0L,
                isStrangerTyping = false
            )
        }
        refreshAudioEngines()
        startChatTimer()
        startGroupLifecycleLoop()
        viewModelScope.launch {
            prefsStore.incrementTotalChats()
            vaultRepository.ensureSessionSaved(room)
        }
    }

    private fun startGroupLifecycleLoop() {
        groupLifecycleJob?.cancel()
        groupLifecycleJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                delay(2000L)
                tick++
                val state = _uiState.value
                val room = state.activeRoom ?: break
                if (!room.isGroup || state.destination != AppDestination.CHAT) break
                val engine = relayEngine ?: continue

                val now = System.currentTimeMillis()
                val myId = state.myAnonId
                val myAlias = myResolvedAlias(state)
                val myColor = myColorIndex(state)
                val myEntry = state.groupMembers.firstOrNull { it.anonId == myId }
                val isHost = room.hostId == myId
                val listeningMusic = state.sharedMusic.activeTrack != null && state.sharedMusic.hasJoinedListening
                val gv = state.groupVoice
                val selfVoice = if (gv.inVoice) {
                    VoiceParticipant(
                        anonId = myId,
                        alias = myAlias,
                        colorIndex = myColor,
                        role = gv.myRole,
                        micMode = gv.myMicMode,
                        pitchPreset = gv.myPitchPreset,
                        isSpeaking = gv.isMySpeaking && gv.myRole == VoiceRole.SPEAKER && !gv.mutedByHost,
                        audioLevel = gv.myAudioLevel,
                        mutedByHost = gv.mutedByHost,
                        updatedAtMillis = now
                    )
                } else null

                // Refresh our own heartbeat locally and broadcast every ~2-4s (includes voice presence)
                engine.sendGroupHeartbeat(
                    alias = myAlias,
                    colorIndex = myColor,
                    joinedAtMillis = myEntry?.joinedAtMillis ?: room.createdAtMillis,
                    isHost = isHost,
                    listeningMusic = listeningMusic,
                    inVoice = gv.inVoice,
                    voiceParticipant = selfVoice
                )

                // Prune disconnected members (> 10.5s without heartbeat) & run deterministic host failover
                pruneStaleGroupMembersAndFailover(now)

                // Broadcast public directory beacon every 4s when we are the host of a public circle
                val freshState = _uiState.value
                val freshRoom = freshState.activeRoom
                if (tick % 2 == 0 && freshRoom != null && freshRoom.isGroup && freshRoom.isPublic && freshRoom.hostId == myId) {
                    val voiceCount = freshState.groupVoice.participants.size
                    engine.publishPublicGroupBeacon(
                        room = freshRoom,
                        hostAlias = myAlias,
                        memberCount = freshState.groupMembers.size.coerceAtLeast(1),
                        activeMusicTitle = freshState.sharedMusic.activeTrack?.title.orEmpty(),
                        voiceCount = voiceCount
                    )
                }
            }
        }
    }

    private fun pruneStaleGroupMembersAndFailover(nowMs: Long = System.currentTimeMillis()) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return

        val staleCutoff = nowMs - 10_500L
        val removedAliases = mutableListOf<String>()
        val removedIds = mutableListOf<String>()
        val surviving = state.groupMembers.mapNotNull { member ->
            if (member.anonId == state.myAnonId) {
                member.copy(alias = myResolvedAlias(state), lastHeartbeatMillis = nowMs)
            } else if (member.lastHeartbeatMillis < staleCutoff) {
                removedAliases.add(member.alias)
                removedIds.add(member.anonId)
                null
            } else {
                member
            }
        }

        var nextHostId = room.hostId
        var promotedHostAlias: String? = null
        if (surviving.none { it.anonId == nextHostId } && surviving.isNotEmpty()) {
            val elected = surviving.minWithOrNull(
                compareBy<GroupMember> { it.joinedAtMillis }.thenBy { it.anonId }
            )
            if (elected != null) {
                nextHostId = elected.anonId
                promotedHostAlias = elected.alias
            }
        }

        if (removedAliases.isEmpty() && nextHostId == room.hostId) return

        removedIds.forEach { groupVoiceEngine.removePeer(it) }

        val normalizedMembers = surviving.map { it.copy(isHost = it.anonId == nextHostId) }
        val updatedRoom = room.copy(
            hostId = nextHostId,
            participantUids = normalizedMembers.map { it.anonId },
            peakMembers = maxOf(room.peakMembers, normalizedMembers.size)
        )

        relayEngine?.updateCurrentRoomMetadata(updatedRoom)
        relayEngine?.setHostCodeSubscription(if (nextHostId == state.myAnonId) updatedRoom.reconnectCode else null)

        val survivingIds = normalizedMembers.map { it.anonId }.toSet()
        val nextListeners = state.groupMusicListeners.intersect(survivingIds)
        val listenerCount = (if (state.sharedMusic.hasJoinedListening) 1 else 0) +
            nextListeners.count { it != state.myAnonId }

        _uiState.update { st ->
            st.copy(
                activeRoom = updatedRoom,
                groupMembers = normalizedMembers,
                groupTypingPeers = st.groupTypingPeers.filterKeys { it in survivingIds },
                isStrangerTyping = st.groupTypingPeers.filterKeys { it in survivingIds }.isNotEmpty(),
                groupMusicListeners = nextListeners,
                groupVoice = st.groupVoice.copy(
                    participants = st.groupVoice.participants.filterKeys { it in survivingIds }
                ),
                sharedMusic = st.sharedMusic.copy(
                    peerListening = nextListeners.isNotEmpty(),
                    listenerCount = listenerCount
                )
            )
        }

        removedAliases.forEach { alias ->
            appendGroupSystemNote("$alias disconnected")
        }
        if (promotedHostAlias != null) {
            appendGroupSystemNote("$promotedHostAlias is now the circle host")
            if (nextHostId == state.myAnonId && updatedRoom.isPublic) {
                relayEngine?.publishPublicGroupBeacon(
                    room = updatedRoom,
                    hostAlias = myResolvedAlias(),
                    memberCount = normalizedMembers.size,
                    activeMusicTitle = _uiState.value.sharedMusic.activeTrack?.title.orEmpty(),
                    voiceCount = _uiState.value.groupVoice.participants.size
                )
            }
        }
    }

    private fun handleIncomingGroupJoinRequest(event: RelayEvent.GroupJoinRequestReceived) {
        val state = _uiState.value
        val engine = relayEngine ?: return
        val room = state.activeRoom ?: return
        if (!room.isGroup || room.hostId != state.myAnonId) return

        if (event.requesterId in state.blockedUids || event.requesterId in state.groupBannedIds) {
            engine.respondGroupJoinReject(
                requesterId = event.requesterId,
                reqId = event.reqId,
                roomId = room.id,
                groupCode = room.reconnectCode,
                reason = "BANNED"
            )
            return
        }

        val alreadyIn = state.groupMembers.any { it.anonId == event.requesterId }
        if (!alreadyIn && state.groupMembers.size >= room.maxMembers) {
            engine.respondGroupJoinReject(
                requesterId = event.requesterId,
                reqId = event.reqId,
                roomId = room.id,
                groupCode = room.reconnectCode,
                reason = "FULL"
            )
            return
        }

        val now = System.currentTimeMillis()
        val updatedMembers = if (alreadyIn) {
            state.groupMembers.map {
                if (it.anonId == event.requesterId) {
                    it.copy(alias = event.alias, colorIndex = event.colorIndex, lastHeartbeatMillis = now)
                } else it
            }
        } else {
            state.groupMembers + GroupMember(
                anonId = event.requesterId,
                alias = event.alias,
                colorIndex = event.colorIndex,
                joinedAtMillis = now,
                lastHeartbeatMillis = now,
                isHost = false
            )
        }
        val updatedRoom = room.copy(
            participantUids = updatedMembers.map { it.anonId },
            peakMembers = maxOf(room.peakMembers, updatedMembers.size)
        )
        engine.updateCurrentRoomMetadata(updatedRoom)
        _uiState.update {
            it.copy(
                activeRoom = updatedRoom,
                groupMembers = updatedMembers
            )
        }

        val activeVoiceParticipants = state.groupVoice.participants.values.toList()
        engine.respondGroupJoinAccept(
            requesterId = event.requesterId,
            reqId = event.reqId,
            room = updatedRoom,
            members = updatedMembers,
            bannedIds = state.groupBannedIds,
            activeAmbientSound = state.activeAmbientSound,
            sharedTrack = state.sharedMusic.activeTrack,
            sharedMusicPlaying = state.sharedMusic.isPlaying,
            sharedMusicPosSec = currentLiveMusicPositionSec(),
            voiceStates = activeVoiceParticipants
        )

        if (updatedRoom.isPublic) {
            engine.publishPublicGroupBeacon(
                room = updatedRoom,
                hostAlias = myResolvedAlias(state),
                memberCount = updatedMembers.size,
                activeMusicTitle = state.sharedMusic.activeTrack?.title.orEmpty(),
                voiceCount = activeVoiceParticipants.size
            )
        }
    }

    private fun handleGroupMemberJoined(member: GroupMember) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return
        if (member.anonId in state.groupBannedIds) return

        val alreadyIn = state.groupMembers.any { it.anonId == member.anonId }
        val now = System.currentTimeMillis()
        val updatedMembers = if (alreadyIn) {
            state.groupMembers.map {
                if (it.anonId == member.anonId) {
                    it.copy(alias = member.alias, colorIndex = member.colorIndex, lastHeartbeatMillis = now)
                } else it
            }
        } else {
            state.groupMembers + member.copy(
                lastHeartbeatMillis = now,
                isHost = member.anonId == room.hostId
            )
        }
        val updatedRoom = room.copy(
            participantUids = updatedMembers.map { it.anonId },
            peakMembers = maxOf(room.peakMembers, updatedMembers.size)
        )
        relayEngine?.updateCurrentRoomMetadata(updatedRoom)
        _uiState.update {
            it.copy(
                activeRoom = updatedRoom,
                groupMembers = updatedMembers
            )
        }
        if (!alreadyIn) {
            appendGroupSystemNote("${member.alias} joined the circle")
            if (_uiState.value.groupVoice.inVoice) {
                broadcastMyVoiceState()
            }
        }
    }

    private fun handleGroupHeartbeat(
        member: GroupMember,
        listeningMusic: Boolean,
        voiceJoined: Boolean? = null,
        voiceParticipant: VoiceParticipant? = null,
    ) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup || member.anonId in state.groupBannedIds) return

        val now = System.currentTimeMillis()
        val exists = state.groupMembers.any { it.anonId == member.anonId }
        val nextMembers = if (exists) {
            state.groupMembers.map {
                if (it.anonId == member.anonId) {
                    it.copy(
                        alias = member.alias,
                        colorIndex = member.colorIndex,
                        lastHeartbeatMillis = now,
                        isHost = member.anonId == room.hostId
                    )
                } else it
            }
        } else {
            state.groupMembers + member.copy(
                lastHeartbeatMillis = now,
                isHost = member.anonId == room.hostId
            )
        }

        val nextListeners = if (listeningMusic) {
            state.groupMusicListeners + member.anonId
        } else {
            state.groupMusicListeners - member.anonId
        }
        val count = (if (state.sharedMusic.hasJoinedListening) 1 else 0) +
            nextListeners.count { id -> id != state.myAnonId && nextMembers.any { it.anonId == id } }

        val updatedRoom = room.copy(
            participantUids = nextMembers.map { it.anonId },
            peakMembers = maxOf(room.peakMembers, nextMembers.size)
        )
        relayEngine?.updateCurrentRoomMetadata(updatedRoom)

        _uiState.update { st ->
            val prevVoiceMap = st.groupVoice.participants
            val nextVoiceMap = when {
                voiceJoined == true && voiceParticipant != null -> {
                    val existingVp = prevVoiceMap[member.anonId]
                    val mergedVp = if (existingVp != null && st.groupVoice.inVoice) {
                        voiceParticipant.copy(
                            isSpeaking = existingVp.isSpeaking || voiceParticipant.isSpeaking,
                            audioLevel = if (existingVp.audioLevel > 0.01f) existingVp.audioLevel else if (voiceParticipant.isSpeaking) 0.35f else 0f
                        )
                    } else {
                        voiceParticipant.copy(audioLevel = if (voiceParticipant.isSpeaking) 0.35f else 0f)
                    }
                    prevVoiceMap + (member.anonId to mergedVp)
                }
                voiceJoined == false -> {
                    groupVoiceEngine.removePeer(member.anonId)
                    prevVoiceMap - member.anonId
                }
                else -> prevVoiceMap
            }
            st.copy(
                activeRoom = updatedRoom,
                groupMembers = nextMembers,
                groupMusicListeners = nextListeners,
                groupVoice = st.groupVoice.copy(participants = nextVoiceMap),
                sharedMusic = st.sharedMusic.copy(
                    peerListening = nextListeners.isNotEmpty(),
                    listenerCount = count
                )
            )
        }
    }

    private fun handleGroupMemberLeft(senderId: String, alias: String) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return
        groupVoiceEngine.removePeer(senderId)
        val wasIn = state.groupMembers.any { it.anonId == senderId }
        val remaining = state.groupMembers.filterNot { it.anonId == senderId }
        _uiState.update { st ->
            val nextTyping = st.groupTypingPeers - senderId
            val nextListeners = st.groupMusicListeners - senderId
            val count = (if (st.sharedMusic.hasJoinedListening) 1 else 0) +
                nextListeners.count { id -> id != st.myAnonId && remaining.any { it.anonId == id } }
            st.copy(
                groupMembers = remaining,
                groupTypingPeers = nextTyping,
                isStrangerTyping = nextTyping.isNotEmpty(),
                groupMusicListeners = nextListeners,
                groupVoice = st.groupVoice.copy(participants = st.groupVoice.participants - senderId),
                sharedMusic = st.sharedMusic.copy(
                    peerListening = nextListeners.isNotEmpty(),
                    listenerCount = count
                )
            )
        }
        if (wasIn) {
            appendGroupSystemNote("$alias left the circle")
        }
        pruneStaleGroupMembersAndFailover()
    }

    private fun handleGroupModKick(event: RelayEvent.GroupModKickReceived) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return
        if (event.senderId != room.hostId) return

        if (event.targetId == state.myAnonId) {
            relayEngine?.detachRoomWithoutLeave()
            resetRoomRitualMemory()
            timerJob?.cancel()
            _uiState.update {
                it.copy(
                    destination = AppDestination.GROUPS,
                    activeRoom = null,
                    activeRoomId = null,
                    groupMembers = emptyList(),
                    showGroupMembersSheet = false,
                    snackbarMessage = "You were removed from the circle by the host"
                )
            }
            return
        }

        groupVoiceEngine.removePeer(event.targetId)
        _uiState.update { st ->
            st.copy(
                groupBannedIds = st.groupBannedIds + event.targetId,
                groupMembers = st.groupMembers.filterNot { it.anonId == event.targetId },
                groupTypingPeers = st.groupTypingPeers - event.targetId,
                groupMusicListeners = st.groupMusicListeners - event.targetId,
                groupVoice = st.groupVoice.copy(participants = st.groupVoice.participants - event.targetId)
            )
        }
        appendGroupSystemNote("${event.targetAlias} was removed by host")
    }

    private fun handleGroupVoteKick(event: RelayEvent.GroupVoteKickReceived) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return
        if (event.targetId == room.hostId) return
        if (state.groupMembers.none { it.anonId == event.senderId }) return

        val existingVotes = state.groupVoteKicks[event.targetId].orEmpty()
        if (event.senderId in existingVotes) return
        val nextVotes = existingVotes + event.senderId
        val threshold = voteKickThreshold(state.groupMembers.size)

        if (nextVotes.size >= threshold) {
            if (event.targetId == state.myAnonId) {
                relayEngine?.detachRoomWithoutLeave()
                resetRoomRitualMemory()
                timerJob?.cancel()
                _uiState.update {
                    it.copy(
                        destination = AppDestination.GROUPS,
                        activeRoom = null,
                        activeRoomId = null,
                        groupMembers = emptyList(),
                        showGroupMembersSheet = false,
                        snackbarMessage = "The circle voted to remove you"
                    )
                }
                return
            }

            groupVoiceEngine.removePeer(event.targetId)
            _uiState.update { st ->
                st.copy(
                    groupBannedIds = st.groupBannedIds + event.targetId,
                    groupVoteKicks = st.groupVoteKicks - event.targetId,
                    groupMembers = st.groupMembers.filterNot { it.anonId == event.targetId },
                    groupTypingPeers = st.groupTypingPeers - event.targetId,
                    groupMusicListeners = st.groupMusicListeners - event.targetId,
                    groupVoice = st.groupVoice.copy(participants = st.groupVoice.participants - event.targetId)
                )
            }
            appendGroupSystemNote("${event.targetAlias} was removed by circle vote (${nextVotes.size}/$threshold)")
        } else {
            _uiState.update { st ->
                st.copy(groupVoteKicks = st.groupVoteKicks + (event.targetId to nextVotes))
            }
            appendGroupSystemNote("Vote to remove ${event.targetAlias} (${nextVotes.size}/$threshold)")
        }
    }

    fun voteKickThreshold(memberCount: Int): Int =
        maxOf(2, ceil((memberCount - 1).coerceAtLeast(1) / 2.0).toInt())

    fun hostKickGroupMember(targetId: String) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        val engine = relayEngine ?: return
        if (!room.isGroup || room.hostId != state.myAnonId || targetId == state.myAnonId) return
        val target = state.groupMembers.firstOrNull { it.anonId == targetId } ?: return
        groupVoiceEngine.removePeer(targetId)
        engine.sendGroupModKick(
            senderAlias = myResolvedAlias(state),
            targetId = targetId,
            targetAlias = target.alias
        )
        _uiState.update { st ->
            st.copy(
                groupBannedIds = st.groupBannedIds + targetId,
                groupMembers = st.groupMembers.filterNot { it.anonId == targetId },
                groupTypingPeers = st.groupTypingPeers - targetId,
                groupMusicListeners = st.groupMusicListeners - targetId,
                groupVoice = st.groupVoice.copy(participants = st.groupVoice.participants - targetId),
                snackbarMessage = "Removed ${target.alias} from circle"
            )
        }
        appendGroupSystemNote("${target.alias} was removed by host")
    }

    fun voteKickGroupMember(targetId: String) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        val engine = relayEngine ?: return
        if (!room.isGroup || targetId == state.myAnonId || targetId == room.hostId) return
        val target = state.groupMembers.firstOrNull { it.anonId == targetId } ?: return
        val existingVotes = state.groupVoteKicks[targetId].orEmpty()
        if (state.myAnonId in existingVotes) {
            _uiState.update { it.copy(snackbarMessage = "You already voted to remove ${target.alias}") }
            return
        }
        engine.sendGroupVoteKick(
            senderAlias = myResolvedAlias(state),
            targetId = targetId,
            targetAlias = target.alias
        )
        val nextVotes = existingVotes + state.myAnonId
        val threshold = voteKickThreshold(state.groupMembers.size)
        if (nextVotes.size >= threshold) {
            groupVoiceEngine.removePeer(targetId)
            _uiState.update { st ->
                st.copy(
                    groupBannedIds = st.groupBannedIds + targetId,
                    groupVoteKicks = st.groupVoteKicks - targetId,
                    groupMembers = st.groupMembers.filterNot { it.anonId == targetId },
                    groupTypingPeers = st.groupTypingPeers - targetId,
                    groupMusicListeners = st.groupMusicListeners - targetId,
                    groupVoice = st.groupVoice.copy(participants = st.groupVoice.participants - targetId),
                    snackbarMessage = "${target.alias} removed by majority vote"
                )
            }
            appendGroupSystemNote("${target.alias} was removed by circle vote (${nextVotes.size}/$threshold)")
        } else {
            _uiState.update { st ->
                st.copy(
                    groupVoteKicks = st.groupVoteKicks + (targetId to nextVotes),
                    snackbarMessage = "Vote recorded (${nextVotes.size}/$threshold needed)"
                )
            }
            appendGroupSystemNote("Vote to remove ${target.alias} (${nextVotes.size}/$threshold)")
        }
    }

    fun toggleMuteGroupMember(targetId: String) {
        if (targetId.isBlank() || targetId == _uiState.value.myAnonId) return
        val currentlyMuted = targetId in _uiState.value.groupMutedIds
        val nextMuted = !currentlyMuted
        groupVoiceEngine.setPeerLocalMute(targetId, nextMuted)
        _uiState.update { st ->
            val targetAlias = st.groupMembers.firstOrNull { it.anonId == targetId }?.alias ?: "Member"
            val nextSet = if (nextMuted) st.groupMutedIds + targetId else st.groupMutedIds - targetId
            val nextVoiceMuted = if (nextMuted) {
                st.groupVoice.locallyMutedPeers + targetId
            } else {
                st.groupVoice.locallyMutedPeers - targetId
            }
            st.copy(
                groupMutedIds = nextSet,
                groupVoice = st.groupVoice.copy(locallyMutedPeers = nextVoiceMuted),
                snackbarMessage = if (currentlyMuted) "Unmuted $targetAlias" else "Muted $targetAlias on your device"
            )
        }
    }

    // --- Group Circle Voice Stage (Opt-In, Max 6 Speakers, Unlimited Listeners) ---

    fun openVoiceStageSheet() {
        if (_uiState.value.activeRoom?.isGroup == true) {
            _uiState.update { it.copy(groupVoice = it.groupVoice.copy(showStageSheet = true)) }
        }
    }

    fun closeVoiceStageSheet() {
        _uiState.update { it.copy(groupVoice = it.groupVoice.copy(showStageSheet = false)) }
    }

    fun joinGroupVoice() {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return
        if (state.groupVoice.inVoice) return

        val myId = state.myAnonId
        val myAlias = myResolvedAlias(state)
        val myColor = myColorIndex(state)
        val curVoice = state.groupVoice

        groupVoiceEngine.setCleanAudio(curVoice.cleanAudioEnabled)
        groupVoiceEngine.setPitchDisguise(curVoice.myPitchPreset)
        groupVoiceEngine.setDeafened(false)
        groupVoiceEngine.joinSession(curVoice.audioRoute)
        relayEngine?.setGroupVoiceSubscription(true)

        val selfParticipant = VoiceParticipant(
            anonId = myId,
            alias = myAlias,
            colorIndex = myColor,
            role = VoiceRole.LISTENER,
            micMode = VoiceMicMode.MUTED,
            pitchPreset = curVoice.myPitchPreset,
            isSpeaking = false,
            audioLevel = 0f,
            mutedByHost = false,
            updatedAtMillis = System.currentTimeMillis()
        )

        _uiState.update { st ->
            st.copy(
                groupVoice = st.groupVoice.copy(
                    inVoice = true,
                    myRole = VoiceRole.LISTENER,
                    myMicMode = VoiceMicMode.MUTED,
                    isPttPressed = false,
                    isDeafened = false,
                    mutedByHost = false,
                    myAudioLevel = 0f,
                    isMySpeaking = false,
                    participants = st.groupVoice.participants + (myId to selfParticipant)
                )
            )
        }
        broadcastMyVoiceState()
    }

    fun leaveGroupVoice() {
        val state = _uiState.value
        val room = state.activeRoom
        val wasInVoice = state.groupVoice.inVoice
        voiceDuckJob?.cancel()
        voiceDuckJob = null
        pttReleaseJob?.cancel()
        pttReleaseJob = null

        if (wasInVoice && room?.isGroup == true) {
            relayEngine?.sendVoiceState(
                alias = myResolvedAlias(state),
                colorIndex = myColorIndex(state),
                inVoice = false,
                role = VoiceRole.LISTENER,
                micMode = VoiceMicMode.MUTED,
                pitchPreset = state.groupVoice.myPitchPreset,
                speaking = false,
                mutedByHost = false
            )
        }
        relayEngine?.setGroupVoiceSubscription(false)
        groupVoiceEngine.leaveSession()

        _uiState.update { st ->
            st.copy(
                groupVoice = st.groupVoice.copy(
                    inVoice = false,
                    myRole = VoiceRole.LISTENER,
                    myMicMode = VoiceMicMode.MUTED,
                    isPttPressed = false,
                    isDeafened = false,
                    mutedByHost = false,
                    myAudioLevel = 0f,
                    isMySpeaking = false,
                    isMusicDuckedByVoice = false,
                    participants = st.groupVoice.participants - st.myAnonId
                )
            )
        }
        refreshAudioEngines()
        val updatedRoom = _uiState.value.activeRoom
        if (updatedRoom != null && updatedRoom.isGroup && updatedRoom.isPublic && updatedRoom.hostId == state.myAnonId) {
            relayEngine?.publishPublicGroupBeacon(
                room = updatedRoom,
                hostAlias = myResolvedAlias(),
                memberCount = _uiState.value.groupMembers.size.coerceAtLeast(1),
                activeMusicTitle = _uiState.value.sharedMusic.activeTrack?.title.orEmpty(),
                voiceCount = _uiState.value.groupVoice.participants.size
            )
        }
    }

    fun setVoiceMicMode(mode: VoiceMicMode, hasMicPermission: Boolean) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return

        if (!state.groupVoice.inVoice) {
            joinGroupVoice()
        }

        val fresh = _uiState.value
        val myId = fresh.myAnonId
        val myAlias = myResolvedAlias(fresh)
        val myColor = myColorIndex(fresh)

        if (mode == VoiceMicMode.MUTED) {
            pttReleaseJob?.cancel()
            pttReleaseJob = null
            groupVoiceEngine.setPushToTalkMode(false)
            groupVoiceEngine.setCaptureActive(shouldCapture = false, shouldTransmit = false)
            _uiState.update { st ->
                val gv = st.groupVoice
                val selfEntry = VoiceParticipant(
                    anonId = myId,
                    alias = myAlias,
                    colorIndex = myColor,
                    role = VoiceRole.LISTENER,
                    micMode = VoiceMicMode.MUTED,
                    pitchPreset = gv.myPitchPreset,
                    isSpeaking = false,
                    audioLevel = 0f,
                    mutedByHost = gv.mutedByHost,
                    updatedAtMillis = System.currentTimeMillis()
                )
                st.copy(
                    groupVoice = gv.copy(
                        myRole = VoiceRole.LISTENER,
                        myMicMode = VoiceMicMode.MUTED,
                        isPttPressed = false,
                        isMySpeaking = false,
                        myAudioLevel = 0f,
                        participants = gv.participants + (myId to selfEntry)
                    )
                )
            }
            broadcastMyVoiceState()
            return
        }

        if (!hasMicPermission) {
            onVoiceMicPermissionDenied()
            return
        }

        // Enforce 6-speaker live stage cap (listeners remain unlimited)
        val otherSpeakerCount = fresh.groupVoice.participants.values.count {
            it.anonId != myId && it.role == VoiceRole.SPEAKER
        }
        if (otherSpeakerCount >= MAX_GROUP_VOICE_SPEAKERS) {
            _uiState.update {
                it.copy(
                    snackbarMessage = "All $MAX_GROUP_VOICE_SPEAKERS speaker slots are full — listening in stage"
                )
            }
            return
        }

        pttReleaseJob?.cancel()
        pttReleaseJob = null
        groupVoiceEngine.setDeafened(false)
        groupVoiceEngine.setCleanAudio(fresh.groupVoice.cleanAudioEnabled)
        groupVoiceEngine.setPitchDisguise(fresh.groupVoice.myPitchPreset)

        if (mode == VoiceMicMode.OPEN_MIC) {
            groupVoiceEngine.setPushToTalkMode(false)
            groupVoiceEngine.setCaptureActive(shouldCapture = true, shouldTransmit = true)
        } else {
            // PUSH_TO_TALK: pre-warm AudioRecord with transmit gate closed so Hold-to-Talk has 0 ms lag & pre-calibrated noise floor
            groupVoiceEngine.setPushToTalkMode(true)
            groupVoiceEngine.setCaptureActive(shouldCapture = true, shouldTransmit = false)
        }

        _uiState.update { st ->
            val gv = st.groupVoice
            val selfEntry = VoiceParticipant(
                anonId = myId,
                alias = myAlias,
                colorIndex = myColor,
                role = VoiceRole.SPEAKER,
                micMode = mode,
                pitchPreset = gv.myPitchPreset,
                isSpeaking = false,
                audioLevel = 0f,
                mutedByHost = false,
                updatedAtMillis = System.currentTimeMillis()
            )
            st.copy(
                groupVoice = gv.copy(
                    myRole = VoiceRole.SPEAKER,
                    myMicMode = mode,
                    isPttPressed = false,
                    isDeafened = false,
                    mutedByHost = false,
                    participants = gv.participants + (myId to selfEntry)
                )
            )
        }
        broadcastMyVoiceState()
    }

    fun onVoiceMicPermissionDenied() {
        if (!_uiState.value.groupVoice.inVoice && _uiState.value.activeRoom?.isGroup == true) {
            joinGroupVoice()
        }
        _uiState.update {
            it.copy(
                snackbarMessage = "Microphone permission declined — listening in Listen-Only mode"
            )
        }
    }

    fun setVoicePttPressed(pressed: Boolean, hasMicPermission: Boolean) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return

        if (pressed) {
            if (!hasMicPermission) {
                onVoiceMicPermissionDenied()
                return
            }
            pttReleaseJob?.cancel()
            pttReleaseJob = null

            if (!state.groupVoice.inVoice) {
                joinGroupVoice()
            }
            val curVoice = _uiState.value.groupVoice
            if (curVoice.myRole != VoiceRole.SPEAKER || curVoice.myMicMode != VoiceMicMode.PUSH_TO_TALK) {
                setVoiceMicMode(VoiceMicMode.PUSH_TO_TALK, hasMicPermission = true)
            }
            val afterMode = _uiState.value.groupVoice
            if (afterMode.myRole != VoiceRole.SPEAKER) return

            if (_uiState.value.soundEnabled) {
                chatSoundEngine.playPttChirp(true)
            }
            groupVoiceEngine.setCaptureActive(shouldCapture = true, shouldTransmit = true)
            _uiState.update { st ->
                st.copy(groupVoice = st.groupVoice.copy(isPttPressed = true))
            }
        } else {
            if (!_uiState.value.groupVoice.isPttPressed) return
            _uiState.update { st ->
                st.copy(groupVoice = st.groupVoice.copy(isPttPressed = false))
            }
            pttReleaseJob?.cancel()
            pttReleaseJob = viewModelScope.launch {
                // 120 ms hangover so trailing consonant isn't clipped on finger release
                delay(120L)
                if (!_uiState.value.groupVoice.isPttPressed &&
                    _uiState.value.groupVoice.myMicMode == VoiceMicMode.PUSH_TO_TALK
                ) {
                    groupVoiceEngine.setTransmittingAllowed(false)
                    if (_uiState.value.soundEnabled) {
                        chatSoundEngine.playPttChirp(false)
                    }
                }
            }
        }
    }

    fun setVoicePitchPreset(preset: VoicePitchPreset) {
        groupVoiceEngine.setPitchDisguise(preset)
        _uiState.update { st ->
            val gv = st.groupVoice
            val selfEntry = gv.participants[st.myAnonId]
            val nextMap = if (selfEntry != null) {
                gv.participants + (st.myAnonId to selfEntry.copy(pitchPreset = preset))
            } else gv.participants
            st.copy(
                groupVoice = gv.copy(
                    myPitchPreset = preset,
                    participants = nextMap
                ),
                snackbarMessage = if (preset == VoicePitchPreset.NATURAL)
                    "Voice disguise off (Natural)"
                else
                    "Anonymous voice filter: ${preset.label}"
            )
        }
        if (_uiState.value.groupVoice.inVoice) {
            broadcastMyVoiceState()
        }
    }

    fun toggleVoiceCleanAudio() {
        val next = !_uiState.value.groupVoice.cleanAudioEnabled
        groupVoiceEngine.setCleanAudio(next)
        _uiState.update { st ->
            st.copy(
                groupVoice = st.groupVoice.copy(cleanAudioEnabled = next),
                snackbarMessage = if (next)
                    "Voice isolation & spectral noise shield active"
                else
                    "Raw studio mic input enabled"
            )
        }
    }

    fun availableVoiceRoutes(): List<VoiceAudioRoute> = groupVoiceEngine.availableRoutes()

    fun selectVoiceAudioRoute(route: VoiceAudioRoute) {
        val applied = groupVoiceEngine.applyAudioRoute(route)
        _uiState.update { st ->
            st.copy(
                groupVoice = st.groupVoice.copy(audioRoute = applied),
                snackbarMessage = "Voice output: ${applied.label}"
            )
        }
    }

    fun cycleVoiceAudioRoute() {
        val routes = groupVoiceEngine.availableRoutes()
        if (routes.isEmpty()) return
        val cur = _uiState.value.groupVoice.audioRoute
        val idx = routes.indexOf(cur).let { if (it < 0) 0 else it }
        val nextRoute = routes[(idx + 1) % routes.size]
        selectVoiceAudioRoute(nextRoute)
    }

    fun toggleVoiceDeafen() {
        val cur = _uiState.value.groupVoice
        val nextDeafened = !cur.isDeafened
        groupVoiceEngine.setDeafened(nextDeafened)
        if (nextDeafened) {
            pttReleaseJob?.cancel()
            pttReleaseJob = null
            groupVoiceEngine.setCaptureActive(shouldCapture = false, shouldTransmit = false)
        }
        _uiState.update { st ->
            val gv = st.groupVoice
            val myId = st.myAnonId
            val selfEntry = gv.participants[myId]
            val nextRole = if (nextDeafened) VoiceRole.LISTENER else gv.myRole
            val nextMode = if (nextDeafened) VoiceMicMode.MUTED else gv.myMicMode
            val nextMap = if (selfEntry != null) {
                gv.participants + (
                    myId to selfEntry.copy(
                        role = nextRole,
                        micMode = nextMode,
                        isSpeaking = false,
                        audioLevel = 0f
                    )
                )
            } else gv.participants
            st.copy(
                groupVoice = gv.copy(
                    isDeafened = nextDeafened,
                    myRole = nextRole,
                    myMicMode = nextMode,
                    isPttPressed = false,
                    isMySpeaking = false,
                    myAudioLevel = 0f,
                    isMusicDuckedByVoice = if (nextDeafened) false else gv.isMusicDuckedByVoice,
                    participants = nextMap
                ),
                snackbarMessage = if (nextDeafened) "Voice output deafened & mic muted" else "Voice audio restored"
            )
        }
        refreshAudioEngines()
        if (_uiState.value.groupVoice.inVoice) {
            broadcastMyVoiceState()
        }
    }

    fun togglePeerLocalVoiceMute(peerId: String) {
        if (peerId.isBlank() || peerId == _uiState.value.myAnonId) return
        val currentlyMuted = peerId in _uiState.value.groupVoice.locallyMutedPeers
        val nextMuted = !currentlyMuted
        groupVoiceEngine.setPeerLocalMute(peerId, nextMuted)
        _uiState.update { st ->
            val alias = st.groupVoice.participants[peerId]?.alias
                ?: st.groupMembers.firstOrNull { it.anonId == peerId }?.alias
                ?: "Speaker"
            val nextSet = if (nextMuted) {
                st.groupVoice.locallyMutedPeers + peerId
            } else {
                st.groupVoice.locallyMutedPeers - peerId
            }
            st.copy(
                groupVoice = st.groupVoice.copy(locallyMutedPeers = nextSet),
                snackbarMessage = if (nextMuted) "Muted $alias's voice for you" else "Unmuted $alias's voice"
            )
        }
    }

    fun setPeerLocalVoiceVolume(peerId: String, volume: Float) {
        if (peerId.isBlank() || peerId == _uiState.value.myAnonId) return
        val clamped = volume.coerceIn(0f, 1.5f)
        groupVoiceEngine.setPeerLocalVolume(peerId, clamped)
        val shouldUnmute = clamped > 0.02f && peerId in _uiState.value.groupVoice.locallyMutedPeers
        if (shouldUnmute) {
            groupVoiceEngine.setPeerLocalMute(peerId, false)
        }
        _uiState.update { st ->
            val gv = st.groupVoice
            st.copy(
                groupVoice = gv.copy(
                    localPeerVolumes = gv.localPeerVolumes + (peerId to clamped),
                    locallyMutedPeers = if (shouldUnmute) gv.locallyMutedPeers - peerId else gv.locallyMutedPeers
                )
            )
        }
    }

    fun hostModerateVoiceSpeaker(targetId: String, action: VoiceModAction) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        val engine = relayEngine ?: return
        if (!room.isGroup || room.hostId != state.myAnonId || targetId == state.myAnonId) return
        val targetVp = state.groupVoice.participants[targetId] ?: return

        engine.sendVoiceMod(
            senderAlias = myResolvedAlias(state),
            targetId = targetId,
            targetAlias = targetVp.alias,
            action = action
        )

        val updatedVp = when (action) {
            VoiceModAction.MUTE_MIC -> targetVp.copy(
                micMode = VoiceMicMode.MUTED,
                isSpeaking = false,
                audioLevel = 0f,
                mutedByHost = true
            )
            VoiceModAction.DEMOTE_LISTENER -> targetVp.copy(
                role = VoiceRole.LISTENER,
                micMode = VoiceMicMode.MUTED,
                isSpeaking = false,
                audioLevel = 0f,
                mutedByHost = true
            )
        }

        _uiState.update { st ->
            st.copy(
                groupVoice = st.groupVoice.copy(
                    participants = st.groupVoice.participants + (targetId to updatedVp)
                ),
                snackbarMessage = if (action == VoiceModAction.MUTE_MIC)
                    "Muted ${targetVp.alias}'s microphone"
                else
                    "Moved ${targetVp.alias} to listeners"
            )
        }
        appendGroupSystemNote(
            if (action == VoiceModAction.MUTE_MIC)
                "Host muted ${targetVp.alias}'s mic"
            else
                "Host moved ${targetVp.alias} to listeners"
        )
    }

    private fun broadcastMyVoiceState() {
        val st = _uiState.value
        val room = st.activeRoom ?: return
        if (!room.isGroup) return
        val gv = st.groupVoice
        val alias = myResolvedAlias(st)
        val color = myColorIndex(st)
        relayEngine?.sendVoiceState(
            alias = alias,
            colorIndex = color,
            inVoice = gv.inVoice,
            role = gv.myRole,
            micMode = gv.myMicMode,
            pitchPreset = gv.myPitchPreset,
            speaking = gv.inVoice && gv.myRole == VoiceRole.SPEAKER && gv.isMySpeaking && !gv.mutedByHost,
            mutedByHost = gv.mutedByHost
        )
        if (room.hostId == st.myAnonId && room.isPublic) {
            relayEngine?.publishPublicGroupBeacon(
                room = room,
                hostAlias = alias,
                memberCount = st.groupMembers.size.coerceAtLeast(1),
                activeMusicTitle = st.sharedMusic.activeTrack?.title.orEmpty(),
                voiceCount = gv.participants.size
            )
        }
    }

    private fun handleRemoteVoiceState(event: RelayEvent.GroupVoiceStateReceived) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return
        if (event.senderId in state.groupBannedIds) return

        if (!event.inVoice) {
            groupVoiceEngine.removePeer(event.senderId)
            _uiState.update { st ->
                st.copy(
                    groupVoice = st.groupVoice.copy(
                        participants = st.groupVoice.participants - event.senderId
                    )
                )
            }
        } else {
            val prev = state.groupVoice.participants[event.senderId]
            val incoming = event.participant
            // Enforce 6-speaker stage cap defensively even on remote packets
            val otherSpeakers = state.groupVoice.participants.values.count {
                it.anonId != event.senderId && it.role == VoiceRole.SPEAKER
            }
            val effectiveRole = if (incoming.role == VoiceRole.SPEAKER && otherSpeakers >= MAX_GROUP_VOICE_SPEAKERS) {
                VoiceRole.LISTENER
            } else {
                incoming.role
            }
            val merged = incoming.copy(
                role = effectiveRole,
                audioLevel = if (incoming.isSpeaking) maxOf(prev?.audioLevel ?: 0f, 0.35f) else (prev?.audioLevel ?: 0f) * 0.4f
            )
            if (incoming.isSpeaking && event.senderId !in state.groupVoice.locallyMutedPeers) {
                noteVoiceActivityForDucking()
            }
            _uiState.update { st ->
                st.copy(
                    groupVoice = st.groupVoice.copy(
                        participants = st.groupVoice.participants + (event.senderId to merged)
                    )
                )
            }
        }

        val fresh = _uiState.value
        if (room.hostId == fresh.myAnonId && room.isPublic) {
            relayEngine?.publishPublicGroupBeacon(
                room = room,
                hostAlias = myResolvedAlias(fresh),
                memberCount = fresh.groupMembers.size.coerceAtLeast(1),
                activeMusicTitle = fresh.sharedMusic.activeTrack?.title.orEmpty(),
                voiceCount = fresh.groupVoice.participants.size
            )
        }
    }

    private fun handleRemoteVoiceMod(event: RelayEvent.GroupVoiceModReceived) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup) return
        // Verify sender is current circle host
        if (event.senderId != room.hostId) return

        if (event.targetId == state.myAnonId) {
            pttReleaseJob?.cancel()
            pttReleaseJob = null
            groupVoiceEngine.setCaptureActive(shouldCapture = false, shouldTransmit = false)
            _uiState.update { st ->
                val gv = st.groupVoice
                val nextRole = if (event.action == VoiceModAction.DEMOTE_LISTENER) VoiceRole.LISTENER else gv.myRole
                val selfEntry = gv.participants[st.myAnonId]
                val nextMap = if (selfEntry != null) {
                    gv.participants + (
                        st.myAnonId to selfEntry.copy(
                            role = nextRole,
                            micMode = VoiceMicMode.MUTED,
                            isSpeaking = false,
                            audioLevel = 0f,
                            mutedByHost = true
                        )
                    )
                } else gv.participants
                st.copy(
                    groupVoice = gv.copy(
                        myRole = nextRole,
                        myMicMode = VoiceMicMode.MUTED,
                        isPttPressed = false,
                        isMySpeaking = false,
                        myAudioLevel = 0f,
                        mutedByHost = true,
                        participants = nextMap
                    ),
                    snackbarMessage = if (event.action == VoiceModAction.MUTE_MIC)
                        "Host muted your microphone"
                    else
                        "Host moved you to listeners"
                )
            }
            if (_uiState.value.groupVoice.inVoice) {
                broadcastMyVoiceState()
            }
        } else {
            _uiState.update { st ->
                val existing = st.groupVoice.participants[event.targetId] ?: return@update st
                val updated = when (event.action) {
                    VoiceModAction.MUTE_MIC -> existing.copy(
                        micMode = VoiceMicMode.MUTED,
                        isSpeaking = false,
                        audioLevel = 0f,
                        mutedByHost = true
                    )
                    VoiceModAction.DEMOTE_LISTENER -> existing.copy(
                        role = VoiceRole.LISTENER,
                        micMode = VoiceMicMode.MUTED,
                        isSpeaking = false,
                        audioLevel = 0f,
                        mutedByHost = true
                    )
                }
                st.copy(
                    groupVoice = st.groupVoice.copy(
                        participants = st.groupVoice.participants + (event.targetId to updated)
                    )
                )
            }
        }
        appendGroupSystemNote(
            if (event.action == VoiceModAction.MUTE_MIC)
                "Host muted ${event.targetAlias}'s mic"
            else
                "Host moved ${event.targetAlias} to listeners"
        )
    }

    private fun handleRemoteVoiceFrame(event: RelayEvent.GroupVoiceFrameReceived) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        if (!room.isGroup || !state.groupVoice.inVoice) return
        val sid = event.senderId
        if (sid in state.groupMutedIds || sid in state.blockedUids || sid in state.groupBannedIds) return

        val level = groupVoiceEngine.onEncryptedVoiceFrameDecoded(
            senderId = sid,
            seq = event.seq,
            adpcmBytes = event.adpcmBytes
        )
        if (level > 0.02f && sid !in state.groupVoice.locallyMutedPeers) {
            noteVoiceActivityForDucking()
        }

        // If a voice frame arrives before their first VOICE_STATE packet, register speaker automatically
        if (!state.groupVoice.participants.containsKey(sid)) {
            val member = state.groupMembers.firstOrNull { it.anonId == sid }
            val fallbackVp = VoiceParticipant(
                anonId = sid,
                alias = member?.alias ?: MemberAliasPalette.autoAliasForAnonId(sid),
                colorIndex = member?.colorIndex ?: MemberAliasPalette.colorIndexForAnonId(sid),
                role = VoiceRole.SPEAKER,
                micMode = VoiceMicMode.OPEN_MIC,
                pitchPreset = if (event.disguised) VoicePitchPreset.VELVET_LOW else VoicePitchPreset.NATURAL,
                isSpeaking = level > 0.02f,
                audioLevel = level,
                updatedAtMillis = System.currentTimeMillis()
            )
            _uiState.update { st ->
                if (st.groupVoice.participants.containsKey(sid)) st
                else st.copy(
                    groupVoice = st.groupVoice.copy(
                        participants = st.groupVoice.participants + (sid to fallbackVp)
                    )
                )
            }
        }
    }

    fun insertMentionIntoDraft(member: GroupMember) {
        val cur = _uiState.value.messageDraft
        val mentionToken = "@${member.alias} "
        // Replace trailing @query if present, else append
        val trailingAtRegex = Regex("""(?:^|\s)@([^\s@]{0,22})$""")
        val match = trailingAtRegex.find(cur)
        val updated = if (match != null) {
            val prefixEnd = match.range.first + if (cur[match.range.first].isWhitespace()) 1 else 0
            cur.substring(0, prefixEnd) + mentionToken
        } else if (cur.isEmpty() || cur.endsWith(" ")) {
            cur + mentionToken
        } else {
            "$cur $mentionToken"
        }
        _uiState.update {
            it.copy(
                messageDraft = updated.take(1000),
                showGroupMembersSheet = false
            )
        }
    }

    private fun appendGroupSystemNote(note: String) {
        val room = _uiState.value.activeRoom ?: return
        val sysMsg = ChatMessage(
            id = CodeGenerator.messageId(),
            roomId = room.id,
            senderId = "system",
            isMine = false,
            text = note,
            kind = MessageKind.SYSTEM.name,
            createdAtMillis = System.currentTimeMillis()
        )
        _uiState.update { st ->
            st.copy(messages = (st.messages + sysMsg).takeLast(400))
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
        val state = _uiState.value
        val engine = relayEngine ?: return
        val room = state.activeRoom ?: return
        val alias = if (room.isGroup) myResolvedAlias(state) else ""
        val shouldType = clipped.isNotBlank()
        if (shouldType && !lastTypingSent) {
            lastTypingSent = true
            engine.sendTyping(true, senderAlias = alias)
        }
        typingResetJob?.cancel()
        if (shouldType) {
            typingResetJob = viewModelScope.launch {
                delay(2800L)
                lastTypingSent = false
                engine.sendTyping(false, senderAlias = alias)
            }
        } else if (lastTypingSent) {
            lastTypingSent = false
            engine.sendTyping(false, senderAlias = alias)
        }
    }

    fun sendMessage(overrideText: String? = null, kind: MessageKind = MessageKind.TEXT) {
        val state = _uiState.value
        val room = state.activeRoom ?: return
        val engine = relayEngine ?: return
        val text = (overrideText ?: state.messageDraft).trim()
        if (text.isEmpty() || room.status != "ACTIVE") return

        val myAlias = if (room.isGroup) myResolvedAlias(state) else ""
        val myColor = if (room.isGroup) myColorIndex(state) else 0

        val attachedReply = if (overrideText == null) {
            state.replyingTo?.let { target ->
                val snippet = RitualPayloadCodec.humanPreviewFor(target.kind, target.text).trim().take(180)
                if (snippet.isNotBlank()) {
                    val targetAlias = when {
                        !room.isGroup -> ""
                        target.isMine || target.senderId == state.myAnonId -> myAlias
                        target.senderAlias.isNotBlank() -> target.senderAlias
                        else -> state.groupMembers.firstOrNull { it.anonId == target.senderId }?.alias
                            ?: MemberAliasPalette.autoAliasForAnonId(target.senderId)
                    }
                    ReplyQuote(
                        id = target.id,
                        text = snippet,
                        senderId = target.senderId,
                        senderAlias = targetAlias
                    )
                } else null
            }
        } else null

        val mentionedIds = if (room.isGroup && overrideText == null) {
            state.groupMembers
                .filter { m -> m.anonId != state.myAnonId && text.contains("@${m.alias}", ignoreCase = true) }
                .map { it.anonId }
                .distinct()
        } else emptyList()

        if (overrideText == null) {
            _uiState.update { it.copy(messageDraft = "", piiWarning = null, replyingTo = null) }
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
            createdAtMillis = System.currentTimeMillis(),
            replyTo = attachedReply,
            senderAlias = myAlias,
            senderColorIndex = myColor,
            mentions = mentionedIds
        )

        val sent = engine.sendEncryptedChatMessage(msg)
        if (!sent) {
            _uiState.update {
                it.copy(snackbarMessage = "Reconnecting to live relay… try again in a second")
            }
            return
        }

        if (state.soundEnabled && overrideText == null) {
            chatSoundEngine.playOutgoingTick()
        }

        val updatedList = (_uiState.value.messages + msg)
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
        val state = _uiState.value
        val room = state.activeRoom
        resetRoomRitualMemory()
        if (room == null) {
            if (findNextImmediately) startSearch() else navigateHome()
            return
        }
        if (room.isGroup && room.isPublic && room.hostId == state.myAnonId && state.groupMembers.size <= 1) {
            relayEngine?.publishPublicGroupClose(room.id)
            _uiState.update { st ->
                st.copy(publicGroups = st.publicGroups.filterNot { it.roomId == room.id })
            }
        }
        relayEngine?.leaveRoom(myAlias = if (room.isGroup) myResolvedAlias(state) else "")
        if (findNextImmediately) {
            val duration = state.chatSeconds
            val msgs = state.messages.filter { MessageKind.fromRaw(it.kind) != MessageKind.SYSTEM }
            val lastMsg = msgs.lastOrNull()
            viewModelScope.launch {
                saveLocalReturnCode(room)
                vaultRepository.updateSessionDuration(
                    roomId = room.id,
                    durationSeconds = duration,
                    messageCount = msgs.size,
                    lastMessageText = lastMsg?.text.orEmpty(),
                    lastMessageKind = lastMsg?.kind ?: MessageKind.TEXT.name,
                    isGroup = room.isGroup,
                    groupTitle = room.title,
                    peakMembers = maxOf(room.peakMembers, state.groupMembers.size)
                )
            }
            if (room.isGroup) {
                openGroupsTab()
                quickJoinGroup()
            } else {
                startSearch()
            }
        } else {
            transitionToEnded(room, endedByMe = true)
        }
    }

    private fun transitionToEnded(room: ChatRoom, endedByMe: Boolean) {
        val state = _uiState.value
        val peak = maxOf(room.peakMembers, state.groupMembers.size)
        resetRoomRitualMemory()
        timerJob?.cancel()
        typingResetJob?.cancel()
        lastTypingSent = false
        val userMessages = state.messages.filter { MessageKind.fromRaw(it.kind) != MessageKind.SYSTEM }
        val peerUid = room.participantUids.firstOrNull { it != state.myAnonId }
        val summary = EndedSummary(
            roomId = room.id,
            returnCode = room.reconnectCode,
            topic = ChatTopic.fromRaw(room.topic).label,
            durationSeconds = state.chatSeconds,
            messageCount = userMessages.size,
            endedByMe = endedByMe,
            peerUid = peerUid,
            isGroup = room.isGroup,
            groupTitle = room.title,
            peakMembers = peak
        )
        val lastMsg = userMessages.lastOrNull()
        _uiState.update {
            it.copy(
                destination = AppDestination.CHAT_ENDED,
                activeRoom = null,
                activeRoomId = null,
                groupMembers = emptyList(),
                groupBannedIds = emptySet(),
                groupMutedIds = emptySet(),
                groupVoteKicks = emptyMap(),
                groupSeenByPeer = emptyMap(),
                groupTypingPeers = emptyMap(),
                groupMusicListeners = emptySet(),
                showGroupMembersSheet = false,
                reportTargetOverride = null,
                replyingTo = null,
                peerLastSeenTs = 0L,
                peerLastSeenMessageId = "",
                peerSeenAtMillis = 0L,
                blindCards = emptyList(),
                trustCapsules = emptyList(),
                sketchStrokes = emptyList(),
                peerSketchOpen = false,
                peerSketchCursor = null,
                activeAmbientSound = AmbientSound.NONE,
                ambientChangedByPeer = false,
                isAmbientMutedLocally = false,
                sharedMusic = SharedMusicState(),
                showMusicDeckSheet = false,
                musicSearchError = null,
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
                lastMessageKind = lastMsg?.kind ?: MessageKind.TEXT.name,
                isGroup = room.isGroup,
                groupTitle = room.title,
                peakMembers = peak
            )
        }
    }

    private suspend fun saveLocalReturnCode(room: ChatRoom) {
        if (room.reconnectCode.length == 6) {
            val formattedTime = SimpleDateFormat("MMM d · HH:mm", Locale.getDefault()).format(Date())
            val topicLabel = if (room.isGroup) {
                "Circle · ${room.title.ifBlank { ChatTopic.fromRaw(room.topic).label }}"
            } else {
                ChatTopic.fromRaw(room.topic).label
            }
            prefsStore.addRecentCode(
                code = room.reconnectCode,
                topic = topicLabel,
                timestampLabel = formattedTime
            )
        }
    }

    // --- Safety Report & Block ---
    fun openReportDialog() {
        _uiState.update { it.copy(showReportDialog = true, reportTargetOverride = null) }
    }

    fun openReportForGroupMember(member: GroupMember) {
        _uiState.update {
            it.copy(
                showGroupMembersSheet = false,
                showReportDialog = true,
                reportTargetOverride = member
            )
        }
    }

    fun closeReportDialog() {
        _uiState.update { it.copy(showReportDialog = false, reportTargetOverride = null) }
    }

    fun submitReport(reason: ReportReason, details: String, alsoBlockAndLeave: Boolean) {
        val state = _uiState.value
        val overrideMember = state.reportTargetOverride
        val peerUid = overrideMember?.anonId
            ?: state.activeRoom?.participantUids?.firstOrNull { it != state.myAnonId }
            ?: state.endedSummary?.peerUid
        val isGroupRoom = state.activeRoom?.isGroup == true

        if (isGroupRoom && !peerUid.isNullOrBlank()) {
            groupVoiceEngine.setPeerLocalMute(peerUid, true)
        }
        _uiState.update { st ->
            st.copy(
                showReportDialog = false,
                reportTargetOverride = null,
                groupMutedIds = if (isGroupRoom && !peerUid.isNullOrBlank()) st.groupMutedIds + peerUid else st.groupMutedIds,
                groupVoice = if (isGroupRoom && !peerUid.isNullOrBlank()) {
                    st.groupVoice.copy(locallyMutedPeers = st.groupVoice.locallyMutedPeers + peerUid)
                } else st.groupVoice,
                snackbarMessage = if (overrideMember != null)
                    "Safety report logged (${reason.label}). ${overrideMember.alias} blocked on this device."
                else
                    "Safety report logged (${reason.label}). Peer blocked on this device."
            )
        }
        viewModelScope.launch {
            if (!peerUid.isNullOrBlank()) {
                prefsStore.addBlockedPeer(peerUid)
            }
            if (alsoBlockAndLeave && _uiState.value.destination == AppDestination.CHAT) {
                if (isGroupRoom) {
                    if (overrideMember == null) {
                        leaveOrNext(findNextImmediately = false)
                    }
                } else {
                    leaveOrNext(findNextImmediately = true)
                }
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
        voiceDuckJob?.cancel()
        pttReleaseJob?.cancel()
        groupVoiceEngine.leaveSession()
        ambientEngine.release()
        chatSoundEngine.release()
        streamAudioPlayer.release()
        musicSearchJob?.cancel()
        directoryPruneJob?.cancel()
        groupLifecycleJob?.cancel()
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
