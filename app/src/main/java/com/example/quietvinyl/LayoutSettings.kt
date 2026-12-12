package com.example.quietvinyl

import android.content.SharedPreferences

enum class ZoomAnchor(
    val id: String,
    val label: String,
    val defaultTonearmAngle: Float?
) {
    AUTO("auto", "自動", null),
    TOP_LEFT("top_left", "左上", 18f),
    TOP_RIGHT("top_right", "右上", 148f),
    LEFT("left", "左側", 328f),
    RIGHT("right", "右側", 212f),
    BOTTOM("bottom", "底部", 348f);

    companion object {
        fun fromId(id: String?): ZoomAnchor =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}

enum class LayoutProfileKey(
    val storageKey: String,
    val displayName: String,
    val isZoomed: Boolean
) {
    SQUARE_CLASSIC("square_classic", "外螢幕經典", false),
    SQUARE_ZOOMED("square_zoomed", "外螢幕放大", true),
    PORTRAIT_CLASSIC("tall_classic", "直向經典", false),
    PORTRAIT_ZOOMED("tall_zoomed", "直向放大", true),
    LANDSCAPE_CLASSIC("land_classic", "橫向經典", false),
    LANDSCAPE_ZOOMED("land_zoomed", "橫向放大", true);

    companion object {
        fun resolve(
            isSquareScreen: Boolean,
            isLandscape: Boolean,
            isZoomed: Boolean
        ): LayoutProfileKey = when {
            isSquareScreen && isZoomed -> SQUARE_ZOOMED
            isSquareScreen -> SQUARE_CLASSIC
            isLandscape && isZoomed -> LANDSCAPE_ZOOMED
            isLandscape -> LANDSCAPE_CLASSIC
            isZoomed -> PORTRAIT_ZOOMED
            else -> PORTRAIT_CLASSIC
        }
    }
}

data class LayoutTuning(
    val discScale: Float = 1f,
    val discOffsetX: Float = 0f,
    val discOffsetY: Float = 0f,
    val titleOffsetY: Float = 0f,
    val titleScale: Float = 1f,
    val marginOffsetX: Float = 0f,
    val seekOffsetY: Float = 0f,
    val seekWidthScale: Float = 1f,
    val controlsOffsetY: Float = 0f,
    val controlsScale: Float = 1f,
    val tonearmEnabled: Boolean = true,
    val tonearmAngleDeg: Float = 318f,
    val tonearmScale: Float = 1f,
    val zoomAnchor: String = ZoomAnchor.AUTO.id,
    val lyricsEnabled: Boolean = false,
    val lyricsAlpha: Float = 1f,
    val lyricsScale: Float = 1f,
    val lyricsLineGap: Float = 10f,
    val lyricsWeight: Int = 700,
    val lyricsOffsetX: Float = 0f,
    val lyricsOffsetY: Float = 0f
) {
    companion object {
        fun defaultTonearmAngleFor(key: LayoutProfileKey, anchor: ZoomAnchor = ZoomAnchor.AUTO): Float {
            return when (key) {
                LayoutProfileKey.SQUARE_CLASSIC -> 318f
                LayoutProfileKey.SQUARE_ZOOMED -> anchor.defaultTonearmAngle ?: 148f
                LayoutProfileKey.PORTRAIT_CLASSIC -> 318f
                LayoutProfileKey.PORTRAIT_ZOOMED -> when (anchor) {
                    ZoomAnchor.TOP_LEFT -> 57f
                    ZoomAnchor.TOP_RIGHT -> 148f
                    ZoomAnchor.LEFT -> 328f
                    ZoomAnchor.RIGHT -> 212f
                    ZoomAnchor.BOTTOM -> 304f
                    ZoomAnchor.AUTO -> 212f
                }
                LayoutProfileKey.LANDSCAPE_CLASSIC -> 335f
                LayoutProfileKey.LANDSCAPE_ZOOMED -> when (anchor) {
                    ZoomAnchor.TOP_LEFT -> 18f
                    ZoomAnchor.TOP_RIGHT -> 191f
                    ZoomAnchor.LEFT -> 28f
                    ZoomAnchor.RIGHT -> 212f
                    ZoomAnchor.BOTTOM -> 348f
                    ZoomAnchor.AUTO -> 18f
                }
            }
        }

        fun defaultFor(key: LayoutProfileKey, anchor: ZoomAnchor = ZoomAnchor.AUTO): LayoutTuning {
            val arm = defaultTonearmAngleFor(key, anchor)
            return when (key) {
                LayoutProfileKey.SQUARE_CLASSIC -> LayoutTuning(
                    tonearmAngleDeg = arm,
                    zoomAnchor = anchor.id,
                    lyricsEnabled = false
                )
                LayoutProfileKey.SQUARE_ZOOMED -> LayoutTuning(
                    tonearmAngleDeg = arm,
                    zoomAnchor = anchor.id,
                    lyricsEnabled = false
                )
                LayoutProfileKey.PORTRAIT_CLASSIC -> LayoutTuning(
                    discOffsetY = 10f,
                    titleOffsetY = 65f,
                    titleScale = 1f,
                    seekOffsetY = 45f,
                    controlsOffsetY = 40f,
                    tonearmAngleDeg = arm,
                    zoomAnchor = anchor.id,
                    lyricsEnabled = false,
                    lyricsScale = 1.20f,
                    lyricsLineGap = 1f,
                    lyricsOffsetY = 35f
                )
                LayoutProfileKey.PORTRAIT_ZOOMED -> when (anchor) {
                    ZoomAnchor.AUTO -> LayoutTuning(
                        discOffsetX = -50f,
                        discOffsetY = 20f,
                        titleOffsetY = 40f,
                        titleScale = 1.20f,
                        seekOffsetY = 70f,
                        controlsOffsetY = 65f,
                        tonearmAngleDeg = arm,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOffsetY = 50f
                    )
                    ZoomAnchor.TOP_LEFT -> LayoutTuning(
                        discOffsetX = 30f,
                        discOffsetY = -30f,
                        titleOffsetY = 0f,
                        titleScale = 1.11f,
                        seekOffsetY = 5f,
                        controlsOffsetY = 0f,
                        tonearmAngleDeg = arm,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOffsetY = 30f
                    )
                    ZoomAnchor.TOP_RIGHT -> LayoutTuning(
                        discOffsetX = -30f,
                        discOffsetY = -30f,
                        titleOffsetY = 0f,
                        titleScale = 1.00f,
                        seekOffsetY = 0f,
                        controlsOffsetY = 0f,
                        tonearmAngleDeg = arm,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOffsetY = 30f
                    )
                    ZoomAnchor.LEFT, ZoomAnchor.RIGHT -> LayoutTuning(
                        discOffsetX = 0f,
                        discOffsetY = 20f,
                        titleOffsetY = 10f,
                        titleScale = 1.20f,
                        seekOffsetY = 5f,
                        controlsOffsetY = 0f,
                        tonearmAngleDeg = arm,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOffsetY = 0f
                    )
                    ZoomAnchor.BOTTOM -> LayoutTuning(
                        discOffsetX = 0f,
                        discOffsetY = 100f,
                        titleOffsetY = 25f,
                        titleScale = 1.00f,
                        seekOffsetY = -155f,
                        controlsOffsetY = -160f,
                        tonearmAngleDeg = arm,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOffsetY = -230f
                    )
                }
                LayoutProfileKey.LANDSCAPE_CLASSIC -> LayoutTuning(
                    titleOffsetY = 35f,
                    titleScale = 1.20f,
                    seekOffsetY = -75f,
                    controlsOffsetY = -65f,
                    tonearmAngleDeg = arm,
                    zoomAnchor = anchor.id,
                    lyricsEnabled = false,
                    lyricsScale = 1.00f,
                    lyricsLineGap = 1f,
                    lyricsOffsetY = -145f
                )
                LayoutProfileKey.LANDSCAPE_ZOOMED -> when (anchor) {
                    ZoomAnchor.AUTO, ZoomAnchor.TOP_LEFT, ZoomAnchor.TOP_RIGHT -> LayoutTuning(
                        titleOffsetY = 0f,
                        titleScale = 1.20f,
                        seekOffsetY = 5f,
                        controlsOffsetY = 0f,
                        tonearmAngleDeg = arm,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.20f,
                        lyricsLineGap = 4f,
                        lyricsOffsetY = 0f
                    )
                    ZoomAnchor.LEFT, ZoomAnchor.RIGHT -> LayoutTuning(
                        titleOffsetY = 40f,
                        titleScale = 1.20f,
                        marginOffsetX = 10f,
                        seekOffsetY = -90f,
                        controlsOffsetY = -80f,
                        tonearmAngleDeg = arm,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.00f,
                        lyricsLineGap = 4f,
                        lyricsOffsetY = -160f
                    )
                    ZoomAnchor.BOTTOM -> LayoutTuning(
                        titleOffsetY = -10f,
                        titleScale = 1.00f,
                        seekOffsetY = -150f,
                        controlsOffsetY = -150f,
                        tonearmAngleDeg = arm,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.00f,
                        lyricsLineGap = 4f,
                        lyricsOffsetY = -210f
                    )
                }
            }
        }

        /**
         * 收起歌詞（關閉歌詞或無歌詞時）相對於開啟歌詞位置的平滑滑動補償量
         */
        fun lyricsClosedDeltaFor(key: LayoutProfileKey, anchor: ZoomAnchor = ZoomAnchor.AUTO): LyricsClosedDelta {
            return when (key) {
                LayoutProfileKey.PORTRAIT_CLASSIC -> LyricsClosedDelta(
                    seekOffsetY = 75f,
                    controlsOffsetY = 75f
                )
                LayoutProfileKey.PORTRAIT_ZOOMED -> when (anchor) {
                    ZoomAnchor.AUTO -> LyricsClosedDelta(titleOffsetY = -40f)
                    ZoomAnchor.TOP_LEFT -> LyricsClosedDelta(titleScale = 0.09f)
                    ZoomAnchor.TOP_RIGHT -> LyricsClosedDelta(titleScale = 0.20f, seekOffsetY = 5f)
                    ZoomAnchor.BOTTOM -> LyricsClosedDelta(titleOffsetY = -155f)
                    else -> LyricsClosedDelta()
                }
                LayoutProfileKey.LANDSCAPE_CLASSIC -> LyricsClosedDelta(
                    titleOffsetY = -35f,
                    seekOffsetY = 75f,
                    controlsOffsetY = 65f
                )
                LayoutProfileKey.LANDSCAPE_ZOOMED -> when (anchor) {
                    ZoomAnchor.LEFT, ZoomAnchor.RIGHT -> LyricsClosedDelta(
                        titleOffsetY = -40f,
                        seekOffsetY = 90f,
                        controlsOffsetY = 80f
                    )
                    ZoomAnchor.BOTTOM -> LyricsClosedDelta(
                        titleOffsetY = 10f,
                        seekOffsetY = 150f,
                        controlsOffsetY = 145f
                    )
                    else -> LyricsClosedDelta()
                }
                else -> LyricsClosedDelta()
            }
        }
    }
}

data class LyricsClosedDelta(
    val titleOffsetY: Float = 0f,
    val titleScale: Float = 0f,
    val seekOffsetY: Float = 0f,
    val controlsOffsetY: Float = 0f
)

object LayoutStorage {

    private const val OFFICIAL_DEFAULTS_VERSION = 2

    /**
     * 升級至新版雙態歌詞滑動預設時，僅一次性清除舊版 layout_* 暫存鍵，讓新版預設立即套用
     */
    fun ensureOfficialDefaults(prefs: SharedPreferences) {
        if (prefs.getInt("official_layout_defaults_v", 0) >= OFFICIAL_DEFAULTS_VERSION) return
        val editor = prefs.edit()
        for (k in prefs.all.keys) {
            if (k.startsWith("layout_")) {
                editor.remove(k)
            }
        }
        editor.putInt("official_layout_defaults_v", OFFICIAL_DEFAULTS_VERSION).commit()
    }

    private fun prefix(key: LayoutProfileKey): String = "layout_${key.storageKey}_"

    private fun anchorPrefix(key: LayoutProfileKey, anchorId: String): String =
        "layout_${key.storageKey}_anchor_${anchorId}_"

    private fun readWithPrefix(
        prefs: SharedPreferences,
        p: String,
        def: LayoutTuning
    ): LayoutTuning = LayoutTuning(
        discScale = prefs.getFloat("${p}discScale", def.discScale),
        discOffsetX = prefs.getFloat("${p}discOffsetX", def.discOffsetX),
        discOffsetY = prefs.getFloat("${p}discOffsetY", def.discOffsetY),
        titleOffsetY = prefs.getFloat("${p}titleOffsetY", def.titleOffsetY),
        titleScale = prefs.getFloat("${p}titleScale", def.titleScale),
        marginOffsetX = prefs.getFloat("${p}marginOffsetX", def.marginOffsetX),
        seekOffsetY = prefs.getFloat("${p}seekOffsetY", def.seekOffsetY),
        seekWidthScale = prefs.getFloat("${p}seekWidthScale", def.seekWidthScale),
        controlsOffsetY = prefs.getFloat("${p}controlsOffsetY", def.controlsOffsetY),
        controlsScale = prefs.getFloat("${p}controlsScale", def.controlsScale),
        tonearmEnabled = prefs.getBoolean("${p}tonearmEnabled", def.tonearmEnabled),
        tonearmAngleDeg = prefs.getFloat("${p}tonearmAngleDeg", def.tonearmAngleDeg),
        tonearmScale = prefs.getFloat("${p}tonearmScale", def.tonearmScale),
        zoomAnchor = prefs.getString("${p}zoomAnchor", def.zoomAnchor) ?: def.zoomAnchor,
        lyricsEnabled = prefs.getBoolean("${p}lyricsEnabled", def.lyricsEnabled),
        lyricsAlpha = prefs.getFloat("${p}lyricsAlpha", def.lyricsAlpha).coerceIn(0.05f, 1f),
        lyricsScale = prefs.getFloat("${p}lyricsScale", def.lyricsScale).coerceIn(0.60f, 1.60f),
        lyricsLineGap = prefs.getFloat("${p}lyricsLineGap", def.lyricsLineGap).coerceIn(0f, 36f),
        lyricsWeight = prefs.getInt("${p}lyricsWeight", def.lyricsWeight).coerceIn(300, 900),
        lyricsOffsetX = prefs.getFloat("${p}lyricsOffsetX", def.lyricsOffsetX),
        lyricsOffsetY = prefs.getFloat("${p}lyricsOffsetY", def.lyricsOffsetY)
    )

    private fun writeWithPrefix(
        editor: SharedPreferences.Editor,
        p: String,
        tuning: LayoutTuning
    ) {
        editor
            .putFloat("${p}discScale", tuning.discScale)
            .putFloat("${p}discOffsetX", tuning.discOffsetX)
            .putFloat("${p}discOffsetY", tuning.discOffsetY)
            .putFloat("${p}titleOffsetY", tuning.titleOffsetY)
            .putFloat("${p}titleScale", tuning.titleScale)
            .putFloat("${p}marginOffsetX", tuning.marginOffsetX)
            .putFloat("${p}seekOffsetY", tuning.seekOffsetY)
            .putFloat("${p}seekWidthScale", tuning.seekWidthScale)
            .putFloat("${p}controlsOffsetY", tuning.controlsOffsetY)
            .putFloat("${p}controlsScale", tuning.controlsScale)
            .putBoolean("${p}tonearmEnabled", tuning.tonearmEnabled)
            .putFloat("${p}tonearmAngleDeg", tuning.tonearmAngleDeg)
            .putFloat("${p}tonearmScale", tuning.tonearmScale)
            .putString("${p}zoomAnchor", tuning.zoomAnchor)
            .putBoolean("${p}lyricsEnabled", tuning.lyricsEnabled)
            .putFloat("${p}lyricsAlpha", tuning.lyricsAlpha)
            .putFloat("${p}lyricsScale", tuning.lyricsScale)
            .putFloat("${p}lyricsLineGap", tuning.lyricsLineGap)
            .putInt("${p}lyricsWeight", tuning.lyricsWeight)
            .putFloat("${p}lyricsOffsetX", tuning.lyricsOffsetX)
            .putFloat("${p}lyricsOffsetY", tuning.lyricsOffsetY)
    }

    fun loadAll(prefs: SharedPreferences): Map<LayoutProfileKey, LayoutTuning> {
        ensureOfficialDefaults(prefs)
        return LayoutProfileKey.entries.associateWith { key -> load(prefs, key) }
    }

    fun load(prefs: SharedPreferences, key: LayoutProfileKey): LayoutTuning {
        val def = LayoutTuning.defaultFor(key)
        val loaded = readWithPrefix(prefs, prefix(key), def)
        if (key.isZoomed) {
            val aId = loaded.zoomAnchor.ifBlank { ZoomAnchor.AUTO.id }
            val aPrefix = anchorPrefix(key, aId)
            if (!prefs.contains("${aPrefix}discScale")) {
                prefs.edit().also { writeWithPrefix(it, aPrefix, loaded.copy(zoomAnchor = aId)) }.apply()
            }
        }
        return loaded
    }

    fun loadForAnchor(
        prefs: SharedPreferences,
        key: LayoutProfileKey,
        anchor: ZoomAnchor
    ): LayoutTuning {
        val def = LayoutTuning.defaultFor(key, anchor)
        return readWithPrefix(prefs, anchorPrefix(key, anchor.id), def)
            .copy(zoomAnchor = anchor.id)
    }

    fun save(prefs: SharedPreferences, key: LayoutProfileKey, tuning: LayoutTuning) {
        val editor = prefs.edit()
        writeWithPrefix(editor, prefix(key), tuning)
        if (key.isZoomed) {
            val aId = tuning.zoomAnchor.ifBlank { ZoomAnchor.AUTO.id }
            writeWithPrefix(editor, anchorPrefix(key, aId), tuning.copy(zoomAnchor = aId))
        }
        editor.apply()
    }

    fun resetCategory(
        prefs: SharedPreferences,
        key: LayoutProfileKey,
        current: LayoutTuning,
        category: Int,
        seekOnly: Boolean = false
    ): LayoutTuning {
        val anchor = ZoomAnchor.fromId(current.zoomAnchor)
        val def = LayoutTuning.defaultFor(key, anchor)
        val updated = when (category) {
            0 -> current.copy(
                discScale = def.discScale,
                discOffsetX = def.discOffsetX,
                discOffsetY = def.discOffsetY
            )
            1 -> current.copy(
                tonearmEnabled = def.tonearmEnabled,
                tonearmAngleDeg = def.tonearmAngleDeg,
                tonearmScale = def.tonearmScale
            )
            2 -> current.copy(
                titleOffsetY = def.titleOffsetY,
                titleScale = def.titleScale,
                marginOffsetX = def.marginOffsetX
            )
            3 -> if (seekOnly) {
                current.copy(
                    seekOffsetY = def.seekOffsetY,
                    seekWidthScale = def.seekWidthScale
                )
            } else {
                current.copy(
                    seekOffsetY = def.seekOffsetY,
                    seekWidthScale = def.seekWidthScale,
                    controlsOffsetY = def.controlsOffsetY,
                    controlsScale = def.controlsScale
                )
            }
            4 -> current.copy(
                lyricsEnabled = def.lyricsEnabled,
                lyricsAlpha = def.lyricsAlpha,
                lyricsScale = def.lyricsScale,
                lyricsLineGap = def.lyricsLineGap,
                lyricsWeight = def.lyricsWeight,
                lyricsOffsetX = def.lyricsOffsetX,
                lyricsOffsetY = def.lyricsOffsetY
            )
            else -> current
        }
        save(prefs, key, updated)
        return updated
    }
}

/**
 * 黑膠盤面物理細節設定（全域記憶：對角光效微幅呼吸、空白蠟區收尾弧線與四段刻字）
 */
enum class DeadWaxMode(val id: String, val label: String) {
    NONE("none", "無"),
    SPEC("spec", "規格"),
    DURATION("duration", "曲長"),
    CUSTOM("custom", "自訂");

    companion object {
        fun fromId(id: String?): DeadWaxMode =
            entries.firstOrNull { it.id == id } ?: NONE
    }
}

data class DiscStyleConfig(
    val sheenBreath: Boolean = true,
    val translucentVinyl: Boolean = false,
    val deadWaxArc: Boolean = true,
    val deadWaxMode: String = DeadWaxMode.NONE.id,
    val deadWaxCustom: String = "QUIET VINYL"
)

object DiscStyleStorage {
    fun load(prefs: SharedPreferences): DiscStyleConfig = DiscStyleConfig(
        sheenBreath = prefs.getBoolean("disc_sheen_breath", true),
        translucentVinyl = prefs.getBoolean("disc_translucent_vinyl", false),
        deadWaxArc = prefs.getBoolean("disc_deadwax_arc", true),
        deadWaxMode = prefs.getString("disc_deadwax_mode", DeadWaxMode.NONE.id) ?: DeadWaxMode.NONE.id,
        deadWaxCustom = prefs.getString("disc_deadwax_custom", "QUIET VINYL") ?: "QUIET VINYL"
    )

    fun save(prefs: SharedPreferences, config: DiscStyleConfig) {
        prefs.edit()
            .putBoolean("disc_sheen_breath", config.sheenBreath)
            .putBoolean("disc_translucent_vinyl", config.translucentVinyl)
            .putBoolean("disc_deadwax_arc", config.deadWaxArc)
            .putString("disc_deadwax_mode", config.deadWaxMode)
            .putString("disc_deadwax_custom", config.deadWaxCustom)
            .apply()
    }

    fun reset(prefs: SharedPreferences): DiscStyleConfig {
        val def = DiscStyleConfig()
        save(prefs, def)
        return def
    }
}

/**
 * 搓唱片與拖曳唱臂手勢互動設定
 */
data class GestureConfig(
    val discScrubEnabled: Boolean = true,
    val tonearmScrubEnabled: Boolean = true,
    val discScrubSecPerRev: Int = 30,
    val hapticsEnabled: Boolean = true,
    val hapticStrength: Int = 40
)

object GestureStorage {
    fun load(prefs: SharedPreferences): GestureConfig = GestureConfig(
        discScrubEnabled = prefs.getBoolean("gesture_disc_scrub", true),
        tonearmScrubEnabled = prefs.getBoolean("gesture_tonearm_scrub", true),
        discScrubSecPerRev = prefs.getInt("gesture_disc_sec_per_rev", 30).coerceIn(10, 60),
        hapticsEnabled = prefs.getBoolean("gesture_haptics_enabled", true),
        hapticStrength = prefs.getInt("gesture_haptic_strength", 40).coerceIn(10, 100)
    )

    fun save(prefs: SharedPreferences, config: GestureConfig) {
        prefs.edit()
            .putBoolean("gesture_disc_scrub", config.discScrubEnabled)
            .putBoolean("gesture_tonearm_scrub", config.tonearmScrubEnabled)
            .putInt("gesture_disc_sec_per_rev", config.discScrubSecPerRev.coerceIn(10, 60))
            .putBoolean("gesture_haptics_enabled", config.hapticsEnabled)
            .putInt("gesture_haptic_strength", config.hapticStrength.coerceIn(10, 100))
            .apply()
    }

    fun reset(prefs: SharedPreferences): GestureConfig {
        val def = GestureConfig()
        save(prefs, def)
        return def
    }
}

/**
 * 手動「純觀賞模式」預覽開關（隱藏控制膠囊、鎖定進度條與手勢）
 */
object PureViewStorage {
    fun load(prefs: SharedPreferences): Boolean = prefs.getBoolean("pure_view_override", false)
    fun save(prefs: SharedPreferences, enabled: Boolean) {
        prefs.edit().putBoolean("pure_view_override", enabled).apply()
    }
}