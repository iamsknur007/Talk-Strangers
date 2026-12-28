package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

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

enum class MessageKind {
    TEXT, ICEBREAKER, GAME_PROMPT, SYSTEM, REACTION;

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

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val region: String = Region.BANGLADESH.name,
    val language: String = ChatLanguage.BOTH.name,
    val themeMode: String = ThemeMode.DARK.name,
    val wallpaperId: String = WallpaperId.OBSIDIAN.name,
    val totalChats: Long = 0L,
    val activeRoomId: String? = null,
    val blockedUids: List<String> = emptyList(),
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MatchTicket(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val ticketCode: String = "",
    val region: String = Region.BANGLADESH.name,
    val language: String = ChatLanguage.BOTH.name,
    val topic: String = ChatTopic.ANY.name,
    val status: String = "WAITING",
    val roomId: String? = null,
    val matchedWith: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatRoom(
    @DocumentId val id: String = "",
    val participantUids: List<String> = emptyList(),
    val status: String = "ACTIVE",
    val endedBy: String? = null,
    val region: String = Region.BANGLADESH.name,
    val language: String = ChatLanguage.BOTH.name,
    val topic: String = ChatTopic.ANY.name,
    val reconnectCode: String = "",
    val typingUid: String? = null,
    val activeGame: String = MiniGame.NONE.name,
    val gamePromptIndex: Long = 0L,
    val messageCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val participantUids: List<String> = emptyList(),
    val text: String = "",
    val kind: String = MessageKind.TEXT.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ReconnectRequest(
    @DocumentId val id: String = "",
    val senderId: String = "",
    val code: String = "",
    val note: String = "",
    val status: String = "OPEN",
    val roomId: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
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

    fun returnCode(): String = buildString {
        repeat(6) { append(ALPHABET.random()) }
    }

    fun ticketCode(): String = "TS" + (1000..9999).random()

    fun roomId(): String = "room_${System.currentTimeMillis()}_${(1000..9999).random()}"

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
        "Zero profiles. Zero history. Just two minds crossing paths.",
        "Scanning the midnight signal across Bangladesh & beyond…",
        "Someone else is also staring at their ceiling right now.",
        "Be kind, stay anonymous, never share personal details."
    )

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
