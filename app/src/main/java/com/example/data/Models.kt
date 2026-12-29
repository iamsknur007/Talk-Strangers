package com.example.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom

enum class Region(val label: String, val shortLabel: String) {
    BANGLADESH("Bangladesh", "BD"),
    GLOBAL("Global", "World");

    companion object {
        fun fromRaw(raw: String?): Region =
            entries.firstOrNull { it.name == raw } ?: BANGLADESH
    }
}

enum class ChatLanguage(val label: String, val nativeLabel: String) {
    BOTH("Both", "বাংলা / EN"),
    BANGLA("Bangla", "বাংলা"),
    ENGLISH("English", "English");

    companion object {
        fun fromRaw(raw: String?): ChatLanguage =
            entries.firstOrNull { it.name == raw } ?: BOTH
    }
}

enum class ChatTopic(val label: String, val badge: String) {
    ANY("Any Topic", "✨"),
    NIGHT_OWL("Night Owl", "🌙"),
    CHAI_TALK("Chai Talk", "☕"),
    ADVICE("Advice", "💬"),
    GAMES("Games", "🎲"),
    MUSIC("Music", "🎧");

    companion object {
        fun fromRaw(raw: String?): ChatTopic =
            entries.firstOrNull { it.name == raw } ?: ANY
    }
}

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

enum class WallpaperId(val label: String, val subtitle: String) {
    OBSIDIAN("Obsidian", "Clean midnight slate"),
    DHAKA_RAIN("Dhaka Rain", "Soft falling rain streaks"),
    EMERALD_GLOW("Emerald Aura", "Gentle northern glow"),
    MINIMAL("Minimal", "Pure distraction-free");

    companion object {
        fun fromRaw(raw: String?): WallpaperId =
            entries.firstOrNull { it.name == raw } ?: OBSIDIAN
    }
}

enum class MiniGame(val title: String, val subtitle: String, val emoji: String) {
    NONE("No Game", "", ""),
    WOULD_YOU_RATHER("Would You Rather", "Pick a side & defend it", "⚖️"),
    TRUTH_DARE("Truth or Dare", "Anonymous late-night prompts", "🔥"),
    RAPID_FIRE("Rapid Fire", "10-second quick answers", "⚡"),
    EMOJI_GUESS("Emoji Guess", "Decode movies, foods & places", "🎬");

