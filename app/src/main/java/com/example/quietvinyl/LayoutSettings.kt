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
    SQUARE_CLASSIC("square_classic", "外屏經典", false),
    SQUARE_ZOOMED("square_zoomed", "外屏放大", true),
    PORTRAIT_CLASSIC("tall_classic", "直屏經典", false),
    PORTRAIT_ZOOMED("tall_zoomed", "直屏放大", true),
    LANDSCAPE_CLASSIC("land_classic", "橫屏經典", false),
    LANDSCAPE_ZOOMED("land_zoomed", "橫屏放大", true);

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
    val lyricsOffsetY: Float = 0f,
    val lyricsOnTitleOffsetY: Float = titleOffsetY,
    val lyricsOnSeekOffsetY: Float = seekOffsetY,
    val lyricsOnControlsOffsetY: Float = controlsOffsetY,
    val lyricsOffTitleOffsetY: Float = titleOffsetY,
    val lyricsOffSeekOffsetY: Float = seekOffsetY,
    val lyricsOffControlsOffsetY: Float = controlsOffsetY
) {
    /**
     * 切換歌詞開關時，記憶當前狀態的元件位置，並切換至對應狀態（開啟／關閉）的目標位置
     */
    fun withLyricsToggled(enabled: Boolean): LayoutTuning {
        if (enabled == lyricsEnabled) return this
        val saved = syncActiveOffsetsToLyricsSlot()
        return if (enabled) {
            saved.copy(
                lyricsEnabled = true,
                titleOffsetY = saved.lyricsOnTitleOffsetY,
                seekOffsetY = saved.lyricsOnSeekOffsetY,
                controlsOffsetY = saved.lyricsOnControlsOffsetY
            )
        } else {
            saved.copy(
                lyricsEnabled = false,
                titleOffsetY = saved.lyricsOffTitleOffsetY,
                seekOffsetY = saved.lyricsOffSeekOffsetY,
                controlsOffsetY = saved.lyricsOffControlsOffsetY
            )
        }
    }

    /**
     * 將當前滑桿微調後的歌名／進度條／按鍵垂直位移，同步記憶到目前歌詞狀態槽
     */
    fun syncActiveOffsetsToLyricsSlot(): LayoutTuning = if (lyricsEnabled) {
        copy(
            lyricsOnTitleOffsetY = titleOffsetY,
            lyricsOnSeekOffsetY = seekOffsetY,
            lyricsOnControlsOffsetY = controlsOffsetY
        )
    } else {
        copy(
            lyricsOffTitleOffsetY = titleOffsetY,
            lyricsOffSeekOffsetY = seekOffsetY,
            lyricsOffControlsOffsetY = controlsOffsetY
        )
    }

    companion object {
        fun defaultTonearmAngleFor(key: LayoutProfileKey, anchor: ZoomAnchor = ZoomAnchor.AUTO): Float {
            if (key == LayoutProfileKey.PORTRAIT_ZOOMED) {
                return when (anchor) {
                    ZoomAnchor.AUTO -> 212f
                    ZoomAnchor.TOP_LEFT -> 57f
                    ZoomAnchor.TOP_RIGHT -> 148f
                    ZoomAnchor.LEFT -> 328f
                    ZoomAnchor.RIGHT -> 212f
                    ZoomAnchor.BOTTOM -> 304f
                }
            }
            if (key.isZoomed && anchor != ZoomAnchor.AUTO && anchor.defaultTonearmAngle != null) {
                return anchor.defaultTonearmAngle
            }
            return when (key) {
                LayoutProfileKey.SQUARE_CLASSIC -> 318f
                LayoutProfileKey.SQUARE_ZOOMED -> 148f
                LayoutProfileKey.PORTRAIT_CLASSIC -> 318f
                LayoutProfileKey.PORTRAIT_ZOOMED -> 212f
                LayoutProfileKey.LANDSCAPE_CLASSIC -> 320f
                LayoutProfileKey.LANDSCAPE_ZOOMED -> 18f
            }
        }

        fun defaultFor(key: LayoutProfileKey, anchor: ZoomAnchor = ZoomAnchor.AUTO): LayoutTuning {
            return when (key) {
                LayoutProfileKey.PORTRAIT_CLASSIC -> LayoutTuning(
                    discOffsetY = 10f,
                    titleOffsetY = 65f,
                    seekOffsetY = 120f,
                    controlsOffsetY = 115f,
                    tonearmAngleDeg = 318f,
                    zoomAnchor = ZoomAnchor.AUTO.id,
                    lyricsEnabled = false,
                    lyricsScale = 1.25f,
                    lyricsLineGap = 1f,
                    lyricsOffsetY = 50f,
                    lyricsOnTitleOffsetY = 65f,
                    lyricsOnSeekOffsetY = 50f,
                    lyricsOnControlsOffsetY = 45f,
                    lyricsOffTitleOffsetY = 65f,
                    lyricsOffSeekOffsetY = 120f,
                    lyricsOffControlsOffsetY = 115f
                )
                LayoutProfileKey.PORTRAIT_ZOOMED -> when (anchor) {
                    ZoomAnchor.AUTO -> LayoutTuning(
                        discScale = 1.01f,
                        discOffsetX = -50f,
                        discOffsetY = 20f,
                        titleOffsetY = 40f,
                        titleScale = 1.20f,
                        seekOffsetY = 70f,
                        controlsOffsetY = 65f,
                        tonearmAngleDeg = 212f,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOffsetY = 50f,
                        lyricsOnTitleOffsetY = 40f,
                        lyricsOnSeekOffsetY = 70f,
                        lyricsOnControlsOffsetY = 65f,
                        lyricsOffTitleOffsetY = 40f,
                        lyricsOffSeekOffsetY = 70f,
                        lyricsOffControlsOffsetY = 65f
                    )
                    ZoomAnchor.TOP_LEFT -> LayoutTuning(
                        discOffsetX = 30f,
                        discOffsetY = -30f,
                        titleScale = 1.11f,
                        seekOffsetY = 5f,
                        tonearmAngleDeg = 57f,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOffsetY = 30f,
                        lyricsOnTitleOffsetY = 0f,
                        lyricsOnSeekOffsetY = 5f,
                        lyricsOnControlsOffsetY = 0f,
                        lyricsOffTitleOffsetY = 0f,
                        lyricsOffSeekOffsetY = 5f,
                        lyricsOffControlsOffsetY = 0f
                    )
                    ZoomAnchor.TOP_RIGHT -> LayoutTuning(
                        discOffsetX = -30f,
                        discOffsetY = -30f,
                        tonearmAngleDeg = 148f,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOffsetY = 30f,
                        lyricsOnTitleOffsetY = 0f,
                        lyricsOnSeekOffsetY = 0f,
                        lyricsOnControlsOffsetY = 0f,
                        lyricsOffTitleOffsetY = 0f,
                        lyricsOffSeekOffsetY = 0f,
                        lyricsOffControlsOffsetY = 0f
                    )
                    ZoomAnchor.LEFT -> LayoutTuning(
                        discOffsetY = 20f,
                        titleScale = 1.20f,
                        seekOffsetY = 5f,
                        tonearmAngleDeg = 328f,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOnTitleOffsetY = 0f,
                        lyricsOnSeekOffsetY = 5f,
                        lyricsOnControlsOffsetY = 0f,
                        lyricsOffTitleOffsetY = 0f,
                        lyricsOffSeekOffsetY = 5f,
                        lyricsOffControlsOffsetY = 0f
                    )
                    ZoomAnchor.RIGHT -> LayoutTuning(
                        discOffsetY = 20f,
                        titleScale = 1.20f,
                        tonearmAngleDeg = 212f,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOnTitleOffsetY = 0f,
                        lyricsOnSeekOffsetY = 0f,
                        lyricsOnControlsOffsetY = 0f,
                        lyricsOffTitleOffsetY = 0f,
                        lyricsOffSeekOffsetY = 0f,
                        lyricsOffControlsOffsetY = 0f
                    )
                    ZoomAnchor.BOTTOM -> LayoutTuning(
                        discOffsetY = 100f,
                        titleOffsetY = -70f,
                        titleScale = 1.20f,
                        seekOffsetY = -155f,
                        controlsOffsetY = -160f,
                        tonearmAngleDeg = 304f,
                        zoomAnchor = anchor.id,
                        lyricsEnabled = false,
                        lyricsScale = 1.25f,
                        lyricsLineGap = 8f,
                        lyricsOffsetY = -200f,
                        lyricsOnTitleOffsetY = 50f,
                        lyricsOnSeekOffsetY = -155f,
                        lyricsOnControlsOffsetY = -160f,
                        lyricsOffTitleOffsetY = -70f,
                        lyricsOffSeekOffsetY = -155f,
                        lyricsOffControlsOffsetY = -160f
                    )
                }
                LayoutProfileKey.LANDSCAPE_CLASSIC -> LayoutTuning(
                    titleOffsetY = 33f,
                    seekOffsetY = -92f,
                    controlsOffsetY = -73f,
                    tonearmAngleDeg = 320f,
                    zoomAnchor = ZoomAnchor.AUTO.id,
                    lyricsEnabled = false,
                    lyricsScale = 0.93f,
                    lyricsLineGap = 5f,
                    lyricsOffsetY = -149f,
                    lyricsOnTitleOffsetY = 33f,
                    lyricsOnSeekOffsetY = -92f,
                    lyricsOnControlsOffsetY = -73f,
                    lyricsOffTitleOffsetY = 33f,
                    lyricsOffSeekOffsetY = -92f,
                    lyricsOffControlsOffsetY = -73f
                )
                LayoutProfileKey.LANDSCAPE_ZOOMED -> LayoutTuning(
                    marginOffsetX = if (anchor == ZoomAnchor.AUTO) 7f else 0f,
                    titleScale = if (anchor == ZoomAnchor.AUTO) 1.19f else 1f,
                    tonearmAngleDeg = defaultTonearmAngleFor(key, anchor),
                    zoomAnchor = anchor.id,
                    lyricsEnabled = false
                )
                else -> LayoutTuning(
                    tonearmAngleDeg = defaultTonearmAngleFor(key, anchor),
                    zoomAnchor = anchor.id,
                    lyricsEnabled = false
                )
            }
        }
    }
}

