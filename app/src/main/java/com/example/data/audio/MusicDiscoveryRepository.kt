package com.example.data.audio

import com.example.data.CodeGenerator
import com.example.data.MusicSourceType
import com.example.data.SharedTrack
import com.example.data.StrangersContent
import com.example.data.YouTubeUrlParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Zero-API-key, zero-cost music metadata & stream discovery service:
 * 1. Official YouTube oEmbed lookup for pasted YouTube / YouTube Music links.
 * 2. Public Radio Browser HTTPS directory for 24/7 Bangla & Global live radio stations.
 * 3. Public Apple iTunes catalog search for 30-second official song previews.
 */
class MusicDiscoveryRepository {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .build()

    suspend fun resolveYouTubeUrl(rawUrl: String): SharedTrack? = withContext(Dispatchers.IO) {
        val videoId = YouTubeUrlParser.extractVideoId(rawUrl) ?: return@withContext null
        val watchUrl = "https://www.youtube.com/watch?v=$videoId"
        val encodedWatch = URLEncoder.encode(watchUrl, "UTF-8")
        val oembedEndpoint = "https://www.youtube.com/oembed?url=$encodedWatch&format=json"

        val meta = runCatching {
            val req = Request.Builder()
                .url(oembedEndpoint)
                .header("User-Agent", "TalkStranges/1.0")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) null else JSONObject(body)
            }
        }.getOrNull()

        val title = meta?.optString("title")?.trim().takeUnless { it.isNullOrBlank() }
            ?: "YouTube Music Session"
        val author = meta?.optString("author_name")?.trim().takeUnless { it.isNullOrBlank() }
            ?: "YouTube"
        val thumb = meta?.optString("thumbnail_url")?.trim().takeUnless { it.isNullOrBlank() }
            ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        SharedTrack(
            trackId = CodeGenerator.trackId(),
            sourceType = MusicSourceType.YOUTUBE,
            title = title.take(160),
            artist = author.take(120),
            mediaRef = videoId,
            thumbnailUrl = thumb
        )
    }

    suspend fun searchRadioStations(rawQuery: String): List<SharedTrack> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return@withContext StrangersContent.curatedRadioStations

        val isBanglaQuery = query.equals("bangla", ignoreCase = true) ||
            query.equals("bangladesh", ignoreCase = true) ||
            query.equals("dhaka", ignoreCase = true)

        val encoded = URLEncoder.encode(query, "UTF-8")
        val mirrors = listOf(
            "https://de1.api.radio-browser.info",
            "https://at1.api.radio-browser.info"
        )

        for (host in mirrors) {
            val path = if (isBanglaQuery) {
                "$host/json/stations/search?countrycode=BD&https=true&hidebroken=true&order=clickcount&reverse=true&limit=20"
            } else {
                "$host/json/stations/search?name=$encoded&https=true&hidebroken=true&order=clickcount&reverse=true&limit=20"
            }
            val stations = fetchRadioList(path)
            if (stations.isNotEmpty()) return@withContext stations

            if (isBanglaQuery) {
                val fallbackByName = fetchRadioList(
                    "$host/json/stations/search?name=bangla&https=true&hidebroken=true&order=clickcount&reverse=true&limit=20"
                )
                if (fallbackByName.isNotEmpty()) return@withContext fallbackByName
            }
        }

        StrangersContent.curatedRadioStations.filter {
            it.title.contains(query, ignoreCase = true) || it.artist.contains(query, ignoreCase = true)
        }
    }

    private fun fetchRadioList(url: String): List<SharedTrack> {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TalkStranges/1.0")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use emptyList()
                val arr = JSONArray(body)
                val results = ArrayList<SharedTrack>()
                val seenUrls = HashSet<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val streamUrl = item.optString("url_resolved")
                        .ifBlank { item.optString("url") }
                        .trim()
                    if (!streamUrl.startsWith("https://", ignoreCase = true)) continue
                    val codec = item.optString("codec").uppercase()
                    if (codec.isNotBlank() &&
                        !codec.contains("MP3") &&
                        !codec.contains("AAC") &&
                        !codec.contains("OGG")
                    ) continue
                    if (!seenUrls.add(streamUrl)) continue

                    val name = item.optString("name").trim()
                    if (name.isBlank()) continue
                    val country = item.optString("country").trim()
                    val tags = item.optString("tags")
                        .split(",")
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                        .take(2)
                        .joinToString(" · ")
                    val subtitle = listOfNotNull(
                        country.takeIf { it.isNotBlank() },
                        tags.takeIf { it.isNotBlank() },
                        "Live Radio"
                    ).take(2).joinToString(" · ")

                    val favicon = item.optString("favicon").trim()
                        .takeIf { it.startsWith("https://", ignoreCase = true) }
                        .orEmpty()

                    results.add(
                        SharedTrack(
                            trackId = CodeGenerator.trackId(),
                            sourceType = MusicSourceType.RADIO,
                            title = name.take(140),
                            artist = subtitle.take(110),
                            mediaRef = streamUrl,
                            thumbnailUrl = favicon
                        )
                    )
                    if (results.size >= 16) break
                }
                results
            }
        }.getOrDefault(emptyList())
    }

    suspend fun searchSongPreviews(rawQuery: String): List<SharedTrack> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query, "UTF-8")
        val endpoint = "https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=18"

        runCatching {
            val req = Request.Builder()
                .url(endpoint)
                .header("User-Agent", "TalkStranges/1.0")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use emptyList()
                val root = JSONObject(body)
                val arr = root.optJSONArray("results") ?: return@use emptyList()
                val results = ArrayList<SharedTrack>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val previewUrl = item.optString("previewUrl").trim()
                    if (!previewUrl.startsWith("https://", ignoreCase = true)) continue
                    val trackName = item.optString("trackName").trim()
                    val artistName = item.optString("artistName").trim()
                    if (trackName.isBlank()) continue
                    val artwork = item.optString("artworkUrl100").trim()
                        .replace("http://", "https://")
                    results.add(
                        SharedTrack(
                            trackId = CodeGenerator.trackId(),
                            sourceType = MusicSourceType.PREVIEW,
                            title = trackName.take(150),
                            artist = "${artistName.ifBlank { "Artist" }} · 30s Preview".take(120),
                            mediaRef = previewUrl,
                            thumbnailUrl = artwork
                        )
                    )
                }
                results
            }
        }.getOrDefault(emptyList())
    }
}
