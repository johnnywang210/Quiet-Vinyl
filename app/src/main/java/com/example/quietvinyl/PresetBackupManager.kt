package com.example.quietvinyl

import android.content.SharedPreferences
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.math.round

/**
 * 雙向相容 Android 與 Web 的壓縮設定碼備份／還原引擎（QV2:...）：
 * - 匯出時將全 6 種螢幕形態、各放大落點與全部外觀／互動設定整理為精簡 JSON，再經 GZIP 壓縮為短碼（約 500~800 字元），
 *   避免剪貼簿或通訊軟體因字數過長而截斷遺失數據。
 * - 匯入時自動相容新版壓縮短碼 QV2:...、舊版未壓縮 QV1:...（Android與網頁格式皆支援）與純 JSON。
 */
object PresetBackupManager {

    private val ALLOWED_PREFIXES = listOf(
        "layout_", "disc_", "gesture_", "bg_", "burnin_"
    )
    private val ALLOWED_EXACT = setOf(
        "theme_id", "pure_view_override", "hd_art_enabled"
    )

    private fun isBackupKey(key: String): Boolean =
        key in ALLOWED_EXACT || ALLOWED_PREFIXES.any { key.startsWith(it) }

    private fun r3(v: Float): Double = round(v.toDouble() * 1000.0) / 1000.0

    private fun tuningToJson(t: LayoutTuning): JSONObject = JSONObject().apply {
        put("discScale", r3(t.discScale))
        put("discOffsetX", r3(t.discOffsetX))
        put("discOffsetY", r3(t.discOffsetY))
        put("titleOffsetY", r3(t.titleOffsetY))
        put("titleScale", r3(t.titleScale))
        put("marginOffsetX", r3(t.marginOffsetX))
        put("seekOffsetY", r3(t.seekOffsetY))
        put("seekWidthScale", r3(t.seekWidthScale))
        put("controlsOffsetY", r3(t.controlsOffsetY))
        put("controlsScale", r3(t.controlsScale))
        put("tonearmEnabled", t.tonearmEnabled)
        put("tonearmAngleDeg", r3(t.tonearmAngleDeg))
        put("tonearmScale", r3(t.tonearmScale))
        put("zoomAnchor", t.zoomAnchor)
        put("lyricsEnabled", t.lyricsEnabled)
        put("lyricsAlpha", r3(t.lyricsAlpha))
        put("lyricsScale", r3(t.lyricsScale))
        put("lyricsLineGap", r3(t.lyricsLineGap))
        put("lyricsWeight", t.lyricsWeight)
        put("lyricsOffsetX", r3(t.lyricsOffsetX))
        put("lyricsOffsetY", r3(t.lyricsOffsetY))
    }

    private fun writeTuningFromJson(
        editor: SharedPreferences.Editor,
        p: String,
        obj: JSONObject,
        def: LayoutTuning
    ) {
        fun optF(k: String, d: Float): Float =
            if (obj.has(k) && !obj.isNull(k)) obj.optDouble(k, d.toDouble()).toFloat() else d
        fun optB(k: String, d: Boolean): Boolean =
            if (obj.has(k) && !obj.isNull(k)) obj.optBoolean(k, d) else d
        fun optI(k: String, d: Int): Int =
            if (obj.has(k) && !obj.isNull(k)) obj.optInt(k, d) else d
        fun optS(k: String, d: String): String =
            if (obj.has(k) && !obj.isNull(k)) obj.optString(k, d) else d

        editor
            .putFloat("${p}discScale", optF("discScale", def.discScale))
            .putFloat("${p}discOffsetX", optF("discOffsetX", def.discOffsetX))
            .putFloat("${p}discOffsetY", optF("discOffsetY", def.discOffsetY))
            .putFloat("${p}titleOffsetY", optF("titleOffsetY", def.titleOffsetY))
            .putFloat("${p}titleScale", optF("titleScale", def.titleScale))
            .putFloat("${p}marginOffsetX", optF("marginOffsetX", def.marginOffsetX))
            .putFloat("${p}seekOffsetY", optF("seekOffsetY", def.seekOffsetY))
            .putFloat("${p}seekWidthScale", optF("seekWidthScale", def.seekWidthScale))
            .putFloat("${p}controlsOffsetY", optF("controlsOffsetY", def.controlsOffsetY))
            .putFloat("${p}controlsScale", optF("controlsScale", def.controlsScale))
            .putBoolean("${p}tonearmEnabled", optB("tonearmEnabled", def.tonearmEnabled))
            .putFloat("${p}tonearmAngleDeg", optF("tonearmAngleDeg", def.tonearmAngleDeg))
            .putFloat("${p}tonearmScale", optF("tonearmScale", def.tonearmScale))
            .putString("${p}zoomAnchor", optS("zoomAnchor", def.zoomAnchor))
            .putBoolean("${p}lyricsEnabled", optB("lyricsEnabled", def.lyricsEnabled))
            .putFloat("${p}lyricsAlpha", optF("lyricsAlpha", def.lyricsAlpha).coerceIn(0.05f, 1f))
            .putFloat("${p}lyricsScale", optF("lyricsScale", def.lyricsScale).coerceIn(0.60f, 1.60f))
            .putFloat("${p}lyricsLineGap", optF("lyricsLineGap", def.lyricsLineGap).coerceIn(0f, 36f))
            .putInt("${p}lyricsWeight", optI("lyricsWeight", def.lyricsWeight).coerceIn(300, 900))
            .putFloat("${p}lyricsOffsetX", optF("lyricsOffsetX", def.lyricsOffsetX))
            .putFloat("${p}lyricsOffsetY", optF("lyricsOffsetY", def.lyricsOffsetY))
    }