object LayoutStorage {

    private fun prefix(key: LayoutProfileKey): String = "layout_${key.storageKey}_"

    private fun anchorPrefix(key: LayoutProfileKey, anchorId: String): String =
        "layout_${key.storageKey}_anchor_${anchorId}_"

    private fun readWithPrefix(
        prefs: SharedPreferences,
        p: String,
        def: LayoutTuning
    ): LayoutTuning {
        val lyricsEnabled = prefs.getBoolean("${p}lyricsEnabled", def.lyricsEnabled)
        val titleOffsetY = prefs.getFloat("${p}titleOffsetY", def.titleOffsetY)
        val seekOffsetY = prefs.getFloat("${p}seekOffsetY", def.seekOffsetY)
        val controlsOffsetY = prefs.getFloat("${p}controlsOffsetY", def.controlsOffsetY)

        val defaultOnTitle = if (lyricsEnabled) titleOffsetY else def.lyricsOnTitleOffsetY
        val defaultOnSeek = if (lyricsEnabled) seekOffsetY else def.lyricsOnSeekOffsetY
        val defaultOnCtrl = if (lyricsEnabled) controlsOffsetY else def.lyricsOnControlsOffsetY
        val defaultOffTitle = if (!lyricsEnabled) titleOffsetY else def.lyricsOffTitleOffsetY
        val defaultOffSeek = if (!lyricsEnabled) seekOffsetY else def.lyricsOffSeekOffsetY
        val defaultOffCtrl = if (!lyricsEnabled) controlsOffsetY else def.lyricsOffControlsOffsetY

        return LayoutTuning(
            discScale = prefs.getFloat("${p}discScale", def.discScale),
            discOffsetX = prefs.getFloat("${p}discOffsetX", def.discOffsetX),
            discOffsetY = prefs.getFloat("${p}discOffsetY", def.discOffsetY),
            titleOffsetY = titleOffsetY,
            titleScale = prefs.getFloat("${p}titleScale", def.titleScale),
            marginOffsetX = prefs.getFloat("${p}marginOffsetX", def.marginOffsetX),
            seekOffsetY = seekOffsetY,
            seekWidthScale = prefs.getFloat("${p}seekWidthScale", def.seekWidthScale),
            controlsOffsetY = controlsOffsetY,
            controlsScale = prefs.getFloat("${p}controlsScale", def.controlsScale),
            tonearmEnabled = prefs.getBoolean("${p}tonearmEnabled", def.tonearmEnabled),
            tonearmAngleDeg = prefs.getFloat("${p}tonearmAngleDeg", def.tonearmAngleDeg),
            tonearmScale = prefs.getFloat("${p}tonearmScale", def.tonearmScale),
            zoomAnchor = prefs.getString("${p}zoomAnchor", def.zoomAnchor) ?: def.zoomAnchor,
            lyricsEnabled = lyricsEnabled,
            lyricsAlpha = prefs.getFloat("${p}lyricsAlpha", def.lyricsAlpha).coerceIn(0.05f, 1f),
            lyricsScale = prefs.getFloat("${p}lyricsScale", def.lyricsScale).coerceIn(0.60f, 1.60f),
            lyricsLineGap = prefs.getFloat("${p}lyricsLineGap", def.lyricsLineGap).coerceIn(0f, 36f),
            lyricsWeight = prefs.getInt("${p}lyricsWeight", def.lyricsWeight).coerceIn(300, 900),
            lyricsOffsetX = prefs.getFloat("${p}lyricsOffsetX", def.lyricsOffsetX),
            lyricsOffsetY = prefs.getFloat("${p}lyricsOffsetY", def.lyricsOffsetY),
            lyricsOnTitleOffsetY = prefs.getFloat("${p}lyricsOnTitleOffsetY", defaultOnTitle),
            lyricsOnSeekOffsetY = prefs.getFloat("${p}lyricsOnSeekOffsetY", defaultOnSeek),
            lyricsOnControlsOffsetY = prefs.getFloat("${p}lyricsOnControlsOffsetY", defaultOnCtrl),
            lyricsOffTitleOffsetY = prefs.getFloat("${p}lyricsOffTitleOffsetY", defaultOffTitle),
            lyricsOffSeekOffsetY = prefs.getFloat("${p}lyricsOffSeekOffsetY", defaultOffSeek),
            lyricsOffControlsOffsetY = prefs.getFloat("${p}lyricsOffControlsOffsetY", defaultOffCtrl)
        )
    }

