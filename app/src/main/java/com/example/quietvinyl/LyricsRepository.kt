package com.example.quietvinyl

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class LyricLine(
    val timeMs: Long,
    val text: String
)

data class LyricsData(
    val lines: List<LyricLine>,
    val isSynced: Boolean,
    val isPreview: Boolean = false
)

object LyricsRepository {

    private val cache = ConcurrentHashMap<String, LyricsData>()
    private val failedKeys = ConcurrentHashMap.newKeySet<String>()

    private val TIME_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val META_TAG_REGEX = Regex("""^\[(ti|ar|al|by|offset|re|ve|length):.*]$""", RegexOption.IGNORE_CASE)

    /** 打開排版工作台但尚未播歌（或純音樂）時的四層預覽範例（最底行自動讀取 build.gradle.kts 版本號） */
    fun previewLyrics(versionName: String, isEnglish: Boolean = false): LyricsData {
        val cleanVer = versionName.trim().ifEmpty { "1.0.0" }
        val verLabel = if (cleanVer.startsWith("v", ignoreCase = true)) cleanVer else "v$cleanVer"
        val sampleLines = if (isEnglish) {
            listOf(
                LyricLine(0L, "A high school senior,"),
                LyricLine(3000L, "48 days before entrance exams,"),
                LyricLine(6000L, "Built this app on a whim."),
                LyricLine(9000L, verLabel)
            )
        } else {
            listOf(
                LyricLine(0L, "一個學測牲"),
                LyricLine(3000L, "心血來潮在學測前48天"),
                LyricLine(6000L, "搓了這個app"),
                LyricLine(9000L, verLabel)
            )
        }
        return LyricsData(
            lines = sampleLines,
            isSynced = true,
            isPreview = true
        )
    }

    val PREVIEW_LYRICS: LyricsData = previewLyrics("1.0.0")

    fun getCached(trackKey: String): LyricsData? = cache[trackKey]

    fun fetch(trackKey: String, title: String, artist: String, durationMs: Long): LyricsData? {
        cache[trackKey]?.let { return it }
        if (failedKeys.contains(trackKey)) return null

        val cleanTitle = title.trim()
        val cleanArtist = sanitizeArtist(artist)
        if (cleanTitle.isBlank()) return null

        val durationSec = if (durationMs > 10_000L) (durationMs / 1000L).toInt() else null

        val result = try {
            // 1. 精準匹配 /api/get
            fetchExact(cleanTitle, cleanArtist, durationSec, durationMs)
            // 2. 搜尋匹配 /api/search
                ?: fetchSearch(cleanTitle, cleanArtist, durationSec, durationMs)
                // 3. 剝除括號與副標（如 feat. / Live / Remastered）後再次搜尋
                ?: run {
                    val stripped = stripTitleSuffix(cleanTitle)
                    if (stripped.isNotBlank() && !stripped.equals(cleanTitle, ignoreCase = true)) {
                        fetchSearch(stripped, cleanArtist, durationSec, durationMs)
                    } else {
                        null
                    }
                }
        } catch (_: Exception) {
            null
        }

        if (result != null && result.lines.isNotEmpty()) {
            if (cache.size > 48) cache.clear()
            cache[trackKey] = result
            return result
        } else {
            failedKeys.add(trackKey)
            return null
        }
    }

