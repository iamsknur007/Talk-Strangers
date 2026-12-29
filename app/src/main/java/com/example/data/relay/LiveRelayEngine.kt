package com.example.data.relay

import android.util.Base64
import com.example.data.AmbientSound
import com.example.data.ChatLanguage
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.ChatTopic
import com.example.data.CodeGenerator
import com.example.data.GroupMember
import com.example.data.GroupRoomSummary
import com.example.data.MemberAliasPalette
import com.example.data.MessageKind
import com.example.data.MiniGame
import com.example.data.MusicSourceType
import com.example.data.MusicSyncAction
import com.example.data.Region
import com.example.data.ReplyQuote
import com.example.data.SharedTrack
import com.example.data.SketchColor
import com.example.data.SketchStroke
import com.example.data.SketchWidth
import com.example.data.VoiceMicMode
import com.example.data.VoiceModAction
import com.example.data.VoiceParticipant
import com.example.data.VoicePitchPreset
import com.example.data.VoiceRole
import com.example.data.audio.ImaAdpcmCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

sealed interface RelayEvent {
    data class Matched(val room: ChatRoom) : RelayEvent
    data class MessageReceived(val message: ChatMessage) : RelayEvent
    data class PeerSeenReceived(
        val senderId: String,
        val messageId: String,
        val seenUpToTs: Long,
        val seenAtMs: Long,
    ) : RelayEvent
    data class PeerTyping(val isTyping: Boolean) : RelayEvent
    data class GameUpdated(val game: MiniGame, val promptIndex: Long) : RelayEvent
    data class PeerLeft(val roomId: String) : RelayEvent

    // Group Directory & Encrypted Multi-Peer Group Room Events
    data class GroupBeaconReceived(val summary: GroupRoomSummary) : RelayEvent
    data class GroupBeaconClosed(val roomId: String) : RelayEvent
    data class GroupJoinRequestReceived(
        val reqId: String,
        val roomId: String,
        val groupCode: String,
        val requesterId: String,
        val alias: String,
        val colorIndex: Int,
    ) : RelayEvent
    data class GroupJoined(
        val room: ChatRoom,
        val members: List<GroupMember>,
        val bannedIds: Set<String>,
        val initialAmbient: AmbientSound,
        val initialMusic: MusicSyncReceived?,
        val initialVoiceStates: List<VoiceParticipant> = emptyList(),
    ) : RelayEvent
    data class GroupJoinRejected(val reqId: String, val reason: String) : RelayEvent
    data class GroupJoinTimedOut(val reqId: String, val fallbackCreate: Boolean) : RelayEvent
    data class GroupMemberJoined(val member: GroupMember) : RelayEvent
    data class GroupHeartbeatReceived(
        val member: GroupMember,
        val listeningMusic: Boolean,
        val voiceJoined: Boolean? = null,
        val voiceParticipant: VoiceParticipant? = null,
    ) : RelayEvent
    data class GroupMemberLeft(val senderId: String, val alias: String) : RelayEvent
    data class GroupSeenReceived(
        val senderId: String,
        val senderAlias: String,
        val messageId: String,
        val seenUpToTs: Long,
        val seenAtMs: Long,
    ) : RelayEvent
    data class GroupPeerTyping(
        val senderId: String,
        val senderAlias: String,
        val isTyping: Boolean,
    ) : RelayEvent
    data class GroupModKickReceived(
        val senderId: String,
        val senderAlias: String,
        val targetId: String,
        val targetAlias: String,
    ) : RelayEvent
    data class GroupVoteKickReceived(
        val senderId: String,
        val senderAlias: String,
        val targetId: String,
        val targetAlias: String,
    ) : RelayEvent
    data class GroupVoiceStateReceived(
        val senderId: String,
        val inVoice: Boolean,
        val participant: VoiceParticipant,
    ) : RelayEvent
    data class GroupVoiceModReceived(
        val senderId: String,
        val senderAlias: String,
        val targetId: String,
        val targetAlias: String,
        val action: VoiceModAction,
    ) : RelayEvent
    data class GroupVoiceFrameReceived(
        val senderId: String,
        val seq: Int,
        val disguised: Boolean,
        val adpcmBytes: ByteArray,
    ) : RelayEvent

    // Shared Rituals (100% Wire-Compatible across Android & Web)
    data class BlindCommitReceived(
        val cardId: String,
        val senderId: String,
        val prompt: String,
        val sealedEnvelope: String,
        val createdAtMillis: Long,
    ) : RelayEvent

    data class BlindRevealReceived(
        val cardId: String,
        val senderId: String,
        val revealKeyBase64: String,
    ) : RelayEvent

    data class CapsuleOfferReceived(
        val capsuleId: String,
        val senderId: String,
        val label: String,
        val sealedEnvelope: String,
        val createdAtMillis: Long,
    ) : RelayEvent

    data class CapsuleUnlockReceived(
        val capsuleId: String,
        val senderId: String,
        val sealedEnvelope: String,
    ) : RelayEvent

    data class CapsuleOpenReceived(
        val capsuleId: String,
        val senderId: String,
        val revealKeyBase64: String,
    ) : RelayEvent

    data class SketchOpenedByPeer(val senderId: String, val isOpen: Boolean) : RelayEvent
    data class SketchStrokeReceived(val stroke: SketchStroke, val done: Boolean) : RelayEvent
    data class SketchClearedByPeer(val senderId: String) : RelayEvent
    data class AmbientSynced(val sound: AmbientSound, val senderId: String) : RelayEvent

    data class MusicSyncReceived(
        val senderId: String,
        val action: MusicSyncAction,
        val track: SharedTrack?,
        val isPlaying: Boolean,
        val positionSec: Double,
        val updatedAtMs: Long,
    ) : RelayEvent

    data class MusicJoinReceived(
        val senderId: String,
        val joined: Boolean,
    ) : RelayEvent
}

/**
 * Coordinates zero-signup 1-on-1 matchmaking, Return Code reconnection, live Stranger Group Circles,
 * and AES-256-GCM end-to-end encrypted live chat rooms + shared rituals between Android and Web clients.
 */
