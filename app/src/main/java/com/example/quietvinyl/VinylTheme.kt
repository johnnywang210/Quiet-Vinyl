package com.example.quietvinyl

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

val OledBlack = Color(0xFF000000)

data class VinylThemeColors(
    val accent: Color,        // 主強調色：進度條、圖示、唱片外框與溝槽
    val soft: Color,          // 主標文字與播放圖示色
    val muted: Color,         // 歌手副標色
    val surface: Color,       // 控制列膠囊底色
    val playPill: Color,      // 播放鍵膠囊底色
    val trackBg: Color,       // 進度條底軌色
    val discLight: Color,     // 唱片漸層亮環
    val discMid: Color,       // 唱片漸層中環
    val discDark: Color       // 唱片漸層暗環
)

data class VinylThemePreset(
    val id: String,
    val label: String,
    val swatchColor: Color,
    val isDynamic: Boolean = false,
    val colors: VinylThemeColors
)

val OceanThemeColors = VinylThemeColors(
    accent = Color(0xFFA8C7FA),
    soft = Color(0xFFD3E3FD),
    muted = Color(0xFF7B93B2),
    surface = Color(0xFF0D1B2A),
    playPill = Color(0xFF1A3656),
    trackBg = Color(0xFF132233),
    discLight = Color(0xFF132438),
    discMid = Color(0xFF101F30),
    discDark = Color(0xFF070C14)
)

val MonoWhiteThemeColors = VinylThemeColors(
    accent = Color(0xFFE6E8EC),
    soft = Color(0xFFFFFFFF),
    muted = Color(0xFF9AA0A6),
    surface = Color(0xFF181A1D),
    playPill = Color(0xFF2E3238),
    trackBg = Color(0xFF22252A),
    discLight = Color(0xFF282B30),
    discMid = Color(0xFF1B1D21),
    discDark = Color(0xFF0B0C0E)
)

val ThemePresets = listOf(
    VinylThemePreset(
        id = "ocean",
        label = "深海藍",
        swatchColor = Color(0xFF6EA8FE),
        colors = OceanThemeColors
    ),
    VinylThemePreset(
        id = "mono",
        label = "純白銀",
        swatchColor = Color(0xFFE8EAED),
        colors = MonoWhiteThemeColors
    ),
    VinylThemePreset(
        id = "gold",
        label = "香檳金",
        swatchColor = Color(0xFFE8C48B),
        colors = VinylThemeColors(
            accent = Color(0xFFF3D5A5),
            soft = Color(0xFFFFEBD0),
            muted = Color(0xFFB39B76),
            surface = Color(0xFF221A10),
            playPill = Color(0xFF42311A),
            trackBg = Color(0xFF2C2215),
            discLight = Color(0xFF332615),
            discMid = Color(0xFF251B0F),
            discDark = Color(0xFF100B06)
        )
    ),
    VinylThemePreset(
        id = "mint",
        label = "鼠尾草綠",
        swatchColor = Color(0xFF8FD6B5),
        colors = VinylThemeColors(
            accent = Color(0xFFA7E3C6),
            soft = Color(0xFFD6F5E5),
            muted = Color(0xFF7AA38F),
            surface = Color(0xFF0E2019),
            playPill = Color(0xFF1B3D30),
            trackBg = Color(0xFF142B22),
            discLight = Color(0xFF183328),
            discMid = Color(0xFF11261E),
            discDark = Color(0xFF07110D)
        )
    ),
    VinylThemePreset(
        id = "lavender",
        label = "霧薰衣草",
        swatchColor = Color(0xFFC5A8FA),
        colors = VinylThemeColors(
            accent = Color(0xFFD4BDFD),
            soft = Color(0xFFECE0FF),
            muted = Color(0xFF9683B5),
            surface = Color(0xFF1B1429),
            playPill = Color(0xFF342450),
            trackBg = Color(0xFF241B36),
            discLight = Color(0xFF2C2042),
            discMid = Color(0xFF201730),
            discDark = Color(0xFF0C0814)
        )
    ),
    VinylThemePreset(
        id = "rose",
        label = "柔霧玫瑰",
        swatchColor = Color(0xFFF4A4B8),
        colors = VinylThemeColors(
            accent = Color(0xFFF8BBD0),
            soft = Color(0xFFFCE4EC),
            muted = Color(0xFFB58090),
            surface = Color(0xFF26131A),
            playPill = Color(0xFF4A2230),
            trackBg = Color(0xFF331922),
            discLight = Color(0xFF3B1D27),
            discMid = Color(0xFF2B141C),
            discDark = Color(0xFF12080B)
        )
    ),
    VinylThemePreset(
        id = "crimson",
        label = "復古緋紅",
        swatchColor = Color(0xFFE57373),
        colors = VinylThemeColors(
            accent = Color(0xFFF29B9B),
            soft = Color(0xFFFFD6D6),
            muted = Color(0xFFB07272),
            surface = Color(0xFF261010),
            playPill = Color(0xFF4D1D1D),
            trackBg = Color(0xFF331515),
            discLight = Color(0xFF3D1717),
            discMid = Color(0xFF2B1010),
            discDark = Color(0xFF120606)
        )
    ),
    VinylThemePreset(
        id = "dynamic",
        label = "專輯取色",
        swatchColor = Color(0xFFA8C7FA),
        isDynamic = true,
        colors = OceanThemeColors
    )
)

