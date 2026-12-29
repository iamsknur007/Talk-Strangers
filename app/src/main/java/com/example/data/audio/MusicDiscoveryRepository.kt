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
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Zero-API-key, zero-cost full-song discovery & metadata service:
 * 1. Full-length YouTube song search & oEmbed URL lookup (played strictly via Official YouTube IFrame Player).
 * 2. Automatic embeddable full-song fallback when a pasted `music.youtube.com` "- Topic" track blocks embeds.
 * 3. Public Radio Browser HTTPS directory for 24/7 Bangla & Global live radio stations.
 * 4. Full-length direct HTTPS song streaming search via Audius Public API v1 & Hearthis.at API v2 (no 30s limits).
 */
class MusicDiscoveryRepository {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(6, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val pipedMirrors = listOf(
        "https://pipedapi.kavin.rocks",
        "https://pipedapi.adminforge.de",
        "https://api.piped.private.coffee",
        "https://pipedapi.leptons.xyz",
        "https://pipedapi.ducks.party",
        "https://pipedapi.drgns.space"
    )

    private val invidiousMirrors = listOf(
        "https://inv.nadeko.net",
        "https://yewtu.be",
        "https://invidious.nerdvpn.de"
    )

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

    /**
     * Searches full-length YouTube songs by name or resolves a pasted YouTube/YouTube Music URL.
     * Filters out Shorts (<= 45s) and returns official 11-char videoIds for the Official YouTube IFrame Player.
     */
    suspend fun searchYouTubeSongs(rawQuery: String): List<SharedTrack> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return@withContext emptyList()

        if (YouTubeUrlParser.extractVideoId(query) != null) {
            val direct = resolveYouTubeUrl(query)
            return@withContext listOfNotNull(direct)
        }

        val encoded = URLEncoder.encode(query, "UTF-8")

        for (host in pipedMirrors) {
            val results = fetchPipedVideos("$host/search?q=$encoded&filter=videos")
            if (results.isNotEmpty()) return@withContext results
        }

        for (host in invidiousMirrors) {
            val results = fetchInvidiousVideos("$host/api/v1/search?q=$encoded&type=video")
            if (results.isNotEmpty()) return@withContext results
        }

        val webFallback = fetchYouTubeInitialDataVideos(encoded)
        if (webFallback.isNotEmpty()) return@withContext webFallback

        emptyList()
    }

    /**
     * When a pasted `music.youtube.com` "- Topic" Art Track triggers embed restriction (101 / 150),
     * automatically searches for an embed-playable full-length lyric or official audio version.
     */
    suspend fun findPlayableYouTubeAlternative(blockedTrack: SharedTrack): SharedTrack? = withContext(Dispatchers.IO) {
        val cleanTitle = blockedTrack.title
            .replace(Regex("""\s*\(Official.*?\)|\s*\[Official.*?]""", RegexOption.IGNORE_CASE), "")
            .trim()
        if (cleanTitle.isBlank() || cleanTitle == "YouTube Music Session") return@withContext null

        val cleanArtist = blockedTrack.artist
            .replace(Regex("""\s*-\s*Topic$""", RegexOption.IGNORE_CASE), "")
            .split("·")
            .firstOrNull()
            ?.trim()
            .orEmpty()
            .takeUnless { it.equals("YouTube", ignoreCase = true) }
            .orEmpty()

        val candidateQueries = buildList {
            if (cleanArtist.isNotBlank()) {
                add("$cleanTitle $cleanArtist lyrics")
                add("$cleanTitle $cleanArtist full song")
            } else {
                add("$cleanTitle lyrics")
                add("$cleanTitle full song")
            }
        }

        for (q in candidateQueries) {
            val matches = searchYouTubeSongs(q)
            val alt = matches.firstOrNull { candidate ->
                candidate.mediaRef != blockedTrack.mediaRef &&
                    !candidate.artist.contains("- Topic", ignoreCase = true)
            }
            if (alt != null) return@withContext alt
        }
        null
    }