class LiveRelayEngine(
    private val scope: CoroutineScope,
    val myAnonId: String,
) {
    private val mqtt = MqttWsClient(
        scope = scope,
        clientIdPrefix = "ts_${myAnonId.takeLast(8)}"
    )

    val isConnected: StateFlow<Boolean> = mqtt.connected

    private val _events = MutableSharedFlow<RelayEvent>(extraBufferCapacity = 256)
    val events: SharedFlow<RelayEvent> = _events.asSharedFlow()

    private val inboxTopic = "$TOPIC_PREFIX/inbox/$myAnonId"

    @Volatile
    private var activeTicketId: String? = null
    @Volatile
    private var seekRegion: Region = Region.BANGLADESH
    @Volatile
    private var seekLanguage: ChatLanguage = ChatLanguage.BOTH
    @Volatile
    private var seekTopic: ChatTopic = ChatTopic.ANY
    @Volatile
    private var seekBlocked: Set<String> = emptySet()
    @Volatile
    private var seekReconnectCode: String? = null
    @Volatile
    private var pendingProposal: ChatRoom? = null
    @Volatile
    private var proposalLockUntil: Long = 0L

    @Volatile
    private var currentRoom: ChatRoom? = null

    private var beaconJob: Job? = null
    private var activeReconnectTopic: String? = null

    // Group join & host code routing state
    @Volatile
    private var pendingGroupJoinReqId: String? = null
    @Volatile
    private var pendingJoinAlias: String = ""
    @Volatile
    private var pendingJoinColorIndex: Int = 0
    private var groupJoinJob: Job? = null
    private var activeGroupCodeSeekTopic: String? = null
    private var activeHostCodeTopic: String? = null
    @Volatile
    private var activeGroupVoiceTopic: String? = null

    init {
        mqtt.connect()
        mqtt.subscribe(inboxTopic)
        mqtt.subscribe(GROUP_DIR_TOPIC)
        scope.launch {
            mqtt.incoming.collect { pkt ->
                handlePacket(pkt)
            }
        }
    }

    fun startLobbySearch(
        ticketId: String,
        region: Region,
        language: ChatLanguage,
        topic: ChatTopic,
        blockedIds: Set<String>,
    ) {
        stopActiveRoomAndSearch(notifyLeave = false)
        mqtt.connect()
        mqtt.subscribe(inboxTopic)
        mqtt.subscribe(GROUP_DIR_TOPIC)
        activeTicketId = ticketId
        seekRegion = region
        seekLanguage = language
        seekTopic = topic
        seekBlocked = blockedIds
        seekReconnectCode = null
        pendingProposal = null
        proposalLockUntil = 0L

        mqtt.subscribe(LOBBY_TOPIC)
        beaconJob = scope.launch {
            var elapsedSec = 0
            while (isActive && activeTicketId == ticketId && currentRoom == null) {
                val seekJson = JSONObject().apply {
                    put("type", "SEEK")
                    put("ticketId", ticketId)
                    put("senderId", myAnonId)
                    put("region", region.name)
                    put("language", language.name)
                    put("topic", topic.name)
                    put("elapsed", elapsedSec)
                }.toString()
                mqtt.publish(LOBBY_TOPIC, seekJson)
                delay(1600L)
                elapsedSec += 2
            }
        }
    }

    fun startReconnectSearch(
        ticketId: String,
        returnCode: String,
        note: String,
        region: Region,
        language: ChatLanguage,
        topic: ChatTopic,
        blockedIds: Set<String>,
    ) {
        val cleanCode = CodeGenerator.normalizeCode(returnCode)
        if (cleanCode.length != 6) return
        stopActiveRoomAndSearch(notifyLeave = false)
        mqtt.connect()
        mqtt.subscribe(inboxTopic)
        mqtt.subscribe(GROUP_DIR_TOPIC)

        activeTicketId = ticketId
        seekRegion = region
        seekLanguage = language
        seekTopic = topic
        seekBlocked = blockedIds
        seekReconnectCode = cleanCode
        pendingProposal = null
        proposalLockUntil = 0L

        val topicPath = "$TOPIC_PREFIX/reconnect/$cleanCode"
        activeReconnectTopic = topicPath
        mqtt.subscribe(topicPath)

        beaconJob = scope.launch {
            while (isActive && activeTicketId == ticketId && currentRoom == null) {
                val pingJson = JSONObject().apply {
                    put("type", "RECONNECT_SEEK")
                    put("ticketId", ticketId)
                    put("senderId", myAnonId)
                    put("code", cleanCode)
                    put("note", note.take(200))
                    put("region", region.name)
                    put("language", language.name)
                    put("topic", topic.name)
                }.toString()
                mqtt.publish(topicPath, pingJson)
                delay(1600L)
            }
        }
    }

    fun cancelSearch() {
        activeTicketId = null
        seekReconnectCode = null
        pendingProposal = null
        beaconJob?.cancel()
        mqtt.unsubscribe(LOBBY_TOPIC)
        activeReconnectTopic?.let { mqtt.unsubscribe(it) }
        activeReconnectTopic = null
        cancelGroupJoinHandshake()
    }

    fun cancelGroupJoinHandshake() {
        pendingGroupJoinReqId = null
        groupJoinJob?.cancel()
        groupJoinJob = null
        activeGroupCodeSeekTopic?.let { mqtt.unsubscribe(it) }
        activeGroupCodeSeekTopic = null
    }

    // --- Group Room Creation, Discovery & Handshake ---

    fun hostCreateGroupRoom(room: ChatRoom) {
        stopActiveRoomAndSearch(notifyLeave = false)
        mqtt.connect()
        mqtt.subscribe(inboxTopic)
        mqtt.subscribe(GROUP_DIR_TOPIC)
        currentRoom = room
        mqtt.subscribe(activeRoomTopic(room))
        setHostCodeSubscription(room.reconnectCode)
    }

    fun setHostCodeSubscription(groupCode: String?) {
        val clean = groupCode?.let { CodeGenerator.normalizeCode(it) }.orEmpty()
        val desiredTopic = if (clean.length == 6) groupCodeTopic(clean) else null
        if (activeHostCodeTopic == desiredTopic) return
        activeHostCodeTopic?.let { mqtt.unsubscribe(it) }
        activeHostCodeTopic = desiredTopic
        if (desiredTopic != null) {
            mqtt.subscribe(desiredTopic)
        }
    }

    fun updateCurrentRoomMetadata(room: ChatRoom) {
        val cur = currentRoom
        if (cur != null && cur.id == room.id) {
            currentRoom = room
        }
    }

    fun requestJoinPublicGroup(
        summary: GroupRoomSummary,
        myAlias: String,
        myColorIndex: Int,
        fallbackCreate: Boolean,
        timeoutMs: Long = if (fallbackCreate) 1850L else 4500L,
    ): String {
        cancelGroupJoinHandshake()
        mqtt.connect()
        mqtt.subscribe(inboxTopic)
        val reqId = CodeGenerator.groupJoinReqId()
        pendingGroupJoinReqId = reqId
        pendingJoinAlias = myAlias
        pendingJoinColorIndex = myColorIndex

        val reqJson = JSONObject().apply {
            put("type", "GROUP_JOIN_REQ")
            put("reqId", reqId)
            put("roomId", summary.roomId)
            put("groupCode", summary.groupCode)
            put("requesterId", myAnonId)
            put("alias", myAlias)
            put("colorIndex", myColorIndex)
            put("ts", System.currentTimeMillis())
        }.toString()

        groupJoinJob = scope.launch {
            mqtt.publish("$TOPIC_PREFIX/inbox/${summary.hostId}", reqJson)
            if (timeoutMs > 1500L) {
                delay(1400L)
                if (isActive && pendingGroupJoinReqId == reqId && currentRoom == null) {
                    mqtt.publish("$TOPIC_PREFIX/inbox/${summary.hostId}", reqJson)
                }
                delay(timeoutMs - 1400L)
            } else {
                delay(timeoutMs)
            }
            if (isActive && pendingGroupJoinReqId == reqId) {
                pendingGroupJoinReqId = null
                _events.tryEmit(RelayEvent.GroupJoinTimedOut(reqId = reqId, fallbackCreate = fallbackCreate))
            }
        }
        return reqId
    }

    fun requestJoinGroupByCode(
        code: String,
        myAlias: String,
        myColorIndex: Int,
        knownHostId: String? = null,
        knownRoomId: String? = null,
    ): String? {
        val cleanCode = CodeGenerator.normalizeCode(code)
        if (cleanCode.length != 6) return null
        cancelGroupJoinHandshake()
        mqtt.connect()
        mqtt.subscribe(inboxTopic)

        val reqId = CodeGenerator.groupJoinReqId()
        pendingGroupJoinReqId = reqId
        pendingJoinAlias = myAlias
        pendingJoinColorIndex = myColorIndex

        val codeTopic = groupCodeTopic(cleanCode)
        activeGroupCodeSeekTopic = codeTopic

        groupJoinJob = scope.launch {
            var elapsed = 0L
            while (isActive && pendingGroupJoinReqId == reqId && elapsed < 5400L) {
                val now = System.currentTimeMillis()
                val seekPayload = JSONObject().apply {
                    put("type", "GROUP_CODE_SEEK")
                    put("reqId", reqId)
                    put("requesterId", myAnonId)
                    put("alias", myAlias)
                    put("colorIndex", myColorIndex)
                    put("ts", now)
                }.toString()
                mqtt.publish(codeTopic, seekPayload)

                if (!knownHostId.isNullOrBlank()) {
                    val directReq = JSONObject().apply {
                        put("type", "GROUP_JOIN_REQ")
                        put("reqId", reqId)
                        put("roomId", knownRoomId.orEmpty())
                        put("groupCode", cleanCode)
                        put("requesterId", myAnonId)
                        put("alias", myAlias)
                        put("colorIndex", myColorIndex)
                        put("ts", now)
                    }.toString()
                    mqtt.publish("$TOPIC_PREFIX/inbox/$knownHostId", directReq)
                }

                delay(1350L)
                elapsed += 1350L
            }
            if (isActive && pendingGroupJoinReqId == reqId) {
                pendingGroupJoinReqId = null
                activeGroupCodeSeekTopic = null
                _events.tryEmit(RelayEvent.GroupJoinTimedOut(reqId = reqId, fallbackCreate = false))
            }
        }
        return reqId
    }

    fun respondGroupJoinAccept(
        requesterId: String,
        reqId: String,
        room: ChatRoom,
        members: List<GroupMember>,
        bannedIds: Set<String>,
        activeAmbientSound: AmbientSound,
        sharedTrack: SharedTrack?,
        sharedMusicPlaying: Boolean,
        sharedMusicPosSec: Double,
        voiceStates: List<VoiceParticipant> = emptyList(),
    ): Boolean {
        val membersArr = JSONArray()
        members.forEach { m ->
            membersArr.put(
                JSONObject().apply {
                    put("anonId", m.anonId)
                    put("alias", m.alias)
                    put("colorIndex", m.colorIndex)
                    put("joinedAtMs", m.joinedAtMillis)
                    put("isHost", m.isHost)
                }
            )
        }
        val bannedArr = JSONArray()
        bannedIds.forEach { bannedArr.put(it) }
        val voiceArr = JSONArray()
        voiceStates.forEach { vp ->
            voiceArr.put(
                JSONObject().apply {
                    put("anonId", vp.anonId)
                    put("alias", vp.alias)
                    put("colorIndex", vp.colorIndex)
                    put("role", vp.role.name)
                    put("micMode", vp.micMode.name)
                    put("pitchPreset", vp.pitchPreset.name)
                    put("mutedByHost", vp.mutedByHost)
                }
            )
        }

        val acceptJson = JSONObject().apply {
            put("type", "GROUP_JOIN_ACCEPT")
            put("reqId", reqId)
            put("roomId", room.id)
            put("groupCode", room.reconnectCode)
            put("title", room.title)
            put("isPublic", room.isPublic)
            put("region", room.region)
            put("language", room.language)
            put("topic", room.topic)
            put("maxMembers", room.maxMembers)
            put("hostId", room.hostId)
            put("roomKey", room.roomKeyBase64)
            put("members", membersArr)
            put("bannedIds", bannedArr)
            put("voiceStates", voiceArr)
            put("activeGame", room.activeGame)
            put("gamePromptIndex", room.gamePromptIndex)
            put("activeAmbientSound", activeAmbientSound.name)
            if (sharedTrack != null) {
                put(
                    "sharedMusic",
                    JSONObject().apply {
                        put(
                            "track",
                            JSONObject().apply {
                                put("trackId", sharedTrack.trackId)
                                put("sourceType", sharedTrack.sourceType.name)
                                put("title", sharedTrack.title)
                                put("artist", sharedTrack.artist)
                                put("mediaRef", sharedTrack.mediaRef)
                                put("thumbnailUrl", sharedTrack.resolvedThumbnailUrl)
                            }
                        )
                        put("isPlaying", sharedMusicPlaying)
                        put("positionSec", sharedMusicPosSec)
                        put("updatedAtMs", System.currentTimeMillis())
                    }
                )
            }
        }.toString()
        return mqtt.publish("$TOPIC_PREFIX/inbox/$requesterId", acceptJson)
    }

    fun respondGroupJoinReject(
        requesterId: String,
        reqId: String,
        roomId: String,
        groupCode: String,
        reason: String,
    ): Boolean {
        val rejectJson = JSONObject().apply {
            put("type", "GROUP_JOIN_REJECT")
            put("reqId", reqId)
            put("roomId", roomId)
            put("groupCode", groupCode)
            put("reason", reason)
        }.toString()
        return mqtt.publish("$TOPIC_PREFIX/inbox/$requesterId", rejectJson)
    }

    fun publishPublicGroupBeacon(
        room: ChatRoom,
        hostAlias: String,
        memberCount: Int,
        activeMusicTitle: String,
        voiceCount: Int = 0,
    ): Boolean {
        if (!room.isGroup || !room.isPublic) return false
        val beaconJson = JSONObject().apply {
            put("type", "GROUP_BEACON")
            put("roomId", room.id)
            put("groupCode", room.reconnectCode)
            put("title", room.title)
            put("region", room.region)
            put("language", room.language)
            put("topic", room.topic)
            put("hostId", myAnonId)
            put("hostAlias", hostAlias)
            put("maxMembers", room.maxMembers)
            put("memberCount", memberCount)
            put("activeMusicTitle", activeMusicTitle.take(120))
            put("activeGame", room.activeGame)
            put("voiceCount", voiceCount.coerceIn(0, room.maxMembers))
            put("ts", System.currentTimeMillis())
        }.toString()
        return mqtt.publish(GROUP_DIR_TOPIC, beaconJson)
    }

    fun publishPublicGroupClose(roomId: String): Boolean {
        if (roomId.isBlank()) return false
        val closeJson = JSONObject().apply {
            put("type", "GROUP_BEACON_CLOSE")
            put("roomId", roomId)
            put("hostId", myAnonId)
        }.toString()
        return mqtt.publish(GROUP_DIR_TOPIC, closeJson)
    }

    fun sendGroupHeartbeat(
        alias: String,
        colorIndex: Int,
        joinedAtMillis: Long,
        isHost: Boolean,
        listeningMusic: Boolean,
        inVoice: Boolean = false,
        voiceParticipant: VoiceParticipant? = null,
    ): Boolean {
        val room = currentRoom ?: return false
        if (!room.isGroup) return false
        val voiceJson = if (inVoice && voiceParticipant != null) {
            JSONObject().apply {
                put("inVoice", true)
                put("role", voiceParticipant.role.name)
                put("micMode", voiceParticipant.micMode.name)
                put("pitchPreset", voiceParticipant.pitchPreset.name)
                put("speaking", voiceParticipant.isSpeaking)
                put("mutedByHost", voiceParticipant.mutedByHost)
            }
        } else {
            JSONObject().apply {
                put("inVoice", false)
            }
        }
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "GROUP_HEARTBEAT")
                put("senderId", myAnonId)
                put("alias", alias)
                put("colorIndex", colorIndex)
                put("joinedAtMs", joinedAtMillis)
                put("isHost", isHost)
                put("listeningMusic", listeningMusic)
                put("voice", voiceJson)
                put("ts", System.currentTimeMillis())
            }
        )
    }

    fun setGroupVoiceSubscription(enabled: Boolean) {
        val room = currentRoom
        val desiredTopic = if (enabled && room != null && room.isGroup) {
            groupVoiceTopic(room.id)
        } else {
            null
        }
        if (activeGroupVoiceTopic == desiredTopic) return
        activeGroupVoiceTopic?.let { mqtt.unsubscribe(it) }
        activeGroupVoiceTopic = desiredTopic
        if (desiredTopic != null) {
            mqtt.subscribe(desiredTopic)
        }
    }

    fun sendVoiceState(
        alias: String,
        colorIndex: Int,
        inVoice: Boolean,
        role: VoiceRole,
        micMode: VoiceMicMode,
        pitchPreset: VoicePitchPreset,
        speaking: Boolean,
        mutedByHost: Boolean,
    ): Boolean {
        val room = currentRoom ?: return false
        if (!room.isGroup) return false
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "VOICE_STATE")
                put("senderId", myAnonId)
                put("alias", alias)
                put("colorIndex", colorIndex)
                put("inVoice", inVoice)
                put("role", role.name)
                put("micMode", micMode.name)
                put("pitchPreset", pitchPreset.name)
                put("speaking", speaking)
                put("mutedByHost", mutedByHost)
                put("ts", System.currentTimeMillis())
            }
        )
    }

    fun sendVoiceMod(
        senderAlias: String,
        targetId: String,
        targetAlias: String,
        action: VoiceModAction,
    ): Boolean {
        val room = currentRoom ?: return false
        if (!room.isGroup) return false
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "VOICE_MOD")
                put("senderId", myAnonId)
                put("senderAlias", senderAlias)
                put("targetId", targetId)
                put("targetAlias", targetAlias)
                put("action", action.name)
                put("ts", System.currentTimeMillis())
            }
        )
    }

    fun publishEncryptedVoiceFrame(
        seq: Int,
        disguised: Boolean,
        adpcmBytes: ByteArray,
    ): Boolean {
        val room = currentRoom ?: return false
        if (!room.isGroup) return false
        val topic = activeGroupVoiceTopic ?: groupVoiceTopic(room.id)
        val plain = JSONObject().apply {
            put("t", "VF")
            put("u", myAnonId)
            put("q", seq)
            put("r", ImaAdpcmCodec.SAMPLE_RATE_HZ)
            put("p", if (disguised) 1 else 0)
            put("d", Base64.encodeToString(adpcmBytes, Base64.NO_WRAP))
        }.toString()
        val encrypted = TransportCrypto.encryptPacket(room.roomKeyBase64, plain)
        return mqtt.publish(topic, encrypted)
    }

    fun sendGroupSeen(
        senderAlias: String,
        messageId: String,
        seenUpToTs: Long,
        seenAtMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val room = currentRoom ?: return false
        if (!room.isGroup) return false
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "GROUP_SEEN")
                put("senderId", myAnonId)
                put("senderAlias", senderAlias)
                put("messageId", messageId)
                put("seenUpToTs", seenUpToTs)
                put("seenAt", seenAtMs)
            }
        )
    }

    fun sendGroupModKick(
        senderAlias: String,
        targetId: String,
        targetAlias: String,
    ): Boolean {
        val room = currentRoom ?: return false
        if (!room.isGroup) return false
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "GROUP_MOD_KICK")
                put("senderId", myAnonId)
                put("senderAlias", senderAlias)
                put("targetId", targetId)
                put("targetAlias", targetAlias)
                put("ts", System.currentTimeMillis())
            }
        )
    }

    fun sendGroupVoteKick(
        senderAlias: String,
        targetId: String,
        targetAlias: String,
    ): Boolean {
        val room = currentRoom ?: return false
        if (!room.isGroup) return false
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "GROUP_VOTE_KICK")
                put("senderId", myAnonId)
                put("senderAlias", senderAlias)
                put("targetId", targetId)
                put("targetAlias", targetAlias)
                put("ts", System.currentTimeMillis())
            }
        )
    }

    private fun publishEncryptedToRoom(json: JSONObject): Boolean {
        val room = currentRoom ?: return false
        val encrypted = TransportCrypto.encryptPacket(room.roomKeyBase64, json.toString())
        return mqtt.publish(activeRoomTopic(room), encrypted)
    }

    fun sendEncryptedChatMessage(message: ChatMessage): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "MSG")
                put("id", message.id)
                put("senderId", myAnonId)
                if (message.senderAlias.isNotBlank()) {
                    put("senderAlias", message.senderAlias)
                    put("senderColorIndex", message.senderColorIndex)
                }
                put("text", message.text)
                put("kind", message.kind)
                put("ts", message.createdAtMillis)
                if (message.mentions.isNotEmpty()) {
                    val arr = JSONArray()
                    message.mentions.take(12).forEach { arr.put(it) }
                    put("mentions", arr)
                }
                message.replyTo?.takeIf { it.text.isNotBlank() }?.let { quote ->
                    put(
                        "replyTo",
                        JSONObject().apply {
                            put("id", quote.id)
                            put("text", quote.text.take(180))
                            put("senderId", quote.senderId)
                            if (quote.senderAlias.isNotBlank()) {
                                put("senderAlias", quote.senderAlias)
                            }
                        }
                    )
                }
            }
        )
    }

    fun sendMessageSeen(
        messageId: String,
        seenUpToTs: Long,
        seenAtMs: Long = System.currentTimeMillis(),
    ): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "MSG_SEEN")
                put("senderId", myAnonId)
                put("messageId", messageId)
                put("seenUpToTs", seenUpToTs)
                put("seenAt", seenAtMs)
            }
        )
    }

    fun sendTyping(isTyping: Boolean, senderAlias: String = "") {
        publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "TYPING")
                put("senderId", myAnonId)
                if (senderAlias.isNotBlank()) {
                    put("senderAlias", senderAlias)
                }
                put("typing", isTyping)
            }
        )
    }

    fun sendGameUpdate(game: MiniGame, promptIndex: Long) {
        val room = currentRoom ?: return
        currentRoom = room.copy(activeGame = game.name, gamePromptIndex = promptIndex)
        publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "GAME")
                put("senderId", myAnonId)
                put("game", game.name)
                put("promptIndex", promptIndex)
            }
        )
    }

    // --- Shared Ritual Packets ---

    fun sendBlindCommit(cardId: String, prompt: String, sealedEnvelope: String, createdAtMillis: Long): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "BLIND_COMMIT")
                put("senderId", myAnonId)
                put("cardId", cardId)
                put("prompt", prompt)
                put("sealed", sealedEnvelope)
                put("ts", createdAtMillis)
            }
        )
    }

    fun sendBlindReveal(cardId: String, revealKeyBase64: String): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "BLIND_REVEAL")
                put("senderId", myAnonId)
                put("cardId", cardId)
                put("revealKey", revealKeyBase64)
            }
        )
    }

    fun sendCapsuleOffer(capsuleId: String, label: String, sealedEnvelope: String, createdAtMillis: Long): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "CAPSULE_OFFER")
                put("senderId", myAnonId)
                put("capsuleId", capsuleId)
                put("label", label)
                put("sealed", sealedEnvelope)
                put("ts", createdAtMillis)
            }
        )
    }

    fun sendCapsuleUnlock(capsuleId: String, sealedEnvelope: String): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "CAPSULE_UNLOCK")
                put("senderId", myAnonId)
                put("capsuleId", capsuleId)
                put("sealed", sealedEnvelope)
            }
        )
    }

    fun sendCapsuleOpen(capsuleId: String, revealKeyBase64: String): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "CAPSULE_OPEN")
                put("senderId", myAnonId)
                put("capsuleId", capsuleId)
                put("revealKey", revealKeyBase64)
            }
        )
    }

    fun sendSketchOpenState(isOpen: Boolean) {
        publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "SKETCH_OPEN")
                put("senderId", myAnonId)
                put("open", isOpen)
            }
        )
    }

    fun sendSketchStroke(stroke: SketchStroke, done: Boolean) {
        val ptsArr = JSONArray()
        stroke.points.forEach { ptsArr.put(it) }
        publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "SKETCH_STROKE")
                put("senderId", myAnonId)
                put("strokeId", stroke.id)
                put("color", stroke.color.name)
                put("width", stroke.width.name)
                put("pts", ptsArr)
                put("done", done)
            }
        )
    }

    fun sendSketchClear() {
        publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "SKETCH_CLEAR")
                put("senderId", myAnonId)
            }
        )
    }

    fun sendAmbientSync(sound: AmbientSound): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "AMBIENT_SYNC")
                put("senderId", myAnonId)
                put("sound", sound.name)
            }
        )
    }

    fun sendMusicSync(
        action: MusicSyncAction,
        track: SharedTrack?,
        isPlaying: Boolean,
        positionSec: Double,
        updatedAtMs: Long = System.currentTimeMillis(),
    ): Boolean {
        val trackObj = track?.let {
            JSONObject().apply {
                put("trackId", it.trackId)
                put("sourceType", it.sourceType.name)
                put("title", it.title)
                put("artist", it.artist)
                put("mediaRef", it.mediaRef)
                put("thumbnailUrl", it.resolvedThumbnailUrl)
            }
        }
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "MUSIC_SYNC")
                put("senderId", myAnonId)
                put("action", action.name)
                if (trackObj != null) put("track", trackObj)
                put("isPlaying", isPlaying)
                put("positionSec", positionSec)
                put("updatedAtMs", updatedAtMs)
            }
        )
    }

    fun sendMusicJoin(joined: Boolean): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "MUSIC_JOIN")
                put("senderId", myAnonId)
                put("joined", joined)
            }
        )
    }

    fun leaveRoom(myAlias: String = "") {
        stopActiveRoomAndSearch(notifyLeave = true, myAlias = myAlias)
    }

    fun detachRoomWithoutLeave() {
        stopActiveRoomAndSearch(notifyLeave = false)
    }

    fun shutdown() {
        stopActiveRoomAndSearch(notifyLeave = true)
        mqtt.close()
    }

    private fun stopActiveRoomAndSearch(notifyLeave: Boolean, myAlias: String = "") {
        cancelSearch()
        setHostCodeSubscription(null)
        activeGroupVoiceTopic?.let { mqtt.unsubscribe(it) }
        activeGroupVoiceTopic = null
        val room = currentRoom
        if (room != null) {
            if (notifyLeave) {
                val plain = if (room.isGroup) {
                    JSONObject().apply {
                        put("type", "GROUP_LEAVE")
                        put("senderId", myAnonId)
                        put("alias", myAlias.ifBlank { MemberAliasPalette.autoAliasForAnonId(myAnonId) })
                        put("ts", System.currentTimeMillis())
                    }.toString()
                } else {
                    JSONObject().apply {
                        put("type", "LEAVE")
                        put("senderId", myAnonId)
                    }.toString()
                }
                mqtt.publish(activeRoomTopic(room), TransportCrypto.encryptPacket(room.roomKeyBase64, plain))
            }
            mqtt.unsubscribe(activeRoomTopic(room))
            currentRoom = null
        }
    }

    private fun handlePacket(pkt: MqttPacket) {
        val myTicket = activeTicketId
        when {
            pkt.topic == GROUP_DIR_TOPIC -> {
                handleGroupDirectoryPacket(pkt.payload)
            }
            activeHostCodeTopic != null && pkt.topic == activeHostCodeTopic -> {
                handleHostGroupCodeSeek(pkt.payload)
            }
            pkt.topic == LOBBY_TOPIC -> {
                if (myTicket != null && currentRoom == null && seekReconnectCode == null) {
                    handleLobbySeek(myTicket, pkt.payload)
                }
            }
            pkt.topic == activeReconnectTopic -> {
                if (myTicket != null && currentRoom == null && seekReconnectCode != null) {
                    handleReconnectSeek(myTicket, pkt.payload)
                }
            }
            pkt.topic == inboxTopic -> {
                handleInboxPacket(pkt.payload)
            }
            currentRoom != null && pkt.topic == activeGroupVoiceTopic -> {
                handleEncryptedVoiceFramePacket(currentRoom!!, pkt.payload)
            }
            currentRoom != null && pkt.topic == activeRoomTopic(currentRoom!!) -> {
                handleEncryptedRoomPacket(currentRoom!!, pkt.payload)
            }
        }
    }

    private fun handleEncryptedVoiceFramePacket(room: ChatRoom, envelope: String) {
        val plain = TransportCrypto.decryptPacket(room.roomKeyBase64, envelope) ?: return
        val json = runCatching { JSONObject(plain) }.getOrNull() ?: return
        if (json.optString("t") != "VF") return
        val senderId = json.optString("u")
        if (senderId.isBlank() || senderId == myAnonId) return
        val dBase64 = json.optString("d")
        if (dBase64.isBlank()) return
        val adpcmBytes = runCatching { Base64.decode(dBase64, Base64.DEFAULT) }.getOrNull() ?: return
        if (adpcmBytes.size < ImaAdpcmCodec.FRAME_BYTES) return
        val seq = json.optInt("q", 0)
        val disguised = json.optInt("p", 0) != 0
        _events.tryEmit(
            RelayEvent.GroupVoiceFrameReceived(
                senderId = senderId,
                seq = seq,
                disguised = disguised,
                adpcmBytes = adpcmBytes
            )
        )
    }

    private fun handleGroupDirectoryPacket(payload: String) {
        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return
        when (json.optString("type")) {
            "GROUP_BEACON" -> {
                val roomId = json.optString("roomId")
                val groupCode = CodeGenerator.normalizeCode(json.optString("groupCode"))
                val hostId = json.optString("hostId")
                if (roomId.isBlank() || groupCode.length != 6 || hostId.isBlank()) return
                val topic = ChatTopic.fromRaw(json.optString("topic"))
                val maxMembers = json.optInt("maxMembers", 8).coerceIn(3, 12)
                val summary = GroupRoomSummary(
                    roomId = roomId,
                    groupCode = groupCode,
                    title = MemberAliasPalette.sanitizeGroupTitle(json.optString("title"), topic),
                    region = Region.fromRaw(json.optString("region")),
                    language = ChatLanguage.fromRaw(json.optString("language")),
                    topic = topic,
                    hostId = hostId,
                    hostAlias = MemberAliasPalette.sanitizeNickname(json.optString("hostAlias"))
                        .ifBlank { MemberAliasPalette.autoAliasForAnonId(hostId) },
                    maxMembers = maxMembers,
                    memberCount = json.optInt("memberCount", 1).coerceIn(1, 12),
                    activeMusicTitle = json.optString("activeMusicTitle").take(120),
                    activeGame = MiniGame.fromRaw(json.optString("activeGame")),
                    voiceCount = json.optInt("voiceCount", 0).coerceIn(0, maxMembers),
                    lastSeenMillis = System.currentTimeMillis()
                )
                _events.tryEmit(RelayEvent.GroupBeaconReceived(summary))
            }
            "GROUP_BEACON_CLOSE" -> {
                val roomId = json.optString("roomId")
                if (roomId.isNotBlank()) {
                    _events.tryEmit(RelayEvent.GroupBeaconClosed(roomId))
                }
            }
        }
    }

    private fun handleHostGroupCodeSeek(payload: String) {
        val room = currentRoom ?: return
        if (!room.isGroup) return
        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return
        if (json.optString("type") != "GROUP_CODE_SEEK") return
        val requesterId = json.optString("requesterId")
        val reqId = json.optString("reqId")
        if (requesterId.isBlank() || requesterId == myAnonId || reqId.isBlank()) return
        val alias = MemberAliasPalette.sanitizeNickname(json.optString("alias"))
            .ifBlank { MemberAliasPalette.autoAliasForAnonId(requesterId) }
        val colorIndex = json.optInt("colorIndex", MemberAliasPalette.colorIndexForAnonId(requesterId)).coerceIn(0, 7)
        _events.tryEmit(
            RelayEvent.GroupJoinRequestReceived(
                reqId = reqId,
                roomId = room.id,
                groupCode = room.reconnectCode,
                requesterId = requesterId,
                alias = alias,
                colorIndex = colorIndex
            )
        )
    }

    private fun handleLobbySeek(myTicket: String, payload: String) {
        val now = System.currentTimeMillis()
        if (now < proposalLockUntil) return
        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return
        if (json.optString("type") != "SEEK") return
        val peerId = json.optString("senderId")
        val peerTicket = json.optString("ticketId")
        if (peerId.isBlank() || peerId == myAnonId || peerTicket.isBlank()) return
        if (seekBlocked.contains(peerId)) return

        val peerRegion = Region.fromRaw(json.optString("region"))
        val peerLang = ChatLanguage.fromRaw(json.optString("language"))
        val peerTopic = ChatTopic.fromRaw(json.optString("topic"))
        val peerElapsed = json.optInt("elapsed", 0)

        val regionCompat = seekRegion == peerRegion ||
            seekRegion == Region.GLOBAL ||
            peerRegion == Region.GLOBAL ||
            peerElapsed >= 4
        val langCompat = seekLanguage == ChatLanguage.BOTH ||
            peerLang == ChatLanguage.BOTH ||
            seekLanguage == peerLang

        if (!regionCompat || !langCompat) return

        // Deterministic tie-breaker so only ONE side proposes
        if (myTicket > peerTicket) {
            proposeMatch(
                myTicket = myTicket,
                peerId = peerId,
                peerTicket = peerTicket,
                returnCode = CodeGenerator.returnCode(),
                chosenTopic = if (seekTopic == peerTopic) seekTopic else if (seekTopic != ChatTopic.ANY) seekTopic else peerTopic
            )
        }
    }

    private fun handleReconnectSeek(myTicket: String, payload: String) {
        val now = System.currentTimeMillis()
        if (now < proposalLockUntil) return
        val expectedCode = seekReconnectCode ?: return
        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return
        if (json.optString("type") != "RECONNECT_SEEK") return
        val peerId = json.optString("senderId")
        val peerTicket = json.optString("ticketId")
        val code = json.optString("code")
        if (code != expectedCode || peerId.isBlank() || peerId == myAnonId || peerTicket.isBlank()) return
        if (seekBlocked.contains(peerId)) return

        if (myTicket > peerTicket) {
            proposeMatch(
                myTicket = myTicket,
                peerId = peerId,
                peerTicket = peerTicket,
                returnCode = expectedCode,
                chosenTopic = seekTopic
            )
        }
    }

    private fun proposeMatch(
        myTicket: String,
        peerId: String,
        peerTicket: String,
        returnCode: String,
        chosenTopic: ChatTopic,
    ) {
        val roomId = CodeGenerator.roomId()
        val roomKey = CodeGenerator.generateRoomKeyBase64()
        val room = ChatRoom(
            id = roomId,
            participantUids = listOf(myAnonId, peerId),
            status = "ACTIVE",
            region = seekRegion.name,
            language = seekLanguage.name,
            topic = chosenTopic.name,
            reconnectCode = returnCode,
            roomKeyBase64 = roomKey,
            createdAtMillis = System.currentTimeMillis()
        )
        pendingProposal = room
        proposalLockUntil = System.currentTimeMillis() + 2600L

        val offerJson = JSONObject().apply {
            put("type", "MATCH_OFFER")
            put("fromId", myAnonId)
            put("fromTicketId", myTicket)
            put("toTicketId", peerTicket)
            put("roomId", roomId)
            put("returnCode", returnCode)
            put("roomKey", roomKey)
            put("region", room.region)
            put("language", room.language)
            put("topic", room.topic)
        }.toString()
        mqtt.publish("$TOPIC_PREFIX/inbox/$peerId", offerJson)
    }

    private fun handleInboxPacket(payload: String) {
        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return
        when (json.optString("type")) {
            "MATCH_OFFER" -> {
                val myTicket = activeTicketId ?: return
                if (currentRoom != null) return
                val toTicket = json.optString("toTicketId")
                val fromId = json.optString("fromId")
                val roomId = json.optString("roomId")
                val roomKey = json.optString("roomKey")
                if (toTicket != myTicket || fromId.isBlank() || roomId.isBlank() || roomKey.isBlank()) return
                if (seekBlocked.contains(fromId)) return

                val room = ChatRoom(
                    id = roomId,
                    participantUids = listOf(fromId, myAnonId),
                    status = "ACTIVE",
                    region = json.optString("region", seekRegion.name),
                    language = json.optString("language", seekLanguage.name),
                    topic = json.optString("topic", seekTopic.name),
                    reconnectCode = json.optString("returnCode", CodeGenerator.returnCode()),
                    roomKeyBase64 = roomKey,
                    createdAtMillis = System.currentTimeMillis()
                )
                activateRoom(room)

                val acceptJson = JSONObject().apply {
                    put("type", "MATCH_ACCEPT")
                    put("fromId", myAnonId)
                    put("toTicketId", json.optString("fromTicketId"))
                    put("roomId", roomId)
                }.toString()
                mqtt.publish("$TOPIC_PREFIX/inbox/$fromId", acceptJson)
            }

            "MATCH_ACCEPT" -> {
                val myTicket = activeTicketId ?: return
                if (currentRoom != null) return
                val proposed = pendingProposal ?: return
                val toTicket = json.optString("toTicketId")
                val roomId = json.optString("roomId")
                if (toTicket == myTicket && roomId == proposed.id) {
                    activateRoom(proposed)
                }
            }

            "GROUP_JOIN_REQ" -> {
                val room = currentRoom ?: return
                if (!room.isGroup) return
                val reqId = json.optString("reqId")
                val requesterId = json.optString("requesterId")
                if (reqId.isBlank() || requesterId.isBlank() || requesterId == myAnonId) return
                val targetRoomId = json.optString("roomId")
                val targetCode = CodeGenerator.normalizeCode(json.optString("groupCode"))
                if (targetRoomId.isNotBlank() && targetRoomId != room.id) return
                if (targetCode.isNotBlank() && targetCode != room.reconnectCode) return

                val alias = MemberAliasPalette.sanitizeNickname(json.optString("alias"))
                    .ifBlank { MemberAliasPalette.autoAliasForAnonId(requesterId) }
                val colorIndex = json.optInt("colorIndex", MemberAliasPalette.colorIndexForAnonId(requesterId))
                    .coerceIn(0, 7)

                _events.tryEmit(
                    RelayEvent.GroupJoinRequestReceived(
                        reqId = reqId,
                        roomId = room.id,
                        groupCode = room.reconnectCode,
                        requesterId = requesterId,
                        alias = alias,
                        colorIndex = colorIndex
                    )
                )
            }

            "GROUP_JOIN_ACCEPT" -> {
                val expectedReqId = pendingGroupJoinReqId ?: return
                val reqId = json.optString("reqId")
                if (reqId != expectedReqId) return
                val roomId = json.optString("roomId")
                val roomKey = json.optString("roomKey")
                val groupCode = CodeGenerator.normalizeCode(json.optString("groupCode"))
                if (roomId.isBlank() || roomKey.isBlank() || groupCode.length != 6) return

                val myAlias = pendingJoinAlias.ifBlank { MemberAliasPalette.autoAliasForAnonId(myAnonId) }
                val myColor = pendingJoinColorIndex.coerceIn(0, 7)
                cancelGroupJoinHandshake()
                stopActiveRoomAndSearch(notifyLeave = false)

                val now = System.currentTimeMillis()
                val hostId = json.optString("hostId")
                val topicEnum = ChatTopic.fromRaw(json.optString("topic"))
                val membersArr = json.optJSONArray("members")
                val parsedMembers = buildList {
                    if (membersArr != null) {
                        for (i in 0 until membersArr.length()) {
                            val m = membersArr.optJSONObject(i) ?: continue
                            val mId = m.optString("anonId")
                            if (mId.isBlank()) continue
                            val joinedAt = m.optLong("joinedAtMs", now)
                            add(
                                GroupMember(
                                    anonId = mId,
                                    alias = MemberAliasPalette.sanitizeNickname(m.optString("alias"))
                                        .ifBlank { MemberAliasPalette.autoAliasForAnonId(mId) },
                                    colorIndex = m.optInt("colorIndex", MemberAliasPalette.colorIndexForAnonId(mId)).coerceIn(0, 7),
                                    joinedAtMillis = joinedAt,
                                    lastHeartbeatMillis = now,
                                    isHost = m.optBoolean("isHost", mId == hostId)
                                )
                            )
                        }
                    }
                    if (none { it.anonId == myAnonId }) {
                        add(
                            GroupMember(
                                anonId = myAnonId,
                                alias = myAlias,
                                colorIndex = myColor,
                                joinedAtMillis = now,
                                lastHeartbeatMillis = now,
                                isHost = myAnonId == hostId
                            )
                        )
                    }
                }

                val bannedArr = json.optJSONArray("bannedIds")
                val parsedBanned = buildSet {
                    if (bannedArr != null) {
                        for (i in 0 until bannedArr.length()) {
                            val bId = bannedArr.optString(i)
                            if (bId.isNotBlank()) add(bId)
                        }
                    }
                }

                val room = ChatRoom(
                    id = roomId,
                    participantUids = parsedMembers.map { it.anonId },
                    status = "ACTIVE",
                    region = Region.fromRaw(json.optString("region")).name,
                    language = ChatLanguage.fromRaw(json.optString("language")).name,
                    topic = topicEnum.name,
                    reconnectCode = groupCode,
                    roomKeyBase64 = roomKey,
                    activeGame = MiniGame.fromRaw(json.optString("activeGame")).name,
                    gamePromptIndex = json.optLong("gamePromptIndex", 0L),
                    createdAtMillis = now,
                    isGroup = true,
                    title = MemberAliasPalette.sanitizeGroupTitle(json.optString("title"), topicEnum),
                    isPublic = json.optBoolean("isPublic", true),
                    maxMembers = json.optInt("maxMembers", 8).coerceIn(3, 12),
                    hostId = hostId,
                    peakMembers = parsedMembers.size.coerceAtLeast(1)
                )

                val initialAmbient = AmbientSound.fromRaw(json.optString("activeAmbientSound"))
                val initialMusic = json.optJSONObject("sharedMusic")?.let { sm ->
                    val t = sm.optJSONObject("track")
                    val parsedTrack = t?.let {
                        val mediaRef = it.optString("mediaRef")
                        val title = it.optString("title")
                        if (mediaRef.isNotBlank() && title.isNotBlank()) {
                            SharedTrack(
                                trackId = it.optString("trackId").ifBlank { CodeGenerator.trackId() },
                                sourceType = MusicSourceType.fromRaw(it.optString("sourceType")),
                                title = title.take(160),
                                artist = it.optString("artist").take(120),
                                mediaRef = mediaRef.take(600),
                                thumbnailUrl = it.optString("thumbnailUrl").take(600)
                            )
                        } else null
                    }
                    if (parsedTrack != null) {
                        RelayEvent.MusicSyncReceived(
                            senderId = hostId,
                            action = MusicSyncAction.CUE,
                            track = parsedTrack,
                            isPlaying = sm.optBoolean("isPlaying", false),
                            positionSec = sm.optDouble("positionSec", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it },
                            updatedAtMs = sm.optLong("updatedAtMs", now)
                        )
                    } else null
                }

                val voiceStatesArr = json.optJSONArray("voiceStates")
                val initialVoiceStates = buildList {
                    if (voiceStatesArr != null) {
                        for (i in 0 until voiceStatesArr.length().coerceAtMost(12)) {
                            val v = voiceStatesArr.optJSONObject(i) ?: continue
                            val vId = v.optString("anonId")
                            if (vId.isBlank()) continue
                            add(
                                VoiceParticipant(
                                    anonId = vId,
                                    alias = MemberAliasPalette.sanitizeNickname(v.optString("alias"))
                                        .ifBlank { MemberAliasPalette.autoAliasForAnonId(vId) },
                                    colorIndex = v.optInt("colorIndex", MemberAliasPalette.colorIndexForAnonId(vId)).coerceIn(0, 7),
                                    role = VoiceRole.fromRaw(v.optString("role")),
                                    micMode = VoiceMicMode.fromRaw(v.optString("micMode")),
                                    pitchPreset = VoicePitchPreset.fromRaw(v.optString("pitchPreset")),
                                    mutedByHost = v.optBoolean("mutedByHost", false),
                                    updatedAtMillis = now
                                )
                            )
                        }
                    }
                }

                currentRoom = room
                mqtt.subscribe(activeRoomTopic(room))
                if (hostId == myAnonId) {
                    setHostCodeSubscription(groupCode)
                }

                val myEntry = parsedMembers.firstOrNull { it.anonId == myAnonId }
                publishEncryptedToRoom(
                    JSONObject().apply {
                        put("type", "GROUP_MEMBER_JOIN")
                        put("senderId", myAnonId)
                        put("alias", myEntry?.alias ?: myAlias)
                        put("colorIndex", myEntry?.colorIndex ?: myColor)
                        put("joinedAtMs", myEntry?.joinedAtMillis ?: now)
                        put("ts", now)
                    }
                )

                _events.tryEmit(
                    RelayEvent.GroupJoined(
                        room = room,
                        members = parsedMembers,
                        bannedIds = parsedBanned,
                        initialAmbient = initialAmbient,
                        initialMusic = initialMusic,
                        initialVoiceStates = initialVoiceStates
                    )
                )
            }

            "GROUP_JOIN_REJECT" -> {
                val expectedReqId = pendingGroupJoinReqId ?: return
                val reqId = json.optString("reqId")
                if (reqId != expectedReqId) return
                val reason = json.optString("reason", "FULL")
                cancelGroupJoinHandshake()
                _events.tryEmit(RelayEvent.GroupJoinRejected(reqId = reqId, reason = reason))
            }
        }
    }

    private fun activateRoom(room: ChatRoom) {
        cancelSearch()
        currentRoom = room
        mqtt.subscribe(activeRoomTopic(room))
        _events.tryEmit(RelayEvent.Matched(room))
    }

    private fun handleEncryptedRoomPacket(room: ChatRoom, envelope: String) {
        val plain = TransportCrypto.decryptPacket(room.roomKeyBase64, envelope) ?: return
        val json = runCatching { JSONObject(plain) }.getOrNull() ?: return
        val senderId = json.optString("senderId")
        if (senderId == myAnonId) return

        when (json.optString("type")) {
            "MSG" -> {
                val parsedReply = json.optJSONObject("replyTo")?.let { r ->
                    val rText = r.optString("text")
                    if (rText.isNotBlank()) {
                        ReplyQuote(
                            id = r.optString("id"),
                            text = rText.take(180),
                            senderId = r.optString("senderId"),
                            senderAlias = MemberAliasPalette.sanitizeNickname(r.optString("senderAlias"))
                        )
                    } else null
                }
                val mentionsArr = json.optJSONArray("mentions")
                val parsedMentions = if (mentionsArr != null) {
                    buildList {
                        for (i in 0 until mentionsArr.length().coerceAtMost(12)) {
                            val id = mentionsArr.optString(i)
                            if (id.isNotBlank()) add(id)
                        }
                    }
                } else emptyList()

                val senderAlias = if (room.isGroup) {
                    MemberAliasPalette.sanitizeNickname(json.optString("senderAlias"))
                        .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) }
                } else {
                    MemberAliasPalette.sanitizeNickname(json.optString("senderAlias"))
                }
                val senderColor = json.optInt("senderColorIndex", MemberAliasPalette.colorIndexForAnonId(senderId))
                    .coerceIn(0, 7)

                val msg = ChatMessage(
                    id = json.optString("id", CodeGenerator.messageId()),
                    roomId = room.id,
                    senderId = senderId,
                    isMine = false,
                    text = json.optString("text"),
                    kind = json.optString("kind", MessageKind.TEXT.name),
                    createdAtMillis = json.optLong("ts", System.currentTimeMillis()),
                    replyTo = parsedReply,
                    senderAlias = senderAlias,
                    senderColorIndex = senderColor,
                    mentions = parsedMentions
                )
                if (msg.text.isNotBlank()) {
                    _events.tryEmit(RelayEvent.MessageReceived(msg))
                }
            }
            "MSG_SEEN" -> {
                val msgId = json.optString("messageId")
                val seenUpToTs = json.optLong("seenUpToTs", 0L)
                val seenAtMs = json.optLong("seenAt", System.currentTimeMillis())
                if (seenUpToTs > 0L || msgId.isNotBlank()) {
                    _events.tryEmit(
                        RelayEvent.PeerSeenReceived(
                            senderId = senderId,
                            messageId = msgId,
                            seenUpToTs = seenUpToTs,
                            seenAtMs = seenAtMs
                        )
                    )
                }
            }
            "GROUP_SEEN" -> {
                val msgId = json.optString("messageId")
                val seenUpToTs = json.optLong("seenUpToTs", 0L)
                val seenAtMs = json.optLong("seenAt", System.currentTimeMillis())
                val alias = MemberAliasPalette.sanitizeNickname(json.optString("senderAlias"))
                    .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) }
                if (seenUpToTs > 0L || msgId.isNotBlank()) {
                    _events.tryEmit(
                        RelayEvent.GroupSeenReceived(
                            senderId = senderId,
                            senderAlias = alias,
                            messageId = msgId,
                            seenUpToTs = seenUpToTs,
                            seenAtMs = seenAtMs
                        )
                    )
                }
            }
            "GROUP_MEMBER_JOIN" -> {
                val now = System.currentTimeMillis()
                val alias = MemberAliasPalette.sanitizeNickname(json.optString("alias"))
                    .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) }
                val color = json.optInt("colorIndex", MemberAliasPalette.colorIndexForAnonId(senderId)).coerceIn(0, 7)
                val joinedAt = json.optLong("joinedAtMs", now)
                _events.tryEmit(
                    RelayEvent.GroupMemberJoined(
                        GroupMember(
                            anonId = senderId,
                            alias = alias,
                            colorIndex = color,
                            joinedAtMillis = joinedAt,
                            lastHeartbeatMillis = now,
                            isHost = false
                        )
                    )
                )
            }
            "GROUP_HEARTBEAT" -> {
                val now = System.currentTimeMillis()
                val alias = MemberAliasPalette.sanitizeNickname(json.optString("alias"))
                    .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) }
                val color = json.optInt("colorIndex", MemberAliasPalette.colorIndexForAnonId(senderId)).coerceIn(0, 7)
                val joinedAt = json.optLong("joinedAtMs", now)
                val isHost = json.optBoolean("isHost", false)
                val listeningMusic = json.optBoolean("listeningMusic", false)
                val voiceObj = json.optJSONObject("voice")
                val voiceJoined = voiceObj?.optBoolean("inVoice", false)
                val voiceParticipant = if (voiceObj != null && voiceJoined == true) {
                    VoiceParticipant(
                        anonId = senderId,
                        alias = alias,
                        colorIndex = color,
                        role = VoiceRole.fromRaw(voiceObj.optString("role")),
                        micMode = VoiceMicMode.fromRaw(voiceObj.optString("micMode")),
                        pitchPreset = VoicePitchPreset.fromRaw(voiceObj.optString("pitchPreset")),
                        isSpeaking = voiceObj.optBoolean("speaking", false),
                        mutedByHost = voiceObj.optBoolean("mutedByHost", false),
                        updatedAtMillis = now
                    )
                } else null
                _events.tryEmit(
                    RelayEvent.GroupHeartbeatReceived(
                        member = GroupMember(
                            anonId = senderId,
                            alias = alias,
                            colorIndex = color,
                            joinedAtMillis = joinedAt,
                            lastHeartbeatMillis = now,
                            isHost = isHost
                        ),
                        listeningMusic = listeningMusic,
                        voiceJoined = voiceJoined,
                        voiceParticipant = voiceParticipant
                    )
                )
            }
            "VOICE_STATE" -> {
                if (room.isGroup) {
                    val now = System.currentTimeMillis()
                    val alias = MemberAliasPalette.sanitizeNickname(json.optString("alias"))
                        .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) }
                    val color = json.optInt("colorIndex", MemberAliasPalette.colorIndexForAnonId(senderId)).coerceIn(0, 7)
                    val inVoice = json.optBoolean("inVoice", false)
                    val participant = VoiceParticipant(
                        anonId = senderId,
                        alias = alias,
                        colorIndex = color,
                        role = VoiceRole.fromRaw(json.optString("role")),
                        micMode = VoiceMicMode.fromRaw(json.optString("micMode")),
                        pitchPreset = VoicePitchPreset.fromRaw(json.optString("pitchPreset")),
                        isSpeaking = json.optBoolean("speaking", false),
                        mutedByHost = json.optBoolean("mutedByHost", false),
                        updatedAtMillis = now
                    )
                    _events.tryEmit(
                        RelayEvent.GroupVoiceStateReceived(
                            senderId = senderId,
                            inVoice = inVoice,
                            participant = participant
                        )
                    )
                }
            }
            "VOICE_MOD" -> {
                if (room.isGroup) {
                    val targetId = json.optString("targetId")
                    val action = VoiceModAction.fromRaw(json.optString("action"))
                    if (targetId.isNotBlank() && action != null) {
                        _events.tryEmit(
                            RelayEvent.GroupVoiceModReceived(
                                senderId = senderId,
                                senderAlias = MemberAliasPalette.sanitizeNickname(json.optString("senderAlias"))
                                    .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) },
                                targetId = targetId,
                                targetAlias = MemberAliasPalette.sanitizeNickname(json.optString("targetAlias"))
                                    .ifBlank { MemberAliasPalette.autoAliasForAnonId(targetId) },
                                action = action
                            )
                        )
                    }
                }
            }
            "GROUP_LEAVE" -> {
                val alias = MemberAliasPalette.sanitizeNickname(json.optString("alias"))
                    .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) }
                _events.tryEmit(RelayEvent.GroupMemberLeft(senderId = senderId, alias = alias))
            }
            "GROUP_MOD_KICK" -> {
                val targetId = json.optString("targetId")
                if (targetId.isNotBlank()) {
                    _events.tryEmit(
                        RelayEvent.GroupModKickReceived(
                            senderId = senderId,
                            senderAlias = MemberAliasPalette.sanitizeNickname(json.optString("senderAlias"))
                                .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) },
                            targetId = targetId,
                            targetAlias = MemberAliasPalette.sanitizeNickname(json.optString("targetAlias"))
                                .ifBlank { MemberAliasPalette.autoAliasForAnonId(targetId) }
                        )
                    )
                }
            }
            "GROUP_VOTE_KICK" -> {
                val targetId = json.optString("targetId")
                if (targetId.isNotBlank()) {
                    _events.tryEmit(
                        RelayEvent.GroupVoteKickReceived(
                            senderId = senderId,
                            senderAlias = MemberAliasPalette.sanitizeNickname(json.optString("senderAlias"))
                                .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) },
                            targetId = targetId,
                            targetAlias = MemberAliasPalette.sanitizeNickname(json.optString("targetAlias"))
                                .ifBlank { MemberAliasPalette.autoAliasForAnonId(targetId) }
                        )
                    )
                }
            }
            "TYPING" -> {
                if (room.isGroup) {
                    val alias = MemberAliasPalette.sanitizeNickname(json.optString("senderAlias"))
                        .ifBlank { MemberAliasPalette.autoAliasForAnonId(senderId) }
                    _events.tryEmit(
                        RelayEvent.GroupPeerTyping(
                            senderId = senderId,
                            senderAlias = alias,
                            isTyping = json.optBoolean("typing", false)
                        )
                    )
                } else {
                    _events.tryEmit(RelayEvent.PeerTyping(json.optBoolean("typing", false)))
                }
            }
            "GAME" -> {
                val game = MiniGame.fromRaw(json.optString("game"))
                val idx = json.optLong("promptIndex", 0L)
                currentRoom = room.copy(activeGame = game.name, gamePromptIndex = idx)
                _events.tryEmit(RelayEvent.GameUpdated(game, idx))
            }
            "BLIND_COMMIT" -> {
                val cardId = json.optString("cardId")
                val prompt = json.optString("prompt")
                val sealed = json.optString("sealed")
                val ts = json.optLong("ts", System.currentTimeMillis())
                if (cardId.isNotBlank() && sealed.isNotBlank()) {
                    _events.tryEmit(
                        RelayEvent.BlindCommitReceived(
                            cardId = cardId,
                            senderId = senderId,
                            prompt = prompt,
                            sealedEnvelope = sealed,
                            createdAtMillis = ts
                        )
                    )
                }
            }
            "BLIND_REVEAL" -> {
                val cardId = json.optString("cardId")
                val revealKey = json.optString("revealKey")
                if (cardId.isNotBlank() && revealKey.isNotBlank()) {
                    _events.tryEmit(
                        RelayEvent.BlindRevealReceived(
                            cardId = cardId,
                            senderId = senderId,
                            revealKeyBase64 = revealKey
                        )
                    )
                }
            }
            "CAPSULE_OFFER" -> {
                val capsuleId = json.optString("capsuleId")
                val label = json.optString("label", "Midnight keepsake")
                val sealed = json.optString("sealed")
                val ts = json.optLong("ts", System.currentTimeMillis())
                if (capsuleId.isNotBlank() && sealed.isNotBlank()) {
                    _events.tryEmit(
                        RelayEvent.CapsuleOfferReceived(
                            capsuleId = capsuleId,
                            senderId = senderId,
                            label = label,
                            sealedEnvelope = sealed,
                            createdAtMillis = ts
                        )
                    )
                }
            }
            "CAPSULE_UNLOCK" -> {
                val capsuleId = json.optString("capsuleId")
                val sealed = json.optString("sealed")
                if (capsuleId.isNotBlank() && sealed.isNotBlank()) {
                    _events.tryEmit(
                        RelayEvent.CapsuleUnlockReceived(
                            capsuleId = capsuleId,
                            senderId = senderId,
                            sealedEnvelope = sealed
                        )
                    )
                }
            }
            "CAPSULE_OPEN" -> {
                val capsuleId = json.optString("capsuleId")
                val revealKey = json.optString("revealKey")
                if (capsuleId.isNotBlank() && revealKey.isNotBlank()) {
                    _events.tryEmit(
                        RelayEvent.CapsuleOpenReceived(
                            capsuleId = capsuleId,
                            senderId = senderId,
                            revealKeyBase64 = revealKey
                        )
                    )
                }
            }
            "SKETCH_OPEN" -> {
                _events.tryEmit(
                    RelayEvent.SketchOpenedByPeer(
                        senderId = senderId,
                        isOpen = json.optBoolean("open", true)
                    )
                )
            }
            "SKETCH_STROKE" -> {
                val strokeId = json.optString("strokeId")
                val ptsArr = json.optJSONArray("pts")
                if (strokeId.isNotBlank() && ptsArr != null && ptsArr.length() >= 2) {
                    val maxLen = ptsArr.length().coerceAtMost(600)
                    val pts = ArrayList<Int>(maxLen)
                    for (i in 0 until maxLen) {
                        pts.add(ptsArr.optInt(i, 0).coerceIn(0, 1000))
                    }
                    _events.tryEmit(
                        RelayEvent.SketchStrokeReceived(
                            stroke = SketchStroke(
                                id = strokeId,
                                authorId = senderId,
                                color = SketchColor.fromRaw(json.optString("color")),
                                width = SketchWidth.fromRaw(json.optString("width")),
                                points = pts
                            ),
                            done = json.optBoolean("done", false)
                        )
                    )
                }
            }
            "SKETCH_CLEAR" -> {
                _events.tryEmit(RelayEvent.SketchClearedByPeer(senderId))
            }
            "AMBIENT_SYNC" -> {
                val sound = AmbientSound.fromRaw(json.optString("sound"))
                _events.tryEmit(RelayEvent.AmbientSynced(sound = sound, senderId = senderId))
            }
            "MUSIC_SYNC" -> {
                val action = MusicSyncAction.fromRaw(json.optString("action"))
                val trackObj = json.optJSONObject("track")
                val parsedTrack = trackObj?.let { t ->
                    val mediaRef = t.optString("mediaRef")
                    val title = t.optString("title")
                    if (mediaRef.isNotBlank() && title.isNotBlank()) {
                        SharedTrack(
                            trackId = t.optString("trackId").ifBlank { CodeGenerator.trackId() },
                            sourceType = MusicSourceType.fromRaw(t.optString("sourceType")),
                            title = title.take(160),
                            artist = t.optString("artist").take(120),
                            mediaRef = mediaRef.take(600),
                            thumbnailUrl = t.optString("thumbnailUrl").take(600)
                        )
                    } else null
                }
                _events.tryEmit(
                    RelayEvent.MusicSyncReceived(
                        senderId = senderId,
                        action = action,
                        track = parsedTrack,
                        isPlaying = json.optBoolean("isPlaying", false),
                        positionSec = json.optDouble("positionSec", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it },
                        updatedAtMs = json.optLong("updatedAtMs", System.currentTimeMillis())
                    )
                )
            }
            "MUSIC_JOIN" -> {
                _events.tryEmit(
                    RelayEvent.MusicJoinReceived(
                        senderId = senderId,
                        joined = json.optBoolean("joined", true)
                    )
                )
            }
            "LEAVE" -> {
                if (!room.isGroup) {
                    mqtt.unsubscribe(activeRoomTopic(room))
                    currentRoom = null
                    _events.tryEmit(RelayEvent.PeerLeft(room.id))
                }
            }
        }
    }

    private fun activeRoomTopic(room: ChatRoom): String =
        if (room.isGroup) "$TOPIC_PREFIX/groom/${room.id}" else "$TOPIC_PREFIX/room/${room.id}"

    private fun groupVoiceTopic(roomId: String): String = "$TOPIC_PREFIX/gvoice/$roomId"

    private fun groupCodeTopic(code: String) = "$TOPIC_PREFIX/groupcode/$code"

    private companion object {
        const val TOPIC_PREFIX = "talkstranges/v2"
        const val LOBBY_TOPIC = "$TOPIC_PREFIX/lobby"
        const val GROUP_DIR_TOPIC = "$TOPIC_PREFIX/groups/directory"
    }
}