    companion object {
        fun fromRaw(raw: String?): MiniGame =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class AmbientSound(val title: String, val subtitle: String, val shortLabel: String) {
    NONE("Silence", "Turn off shared room audio", "Off"),
    RAIN("Monsoon Rain", "Steady late-night rain on tin & leaves", "Rain"),
    TRAIN("Midnight Train", "Sleeping-car hum & gentle track rhythm", "Train"),
    VINYL("Vinyl Warmth", "Soft room tone & warm dust crackle", "Vinyl");

    companion object {
        fun fromRaw(raw: String?): AmbientSound =
            entries.firstOrNull { it.name == raw } ?: NONE
    }
}

enum class SketchColor {
    INK, TERRACOTTA, SAGE;

    companion object {
        fun fromRaw(raw: String?): SketchColor =
            entries.firstOrNull { it.name == raw } ?: INK
    }
}

enum class SketchWidth {
    FINE, BOLD;

    companion object {
        fun fromRaw(raw: String?): SketchWidth =
            entries.firstOrNull { it.name == raw } ?: FINE
    }
}

enum class MusicSourceType(val label: String, val badge: String) {
    YOUTUBE("YouTube", "YOUTUBE"),
    RADIO("Live Radio", "LIVE RADIO"),
    PREVIEW("Full Track", "FULL TRACK");

    companion object {
        fun fromRaw(raw: String?): MusicSourceType =
            when (raw?.uppercase()) {
                "RADIO" -> RADIO
                "PREVIEW", "FULL_TRACK", "AUDIO" -> PREVIEW
                else -> YOUTUBE
            }
    }
}

enum class MusicSyncAction {
    CUE, PLAY, PAUSE, SEEK, STOP;

    companion object {
        fun fromRaw(raw: String?): MusicSyncAction =
            entries.firstOrNull { it.name == raw } ?: CUE
    }
}

enum class MessageKind {
    TEXT, ICEBREAKER, GAME_PROMPT, SYSTEM, REACTION,
    BLIND_CARD, TRUST_CAPSULE, NAPKIN_SKETCH, SHARED_TRACK;

    companion object {
        fun fromRaw(raw: String?): MessageKind =
            entries.firstOrNull { it.name == raw } ?: TEXT
    }
}

enum class ReportReason(val label: String) {
    HARASSMENT("Harassment or hate speech"),
    SPAM("Spam or self-promotion"),
    INAPPROPRIATE("Inappropriate content"),
    SCAM("Scam or phishing link"),
    UNDERAGE("Appears underage"),
    OTHER("Other safety concern");

    companion object {
        fun fromRaw(raw: String?): ReportReason =
            entries.firstOrNull { it.name == raw } ?: OTHER
    }
}

data class SketchStroke(
    val id: String,
    val authorId: String = "",
    val color: SketchColor = SketchColor.INK,
    val width: SketchWidth = SketchWidth.FINE,
    val points: List<Int> = emptyList(), // Normalized [x0, y0, x1, y1, ...] in 0..1000 (4:3 canvas)
)

data class PeerSketchCursor(
    val x: Int,
    val y: Int,
    val color: SketchColor,
    val updatedAtMillis: Long,
)

data class BlindCardSession(
    val cardId: String,
    val prompt: String,
    val initiatedByMe: Boolean,
    val createdAtMillis: Long,
    val myAnswerPlain: String? = null,
    val mySealedEnvelope: String? = null,
    val myRevealKeyBase64: String? = null,
    val peerSealedEnvelope: String? = null,
    val peerRevealKeyBase64: String? = null,
    val peerAnswerPlain: String? = null,
    val isArchivedToVault: Boolean = false,
) {
    val isRevealed: Boolean
        get() = !myAnswerPlain.isNullOrBlank() && !peerAnswerPlain.isNullOrBlank()

    val hasMyCommit: Boolean
        get() = !mySealedEnvelope.isNullOrBlank()

    val hasPeerCommit: Boolean
        get() = !peerSealedEnvelope.isNullOrBlank()
}

data class RevealedBlindCardPayload(
    val cardId: String,
    val prompt: String,
    val mine: String,
    val theirs: String,
)

data class TrustCapsuleSession(
    val capsuleId: String,
    val label: String,
    val initiatedByMe: Boolean,
    val createdAtMillis: Long,
    val myNotePlain: String? = null,
    val mySealedEnvelope: String? = null,
    val myRevealKeyBase64: String? = null,
    val peerSealedEnvelope: String? = null,
    val peerRevealKeyBase64: String? = null,
    val peerNotePlain: String? = null,
    val isArchivedToVault: Boolean = false,
) {
    val isUnlocked: Boolean
        get() = !myNotePlain.isNullOrBlank() && !peerNotePlain.isNullOrBlank()

    val hasMyUnlock: Boolean
        get() = !mySealedEnvelope.isNullOrBlank()

    val hasPeerUnlock: Boolean
        get() = !peerSealedEnvelope.isNullOrBlank()
}

data class UnlockedCapsulePayload(
    val capsuleId: String,
    val label: String,
    val mine: String,
    val theirs: String,
)

data class SharedTrack(
    val trackId: String,
    val sourceType: MusicSourceType,
    val title: String,
    val artist: String,
    val mediaRef: String,
    val thumbnailUrl: String = "",
) {
    val resolvedThumbnailUrl: String
        get() = if (thumbnailUrl.isNotBlank()) {
            thumbnailUrl
        } else if (sourceType == MusicSourceType.YOUTUBE && mediaRef.length == 11) {
            "https://i.ytimg.com/vi/$mediaRef/hqdefault.jpg"
        } else {
            ""
        }

    val externalUrl: String
        get() = when (sourceType) {
            MusicSourceType.YOUTUBE -> "https://www.youtube.com/watch?v=$mediaRef"
            MusicSourceType.RADIO, MusicSourceType.PREVIEW -> mediaRef
        }
}

data class SharedMusicState(
    val activeTrack: SharedTrack? = null,
    val isPlaying: Boolean = false,
    val anchorPositionSec: Double = 0.0,
    val anchorEpochMs: Long = 0L,
    val initiatedByMe: Boolean = false,
    val hasJoinedListening: Boolean = false,
    val peerListening: Boolean = false,
    val isLocallyMuted: Boolean = false,
    val isExpanded: Boolean = false,
    val embedErrorCode: Int? = null,
    val commandNonce: Long = 0L,
    val listenerCount: Int = 0,
) {
    fun currentEstimatedPositionSec(nowMs: Long = System.currentTimeMillis()): Double {
        if (activeTrack == null) return 0.0
        if (activeTrack.sourceType == MusicSourceType.RADIO) return 0.0
        if (!isPlaying || anchorEpochMs <= 0L) return anchorPositionSec.coerceAtLeast(0.0)
        val deltaSec = ((nowMs - anchorEpochMs).coerceAtLeast(0L)) / 1000.0
        return (anchorPositionSec + deltaSec).coerceAtLeast(0.0)
    }
}

object YouTubeUrlParser {
    private val directIdRegex = Regex("""^[A-Za-z0-9_-]{11}$""")
    private val watchParamRegex = Regex("""[?&]v=([A-Za-z0-9_-]{11})""")
    private val shortOrPathRegex = Regex(
        """(?:youtu\.be/|youtube(?:-nocookie)?\.com/(?:embed|shorts|live|v)/)([A-Za-z0-9_-]{11})""",
        RegexOption.IGNORE_CASE
    )

    fun extractVideoId(input: String): String? {
        val raw = input.trim()
        if (raw.isEmpty()) return null
        if (directIdRegex.matches(raw)) return raw
        watchParamRegex.find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        shortOrPathRegex.find(raw)?.groupValues?.getOrNull(1)?.let { return it }
        return null
    }
}

object RitualPayloadCodec {
    fun encodeBlindCard(payload: RevealedBlindCardPayload): String =
        JSONObject().apply {
            put("cardId", payload.cardId)
            put("prompt", payload.prompt)
            put("mine", payload.mine)
            put("theirs", payload.theirs)
        }.toString()

    fun decodeBlindCard(raw: String): RevealedBlindCardPayload? = runCatching {
        val j = JSONObject(raw)
        val prompt = j.optString("prompt")
        if (prompt.isBlank()) return null
        RevealedBlindCardPayload(
            cardId = j.optString("cardId"),
            prompt = prompt,
            mine = j.optString("mine"),
            theirs = j.optString("theirs")
        )
    }.getOrNull()

    fun encodeTrustCapsule(payload: UnlockedCapsulePayload): String =
        JSONObject().apply {
            put("capsuleId", payload.capsuleId)
            put("label", payload.label)
            put("mine", payload.mine)
            put("theirs", payload.theirs)
        }.toString()

    fun decodeTrustCapsule(raw: String): UnlockedCapsulePayload? = runCatching {
        val j = JSONObject(raw)
        val label = j.optString("label")
        if (label.isBlank()) return null
        UnlockedCapsulePayload(
            capsuleId = j.optString("capsuleId"),
            label = label,
            mine = j.optString("mine"),
            theirs = j.optString("theirs")
        )
    }.getOrNull()

    fun encodeNapkinSketch(sketchId: String, strokes: List<SketchStroke>): String {
        val arr = JSONArray()
        strokes.forEach { st ->
            if (st.points.size >= 2) {
                val ptsArr = JSONArray()
                st.points.forEach { ptsArr.put(it) }
                arr.put(
                    JSONObject().apply {
                        put("c", st.color.name)
                        put("w", st.width.name)
                        put("p", ptsArr)
                    }
                )
            }
        }
        return JSONObject().apply {
            put("sketchId", sketchId)
            put("strokes", arr)
        }.toString()
    }

    fun decodeNapkinSketch(raw: String): List<SketchStroke> = runCatching {
        val j = JSONObject(raw)
        val arr = j.optJSONArray("strokes") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val ptsArr = item.optJSONArray("p") ?: continue
                val pts = ArrayList<Int>(ptsArr.length())
                for (k in 0 until ptsArr.length()) {
                    pts.add(ptsArr.optInt(k, 0).coerceIn(0, 1000))
                }
                if (pts.size >= 2) {
                    add(
                        SketchStroke(
                            id = "saved_$i",
                            color = SketchColor.fromRaw(item.optString("c")),
                            width = SketchWidth.fromRaw(item.optString("w")),
                            points = pts
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())

    fun encodeSharedTrack(track: SharedTrack): String =
        JSONObject().apply {
            put("trackId", track.trackId)
            put("sourceType", track.sourceType.name)
            put("title", track.title)
            put("artist", track.artist)
            put("mediaRef", track.mediaRef)
            put("thumbnailUrl", track.resolvedThumbnailUrl)
        }.toString()

    fun decodeSharedTrack(raw: String): SharedTrack? = runCatching {
        val j = JSONObject(raw)
        val mediaRef = j.optString("mediaRef")
        val title = j.optString("title")
        if (mediaRef.isBlank() || title.isBlank()) return null
        SharedTrack(
            trackId = j.optString("trackId").ifBlank { "trk_saved" },
            sourceType = MusicSourceType.fromRaw(j.optString("sourceType")),
            title = title,
            artist = j.optString("artist"),
            mediaRef = mediaRef,
            thumbnailUrl = j.optString("thumbnailUrl")
        )
    }.getOrNull()

    fun humanPreviewFor(kindRaw: String, text: String): String {
        return when (MessageKind.fromRaw(kindRaw)) {
            MessageKind.BLIND_CARD -> {
                val decoded = decodeBlindCard(text)
                if (decoded != null) "Blind Card · ${decoded.prompt}" else "Revealed Blind Answer Card"
            }
            MessageKind.TRUST_CAPSULE -> {
                val decoded = decodeTrustCapsule(text)
                if (decoded != null) "Trust Capsule · ${decoded.label}" else "Unlocked Trust Capsule"
            }
            MessageKind.NAPKIN_SKETCH -> "Shared Napkin Sketch"
            MessageKind.SHARED_TRACK -> {
                val decoded = decodeSharedTrack(text)
                if (decoded != null) "Shared Track · ${decoded.title}" else "Shared Music Track"
            }
            else -> text
        }
    }

    private const val VAULT_REPLY_SENTINEL = "\u0000TS_REPLY\n"
    private const val VAULT_META_SENTINEL = "\u0000TS_META\n"
    private const val VAULT_GROUP_SESSION_SENTINEL = "\u0000TS_GRP\n"

    data class DecodedVaultBody(
        val text: String,
        val replyTo: ReplyQuote? = null,
        val senderAlias: String = "",
        val senderColorIndex: Int = 0,
        val mentions: List<String> = emptyList(),
    )

    data class DecodedVaultSessionPreview(
        val preview: String,
        val isGroup: Boolean = false,
        val groupTitle: String = "",
        val peakMembers: Int = 2,
    )

    fun encodeVaultBody(text: String, replyTo: ReplyQuote?): String {
        if (replyTo == null || replyTo.text.isBlank()) return text
        val header = JSONObject().apply {
            put("id", replyTo.id)
            put("text", replyTo.text.take(180))
            put("senderId", replyTo.senderId)
            if (replyTo.senderAlias.isNotBlank()) {
                put("senderAlias", replyTo.senderAlias.take(24))
            }
        }.toString()
        return "$VAULT_REPLY_SENTINEL$header\n$text"
    }

    fun decodeVaultBody(raw: String): Pair<String, ReplyQuote?> {
        val full = decodeVaultMessage(raw)
        return full.text to full.replyTo
    }

    fun encodeVaultMessage(message: ChatMessage): String {
        val hasReply = message.replyTo != null && message.replyTo.text.isNotBlank()
        val hasGroupMeta = message.senderAlias.isNotBlank() || message.mentions.isNotEmpty()
        if (!hasReply && !hasGroupMeta) return message.text
        if (hasReply && !hasGroupMeta && message.replyTo?.senderAlias.isNullOrBlank()) {
            return encodeVaultBody(message.text, message.replyTo)
        }
        val header = JSONObject().apply {
            if (message.senderAlias.isNotBlank()) {
                put("alias", message.senderAlias.take(24))
                put("color", message.senderColorIndex.coerceIn(0, 7))
            }
            if (message.mentions.isNotEmpty()) {
                val arr = JSONArray()
                message.mentions.take(12).forEach { arr.put(it) }
                put("mentions", arr)
            }
            val q = message.replyTo
            if (q != null && q.text.isNotBlank()) {
                put(
                    "reply",
                    JSONObject().apply {
                        put("id", q.id)
                        put("text", q.text.take(180))
                        put("senderId", q.senderId)
                        if (q.senderAlias.isNotBlank()) {
                            put("senderAlias", q.senderAlias.take(24))
                        }
                    }
                )
            }
        }.toString()
        return "$VAULT_META_SENTINEL$header\n${message.text}"
    }

    fun decodeVaultMessage(raw: String): DecodedVaultBody {
        if (raw.startsWith(VAULT_META_SENTINEL)) {
            val rest = raw.removePrefix(VAULT_META_SENTINEL)
            val nl = rest.indexOf('\n')
            if (nl <= 0) return DecodedVaultBody(text = rest)
            val headerStr = rest.substring(0, nl)
            val bodyText = rest.substring(nl + 1)
            return runCatching {
                val j = JSONObject(headerStr)
                val replyObj = j.optJSONObject("reply")
                val quote = replyObj?.let { r ->
                    val qText = r.optString("text")
                    if (qText.isBlank()) null
                    else ReplyQuote(
                        id = r.optString("id"),
                        text = qText,
                        senderId = r.optString("senderId"),
                        senderAlias = r.optString("senderAlias")
                    )
                }
                val mentionsArr = j.optJSONArray("mentions")
                val mentions = if (mentionsArr != null) {
                    buildList {
                        for (i in 0 until mentionsArr.length()) {
                            val id = mentionsArr.optString(i)
                            if (id.isNotBlank()) add(id)
                        }
                    }
                } else emptyList()
                DecodedVaultBody(
                    text = bodyText,
                    replyTo = quote,
                    senderAlias = j.optString("alias"),
                    senderColorIndex = j.optInt("color", 0).coerceIn(0, 7),
                    mentions = mentions
                )
            }.getOrDefault(DecodedVaultBody(text = bodyText))
        }
        if (raw.startsWith(VAULT_REPLY_SENTINEL)) {
            val rest = raw.removePrefix(VAULT_REPLY_SENTINEL)
            val nl = rest.indexOf('\n')
            if (nl <= 0) return DecodedVaultBody(text = rest)
            val headerStr = rest.substring(0, nl)
            val bodyText = rest.substring(nl + 1)
            val quote = runCatching {
                val j = JSONObject(headerStr)
                val qText = j.optString("text")
                if (qText.isBlank()) null
                else ReplyQuote(
                    id = j.optString("id"),
                    text = qText,
                    senderId = j.optString("senderId"),
                    senderAlias = j.optString("senderAlias")
                )
            }.getOrNull()
            return DecodedVaultBody(text = bodyText, replyTo = quote)
        }
        return DecodedVaultBody(text = raw)
    }

    fun encodeVaultSessionPreview(
        preview: String,
        isGroup: Boolean,
        groupTitle: String,
        peakMembers: Int,
    ): String {
        val cleanPreview = preview.take(140)
        if (!isGroup) return cleanPreview
        val header = JSONObject().apply {
            put("title", groupTitle.take(48))
            put("peak", peakMembers.coerceIn(1, 12))
        }.toString()
        return "$VAULT_GROUP_SESSION_SENTINEL$header\n$cleanPreview"
    }

    fun decodeVaultSessionPreview(raw: String): DecodedVaultSessionPreview {
        if (!raw.startsWith(VAULT_GROUP_SESSION_SENTINEL)) {
            return DecodedVaultSessionPreview(preview = raw)
        }
        val rest = raw.removePrefix(VAULT_GROUP_SESSION_SENTINEL)
        val nl = rest.indexOf('\n')
        if (nl <= 0) return DecodedVaultSessionPreview(preview = rest, isGroup = true)
        val headerStr = rest.substring(0, nl)
        val cleanPreview = rest.substring(nl + 1)
        return runCatching {
            val j = JSONObject(headerStr)
            DecodedVaultSessionPreview(
                preview = cleanPreview,
                isGroup = true,
                groupTitle = j.optString("title"),
                peakMembers = j.optInt("peak", 2).coerceIn(1, 12)
            )
        }.getOrDefault(DecodedVaultSessionPreview(preview = cleanPreview, isGroup = true))
    }
}

object MemberAliasPalette {
    val colorNames = listOf("Coral", "Sage", "Amber", "Teal", "Rose", "Indigo", "Olive", "Mauve")
    val animals = listOf("Owl", "Fox", "Finch", "Moth", "Heron", "Lynx", "Otter", "Sparrow", "Firefly", "Crane", "Badger", "Raven")
    val defaultGroupTitles = listOf(
        "Late Night Tong",
        "Midnight Rain & Music",
        "Dhaka Night Owls",
        "Chai & Honest Talk",
        "Quiet Study & Lofi",
        "Open Stranger Adda"
    )

    fun fnv1aHash32(raw: String): Long {
        var h = 0x811c9dc5.toInt()
        for (ch in raw) {
            h = h xor ch.code
            h *= 0x01000193
        }
        return h.toLong() and 0xFFFFFFFFL
    }

    fun colorIndexForAnonId(anonId: String): Int {
        val h = fnv1aHash32(anonId.ifEmpty { "anon" })
        return (h % colorNames.size.toLong()).toInt()
    }

    fun autoAliasForAnonId(anonId: String): String {
        val h = fnv1aHash32(anonId.ifEmpty { "anon" })
        val c = colorNames[(h % colorNames.size.toLong()).toInt()]
        val a = animals[((h / colorNames.size.toLong()) % animals.size.toLong()).toInt()]
        return "$c $a"
    }

    fun sanitizeNickname(raw: String?): String =
        raw.orEmpty()
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(22)

    fun resolveAlias(anonId: String, customNickname: String? = null): String =
        sanitizeNickname(customNickname).ifBlank { autoAliasForAnonId(anonId) }

    fun sanitizeGroupTitle(raw: String?, topic: ChatTopic = ChatTopic.ANY): String {
        val clean = raw.orEmpty()
            .replace(Regex("[\\r\\n\\t]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(40)
        if (clean.isNotEmpty()) return clean
        return when (topic) {
            ChatTopic.NIGHT_OWL -> "Dhaka Night Owls"
            ChatTopic.CHAI_TALK -> "Late Night Tong"
            ChatTopic.MUSIC -> "Midnight Rain & Music"
            ChatTopic.GAMES -> "Midnight Games Circle"
            ChatTopic.ADVICE -> "Chai & Honest Talk"
            ChatTopic.ANY -> "Open Stranger Adda"
        }
    }

    fun formatGroupSeenLabel(seenAliases: List<String>): String {
        val clean = seenAliases.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        return when {
            clean.isEmpty() -> "Sent"
            clean.size == 1 -> "Seen by ${clean[0]}"
            clean.size == 2 -> "Seen by ${clean[0]}, ${clean[1]}"
            else -> "Seen by ${clean[0]}, ${clean[1]} +${clean.size - 2}"
        }
    }
}

data class GroupMember(
    val anonId: String,
    val alias: String,
    val colorIndex: Int,
    val joinedAtMillis: Long,
    val lastHeartbeatMillis: Long = joinedAtMillis,
    val isHost: Boolean = false,
)

data class GroupRoomSummary(
    val roomId: String,
    val groupCode: String,
    val title: String,
    val region: Region,
    val language: ChatLanguage,
    val topic: ChatTopic,
    val hostId: String,
    val hostAlias: String,
    val maxMembers: Int,
    val memberCount: Int,
    val activeMusicTitle: String = "",
    val activeGame: MiniGame = MiniGame.NONE,
    val voiceCount: Int = 0,
    val lastSeenMillis: Long = System.currentTimeMillis(),
)

const val MAX_GROUP_VOICE_SPEAKERS = 6

enum class VoiceRole {
    LISTENER,
    SPEAKER;

    companion object {
        fun fromRaw(raw: String?): VoiceRole =
            if (raw.equals("SPEAKER", ignoreCase = true)) SPEAKER else LISTENER
    }
}

enum class VoiceMicMode(val label: String) {
    MUTED("Listen Only"),
    OPEN_MIC("Open Mic"),
    PUSH_TO_TALK("Push-to-Talk");

    companion object {
        fun fromRaw(raw: String?): VoiceMicMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: MUTED
    }
}

enum class VoicePitchPreset(val label: String, val shortLabel: String, val ratio: Float) {
    NATURAL("Natural", "Natural", 1.00f),
    VELVET_LOW("Velvet Low", "Velvet Low", 0.84f),
    MIST_HIGH("Mist High", "Mist High", 1.18f);

    companion object {
        fun fromRaw(raw: String?): VoicePitchPreset =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NATURAL
    }
}

enum class VoiceAudioRoute(val label: String) {
    SPEAKER("Speaker"),
    EARPIECE("Earpiece"),
    HEADSET("Headset");
}

enum class VoiceModAction {
    MUTE_MIC,
    DEMOTE_LISTENER;

    companion object {
        fun fromRaw(raw: String?): VoiceModAction? =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
    }
}

data class VoiceParticipant(
    val anonId: String,
    val alias: String,
    val colorIndex: Int,
    val role: VoiceRole = VoiceRole.LISTENER,
    val micMode: VoiceMicMode = VoiceMicMode.MUTED,
    val pitchPreset: VoicePitchPreset = VoicePitchPreset.NATURAL,
    val isSpeaking: Boolean = false,
    val audioLevel: Float = 0f,
    val mutedByHost: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis(),
)

data class GroupVoiceState(
    val inVoice: Boolean = false,
    val myRole: VoiceRole = VoiceRole.LISTENER,
    val myMicMode: VoiceMicMode = VoiceMicMode.MUTED,
    val isPttPressed: Boolean = false,
    val myPitchPreset: VoicePitchPreset = VoicePitchPreset.NATURAL,
    val cleanAudioEnabled: Boolean = true,
    val audioRoute: VoiceAudioRoute = VoiceAudioRoute.SPEAKER,
    val isDeafened: Boolean = false,
    val mutedByHost: Boolean = false,
    val myAudioLevel: Float = 0f,
    val isMySpeaking: Boolean = false,
    val isMusicDuckedByVoice: Boolean = false,
    val participants: Map<String, VoiceParticipant> = emptyMap(),
    val localPeerVolumes: Map<String, Float> = emptyMap(),
    val locallyMutedPeers: Set<String> = emptySet(),
    val showStageSheet: Boolean = false,
) {
    val activeSpeakerCount: Int
        get() = participants.values.count { it.role == VoiceRole.SPEAKER }

    val listenerCount: Int
        get() = participants.values.count { it.role == VoiceRole.LISTENER }
}

data class GroupSeenEntry(
    val peerId: String,
    val alias: String,
    val seenUpToTs: Long,
    val seenAtMillis: Long,
)

data class ReplyQuote(
    val id: String = "",
    val text: String = "",
    val senderId: String = "",
    val senderAlias: String = "",
)

data class ChatRoom(
    val id: String = "",
    val participantUids: List<String> = emptyList(),
    val status: String = "ACTIVE",
    val endedBy: String? = null,
    val region: String = Region.BANGLADESH.name,
    val language: String = ChatLanguage.BOTH.name,
    val topic: String = ChatTopic.ANY.name,
    val reconnectCode: String = "",
    val roomKeyBase64: String = "",
    val typingUid: String? = null,
    val activeGame: String = MiniGame.NONE.name,
    val gamePromptIndex: Long = 0L,
    val messageCount: Long = 0L,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val isGroup: Boolean = false,
    val title: String = "",
    val isPublic: Boolean = true,
    val maxMembers: Int = 8,
    val hostId: String = "",
    val peakMembers: Int = 2,
)

data class ChatMessage(
    val id: String = "",
    val roomId: String = "",
    val senderId: String = "",
    val isMine: Boolean = false,
    val text: String = "",
    val kind: String = MessageKind.TEXT.name,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val replyTo: ReplyQuote? = null,
    val senderAlias: String = "",
    val senderColorIndex: Int = 0,
    val mentions: List<String> = emptyList(),
)

data class ReconnectRequest(
    val id: String = "",
    val senderId: String = "",
    val code: String = "",
    val note: String = "",
    val status: String = "OPEN",
    val roomId: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis(),
)

data class SavedChatSummary(
    val roomId: String,
    val returnCode: String,
    val region: Region,
    val language: ChatLanguage,
    val topic: ChatTopic,
    val startedAtMillis: Long,
    val updatedAtMillis: Long,
    val durationSeconds: Long,
    val messageCount: Int,
    val lastMessagePreview: String,
    val isGroup: Boolean = false,
    val groupTitle: String = "",
    val peakMembers: Int = 2,
)

data class RecentCode(
    val code: String,
    val topic: String,
    val timestampLabel: String,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

object CodeGenerator {
    private const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val rng = SecureRandom()

    fun returnCode(): String = buildString {
        repeat(6) { append(ALPHABET[rng.nextInt(ALPHABET.length)]) }
    }

    fun ticketCode(): String = "TS" + (1000 + rng.nextInt(9000))

    fun ticketId(): String = "tkt_${System.currentTimeMillis()}_${randomHex(8)}"

    fun anonId(): String = "anon_${randomHex(16)}"

    fun roomId(): String = "room_${System.currentTimeMillis()}_${randomHex(6)}"

    fun groupRoomId(): String = "grp_${System.currentTimeMillis()}_${randomHex(6)}"

    fun groupJoinReqId(): String = "greq_${System.currentTimeMillis()}_${randomHex(6)}"

    fun messageId(): String = "msg_${System.currentTimeMillis()}_${randomHex(6)}"

    fun blindCardId(): String = "bc_${System.currentTimeMillis()}_${randomHex(6)}"

    fun capsuleId(): String = "cap_${System.currentTimeMillis()}_${randomHex(6)}"

    fun strokeId(): String = "st_${System.currentTimeMillis()}_${randomHex(6)}"

    fun sketchId(): String = "sk_${System.currentTimeMillis()}_${randomHex(6)}"

    fun trackId(): String = "trk_${System.currentTimeMillis()}_${randomHex(6)}"

    fun generateRoomKeyBase64(): String {
        val bytes = ByteArray(32)
        rng.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }

    private fun randomHex(len: Int): String {
        val hex = "0123456789abcdef"
        return buildString(len) {
            repeat(len) { append(hex[rng.nextInt(hex.length)]) }
        }
    }

    fun normalizeCode(raw: String): String =
        raw.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(6)
}

object PiiDetector {
    private val bdPhoneRegex = Regex("""(?:\+?880[\s-]?|0)1[3-9][\s-]?\d{2}[\s-]?\d{3}[\s-]?\d{3}""")
    private val generalPhoneRegex = Regex("""\+?\d[\d\s\-()]{8,}\d""")
    private val emailRegex = Regex("""[a-zA-Z0-9._%+\-]+@[a-zA-Z0-9.\-]+\.[a-zA-Z]{2,}""")
    private val socialHandleRegex = Regex("""(?i)(?:instagram\.com|facebook\.com|fb\.com|t\.me|wa\.me|whatsapp|telegram)/?""")

    fun warningFor(text: String): String? {
        if (text.isBlank()) return null
        return when {
            emailRegex.containsMatchIn(text) ->
                "Heads up: this looks like an email address. Keep your identity private."
            bdPhoneRegex.containsMatchIn(text) || generalPhoneRegex.containsMatchIn(text) ->
                "Heads up: this looks like a phone number. Avoid sharing contact info."
            socialHandleRegex.containsMatchIn(text) ->
                "Reminder: sharing social links removes your anonymity."
            else -> null
        }
    }
}

object StrangersContent {
    val quickReactions = listOf("😂", "❤️", "😮", "👏", "☕", "🌙")

    val waitingLines = listOf(
        "Brewing a cup of cha while finding your stranger…",
        "Zero signup. Instant 1-on-1 connection across Bangladesh & beyond.",
        "Messages are encrypted locally in your device's Secure SQL Vault.",
        "Someone else is also staring at their ceiling right now.",
        "Be kind, stay anonymous, never share personal details."
    )

    val blindCardPrompts = listOf(
        "What's something you pretend not to care about, but actually do?",
        "Honest first impression of our vibe in three words?",
        "এমন একটা কথা যা আজ কাউকে বলতে ইচ্ছে করছে কিন্তু বলা হয়নি?",
        "What song or memory matches your exact mood tonight?",
        "What's a quiet dream you haven't told your friends yet?",
        "রাত ২টায় একা হাঁটতে বের হলে কোথায় যেতে চাইবে?",
        "What truth did it take you too long to accept?",
        "If tonight had a movie title, what would you call it?"
    )

    val capsuleLabelPresets = listOf(
        "Midnight keepsake",
        "Song for tonight",
        "Social handle",
        "Parting note"
    )

    val curatedYouTubeMixes: List<SharedTrack> = listOf(
        SharedTrack(
            trackId = "yt_lofi_girl",
            sourceType = MusicSourceType.YOUTUBE,
            title = "lofi hip hop radio — beats to relax/study to",
            artist = "Lofi Girl · Live Stream",
            mediaRef = "jfKfPfyJRdk"
        ),
        SharedTrack(
            trackId = "yt_synthwave",
            sourceType = MusicSourceType.YOUTUBE,
            title = "synthwave radio — chill & retro night drive",
            artist = "Lofi Girl · Synthwave",
            mediaRef = "4xDzrJKXOOY"
        ),
        SharedTrack(
            trackId = "yt_chillhop",
            sourceType = MusicSourceType.YOUTUBE,
            title = "Chillhop Radio — jazzy & lofi hip hop beats",
            artist = "Chillhop Music",
            mediaRef = "5yx6BWlEVcY"
        ),
        SharedTrack(
            trackId = "yt_coffee_jazz",
            sourceType = MusicSourceType.YOUTUBE,
            title = "Relaxing Jazz Piano Radio — Slow Midnight Café",
            artist = "Cafe Music BGM",
            mediaRef = "Dx5qFachd3A"
        ),
        SharedTrack(
            trackId = "yt_dark_ambient",
            sourceType = MusicSourceType.YOUTUBE,
            title = "dark ambient radio — quiet late-night focus",
            artist = "Lofi Girl · Ambient",
            mediaRef = "S_MOd40zlYU"
        )
    )

    val curatedRadioStations: List<SharedTrack> = listOf(
        SharedTrack(
            trackId = "rad_groovesalad",
            sourceType = MusicSourceType.RADIO,
            title = "Groove Salad — Ambient & Downtempo Beats",
            artist = "SomaFM · 24/7 Ad-Free",
            mediaRef = "https://ice2.somafm.com/groovesalad-128-mp3"
        ),
        SharedTrack(
            trackId = "rad_lush",
            sourceType = MusicSourceType.RADIO,
            title = "Lush — Mellow Female Vocals & Dream Indie",
            artist = "SomaFM · 24/7 Ad-Free",
            mediaRef = "https://ice2.somafm.com/lush-128-mp3"
        ),
        SharedTrack(
            trackId = "rad_nightride",
            sourceType = MusicSourceType.RADIO,
            title = "Nightride FM — Midnight Synthwave",
            artist = "Nightride · 24/7 Stream",
            mediaRef = "https://stream.nightride.fm/nightride.m4a"
        ),
        SharedTrack(
            trackId = "rad_chillsynth",
            sourceType = MusicSourceType.RADIO,
            title = "Chillsynth FM — Warm Lo-Fi & Chillwave",
            artist = "Nightride · 24/7 Stream",
            mediaRef = "https://stream.nightride.fm/chillsynth.m4a"
        ),
        SharedTrack(
            trackId = "rad_secretagent",
            sourceType = MusicSourceType.RADIO,
            title = "Secret Agent — Vintage Lounge & Soundtrack",
            artist = "SomaFM · 24/7 Ad-Free",
            mediaRef = "https://ice2.somafm.com/secretagent-128-mp3"
        ),
        SharedTrack(
            trackId = "rad_dronezone",
            sourceType = MusicSourceType.RADIO,
            title = "Drone Zone — Atmospheric Space & Calm",
            artist = "SomaFM · 24/7 Ad-Free",
            mediaRef = "https://ice2.somafm.com/dronezone-128-mp3"
        )
    )

    val radioQuickTags = listOf("Bangla", "Lofi", "Indie", "Jazz", "Acoustic", "Classical")

    val icebreakerPacks: Map<String, List<String>> = mapOf(
        "Bangla" to listOf(
            "রাত জেগে কী ভাবছো আজকাল?",
            "টং দোকানের চা নাকি কফিশপের লাটে — কোনটা প্রিয়?",
            "ঢাকার বৃষ্টির রাত কেমন লাগে তোমার কাছে?",
            "জীবনের কোন একটা স্মৃতি বারবার ফিরে যেতে ইচ্ছে করে?",
            "শেষ কবে কোনো অপরিচিত মানুষের সাথে মন খুলে কথা বলেছো?",
            "এখন কোন গানটা লুপে শুনছো?"
        ),
        "English" to listOf(
            "What's keeping you awake tonight?",
            "Honest answer: are you overthinking something right now?",
            "What is a small win you had this week that nobody noticed?",
            "If you could teleport anywhere for 2 hours tonight, where would you go?",
            "What song matches your exact mood right now?",
            "Chai at a roadside tong or iced coffee at midnight?"
        ),
        "Deep" to listOf(
            "What's something you pretend not to care about, but actually do?",
            "What truth did it take you years to finally accept?",
            "If a stranger gave you one honest promise tonight, what would you ask for?",
            "Are you happier with who you are today than two years ago?",
            "What's a question you wish someone would ask you?"
        ),
        "Fun" to listOf(
            "Hot take: Kacchi vs Tehari — pick one and defend it!",
            "What's the weirdest habit you have when nobody is watching?",
            "Rate your current day from 1 to 10 using only one food item.",
            "Would you survive a full weekend with zero internet?",
            "Worst excuse you've ever used to cancel plans?"
        )
    )

    val gamePrompts: Map<MiniGame, List<String>> = mapOf(
        MiniGame.WOULD_YOU_RATHER to listOf(
            "Would you rather know every secret in the world OR be able to erase one memory?",
            "Would you rather spend a rainy night in Cox's Bazar OR a quiet morning in Sylhet tea gardens?",
            "Would you rather live without music for a year OR without chai/coffee for a year?",
            "Would you rather read minds for 10 minutes a day OR pause time for 10 minutes a day?",
            "Would you rather always speak your mind out loud OR never be able to say no?",
            "Would you rather relive your best day once OR fast-forward 5 years?"
        ),
        MiniGame.TRUTH_DARE to listOf(
            "Truth: What's the last lie you told just to avoid a long conversation?",
            "Truth: Who is someone you miss but will never text first?",
            "Truth: What's one thing you secretly hope happens this month?",
            "Dare: Describe your personality in exactly 3 Bangla or English words.",
            "Dare: Share the last photo's story in your gallery (text only!).",
            "Truth: What's the most spontaneous thing you've ever done?"
        ),
        MiniGame.RAPID_FIRE to listOf(
            "Mountains or Sea? Sunrise or Midnight? Call or Text?",
            "Favorite street food: Fuchka, Chotpoti, or Jhalmuri?",
            "Books or Movies? Introvert or Ambivert? Rain or Winter?",
            "One word for Dhaka traffic? One word for your week?",
            "Sweet tea, raw tea, or no tea at all?"
        ),
        MiniGame.EMOJI_GUESS to listOf(
            "Decode this mood: 🌧️ + 🍵 + 🎶 + 🌃",
            "Guess the food: 🍚 + 🥔 + 🥚 + 🔥 + 👑",
            "Guess the city vibe: 🛺 + 🚦 + 🌉 + ☕",
            "Guess the classic feeling: 2️⃣:0️⃣0️⃣AM + 👀 + 📱 + 💭",
            "Create your own 4-emoji story and let the stranger guess!"
        )
    )
}