    private fun fetchPipedVideos(url: String): List<SharedTrack> {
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
                val root = JSONObject(body)
                val items = root.optJSONArray("items") ?: return@use emptyList()
                val results = ArrayList<SharedTrack>()
                val seenIds = HashSet<String>()
                for (i in 0 until items.length()) {
                    val item = items.optJSONObject(i) ?: continue
                    val type = item.optString("type", "stream")
                    if (type.isNotBlank() && type != "stream") continue
                    if (item.optBoolean("isShort", false)) continue

                    val itemUrl = item.optString("url")
                    val videoId = YouTubeUrlParser.extractVideoId("https://www.youtube.com$itemUrl")
                        ?: YouTubeUrlParser.extractVideoId(itemUrl)
                        ?: continue
                    val durationSec = item.optInt("duration", 0)
                    if (durationSec in 1..45) continue
                    if (!seenIds.add(videoId)) continue

                    val title = item.optString("title").trim()
                    if (title.isBlank()) continue
                    val uploader = item.optString("uploaderName").trim().ifBlank { "YouTube" }
                    val durText = if (durationSec > 0) formatSeconds(durationSec) else "LIVE"
                    val thumb = item.optString("thumbnail").trim()
                        .takeIf { it.startsWith("https://", ignoreCase = true) }
                        ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

                    results.add(
                        SharedTrack(
                            trackId = CodeGenerator.trackId(),
                            sourceType = MusicSourceType.YOUTUBE,
                            title = title.take(160),
                            artist = "$uploader · $durText".take(120),
                            mediaRef = videoId,
                            thumbnailUrl = thumb
                        )
                    )
                    if (results.size >= 16) break
                }
                results
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchInvidiousVideos(url: String): List<SharedTrack> {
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
                val seenIds = HashSet<String>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val videoId = item.optString("videoId").trim()
                    if (YouTubeUrlParser.extractVideoId(videoId) == null) continue
                    val durationSec = item.optInt("lengthSeconds", 0)
                    if (durationSec in 1..45) continue
                    if (!seenIds.add(videoId)) continue

                    val title = item.optString("title").trim()
                    if (title.isBlank()) continue
                    val author = item.optString("author").trim().ifBlank { "YouTube" }
                    val durText = if (durationSec > 0) formatSeconds(durationSec) else "LIVE"

                    results.add(
                        SharedTrack(
                            trackId = CodeGenerator.trackId(),
                            sourceType = MusicSourceType.YOUTUBE,
                            title = title.take(160),
                            artist = "$author · $durText".take(120),
                            mediaRef = videoId,
                            thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                        )
                    )
                    if (results.size >= 16) break
                }
                results
            }
        }.getOrDefault(emptyList())
    }

    private fun fetchYouTubeInitialDataVideos(encodedQuery: String): List<SharedTrack> {
        return runCatching {
            val url = "https://www.youtube.com/results?search_query=$encodedQuery&sp=EgIQAQ%253D%253D&hl=en"
            val req = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept-Language", "en-US,en;q=0.9")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val html = resp.body?.string().orEmpty()
                if (html.isBlank()) return@use emptyList()
                val jsonText = extractYtInitialDataJson(html) ?: return@use emptyList()
                val root = JSONObject(jsonText)
                val renderers = ArrayList<JSONObject>()
                collectVideoRenderers(root, renderers, limit = 24)

                val results = ArrayList<SharedTrack>()
                val seenIds = HashSet<String>()
                for (vr in renderers) {
                    val videoId = vr.optString("videoId").trim()
                    if (YouTubeUrlParser.extractVideoId(videoId) == null) continue
                    if (vr.optJSONObject("navigationEndpoint")?.has("reelWatchEndpoint") == true) continue

                    val lengthLabel = extractYtText(vr.optJSONObject("lengthText"))
                    val parsedSec = parseColonDurationSec(lengthLabel)
                    if (parsedSec in 1..45) continue
                    if (!seenIds.add(videoId)) continue

                    val title = extractYtText(vr.optJSONObject("title"))
                    if (title.isBlank()) continue
                    val owner = extractYtText(vr.optJSONObject("ownerText"))
                        .ifBlank { extractYtText(vr.optJSONObject("longBylineText")) }
                        .ifBlank { extractYtText(vr.optJSONObject("shortBylineText")) }
                        .ifBlank { "YouTube" }
                    val durDisplay = lengthLabel.ifBlank { "Full Song" }

                    results.add(
                        SharedTrack(
                            trackId = CodeGenerator.trackId(),
                            sourceType = MusicSourceType.YOUTUBE,
                            title = title.take(160),
                            artist = "$owner · $durDisplay".take(120),
                            mediaRef = videoId,
                            thumbnailUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
                        )
                    )
                    if (results.size >= 16) break
                }
                results
            }
        }.getOrDefault(emptyList())
    }

    private fun extractYtInitialDataJson(html: String): String? {
        val markers = listOf("var ytInitialData = ", "window[\"ytInitialData\"] = ", "ytInitialData = ")
        var startBrace = -1
        for (marker in markers) {
            val idx = html.indexOf(marker)
            if (idx >= 0) {
                val brace = html.indexOf('{', idx + marker.length)
                if (brace >= 0) {
                    startBrace = brace
                    break
                }
            }
        }
        if (startBrace < 0) return null

        var depth = 0
        var inString = false
        var escaped = false
        for (i in startBrace until html.length) {
            val ch = html[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return html.substring(startBrace, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    private fun collectVideoRenderers(node: Any?, out: MutableList<JSONObject>, limit: Int) {
        if (node == null || out.size >= limit) return
        when (node) {
            is JSONObject -> {
                val vr = node.optJSONObject("videoRenderer") ?: node.optJSONObject("videoWithContextRenderer")
                if (vr != null) {
                    out.add(vr)
                    if (out.size >= limit) return
                }
                val keys = node.keys()
                while (keys.hasNext() && out.size < limit) {
                    val k = keys.next()
                    if (k != "videoRenderer" && k != "videoWithContextRenderer") {
                        collectVideoRenderers(node.opt(k), out, limit)
                    }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    if (out.size >= limit) break
                    collectVideoRenderers(node.opt(i), out, limit)
                }
            }
        }
    }

    private fun extractYtText(obj: JSONObject?): String {
        if (obj == null) return ""
        val simple = obj.optString("simpleText").trim()
        if (simple.isNotBlank()) return simple
        val runs = obj.optJSONArray("runs") ?: return ""
        return buildString {
            for (i in 0 until runs.length()) {
                append(runs.optJSONObject(i)?.optString("text").orEmpty())
            }
        }.trim()
    }

    private fun parseColonDurationSec(label: String): Int {
        if (label.isBlank()) return 0
        val parts = label.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60 + parts[1]
            3 -> parts[0] * 3600 + parts[1] * 60 + parts[2]
            else -> 0
        }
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

    /**
     * Searches full-length direct HTTPS MP3/AAC tracks (3–8+ minutes, zero 30s truncation)
     * across Audius Public API v1 and Hearthis.at Public API v2.
     */
    suspend fun searchFullAudioTracks(rawQuery: String): List<SharedTrack> = withContext(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query, "UTF-8")

        val combined = ArrayList<SharedTrack>()
        val audiusTracks = fetchAudiusTracks(encoded)
        combined.addAll(audiusTracks)

        if (combined.size < 10) {
            val hearthisTracks = fetchHearthisTracks(encoded)
            combined.addAll(hearthisTracks)
        }

        combined.distinctBy { it.mediaRef }.take(18)
    }

    private fun fetchAudiusTracks(encodedQuery: String): List<SharedTrack> {
        val hosts = buildList {
            add("https://api.audius.co")
            val discovered = discoverAudiusHost()
            if (!discovered.isNullOrBlank() && discovered != "https://api.audius.co") {
                add(discovered)
            }
        }

        for (host in hosts) {
            val tracks = runCatching {
                val url = "$host/v1/tracks/search?query=$encodedQuery&limit=16&app_name=TalkStranges"
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "TalkStranges/1.0")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@use emptyList()
                    val root = JSONObject(body)
                    val arr = root.optJSONArray("data") ?: return@use emptyList()
                    val list = ArrayList<SharedTrack>()
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        if (!item.optBoolean("is_streamable", true)) continue
                        val id = item.optString("id").trim()
                        val title = item.optString("title").trim()
                        val durationSec = item.optInt("duration", 0)
                        if (id.isBlank() || title.isBlank() || durationSec < 45) continue

                        val artistName = item.optJSONObject("user")
                            ?.optString("name")
                            ?.trim()
                            .orEmpty()
                            .ifBlank { "Independent Artist" }
                        val artworkObj = item.optJSONObject("artwork")
                        val thumb = (artworkObj?.optString("480x480").orEmpty()
                            .ifBlank { artworkObj?.optString("150x150").orEmpty() })
                            .trim()
                            .takeIf { it.startsWith("https://", ignoreCase = true) }
                            .orEmpty()

                        val streamUrl = "$host/v1/tracks/$id/stream?app_name=TalkStranges"
                        list.add(
                            SharedTrack(
                                trackId = CodeGenerator.trackId(),
                                sourceType = MusicSourceType.PREVIEW,
                                title = title.take(150),
                                artist = "$artistName · ${formatSeconds(durationSec)} · Full Track".take(120),
                                mediaRef = streamUrl,
                                thumbnailUrl = thumb
                            )
                        )
                    }
                    list
                }
            }.getOrDefault(emptyList())

            if (tracks.isNotEmpty()) return tracks
        }
        return emptyList()
    }

    private fun discoverAudiusHost(): String? {
        return runCatching {
            val req = Request.Builder()
                .url("https://api.audius.co")
                .header("User-Agent", "TalkStranges/1.0")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val arr = JSONObject(body).optJSONArray("data") ?: return@use null
                for (i in 0 until arr.length()) {
                    val candidate = arr.optString(i).trim().removeSuffix("/")
                    if (candidate.startsWith("https://", ignoreCase = true)) return@use candidate
                }
                null
            }
        }.getOrNull()
    }

    private fun fetchHearthisTracks(encodedQuery: String): List<SharedTrack> {
        return runCatching {
            val endpoint = "https://api-v2.hearthis.at/search/?t=$encodedQuery&page=1&count=14"
            val req = Request.Builder()
                .url(endpoint)
                .header("User-Agent", "TalkStranges/1.0")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val body = resp.body?.string().orEmpty()
                if (body.isBlank() || !body.trimStart().startsWith("[")) return@use emptyList()
                val arr = JSONArray(body)
                val list = ArrayList<SharedTrack>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val streamUrl = item.optString("stream_url").trim()
                    if (!streamUrl.startsWith("https://", ignoreCase = true)) continue
                    val durationSec = item.optString("duration").toIntOrNull()
                        ?: item.optInt("duration", 0)
                    if (durationSec < 45) continue
                    val title = item.optString("title").trim()
                    if (title.isBlank()) continue
                    val artistName = item.optJSONObject("user")
                        ?.optString("username")
                        ?.trim()
                        .orEmpty()
                        .ifBlank { "Artist" }
                    val thumb = item.optString("artwork_url")
                        .ifBlank { item.optString("thumb") }
                        .trim()
                        .takeIf { it.startsWith("https://", ignoreCase = true) }
                        .orEmpty()

                    list.add(
                        SharedTrack(
                            trackId = CodeGenerator.trackId(),
                            sourceType = MusicSourceType.PREVIEW,
                            title = title.take(150),
                            artist = "$artistName · ${formatSeconds(durationSec)} · Full Track".take(120),
                            mediaRef = streamUrl,
                            thumbnailUrl = thumb
                        )
                    )
                }
                list
            }
        }.getOrDefault(emptyList())
    }

    private fun formatSeconds(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val mins = (safe % 3600) / 60
        val secs = safe % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }
}
