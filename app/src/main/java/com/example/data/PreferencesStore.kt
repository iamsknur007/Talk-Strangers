package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "talk_stranges_prefs")

data class LocalPrefs(
    val anonId: String = "",
    val nickname: String = "",
    val darkMode: Boolean = true,
    val soundEnabled: Boolean = true,
    val region: Region = Region.BANGLADESH,
    val language: ChatLanguage = ChatLanguage.BOTH,
    val topic: ChatTopic = ChatTopic.ANY,
    val wallpaper: WallpaperId = WallpaperId.OBSIDIAN,
    val totalChats: Long = 0L,
    val blockedIds: List<String> = emptyList(),
    val recentCodes: List<RecentCode> = emptyList(),
)

class PreferencesStore(context: Context) {
    private val store = context.applicationContext.dataStore

    private object Keys {
        val ANON_ID = stringPreferencesKey("anon_id")
        val NICKNAME = stringPreferencesKey("group_nickname")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val REGION = stringPreferencesKey("region")
        val LANGUAGE = stringPreferencesKey("language")
        val TOPIC = stringPreferencesKey("topic")
        val WALLPAPER = stringPreferencesKey("wallpaper")
        val TOTAL_CHATS = longPreferencesKey("total_chats")
        val BLOCKED_IDS = stringPreferencesKey("blocked_ids")
        val RECENT_CODES = stringPreferencesKey("recent_codes")
    }

    val prefsFlow: Flow<LocalPrefs> = store.data.map { prefs ->
        LocalPrefs(
            anonId = prefs[Keys.ANON_ID].orEmpty(),
            nickname = MemberAliasPalette.sanitizeNickname(prefs[Keys.NICKNAME]),
            darkMode = prefs[Keys.DARK_MODE] ?: true,
            soundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
            region = Region.fromRaw(prefs[Keys.REGION]),
            language = ChatLanguage.fromRaw(prefs[Keys.LANGUAGE]),
            topic = ChatTopic.fromRaw(prefs[Keys.TOPIC]),
            wallpaper = WallpaperId.fromRaw(prefs[Keys.WALLPAPER]),
            totalChats = prefs[Keys.TOTAL_CHATS] ?: 0L,
            blockedIds = prefs[Keys.BLOCKED_IDS].orEmpty().split(",").filter { it.isNotBlank() },
            recentCodes = decodeCodes(prefs[Keys.RECENT_CODES].orEmpty())
        )
    }

    suspend fun getOrCreateAnonId(): String {
        val current = store.data.first()[Keys.ANON_ID]
        if (!current.isNullOrBlank()) return current
        val fresh = CodeGenerator.anonId()
        store.edit { prefs ->
            val existing = prefs[Keys.ANON_ID]
            if (existing.isNullOrBlank()) {
                prefs[Keys.ANON_ID] = fresh
            }
        }
        return store.data.first()[Keys.ANON_ID] ?: fresh
    }

    suspend fun rotateAnonId(): String {
        val fresh = CodeGenerator.anonId()
        store.edit { it[Keys.ANON_ID] = fresh }
        return fresh
    }

    suspend fun setNickname(raw: String) {
        val clean = MemberAliasPalette.sanitizeNickname(raw)
        store.edit { prefs ->
            if (clean.isEmpty()) prefs.remove(Keys.NICKNAME)
            else prefs[Keys.NICKNAME] = clean
        }
    }

    suspend fun setDarkMode(dark: Boolean) {
        store.edit { it[Keys.DARK_MODE] = dark }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        store.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setRegion(region: Region) {
        store.edit { it[Keys.REGION] = region.name }
    }

    suspend fun setLanguage(language: ChatLanguage) {
        store.edit { it[Keys.LANGUAGE] = language.name }
    }

    suspend fun setTopic(topic: ChatTopic) {
        store.edit { it[Keys.TOPIC] = topic.name }
    }

    suspend fun setWallpaper(wallpaper: WallpaperId) {
        store.edit { it[Keys.WALLPAPER] = wallpaper.name }
    }

    suspend fun incrementTotalChats() {
        store.edit { prefs ->
            val current = prefs[Keys.TOTAL_CHATS] ?: 0L
            prefs[Keys.TOTAL_CHATS] = current + 1L
        }
    }

    suspend fun addBlockedPeer(peerId: String) {
        if (peerId.isBlank()) return
        store.edit { prefs ->
            val current = prefs[Keys.BLOCKED_IDS].orEmpty().split(",").filter { it.isNotBlank() }
            val updated = (current + peerId).distinct().takeLast(100)
            prefs[Keys.BLOCKED_IDS] = updated.joinToString(",")
        }
    }

    suspend fun clearBlockedPeers() {
        store.edit { it.remove(Keys.BLOCKED_IDS) }
    }

    suspend fun addRecentCode(code: String, topic: String, timestampLabel: String) {
        val cleanCode = CodeGenerator.normalizeCode(code)
        if (cleanCode.length != 6) return
        store.edit { prefs ->
            val current = decodeCodes(prefs[Keys.RECENT_CODES].orEmpty())
                .filterNot { it.code == cleanCode }
            val updated = (listOf(RecentCode(cleanCode, topic, timestampLabel)) + current).take(8)
            prefs[Keys.RECENT_CODES] = encodeCodes(updated)
        }
    }

    suspend fun clearRecentCodes() {
        store.edit { it.remove(Keys.RECENT_CODES) }
    }

    private fun encodeCodes(list: List<RecentCode>): String =
        list.joinToString(separator = ";;") {
            "${it.code}|${it.topic.replace("|", " ")}|${it.timestampLabel.replace("|", " ")}"
        }

    private fun decodeCodes(raw: String): List<RecentCode> =
        if (raw.isBlank()) emptyList()
        else raw.split(";;").mapNotNull { entry ->
            val parts = entry.split("|")
            if (parts.size >= 3 && parts[0].length == 6) {
                RecentCode(parts[0], parts[1], parts[2])
            } else null
        }
}