    private fun gzipCompress(text: String): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { gos ->
            gos.write(text.toByteArray(Charsets.UTF_8))
        }
        return bos.toByteArray()
    }

    private const val MAX_DECOMPRESSED_BYTES = 65_536

    private fun gzipDecompress(bytes: ByteArray): String {
        GZIPInputStream(ByteArrayInputStream(bytes)).use { gis ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(2048)
            var total = 0
            while (true) {
                val n = gis.read(buf)
                if (n == -1) break
                total += n
                if (total > MAX_DECOMPRESSED_BYTES) {
                    throw IOException("Preset code exceeds maximum safe size")
                }
                out.write(buf, 0, n)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    fun exportCode(prefs: SharedPreferences): String {
        val root = JSONObject()
        root.put("v", 2)

        val tuningsObj = JSONObject()
        val anchorsObj = JSONObject()

        for (pk in LayoutProfileKey.entries) {
            val tuning = LayoutStorage.load(prefs, pk)
            tuningsObj.put(pk.storageKey, tuningToJson(tuning))

            if (pk.isZoomed) {
                for (anchor in ZoomAnchor.entries) {
                    val aPrefix = "layout_${pk.storageKey}_anchor_${anchor.id}_"
                    if (prefs.contains("${aPrefix}discScale") || anchor.id == tuning.zoomAnchor) {
                        val aTuning = LayoutStorage.loadForAnchor(prefs, pk, anchor)
                        anchorsObj.put("${pk.storageKey}:${anchor.id}", tuningToJson(aTuning))
                    }
                }
            }
        }

        val bg = BackgroundStorage.load(prefs)
        val burnIn = BurnInStorage.load(prefs)
        val discStyle = DiscStyleStorage.load(prefs)
        val gesture = GestureStorage.load(prefs)
        val themeId = prefs.getString("theme_id", "dynamic") ?: "dynamic"
        val pureView = PureViewStorage.load(prefs)
        val hdArt = prefs.getBoolean("hd_art_enabled", true)

        root.put("t", tuningsObj)
        if (anchorsObj.length() > 0) root.put("a", anchorsObj)
        root.put("bg", JSONObject().apply {
            put("enabled", bg.enabled)
            put("blurDp", r3(bg.blurDp))
            put("darkness", r3(bg.darkness))
            put("zoom", r3(bg.zoom))
            put("panX", r3(bg.panX))
            put("panY", r3(bg.panY))
        })
        root.put("bi", JSONObject().apply {
            put("enabled", burnIn.enabled)
            put("idleBrightness", r3(burnIn.idleBrightness))
            put("pureBlackIdle", burnIn.pureBlackIdle)
        })
        root.put("ds", JSONObject().apply {
            put("sheenBreath", discStyle.sheenBreath)
            put("translucentVinyl", discStyle.translucentVinyl)
            put("deadWaxArc", discStyle.deadWaxArc)
            put("deadWaxMode", discStyle.deadWaxMode)
            put("deadWaxCustom", discStyle.deadWaxCustom)
        })
        root.put("g", JSONObject().apply {
            put("discScrubEnabled", gesture.discScrubEnabled)
            put("tonearmScrubEnabled", gesture.tonearmScrubEnabled)
            put("discScrubSecPerRev", gesture.discScrubSecPerRev)
            put("hapticsEnabled", gesture.hapticsEnabled)
            put("hapticStrength", gesture.hapticStrength)
        })
        root.put("th", themeId)
        root.put("pv", pureView)
        root.put("hd", hdArt)

        val compressed = gzipCompress(root.toString())
        val encoded = Base64.encodeToString(
            compressed,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "QV2:$encoded"
    }

    private fun normalizeBase64(rawPart: String): ByteArray {
        var b64 = rawPart
            .replace(Regex("\\s+"), "")
            .replace('-', '+')
            .replace('_', '/')
            .filter { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '+' || it == '/' || it == '=' }
        val mod = b64.length % 4
        if (mod != 0) b64 += "=".repeat(4 - mod)
        return Base64.decode(b64, Base64.DEFAULT)
    }

    private fun decodePayloadToJson(raw: String): JSONObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
            return JSONObject(trimmed)
        }

        val qv2Idx = trimmed.indexOf("QV2:", ignoreCase = true)
        if (qv2Idx >= 0) {
            val bytes = normalizeBase64(trimmed.substring(qv2Idx + 4))
            val jsonStr = gzipDecompress(bytes)
            return JSONObject(jsonStr)
        }

        val qv1Idx = trimmed.indexOf("QV1:", ignoreCase = true)
        val b64Part = if (qv1Idx >= 0) trimmed.substring(qv1Idx + 4) else trimmed
        val bytes = normalizeBase64(b64Part)
        // 若不慎把壓縮位元組當成無前綴貼入，依 GZIP 檔頭 0x1F 0x8B 自動辨識解壓
        val jsonStr = if (bytes.size >= 2 && bytes[0] == 0x1F.toByte() && bytes[1] == 0x8B.toByte()) {
            gzipDecompress(bytes)
        } else {
            String(bytes, Charsets.UTF_8)
        }
        return JSONObject(jsonStr)
    }

    fun importCode(prefs: SharedPreferences, raw: String): Boolean {
        return try {
            val root = decodePayloadToJson(raw) ?: return false
            val editor = prefs.edit()
            var applied = 0

            // 1. 優先解析新版精簡結構（QV2 雙端共用）或 Web 結構（tunings）
            val tunings = root.optJSONObject("t") ?: root.optJSONObject("tunings")
            if (tunings != null) {
                for (pk in LayoutProfileKey.entries) {
                    val tObj = tunings.optJSONObject(pk.storageKey) ?: continue
                    val anchorId = tObj.optString("zoomAnchor", ZoomAnchor.AUTO.id)
                    val def = LayoutTuning.defaultFor(pk, ZoomAnchor.fromId(anchorId))
                    writeTuningFromJson(editor, "layout_${pk.storageKey}_", tObj, def)
                    if (pk.isZoomed) {
                        writeTuningFromJson(editor, "layout_${pk.storageKey}_anchor_${anchorId}_", tObj, def)
                    }
                    applied++
                }
            }

            val anchors = root.optJSONObject("a") ?: root.optJSONObject("anchorLayouts")
            if (anchors != null) {
                val aKeys = anchors.keys()
                while (aKeys.hasNext()) {
                    val rawKey = aKeys.next()
                    val tObj = anchors.optJSONObject(rawKey) ?: continue
                    val pair = if (rawKey.contains(":")) {
                        val parts = rawKey.split(":")
                        if (parts.size == 2) parts[0] to parts[1] else null
                    } else {
                        val norm = rawKey.removePrefix("qv_").removePrefix("layout_")
                        val parts = norm.split("_anchor_")
                        if (parts.size == 2) parts[0] to parts[1] else null
                    } ?: continue
                    val pk = LayoutProfileKey.entries.firstOrNull { it.storageKey == pair.first } ?: continue
                    val anchor = ZoomAnchor.fromId(pair.second)
                    val def = LayoutTuning.defaultFor(pk, anchor)
                    writeTuningFromJson(editor, "layout_${pk.storageKey}_anchor_${anchor.id}_", tObj, def)
                    applied++
                }
            }

            (root.optJSONObject("bg") ?: root.optJSONObject("bgConfig"))?.let { bg ->
                val def = BackgroundStorage.load(prefs)
                editor
                    .putBoolean("bg_enabled", bg.optBoolean("enabled", def.enabled))
                    .putFloat("bg_blur", bg.optDouble("blurDp", def.blurDp.toDouble()).toFloat().coerceIn(0f, 100f))
                    .putFloat("bg_darkness", bg.optDouble("darkness", def.darkness.toDouble()).toFloat().coerceIn(0f, 0.95f))
                    .putFloat("bg_zoom", bg.optDouble("zoom", def.zoom.toDouble()).toFloat().coerceIn(1f, 2.6f))
                    .putFloat("bg_panX", bg.optDouble("panX", def.panX.toDouble()).toFloat().coerceIn(-1f, 1f))
                    .putFloat("bg_panY", bg.optDouble("panY", def.panY.toDouble()).toFloat().coerceIn(-1f, 1f))
                applied++
            }

            (root.optJSONObject("bi") ?: root.optJSONObject("burnInConfig"))?.let { bi ->
                val def = BurnInStorage.load(prefs)
                editor
                    .putBoolean("burnin_enabled", bi.optBoolean("enabled", def.enabled))
                    .putFloat("burnin_brightness", bi.optDouble("idleBrightness", def.idleBrightness.toDouble()).toFloat().coerceIn(0.02f, 0.85f))
                    .putBoolean("burnin_pure_black", bi.optBoolean("pureBlackIdle", def.pureBlackIdle))
                applied++
            }

            (root.optJSONObject("ds") ?: root.optJSONObject("discStyleConfig"))?.let { ds ->
                val def = DiscStyleStorage.load(prefs)
                editor
                    .putBoolean("disc_sheen_breath", ds.optBoolean("sheenBreath", def.sheenBreath))
                    .putBoolean("disc_translucent_vinyl", ds.optBoolean("translucentVinyl", def.translucentVinyl))
                    .putBoolean("disc_deadwax_arc", ds.optBoolean("deadWaxArc", def.deadWaxArc))
                    .putString("disc_deadwax_mode", ds.optString("deadWaxMode", def.deadWaxMode))
                    .putString("disc_deadwax_custom", ds.optString("deadWaxCustom", def.deadWaxCustom))
                applied++
            }

            (root.optJSONObject("g") ?: root.optJSONObject("gestureConfig"))?.let { g ->
                val def = GestureStorage.load(prefs)
                editor
                    .putBoolean("gesture_disc_scrub", g.optBoolean("discScrubEnabled", def.discScrubEnabled))
                    .putBoolean("gesture_tonearm_scrub", g.optBoolean("tonearmScrubEnabled", def.tonearmScrubEnabled))
                    .putInt("gesture_disc_sec_per_rev", g.optInt("discScrubSecPerRev", def.discScrubSecPerRev).coerceIn(10, 60))
                    .putBoolean("gesture_haptics_enabled", g.optBoolean("hapticsEnabled", def.hapticsEnabled))
                    .putInt("gesture_haptic_strength", g.optInt("hapticStrength", def.hapticStrength).coerceIn(10, 100))
                applied++
            }

            val tid = when {
                root.has("th") -> root.optString("th", "")
                root.has("selectedThemeId") -> root.optString("selectedThemeId", "")
                else -> ""
            }
            if (tid.isNotEmpty() && ThemePresets.any { it.id == tid }) {
                editor.putString("theme_id", tid)
                applied++
            }
            if (root.has("pv")) {
                editor.putBoolean("pure_view_override", root.optBoolean("pv"))
                applied++
            }
            if (root.has("hd")) {
                editor.putBoolean("hd_art_enabled", root.optBoolean("hd", true))
                applied++
            }

            // 2. 向下相容舊版僅含 entries 的 Android QV1 設定碼
            if (applied == 0) {
                val entries = root.optJSONObject("entries")
                if (entries != null && entries.length() > 0) {
                    val keys = entries.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (!isBackupKey(k)) continue
                        val item = entries.optJSONObject(k) ?: continue
                        when (item.optString("t")) {
                            "b" -> { editor.putBoolean(k, item.optBoolean("v")); applied++ }
                            "f" -> { editor.putFloat(k, item.optDouble("v").toFloat()); applied++ }
                            "i" -> { editor.putInt(k, item.optInt("v")); applied++ }
                            "s" -> { editor.putString(k, item.optString("v")); applied++ }
                        }
                    }
                }
            }

            if (applied == 0) return false
            editor.commit()
            true
        } catch (_: Exception) {
            false
        }
    }
}