    private fun writeWithPrefix(
        editor: SharedPreferences.Editor,
        p: String,
        tuning: LayoutTuning
    ) {
        val synced = tuning.syncActiveOffsetsToLyricsSlot()
        editor
            .putFloat("${p}discScale", synced.discScale)
            .putFloat("${p}discOffsetX", synced.discOffsetX)
            .putFloat("${p}discOffsetY", synced.discOffsetY)
            .putFloat("${p}titleOffsetY", synced.titleOffsetY)
            .putFloat("${p}titleScale", synced.titleScale)
            .putFloat("${p}marginOffsetX", synced.marginOffsetX)
            .putFloat("${p}seekOffsetY", synced.seekOffsetY)
            .putFloat("${p}seekWidthScale", synced.seekWidthScale)
            .putFloat("${p}controlsOffsetY", synced.controlsOffsetY)
            .putFloat("${p}controlsScale", synced.controlsScale)
            .putBoolean("${p}tonearmEnabled", synced.tonearmEnabled)
            .putFloat("${p}tonearmAngleDeg", synced.tonearmAngleDeg)
            .putFloat("${p}tonearmScale", synced.tonearmScale)
            .putString("${p}zoomAnchor", synced.zoomAnchor)
            .putBoolean("${p}lyricsEnabled", synced.lyricsEnabled)
            .putFloat("${p}lyricsAlpha", synced.lyricsAlpha)
            .putFloat("${p}lyricsScale", synced.lyricsScale)
            .putFloat("${p}lyricsLineGap", synced.lyricsLineGap)
            .putInt("${p}lyricsWeight", synced.lyricsWeight)
            .putFloat("${p}lyricsOffsetX", synced.lyricsOffsetX)
            .putFloat("${p}lyricsOffsetY", synced.lyricsOffsetY)
            .putFloat("${p}lyricsOnTitleOffsetY", synced.lyricsOnTitleOffsetY)
            .putFloat("${p}lyricsOnSeekOffsetY", synced.lyricsOnSeekOffsetY)
            .putFloat("${p}lyricsOnControlsOffsetY", synced.lyricsOnControlsOffsetY)
            .putFloat("${p}lyricsOffTitleOffsetY", synced.lyricsOffTitleOffsetY)
            .putFloat("${p}lyricsOffSeekOffsetY", synced.lyricsOffSeekOffsetY)
            .putFloat("${p}lyricsOffControlsOffsetY", synced.lyricsOffControlsOffsetY)
    }