private fun hsvColor(hue: Float, sat: Float, value: Float): Color {
    return Color(AndroidColor.HSVToColor(floatArrayOf(hue, sat.coerceIn(0f, 1f), value.coerceIn(0f, 1f))))
}

/**
 * 36 區色相直方圖主色提取：
 * - 統計整張封面的主要鮮明色系，避免被單顆雜訊像素帶偏色相
 * - 保留更高的鮮豔度與對比度，讓唱片與毛玻璃顯色飽和立體
 */
fun extractDynamicTheme(bitmap: Bitmap?): VinylThemeColors {
    if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
        return OceanThemeColors
    }

    val hsv = FloatArray(3)
    val binCount = 36
    val binWeight = FloatArray(binCount)
    val binSin = FloatArray(binCount)
    val binCos = FloatArray(binCount)
    val binSat = FloatArray(binCount)

    val stepX = (bitmap.width / 24).coerceAtLeast(1)
    val stepY = (bitmap.height / 24).coerceAtLeast(1)
    var totalChromaticWeight = 0f

    for (x in stepX / 2 until bitmap.width step stepX) {
        for (y in stepY / 2 until bitmap.height step stepY) {
            val pixel = bitmap.getPixel(x, y)
            AndroidColor.colorToHSV(pixel, hsv)
            val h = hsv[0]
            val s = hsv[1]
            val v = hsv[2]

            if (v > 0.14f && s > 0.14f) {
                val weight = (s * s) * (0.35f + 0.65f * v)
                val bin = ((h / 10f).toInt() % binCount + binCount) % binCount
                val rad = h * (PI / 180.0)
                binWeight[bin] += weight
                binSin[bin] += (sin(rad) * weight).toFloat()
                binCos[bin] += (cos(rad) * weight).toFloat()
                binSat[bin] += s * weight
                totalChromaticWeight += weight
            }
        }
    }

    if (totalChromaticWeight < 0.6f) return MonoWhiteThemeColors

    // 合併相鄰 3 區（30° 範圍）找出最具代表性的主色聚落
    var bestBin = 0
    var bestClusterWeight = -1f
    for (i in 0 until binCount) {
        val prev = (i + binCount - 1) % binCount
        val next = (i + 1) % binCount
        val w = binWeight[prev] + binWeight[i] + binWeight[next]
        if (w > bestClusterWeight) {
            bestClusterWeight = w
            bestBin = i
        }
    }

    val prevBin = (bestBin + binCount - 1) % binCount
    val nextBin = (bestBin + 1) % binCount
    val clusterSin = binSin[prevBin] + binSin[bestBin] + binSin[nextBin]
    val clusterCos = binCos[prevBin] + binCos[bestBin] + binCos[nextBin]
    val clusterSat = (binSat[prevBin] + binSat[bestBin] + binSat[nextBin]) /
            bestClusterWeight.coerceAtLeast(0.001f)

    val rawDeg = (atan2(clusterSin.toDouble(), clusterCos.toDouble()) * 180.0 / PI).toFloat()
    val bestHue = (rawDeg + 360f) % 360f
    val vividSat = (clusterSat * 1.18f).coerceIn(0.48f, 0.86f)

    return VinylThemeColors(
        accent = hsvColor(bestHue, vividSat.coerceIn(0.52f, 0.78f), 0.98f),
        soft = hsvColor(bestHue, (vividSat * 0.28f).coerceIn(0.14f, 0.26f), 1.00f),
        muted = hsvColor(bestHue, (vividSat * 0.48f).coerceIn(0.28f, 0.48f), 0.80f),
        surface = hsvColor(bestHue, (vividSat * 0.88f).coerceIn(0.50f, 0.78f), 0.21f),
        playPill = hsvColor(bestHue, (vividSat * 0.94f).coerceIn(0.56f, 0.84f), 0.40f),
        trackBg = hsvColor(bestHue, (vividSat * 0.82f).coerceIn(0.46f, 0.74f), 0.26f),
        discLight = hsvColor(bestHue, (vividSat * 0.86f).coerceIn(0.48f, 0.76f), 0.30f),
        discMid = hsvColor(bestHue, (vividSat * 0.86f).coerceIn(0.48f, 0.76f), 0.20f),
        discDark = hsvColor(bestHue, (vividSat * 0.86f).coerceIn(0.48f, 0.76f), 0.09f)
    )
}

@Composable
fun rememberAnimatedTheme(target: VinylThemeColors): VinylThemeColors {
    val spec = tween<Color>(durationMillis = 480)
    val accent by animateColorAsState(target.accent, spec, label = "tAccent")
    val soft by animateColorAsState(target.soft, spec, label = "tSoft")
    val muted by animateColorAsState(target.muted, spec, label = "tMuted")
    val surface by animateColorAsState(target.surface, spec, label = "tSurface")
    val playPill by animateColorAsState(target.playPill, spec, label = "tPlayPill")
    val trackBg by animateColorAsState(target.trackBg, spec, label = "tTrackBg")
    val discLight by animateColorAsState(target.discLight, spec, label = "tDiscLight")
    val discMid by animateColorAsState(target.discMid, spec, label = "tDiscMid")
    val discDark by animateColorAsState(target.discDark, spec, label = "tDiscDark")
    return VinylThemeColors(accent, soft, muted, surface, playPill, trackBg, discLight, discMid, discDark)
}