package com.example.quietvinyl

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

object HdArtUpgrader {

    private val bitmapCache = ConcurrentHashMap<String, Bitmap>()
    private val failedKeys = ConcurrentHashMap.newKeySet<String>()

    fun getCached(trackKey: String): Bitmap? = bitmapCache[trackKey]

    fun fetch(trackKey: String, title: String, artist: String): Bitmap? {
        bitmapCache[trackKey]?.let { return it }
        if (failedKeys.contains(trackKey)) return null

        val cleanTitle = title.trim()
        val cleanArtist = artist
            .substringBefore("•")
            .substringBefore("·")
            .replace(" - Topic", "", ignoreCase = true)
            .trim()

        val query = "$cleanTitle $cleanArtist".trim()
        if (query.isBlank()) return null

        val result = try {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val apiUrl = "https://itunes.apple.com/search?term=$encoded&media=music&entity=song&limit=3"
            val jsonText = downloadText(apiUrl) ?: return null
            val results = JSONObject(jsonText).optJSONArray("results") ?: return null
            if (results.length() == 0) return null

            val rawArtUrl = results.getJSONObject(0)
                .optString("artworkUrl100", "")
                .takeIf { it.isNotBlank() } ?: return null

            val hdUrl = rawArtUrl.replace("100x100bb", "1000x1000bb")
            downloadBitmap(hdUrl)
        } catch (_: Exception) {
            null
        }

        if (result != null) {
            if (bitmapCache.size > 24) bitmapCache.clear()
            bitmapCache[trackKey] = result
        } else {
            failedKeys.add(trackKey)
        }
        return result
    }

    private fun downloadText(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 5000
            requestMethod = "GET"
        }
        return try {
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadBitmap(urlStr: String): Bitmap? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 6000
            requestMethod = "GET"
        }
        return try {
            if (conn.responseCode == HttpURLConnection.HTTP_OK) {
                conn.inputStream.use { BitmapFactory.decodeStream(it) }
            } else null
        } finally {
            conn.disconnect()
        }
    }
}