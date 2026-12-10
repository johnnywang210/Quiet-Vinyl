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
    val zoomAnchor: String = ZoomAnchor.AUTO.id
) {
    companion object {
        fun defaultTonearmAngleFor(key: LayoutProfileKey, anchor: ZoomAnchor = ZoomAnchor.AUTO): Float {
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

        fun defaultFor(key: LayoutProfileKey, anchor: ZoomAnchor = ZoomAnchor.AUTO): LayoutTuning =
            LayoutTuning(
                tonearmAngleDeg = defaultTonearmAngleFor(key, anchor),
                zoomAnchor = anchor.id
            )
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
        zoomAnchor = prefs.getString("${p}zoomAnchor", def.zoomAnchor) ?: def.zoomAnchor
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
    }

    fun loadAll(prefs: SharedPreferences): Map<LayoutProfileKey, LayoutTuning> {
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
        category: Int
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
            else -> current.copy(
                seekOffsetY = def.seekOffsetY,
                seekWidthScale = def.seekWidthScale,
                controlsOffsetY = def.controlsOffsetY,
                controlsScale = def.controlsScale
            )
        }
        save(prefs, key, updated)
        return updated
    }
}