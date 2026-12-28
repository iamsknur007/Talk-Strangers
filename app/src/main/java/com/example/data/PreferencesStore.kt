package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "two_strangers_prefs")

data class LocalPrefs(
    val darkMode: Boolean = true,
    val region: Region = Region.BANGLADESH,
    val language: ChatLanguage = ChatLanguage.BOTH,
    val topic: ChatTopic = ChatTopic.ANY,
    val wallpaper: WallpaperId = WallpaperId.OBSIDIAN,
    val recentCodes: List<RecentCode> = emptyList(),
)

class PreferencesStore(context: Context) {
    private val store = context.applicationContext.dataStore

    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val REGION = stringPreferencesKey("region")
        val LANGUAGE = stringPreferencesKey("language")
        val TOPIC = stringPreferencesKey("topic")
        val WALLPAPER = stringPreferencesKey("wallpaper")
        val RECENT_CODES = stringPreferencesKey("recent_codes")
    }

    val prefsFlow: Flow<LocalPrefs> = store.data.map { prefs ->
        LocalPrefs(
            darkMode = prefs[Keys.DARK_MODE] ?: true,
            region = Region.fromRaw(prefs[Keys.REGION]),
            language = ChatLanguage.fromRaw(prefs[Keys.LANGUAGE]),
            topic = ChatTopic.fromRaw(prefs[Keys.TOPIC]),
            wallpaper = WallpaperId.fromRaw(prefs[Keys.WALLPAPER]),
            recentCodes = decodeCodes(prefs[Keys.RECENT_CODES].orEmpty())
        )
    }

    suspend fun setDarkMode(dark: Boolean) {
        store.edit { it[Keys.DARK_MODE] = dark }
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

    suspend fun addRecentCode(code: String, topic: String, timestampLabel: String) {
        val cleanCode = CodeGenerator.normalizeCode(code)
        if (cleanCode.length != 6) return
        store.edit { prefs ->
            val current = decodeCodes(prefs[Keys.RECENT_CODES].orEmpty())
                .filterNot { it.code == cleanCode }
            val updated = (listOf(RecentCode(cleanCode, topic, timestampLabel)) + current).take(6)
            prefs[Keys.RECENT_CODES] = encodeCodes(updated)
        }
    }

    suspend fun clearRecentCodes() {
        store.edit { it.remove(Keys.RECENT_CODES) }
    }

    private fun encodeCodes(list: List<RecentCode>): String =
        list.joinToString(separator = ";;") { "${it.code}|${it.topic.replace("|", " ")}|${it.timestampLabel.replace("|", " ")}" }

    private fun decodeCodes(raw: String): List<RecentCode> {
        if (raw.isBlank()) return emptyList()
        return raw.split(";;").mapNotNull { entry ->
            val parts = entry.split("|")
            if (parts.size >= 3 && parts[0].length == 6) {
                RecentCode(parts[0], parts[1], parts[2])
            } else null
        }
    }
}
