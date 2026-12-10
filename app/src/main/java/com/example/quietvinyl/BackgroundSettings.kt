package com.example.quietvinyl

import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * 毛玻璃背景設定（全域記憶，所有專輯共用這組裁切與霧化比例）
 */
data class BackgroundConfig(
    val enabled: Boolean = false,        // false = 純黑 OLED，true = 專輯背景
    val blurDp: Float = 58f,             // 模糊程度 (0 = 完全清晰 ~ 100 = 極致霧化)
    val darkness: Float = 0.65f,         // 暗度遮罩濃度 (0.00 = 全亮無遮罩 ~ 0.95 = 極暗)
    val zoom: Float = 1.12f,             // 背景封面縮放倍率 (1.0x ~ 2.6x)
    val panX: Float = 0f,                // 水平取景位置 (-1f 最左 ~ 0f 置中 ~ +1f 最右)
    val panY: Float = 0f                 // 垂直取景位置 (-1f 最上 ~ 0f 置中 ~ +1f 最下)
)

object BackgroundStorage {

    fun load(prefs: SharedPreferences): BackgroundConfig = BackgroundConfig(
        enabled = prefs.getBoolean("bg_enabled", false),
        blurDp = prefs.getFloat("bg_blur", 58f).coerceIn(0f, 100f),
        darkness = prefs.getFloat("bg_darkness", 0.65f).coerceIn(0f, 0.95f),
        zoom = prefs.getFloat("bg_zoom", 1.12f).coerceIn(1f, 2.6f),
        panX = prefs.getFloat("bg_panX", 0f).coerceIn(-1f, 1f),
        panY = prefs.getFloat("bg_panY", 0f).coerceIn(-1f, 1f)
    )

    fun save(prefs: SharedPreferences, config: BackgroundConfig) {
        prefs.edit()
            .putBoolean("bg_enabled", config.enabled)
            .putFloat("bg_blur", config.blurDp)
            .putFloat("bg_darkness", config.darkness)
            .putFloat("bg_zoom", config.zoom)
            .putFloat("bg_panX", config.panX)
            .putFloat("bg_panY", config.panY)
            .apply()
    }

    fun reset(prefs: SharedPreferences): BackgroundConfig {
        val defaultConfig = BackgroundConfig(enabled = true)
        save(prefs, defaultConfig)
        return defaultConfig
    }
}

/**
 * 分段式平滑高斯霧化快取引擎：
 * - blurStep = 0：直接回傳清晰原圖，零壓縮
 * - blurStep = 1..8：220px 精細輕霧化，確保從清晰到微模糊過渡滑順
 * - blurStep = 9..50：108px 大半徑深霧化，維持 120Hz 流暢與零破圖
 */
private object BlurredArtCache {

    private val cache = object : LruCache<String, ImageBitmap>(20) {}

    fun getOrCreate(source: ImageBitmap, blurStep: Int): ImageBitmap? {
        if (blurStep <= 0) return source

        val key = "${System.identityHashCode(source)}_${source.width}x${source.height}_s$blurStep"
        cache.get(key)?.let { return it }

        val srcBmp = try {
            source.asAndroidBitmap()
        } catch (_: Exception) {
            return null
        }
        if (srcBmp.isRecycled || srcBmp.width <= 0 || srcBmp.height <= 0) return null

        val maxSide: Int
        val r: Int
        if (blurStep <= 8) {
            maxSide = 220
            r = blurStep.coerceIn(1, 8)
        } else {
            maxSide = 108
            r = (((blurStep - 8) / 42f) * 20f + 4f).roundToInt().coerceIn(4, 24)
        }

        val scale = (maxSide.toFloat() / maxOf(srcBmp.width, srcBmp.height).toFloat()).coerceAtMost(1f)
        val w = (srcBmp.width * scale).roundToInt().coerceIn(8, maxSide)
        val h = (srcBmp.height * scale).roundToInt().coerceIn(8, maxSide)

        val small = Bitmap.createScaledBitmap(srcBmp, w, h, true)
        val work = if (small.config != Bitmap.Config.ARGB_8888 || !small.isMutable) {
            small.copy(Bitmap.Config.ARGB_8888, true) ?: return null
        } else {
            small
        }

        val pixels = IntArray(w * h)
        val scratch = IntArray(w * h)
        work.getPixels(pixels, 0, w, 0, 0, w, h)

        repeat(3) {
            boxBlurHorizontal(pixels, scratch, w, h, r)
            boxBlurVertical(scratch, pixels, w, h, r)
        }

        work.setPixels(pixels, 0, w, 0, 0, w, h)
        val result = work.asImageBitmap()
        cache.put(key, result)
        return result
    }