    fun findActiveLineIndex(data: LyricsData, positionMs: Long, durationMs: Long): Int {
        val lines = data.lines
        if (lines.isEmpty()) return -1
        if (data.isPreview) return 1
        if (!data.isSynced) {
            val dur = durationMs.coerceAtLeast(1L)
            val ratio = (positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 0.9999f)
            return (ratio * lines.size).toInt().coerceIn(0, lines.lastIndex)
        }
        // 提前 140ms 觸發滾動，視覺對拍更自然
        val targetMs = positionMs + 140L
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= targetMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    private fun fetchExact(
        title: String,
        artist: String,
        durationSec: Int?,
        durationMs: Long
    ): LyricsData? {
        if (artist.isBlank()) return null
        val sb = StringBuilder("https://lrclib.net/api/get?track_name=")
            .append(enc(title))
            .append("&artist_name=")
            .append(enc(artist))
        if (durationSec != null) {
            sb.append("&duration=").append(durationSec)
        }
        val text = downloadText(sb.toString()) ?: return null
        return parseJsonObject(JSONObject(text), durationMs)
    }

    private fun fetchSearch(
        title: String,
        artist: String,
        durationSec: Int?,
        durationMs: Long
    ): LyricsData? {
        val url = if (artist.isNotBlank()) {
            "https://lrclib.net/api/search?track_name=${enc(title)}&artist_name=${enc(artist)}"
        } else {
            "https://lrclib.net/api/search?q=${enc(title)}"
        }
        val text = downloadText(url) ?: return null
        val arr = JSONArray(text)
        if (arr.length() == 0) return null

        var bestSynced: JSONObject? = null
        var bestSyncedDiff = Int.MAX_VALUE
        var bestPlain: JSONObject? = null

        for (i in 0 until minOf(arr.length(), 8)) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.optBoolean("instrumental", false)) continue
            val synced = obj.optString("syncedLyrics", "").trim()
            val plain = obj.optString("plainLyrics", "").trim()
            if (synced.isNotEmpty() && synced != "null") {
                val objDur = obj.optDouble("duration", -1.0).toInt()
                val diff = if (durationSec != null && objDur > 0) abs(objDur - durationSec) else 0
                if (bestSynced == null || diff < bestSyncedDiff) {
                    bestSynced = obj
                    bestSyncedDiff = diff
                }
            } else if (bestPlain == null && plain.isNotEmpty() && plain != "null") {
                bestPlain = obj
            }
        }

        val chosen = bestSynced ?: bestPlain ?: return null
        return parseJsonObject(chosen, durationMs)
    }

    private fun parseJsonObject(obj: JSONObject, durationMs: Long): LyricsData? {
        if (obj.optBoolean("instrumental", false)) return null

        val syncedRaw = obj.optString("syncedLyrics", "").trim()
        if (syncedRaw.isNotEmpty() && syncedRaw != "null") {
            val parsed = parseLrc(syncedRaw)
            if (parsed.isNotEmpty()) {
                return LyricsData(lines = parsed, isSynced = true)
            }
        }

        val plainRaw = obj.optString("plainLyrics", "").trim()
        if (plainRaw.isNotEmpty() && plainRaw != "null") {
            val rawLines = plainRaw.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (rawLines.isNotEmpty()) {
                val dur = durationMs.coerceAtLeast(rawLines.size * 3000L)
                val step = dur / rawLines.size.coerceAtLeast(1)
                val distributed = rawLines.mapIndexed { idx, line ->
                    LyricLine(timeMs = idx * step, text = line)
                }
                return LyricsData(lines = distributed, isSynced = false)
            }
        }

        return null
    }

    private fun parseLrc(raw: String): List<LyricLine> {
        val result = ArrayList<LyricLine>()
        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || META_TAG_REGEX.matches(trimmed)) continue

            val matches = TIME_TAG_REGEX.findAll(trimmed).toList()
            if (matches.isEmpty()) continue

            val lyricText = TIME_TAG_REGEX.replace(trimmed, "").trim()
            if (lyricText.isEmpty()) continue

            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracStr = m.groupValues.getOrNull(3).orEmpty()
                val ms = when (fracStr.length) {
                    0 -> 0L
                    1 -> (fracStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
                    else -> fracStr.take(3).toLongOrNull() ?: 0L
                }
                result.add(LyricLine(timeMs = min * 60_000L + sec * 1_000L + ms, text = lyricText))
            }
        }
        return result.sortedBy { it.timeMs }
    }

    private fun sanitizeArtist(artist: String): String {
        return artist
            .substringBefore("•")
            .substringBefore("·")
            .substringBefore(",")
            .substringBefore("&")
            .replace(" - Topic", "", ignoreCase = true)
            .trim()
    }

    private fun stripTitleSuffix(title: String): String {
        return title
            .replace(Regex("""\s*[\(\[].*?[\)\]]"""), "")
            .replace(Regex("""\s+-\s+.*$"""), "")
            .trim()
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun downloadText(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 6000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "QuietVinyl/1.0 (Android)")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } finally {
            conn.disconnect()
        }
    }
}