package com.example.data.relay

import com.example.data.AmbientSound
import com.example.data.ChatLanguage
import com.example.data.ChatMessage
import com.example.data.ChatRoom
import com.example.data.ChatTopic
import com.example.data.CodeGenerator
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
 * Coordinates zero-signup 1-on-1 matchmaking, Return Code reconnection, and
 * AES-256-GCM end-to-end encrypted live chat rooms + shared rituals between Android and Web clients.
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

    private val _events = MutableSharedFlow<RelayEvent>(extraBufferCapacity = 128)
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

    init {
        mqtt.connect()
        mqtt.subscribe(inboxTopic)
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
    }

    private fun publishEncryptedToRoom(json: JSONObject): Boolean {
        val room = currentRoom ?: return false
        val encrypted = TransportCrypto.encryptPacket(room.roomKeyBase64, json.toString())
        return mqtt.publish(roomTopic(room.id), encrypted)
    }

    fun sendEncryptedChatMessage(message: ChatMessage): Boolean {
        return publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "MSG")
                put("id", message.id)
                put("senderId", myAnonId)
                put("text", message.text)
                put("kind", message.kind)
                put("ts", message.createdAtMillis)
                message.replyTo?.takeIf { it.text.isNotBlank() }?.let { quote ->
                    put(
                        "replyTo",
                        JSONObject().apply {
                            put("id", quote.id)
                            put("text", quote.text.take(180))
                            put("senderId", quote.senderId)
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

    fun sendTyping(isTyping: Boolean) {
        publishEncryptedToRoom(
            JSONObject().apply {
                put("type", "TYPING")
                put("senderId", myAnonId)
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

    fun leaveRoom() {
        stopActiveRoomAndSearch(notifyLeave = true)
    }

    fun shutdown() {
        stopActiveRoomAndSearch(notifyLeave = true)
        mqtt.close()
    }

    private fun stopActiveRoomAndSearch(notifyLeave: Boolean) {
        cancelSearch()
        val room = currentRoom
        if (room != null) {
            if (notifyLeave) {
                val plain = JSONObject().apply {
                    put("type", "LEAVE")
                    put("senderId", myAnonId)
                }.toString()
                mqtt.publish(roomTopic(room.id), TransportCrypto.encryptPacket(room.roomKeyBase64, plain))
            }
            mqtt.unsubscribe(roomTopic(room.id))
            currentRoom = null
        }
    }

    private fun handlePacket(pkt: MqttPacket) {
        val myTicket = activeTicketId
        when {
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
            currentRoom != null && pkt.topic == roomTopic(currentRoom!!.id) -> {
                handleEncryptedRoomPacket(currentRoom!!, pkt.payload)
            }
        }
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
        }
    }

    private fun activateRoom(room: ChatRoom) {
        cancelSearch()
        currentRoom = room
        mqtt.subscribe(roomTopic(room.id))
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
                            senderId = r.optString("senderId")
                        )
                    } else null
                }
                val msg = ChatMessage(
                    id = json.optString("id", CodeGenerator.messageId()),
                    roomId = room.id,
                    senderId = senderId,
                    isMine = false,
                    text = json.optString("text"),
                    kind = json.optString("kind", MessageKind.TEXT.name),
                    createdAtMillis = json.optLong("ts", System.currentTimeMillis()),
                    replyTo = parsedReply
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
            "TYPING" -> {
                _events.tryEmit(RelayEvent.PeerTyping(json.optBoolean("typing", false)))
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
                mqtt.unsubscribe(roomTopic(room.id))
                currentRoom = null
                _events.tryEmit(RelayEvent.PeerLeft(room.id))
            }
        }
    }

    private fun roomTopic(roomId: String) = "$TOPIC_PREFIX/room/$roomId"

    private companion object {
        const val TOPIC_PREFIX = "talkstranges/v2"
        const val LOBBY_TOPIC = "$TOPIC_PREFIX/lobby"
    }
}