    private fun boxBlurHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val div = radius * 2 + 1
        for (y in 0 until h) {
            val rowOffset = y * w
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -radius..radius) {
                val px = src[rowOffset + i.coerceIn(0, w - 1)]
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (x in 0 until w) {
                dst[rowOffset + x] = (0xFF shl 24) or
                        ((rSum / div) shl 16) or
                        ((gSum / div) shl 8) or
                        (bSum / div)
                val nextX = (x + radius + 1).coerceIn(0, w - 1)
                val prevX = (x - radius).coerceIn(0, w - 1)
                val addPx = src[rowOffset + nextX]
                val subPx = src[rowOffset + prevX]
                rSum += ((addPx shr 16) and 0xFF) - ((subPx shr 16) and 0xFF)
                gSum += ((addPx shr 8) and 0xFF) - ((subPx shr 8) and 0xFF)
                bSum += (addPx and 0xFF) - (subPx and 0xFF)
            }
        }
    }

    private fun boxBlurVertical(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val div = radius * 2 + 1
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -radius..radius) {
                val px = src[i.coerceIn(0, h - 1) * w + x]
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or
                        ((rSum / div) shl 16) or
                        ((gSum / div) shl 8) or
                        (bSum / div)
                val nextY = (y + radius + 1).coerceIn(0, h - 1)
                val prevY = (y - radius).coerceIn(0, h - 1)
                val addPx = src[nextY * w + x]
                val subPx = src[prevY * w + x]
                rSum += ((addPx shr 16) and 0xFF) - ((subPx shr 16) and 0xFF)
                gSum += ((addPx shr 8) and 0xFF) - ((subPx shr 8) and 0xFF)
                bSum += (addPx and 0xFF) - (subPx and 0xFF)
            }
        }
    }
}

/**
 * 全螢幕專輯背景層（0 模糊清晰原圖 ~ 100 極致毛玻璃，支援 0% ~ 95% 暗度調整）
 */
@Composable
fun FrostedAlbumBackground(
    albumArt: ImageBitmap?,
    config: BackgroundConfig,
    theme: VinylThemeColors,
    idleDimFactor: Float,
    modifier: Modifier = Modifier
) {
    var stableSourceArt by remember { mutableStateOf<ImageBitmap?>(null) }
    if (albumArt != null) {
        stableSourceArt = albumArt
    }

    var prevBlurred by remember { mutableStateOf<ImageBitmap?>(null) }
    var currBlurred by remember { mutableStateOf<ImageBitmap?>(null) }
    var currSourceArt by remember { mutableStateOf<ImageBitmap?>(null) }
    val crossfade = remember { Animatable(1f) }

    val blurStep = if (config.blurDp < 1f) 0 else (config.blurDp / 2f).roundToInt().coerceIn(1, 50)

    LaunchedEffect(config.enabled, stableSourceArt, blurStep) {
        if (!config.enabled) return@LaunchedEffect
        val src = stableSourceArt ?: return@LaunchedEffect

        val generated = withContext(Dispatchers.Default) {
            BlurredArtCache.getOrCreate(src, blurStep)
        } ?: return@LaunchedEffect

        if (currBlurred == null || currSourceArt === src) {
            currBlurred = generated
            currSourceArt = src
            prevBlurred = null
            crossfade.snapTo(1f)
        } else {
            prevBlurred = currBlurred
            currBlurred = generated
            currSourceArt = src
            crossfade.snapTo(0f)
            crossfade.animateTo(1f, animationSpec = tween(durationMillis = 680))
            prevBlurred = null
        }
    }

    val targetAlpha = if (config.enabled && currBlurred != null) {
        idleDimFactor.coerceIn(0f, 1f)
    } else {
        0f
    }
    val masterAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 480),
        label = "frostedBgAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack)
    ) {
        if (masterAlpha > 0.01f) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
            ) {
                val t = crossfade.value.coerceIn(0f, 1f)
                val prev = prevBlurred
                val curr = currBlurred

                if (prev != null && t < 0.999f) {
                    drawAspectFillPanned(prev, config, alpha = masterAlpha)
                }
                if (curr != null) {
                    val currAlpha = if (prev != null) masterAlpha * t else masterAlpha
                    if (currAlpha > 0.005f) {
                        drawAspectFillPanned(curr, config, alpha = currAlpha)
                    }
                }

                // 主題染色暗度層（0% 時完全不疊加遮罩，完整呈現原圖亮度）
                val d = config.darkness.coerceIn(0f, 0.95f)
                if (d > 0.004f) {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to theme.discDark.copy(alpha = (d * 1.06f).coerceIn(0f, 0.96f) * masterAlpha),
                                0.46f to theme.surface.copy(alpha = (d * 0.85f).coerceIn(0f, 0.92f) * masterAlpha),
                                1.0f to OledBlack.copy(alpha = (d * 1.12f).coerceIn(0f, 0.98f) * masterAlpha)
                            )
                        )
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawAspectFillPanned(
    bitmap: ImageBitmap,
    config: BackgroundConfig,
    alpha: Float
) {
    if (bitmap.width <= 0 || bitmap.height <= 0) return

    val screenW = size.width
    val screenH = size.height
    val baseScale = maxOf(
        screenW / bitmap.width.toFloat(),
        screenH / bitmap.height.toFloat()
    )
    val zoom = config.zoom.coerceIn(1f, 2.6f)
    val finalW = bitmap.width * baseScale * zoom
    val finalH = bitmap.height * baseScale * zoom

    val overflowX = (finalW - screenW).coerceAtLeast(0f)
    val overflowY = (finalH - screenH).coerceAtLeast(0f)

    val normPanX = (config.panX.coerceIn(-1f, 1f) + 1f) / 2f
    val normPanY = (config.panY.coerceIn(-1f, 1f) + 1f) / 2f

    val dstLeft = -(overflowX * normPanX).roundToInt()
    val dstTop = -(overflowY * normPanY).roundToInt()

    drawImage(
        image = bitmap,
        dstOffset = IntOffset(dstLeft, dstTop),
        dstSize = IntSize(finalW.roundToInt().coerceAtLeast(1), finalH.roundToInt().coerceAtLeast(1)),
        alpha = alpha.coerceIn(0f, 1f),
        filterQuality = FilterQuality.High
    )
}