    fun loadAll(prefs: SharedPreferences): Map<LayoutProfileKey, LayoutTuning> {
        return LayoutProfileKey.entries.associateWith { key -> load(prefs, key) }
    }

    fun load(prefs: SharedPreferences, key: LayoutProfileKey): LayoutTuning {
        val savedAnchorId = prefs.getString("${prefix(key)}zoomAnchor", ZoomAnchor.AUTO.id) ?: ZoomAnchor.AUTO.id
        val def = LayoutTuning.defaultFor(key, ZoomAnchor.fromId(savedAnchorId))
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
        val targetTitleY = if (current.lyricsEnabled) def.lyricsOnTitleOffsetY else def.lyricsOffTitleOffsetY
        val targetSeekY = if (current.lyricsEnabled) def.lyricsOnSeekOffsetY else def.lyricsOffSeekOffsetY
        val targetCtrlY = if (current.lyricsEnabled) def.lyricsOnControlsOffsetY else def.lyricsOffControlsOffsetY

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
                titleOffsetY = targetTitleY,
                titleScale = def.titleScale,
                marginOffsetX = def.marginOffsetX,
                lyricsOnTitleOffsetY = def.lyricsOnTitleOffsetY,
                lyricsOffTitleOffsetY = def.lyricsOffTitleOffsetY
            )
            3 -> if (seekOnly) {
                current.copy(
                    seekOffsetY = targetSeekY,
                    seekWidthScale = def.seekWidthScale,
                    lyricsOnSeekOffsetY = def.lyricsOnSeekOffsetY,
                    lyricsOffSeekOffsetY = def.lyricsOffSeekOffsetY
                )
            } else {
                current.copy(
                    seekOffsetY = targetSeekY,
                    seekWidthScale = def.seekWidthScale,
                    controlsOffsetY = targetCtrlY,
                    controlsScale = def.controlsScale,
                    lyricsOnSeekOffsetY = def.lyricsOnSeekOffsetY,
                    lyricsOnControlsOffsetY = def.lyricsOnControlsOffsetY,
                    lyricsOffSeekOffsetY = def.lyricsOffSeekOffsetY,
                    lyricsOffControlsOffsetY = def.lyricsOffControlsOffsetY
                )
            }
            4 -> current.copy(
                lyricsEnabled = def.lyricsEnabled,
                lyricsAlpha = def.lyricsAlpha,
                lyricsScale = def.lyricsScale,
                lyricsLineGap = def.lyricsLineGap,
                lyricsWeight = def.lyricsWeight,
                lyricsOffsetX = def.lyricsOffsetX,
                lyricsOffsetY = def.lyricsOffsetY,
                titleOffsetY = def.lyricsOffTitleOffsetY,
                seekOffsetY = def.lyricsOffSeekOffsetY,
                controlsOffsetY = def.lyricsOffControlsOffsetY,
                lyricsOnTitleOffsetY = def.lyricsOnTitleOffsetY,
                lyricsOnSeekOffsetY = def.lyricsOnSeekOffsetY,
                lyricsOnControlsOffsetY = def.lyricsOnControlsOffsetY,
                lyricsOffTitleOffsetY = def.lyricsOffTitleOffsetY,
                lyricsOffSeekOffsetY = def.lyricsOffSeekOffsetY,
                lyricsOffControlsOffsetY = def.lyricsOffControlsOffsetY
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
    val deadWaxArc: Boolean = false,
    val deadWaxMode: String = DeadWaxMode.NONE.id,
    val deadWaxCustom: String = "QUIET VINYL"
)

object DiscStyleStorage {
    fun load(prefs: SharedPreferences): DiscStyleConfig = DiscStyleConfig(
        sheenBreath = prefs.getBoolean("disc_sheen_breath", true),
        translucentVinyl = prefs.getBoolean("disc_translucent_vinyl", false),
        deadWaxArc = prefs.getBoolean("disc_deadwax_arc", false),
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
    val discScrubEnabled: Boolean = false,
    val tonearmScrubEnabled: Boolean = true,
    val discScrubSecPerRev: Int = 30,
    val hapticsEnabled: Boolean = true,
    val hapticStrength: Int = 30
)

object GestureStorage {
    fun load(prefs: SharedPreferences): GestureConfig = GestureConfig(
        discScrubEnabled = prefs.getBoolean("gesture_disc_scrub", false),
        tonearmScrubEnabled = prefs.getBoolean("gesture_tonearm_scrub", true),
        discScrubSecPerRev = prefs.getInt("gesture_disc_sec_per_rev", 30).coerceIn(10, 60),
        hapticsEnabled = prefs.getBoolean("gesture_haptics_enabled", true),
        hapticStrength = prefs.getInt("gesture_haptic_strength", 30).coerceIn(10, 100)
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
