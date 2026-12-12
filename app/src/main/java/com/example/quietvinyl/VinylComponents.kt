package com.example.quietvinyl

import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import android.graphics.Typeface
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import android.os.SystemClock
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import kotlinx.coroutines.delay
import androidx.compose.ui.window.Dialog

internal val GentleEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * 零裁切全尺寸放置容器：無論唱片放大超出螢幕多少，始終完整渲染 360° 圓盤
 */
@Composable
fun UnclippedDiscLayer(
    centerX: Float,
    centerY: Float,
    discSizePx: Int,
    content: @Composable () -> Unit
) {
    Layout(
        content = content,
        modifier = Modifier.fillMaxSize()
    ) { measurables, constraints ->
        val childConstraints = Constraints.fixed(discSizePx, discSizePx)
        val placeables = measurables.map { it.measure(childConstraints) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val left = (centerX - discSizePx / 2f).roundToInt()
            val top = (centerY - discSizePx / 2f).roundToInt()
            placeables.forEach { it.place(left, top) }
        }
    }
}

private fun formatTrackDurationForWax(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) + 500L) / 1000L
    if (totalSec <= 0L) return "00:00"
    val m = totalSec / 60L
    val s = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d", m, s)
}

private fun resolveDeadWaxText(style: DiscStyleConfig, durationMs: Long): String =
    when (DeadWaxMode.fromId(style.deadWaxMode)) {
        DeadWaxMode.SPEC -> "33⅓ RPM · STEREO"
        DeadWaxMode.DURATION -> "${formatTrackDurationForWax(durationMs)} · LP"
        DeadWaxMode.CUSTOM -> style.deadWaxCustom.trim().take(28)
        DeadWaxMode.NONE -> ""
    }

/**
 * 單一 Canvas 實體感黑膠唱片（支援對角光效微幅呼吸、空白蠟區收尾弧線與圓弧刻字）
 */
@Composable
fun VinylDiscVisual(
    albumArt: ImageBitmap?,
    discSize: Dp,
    rotationProvider: () -> Float,
    theme: VinylThemeColors,
    alpha: Float = 1f,
    scale: Float = 1f,
    showSoftShadow: Boolean = false,
    onLongPress: (() -> Unit)? = null,
    discStyle: DiscStyleConfig = DiscStyleConfig(),
    durationMs: Long = 1L
) {
    val latestLongPress by rememberUpdatedState(onLongPress)
    val artClipPath = remember { Path() }
    val dimFactor = alpha.coerceIn(0f, 1f)

    val discShadowPaint = remember {
        AndroidPaint().apply {
            isAntiAlias = true
            style = AndroidPaint.Style.FILL
        }
    }
    val waxTextPaint = remember {
        AndroidPaint().apply {
            isAntiAlias = true
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = AndroidPaint.Align.CENTER
        }
    }
    val shadowCache = remember {
        object {
            var lastBlurPx = -1f
            var filter: BlurMaskFilter? = null
        }
    }

    val gestureModifier = if (onLongPress != null) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(onLongPress = { latestLongPress?.invoke() })
        }
    } else {
        Modifier
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                clip = false
            }
            .then(gestureModifier)
    ) {
        val diameter = size.minDimension
        val radius = diameter / 2f
        if (radius <= 0f) return@Canvas

        val center = Offset(size.width / 2f, size.height / 2f)
        val rotDeg = rotationProvider()
        val rotRad = rotDeg * (PI.toFloat() / 180f)

        val isTranslucent = discStyle.translucentVinyl

        // 1. 原生高斯模糊柔影（半透明彩膠時改用較通透陰影，避免背後發灰）
        if (showSoftShadow) {
            val blurPx = (diameter * 0.085f).coerceIn(14.dp.toPx(), 42.dp.toPx())
            if (abs(blurPx - shadowCache.lastBlurPx) > 0.5f) {
                shadowCache.lastBlurPx = blurPx
                shadowCache.filter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            }
            val offsetY = (diameter * 0.025f).coerceIn(4.dp.toPx(), 11.dp.toPx())
            discShadowPaint.color = OledBlack.copy(alpha = (if (isTranslucent) 0.28f else 0.42f) * dimFactor).toArgb()
            discShadowPaint.maskFilter = shadowCache.filter
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawCircle(
                    center.x,
                    center.y + offsetY,
                    radius * 0.985f,
                    discShadowPaint
                )
            }
        }

        // 2. 黑膠底盤漸層（支援半透明彩膠質感，讓後方專輯毛玻璃色光微透溝槽）
        val discStops = if (isTranslucent) {
            val tintCore = lerp(theme.discLight, theme.accent, 0.28f)
            val tintMid = lerp(theme.discMid, theme.accent, 0.18f)
            arrayOf(
                0.00f to theme.discDark.copy(alpha = 0.82f),
                0.54f to tintMid.copy(alpha = 0.68f),
                0.74f to tintCore.copy(alpha = 0.56f),
                0.90f to tintMid.copy(alpha = 0.68f),
                1.00f to theme.discDark.copy(alpha = 0.80f)
            )
        } else {
            arrayOf(
                0.00f to theme.discDark,
                0.56f to theme.discMid,
                0.74f to theme.discLight,
                0.88f to theme.discMid,
                1.00f to theme.discDark
            )
        }
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = discStops,
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )

        // 3. 對角反光（支援隨旋轉／手搓產生微幅呼吸折射）
        val useBreath = discStyle.sheenBreath
        val breathDeg = if (useBreath) {
            (sin(rotRad) * 0.068f + sin(rotRad * 2f + 0.7f) * 0.024f) * (180f / PI.toFloat())
        } else {
            0f
        }
        val breathGain = (if (useBreath) (1f + 0.14f * cos(rotRad)) else 1f) * (if (isTranslucent) 1.28f else 1f)
        rotate(degrees = breathDeg, pivot = center) {
            drawCircle(
                brush = Brush.sweepGradient(
                    colorStops = arrayOf(
                        0.00f to Color.Transparent,
                        0.10f to theme.accent.copy(alpha = (0.16f * breathGain).coerceIn(0f, 1f)),
                        0.20f to Color.Transparent,
                        0.50f to Color.Transparent,
                        0.60f to theme.accent.copy(alpha = (0.14f * breathGain).coerceIn(0f, 1f)),
                        0.70f to Color.Transparent,
                        1.00f to Color.Transparent
                    ),
                    center = center
                ),
                radius = radius,
                center = center
            )
        }

        // 4. 外框高光與細緻溝槽紋理（彩膠模式強化邊緣雙層折射環）
        drawCircle(
            color = theme.accent.copy(alpha = if (isTranslucent) 0.44f else 0.30f),
            radius = (radius - 0.6.dp.toPx()).coerceAtLeast(1f),
            center = center,
            style = Stroke(width = (if (isTranslucent) 1.5f else 1.2f).dp.toPx())
        )
        if (isTranslucent) {
            drawCircle(
                color = theme.soft.copy(alpha = 0.16f),
                radius = (radius - 2.4.dp.toPx()).coerceAtLeast(1f),
                center = center,
                style = Stroke(width = 0.8.dp.toPx())
            )
        }

        listOf(0.93f, 0.87f, 0.81f, 0.75f, 0.69f, 0.63f).forEach { factor ->
            drawCircle(
                color = theme.accent.copy(alpha = if (isTranslucent) 0.16f else 0.11f),
                radius = radius * factor,
                center = center,
                style = Stroke(width = 1.4f)
            )
        }

        val artRadius = radius * 0.53f

        // 5. 紙標外緣過渡光環
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.84f to theme.discLight.copy(alpha = 0.52f),
                    0.92f to theme.accent.copy(alpha = 0.16f),
                    1.00f to Color.Transparent
                ),
                center = center,
                radius = artRadius * 1.18f
            ),
            radius = artRadius * 1.18f,
            center = center
        )

        // 6. 隨唱盤旋轉的空白蠟區細節（收尾弧線／刻字）與中央專輯封面
        rotate(degrees = rotDeg, pivot = center) {
            if (discStyle.deadWaxArc) {
                val arcR = radius * 0.576f
                drawArc(
                    color = theme.accent.copy(alpha = 0.145f),
                    startAngle = -24f,
                    sweepAngle = 123f,
                    useCenter = false,
                    topLeft = Offset(
                        x = center.x + radius * 0.008f - arcR,
                        y = center.y - arcR
                    ),
                    size = Size(arcR * 2f, arcR * 2f),
                    style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            val deadWaxText = resolveDeadWaxText(discStyle, durationMs)
            if (deadWaxText.isNotEmpty() && radius >= 54.dp.toPx()) {
                val fontPx = (radius * 0.044f).coerceIn(6.5.dp.toPx(), 11.5.dp.toPx())
                waxTextPaint.textSize = fontPx
                waxTextPaint.color = theme.accent.copy(alpha = 0.22f).toArgb()
                val letterSpace = fontPx * 0.24f
                val textArcR = radius * 0.582f
                val chars = deadWaxText.map { it.toString() }
                val widths = FloatArray(chars.size) { idx -> waxTextPaint.measureText(chars[idx]) }
                val totalLen = widths.sum() + letterSpace * (chars.size - 1).coerceAtLeast(0)
                val maxArcAngle = (PI * 0.78).toFloat()
                val totalAngle = minOf(maxArcAngle, totalLen / textArcR.coerceAtLeast(1f))
                val scaleFactor = if (totalLen > 0f) (totalAngle * textArcR) / totalLen else 1f
                val fm = waxTextPaint.fontMetrics
                val baselineOffset = (fm.ascent + fm.descent) / 2f

                drawIntoCanvas { canvas ->
                    val nc = canvas.nativeCanvas
                    var theta = (-PI / 2.0).toFloat() - totalAngle / 2f
                    for (i in chars.indices) {
                        val w = widths[i] * scaleFactor
                        val cTheta = theta + (w / 2f) / textArcR
                        nc.save()
                        nc.translate(
                            center.x + cos(cTheta) * textArcR,
                            center.y + sin(cTheta) * textArcR
                        )
                        nc.rotate((cTheta + (PI / 2.0).toFloat()) * (180f / PI.toFloat()))
                        nc.drawText(chars[i], 0f, -baselineOffset, waxTextPaint)
                        nc.restore()
                        theta += (w + letterSpace * scaleFactor) / textArcR
                    }
                }
            }

            if (albumArt != null && albumArt.width > 0 && albumArt.height > 0) {
                artClipPath.reset()
                artClipPath.addOval(
                    Rect(
                        left = center.x - artRadius,
                        top = center.y - artRadius,
                        right = center.x + artRadius,
                        bottom = center.y + artRadius
                    )
                )

                val srcSide = minOf(albumArt.width, albumArt.height)
                val srcOffset = IntOffset(
                    x = (albumArt.width - srcSide) / 2,
                    y = (albumArt.height - srcSide) / 2
                )
                val dstSide = (artRadius * 2f).roundToInt().coerceAtLeast(1)
                val dstOffset = IntOffset(
                    x = (center.x - artRadius).roundToInt(),
                    y = (center.y - artRadius).roundToInt()
                )

                clipPath(artClipPath) {
                    drawImage(
                        image = albumArt,
                        srcOffset = srcOffset,
                        srcSize = IntSize(srcSide, srcSide),
                        dstOffset = dstOffset,
                        dstSize = IntSize(dstSide, dstSide),
                        alpha = 1f,
                        filterQuality = FilterQuality.High
                    )
                }

                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.82f to Color.Transparent,
                            1.00f to theme.discDark.copy(alpha = 0.24f)
                        ),
                        center = center,
                        radius = artRadius
                    ),
                    radius = artRadius,
                    center = center
                )
                drawCircle(
                    color = theme.discDark,
                    radius = artRadius,
                    center = center,
                    style = Stroke(width = 1.4.dp.toPx())
                )
                drawCircle(
                    color = theme.accent.copy(alpha = 0.22f),
                    radius = artRadius + 0.9.dp.toPx(),
                    center = center,
                    style = Stroke(width = 0.8.dp.toPx())
                )
            } else {
                drawCircle(
                    color = theme.surface,
                    radius = radius * 0.51f,
                    center = center
                )
            }
        }

        // 7. 中心軸孔
        val spindleRadius = (discSize * 0.028f).coerceIn(5.5.dp, 13.dp).toPx()
        drawCircle(
            color = OledBlack,
            radius = spindleRadius,
            center = center
        )
        drawCircle(
            color = theme.accent.copy(alpha = 0.38f),
            radius = spindleRadius,
            center = center,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

// =========================================================================
// 共用 Material 3 Expressive 面板右上角純圖示鍵（箭頭＋勾選，零中文）與形變圖示分頁列
// =========================================================================

@Composable
internal fun PanelHeaderIconButtons(
    dockAtTop: Boolean,
    theme: VinylThemeColors,
    onToggleDock: () -> Unit,
    onClose: () -> Unit,
    onReset: (() -> Unit)? = null,
    isHorizontalDock: Boolean = false
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (isHorizontalDock) {
            if (dockAtTop) 90f else -90f
        } else {
            if (dockAtTop) 180f else 0f
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "dockArrowRot"
    )
    val dockInteraction = remember { MutableInteractionSource() }
    val dockPressed by dockInteraction.collectIsPressedAsState()
    val dockScale by animateFloatAsState(
        targetValue = if (dockPressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "dockPressScale"
    )

    val closeInteraction = remember { MutableInteractionSource() }
    val closePressed by closeInteraction.collectIsPressedAsState()
    val closeScale by animateFloatAsState(
        targetValue = if (closePressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "closePressScale"
    )

    val dockIconColor = lerp(theme.muted, theme.soft, 0.80f)

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (onReset != null) {
            val resetInteraction = remember { MutableInteractionSource() }
            val resetPressed by resetInteraction.collectIsPressedAsState()
            val resetScale by animateFloatAsState(
                targetValue = if (resetPressed) 0.88f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                label = "resetPressScale"
            )
            Box(
                modifier = Modifier
                    .size(width = 34.dp, height = 30.dp)
                    .scale(resetScale)
                    .clip(CircleShape)
                    .background(theme.trackBg)
                    .clickable(
                        interactionSource = resetInteraction,
                        indication = null,
                        onClick = onReset
                    ),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.size(16.dp)) {
                    val sw = 1.8.dp.toPx()
                    val cx = size.width / 2f
                    val cy = size.height * 0.54f
                    val r = size.minDimension * 0.35f
                    drawArc(
                        color = dockIconColor,
                        startAngle = -85f,
                        sweepAngle = 265f,
                        useCenter = false,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = sw, cap = StrokeCap.Round)
                    )
                    // 俐落逆時針箭頭（精準對齊 12 點鐘弧線起點，向左指）
                    val ax = cx - 0.4.dp.toPx()
                    val ay = cy - r
                    val wing = 2.5.dp.toPx()
                    val p = Path().apply {
                        moveTo(ax + wing, ay - wing)
                        lineTo(ax, ay)
                        lineTo(ax + wing, ay + wing)
                    }
                    drawPath(p, dockIconColor, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
        }
        Box(
            modifier = Modifier
                .size(width = 34.dp, height = 30.dp)
                .scale(dockScale)
                .clip(CircleShape)
                .background(theme.trackBg)
                .clickable(
                    interactionSource = dockInteraction,
                    indication = null,
                    onClick = onToggleDock
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(16.dp)
                    .graphicsLayer { rotationZ = arrowRotation }
            ) {
                val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val cx = size.width * 0.50f
                val topY = size.height * 0.24f
                val botY = size.height * 0.76f
                drawLine(dockIconColor, Offset(cx, topY), Offset(cx, botY), strokeWidth = stroke.width, cap = StrokeCap.Round)
                val p = Path().apply {
                    moveTo(size.width * 0.26f, size.height * 0.48f)
                    lineTo(cx, topY)
                    lineTo(size.width * 0.74f, size.height * 0.48f)
                }
                drawPath(p, color = dockIconColor, style = stroke)
            }
        }

        Box(
            modifier = Modifier
                .size(width = 38.dp, height = 30.dp)
                .scale(closeScale)
                .clip(CircleShape)
                .background(theme.accent)
                .clickable(
                    interactionSource = closeInteraction,
                    indication = null,
                    onClick = onClose
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(16.dp)) {
                val p = Path().apply {
                    moveTo(size.width * 0.22f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.72f)
                    lineTo(size.width * 0.78f, size.height * 0.30f)
                }
                drawPath(
                    path = p,
                    color = theme.discDark,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }
    }
}

@Composable
internal fun RowScope.ExpressiveIconTab(
    selected: Boolean,
    theme: VinylThemeColors,
    onClick: () -> Unit,
    drawGlyph: DrawScope.(Color) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val tabWeight by animateFloatAsState(
        targetValue = if (selected) 1.56f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "iconTabWeight"
    )
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "iconTabPress"
    )
    val corner by animateDpAsState(
        targetValue = if (selected) 23.dp else 14.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "iconTabCorner"
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) theme.accent else theme.trackBg,
        animationSpec = tween(220),
        label = "iconTabBg"
    )
    val iconColor by animateColorAsState(
        targetValue = if (selected) theme.discDark else lerp(theme.muted, theme.soft, 0.72f),
        animationSpec = tween(220),
        label = "iconTabTint"
    )
    val glyphScale by animateFloatAsState(
        targetValue = if (selected) 1.12f else 0.94f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "iconTabGlyphScale"
    )

    Box(
        modifier = Modifier
            .weight(tabWeight.coerceAtLeast(0.5f))
            .fillMaxHeight()
            .scale(pressScale)
            .clip(RoundedCornerShape(corner))
            .background(bgColor)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(21.dp)
                .scale(glyphScale)
        ) {
            drawGlyph(iconColor)
        }
    }
}

internal fun DrawScope.drawDiscGlyph(color: Color) {
    val c = Offset(size.width / 2f, size.height / 2f)
    drawCircle(color = color, radius = size.minDimension * 0.31f, center = c, style = Stroke(width = size.minDimension * 0.175f))
    drawCircle(color = color, radius = size.minDimension * 0.095f, center = c)
}

private fun DrawScope.drawTonearmGlyph(color: Color) {
    val w = size.width
    val h = size.height
    val pivot = Offset(w * 0.72f, h * 0.24f)
    drawCircle(color = color, radius = w * 0.115f, center = pivot, style = Stroke(width = w * 0.09f))
    drawCircle(color = color, radius = w * 0.038f, center = pivot)
    drawLine(color = color, start = Offset(w * 0.65f, h * 0.34f), end = Offset(w * 0.42f, h * 0.65f), strokeWidth = w * 0.095f, cap = StrokeCap.Round)
    drawLine(color = color, start = Offset(w * 0.42f, h * 0.65f), end = Offset(w * 0.26f, h * 0.76f), strokeWidth = w * 0.145f, cap = StrokeCap.Round)
}

private fun DrawScope.drawTitleGlyph(color: Color) {
    val w = size.width
    val h = size.height
    val sw = w * 0.115f
    drawLine(color, Offset(w * 0.22f, h * 0.27f), Offset(w * 0.78f, h * 0.27f), strokeWidth = sw, cap = StrokeCap.Round)
    drawLine(color, Offset(w * 0.50f, h * 0.27f), Offset(w * 0.50f, h * 0.76f), strokeWidth = sw, cap = StrokeCap.Round)
}

private fun DrawScope.drawControlsGlyph(color: Color, seekOnly: Boolean) {
    val w = size.width
    val h = size.height
    if (seekOnly) {
        val barH = h * 0.12f
        val y = (h - barH) / 2f
        drawRoundRect(color = color.copy(alpha = 0.34f), topLeft = Offset(w * 0.15f, y), size = Size(w * 0.70f, barH), cornerRadius = CornerRadius(barH / 2f, barH / 2f))
        drawRoundRect(color = color, topLeft = Offset(w * 0.15f, y), size = Size(w * 0.42f, barH), cornerRadius = CornerRadius(barH / 2f, barH / 2f))
        drawCircle(color = color, radius = w * 0.115f, center = Offset(w * 0.57f, h / 2f))
    } else {
        val p = Path().apply {
            moveTo(w * 0.34f, h * 0.25f)
            lineTo(w * 0.76f, h * 0.50f)
            lineTo(w * 0.34f, h * 0.75f)
            close()
        }
        drawPath(p, color = color)
        drawPath(p, color = color, style = Stroke(width = w * 0.075f, join = StrokeJoin.Round))
    }
}

private fun DrawScope.drawLyricsGlyph(color: Color) {
    val w = size.width
    val h = size.height
    val x = w * 0.17f
    drawRoundRect(color.copy(alpha = 0.52f), Offset(x, h * 0.20f), Size(w * 0.45f, h * 0.085f), CornerRadius(4f, 4f))
    drawRoundRect(color, Offset(x, h * 0.38f), Size(w * 0.67f, h * 0.14f), CornerRadius(6f, 6f))
    drawRoundRect(color.copy(alpha = 0.52f), Offset(x, h * 0.61f), Size(w * 0.45f, h * 0.085f), CornerRadius(4f, 4f))
    drawRoundRect(color.copy(alpha = 0.36f), Offset(x, h * 0.76f), Size(w * 0.30f, h * 0.07f), CornerRadius(4f, 4f))
}

private fun DrawScope.drawGestureGlyph(color: Color) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h / 2f)
    val r = w * 0.275f
    val sw = w * 0.09f
    val rectTopLeft = Offset(c.x - r, c.y - r)
    val rectSize = Size(r * 2f, r * 2f)
    drawArc(color, startAngle = 205f, sweepAngle = 115f, useCenter = false, topLeft = rectTopLeft, size = rectSize, style = Stroke(width = sw, cap = StrokeCap.Round))
    drawArc(color, startAngle = 25f, sweepAngle = 115f, useCenter = false, topLeft = rectTopLeft, size = rectSize, style = Stroke(width = sw, cap = StrokeCap.Round))
    val p1 = Path().apply {
        moveTo(w * 0.74f, h * 0.19f)
        lineTo(w * 0.74f, h * 0.33f)
        lineTo(w * 0.60f, h * 0.33f)
    }
    drawPath(p1, color = color, style = Stroke(width = sw * 0.95f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    val p2 = Path().apply {
        moveTo(w * 0.26f, h * 0.81f)
        lineTo(w * 0.26f, h * 0.67f)
        lineTo(w * 0.40f, h * 0.67f)
    }
    drawPath(p2, color = color, style = Stroke(width = sw * 0.95f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawCircle(color = color, radius = w * 0.09f, center = c)
}

/**
 * 長按歌名喚出的 Material 3 Expressive「排版微調」工作台（對齊網頁版 v21）
 */
@Composable
fun CustomizationPanel(
    theme: VinylThemeColors,
    profileKey: LayoutProfileKey,
    tuning: LayoutTuning,
    currentZoomAnchor: String,
    screenWidthDp: Float,
    screenHeightDp: Float,
    stageWidthDp: Float = screenWidthDp,
    stageHeightDp: Float = screenHeightDp,
    isLyricsOpen: Boolean = tuning.lyricsEnabled,
    onSelectZoomAnchor: (ZoomAnchor) -> Unit,
    onUpdateTuning: (LayoutTuning) -> Unit,
    onResetCategory: (Int) -> Unit,
    onClose: () -> Unit,
    discStyle: DiscStyleConfig = DiscStyleConfig(),
    onUpdateDiscStyle: (DiscStyleConfig) -> Unit = {},
    gestureConfig: GestureConfig = GestureConfig(),
    onUpdateGesture: (GestureConfig) -> Unit = {},
    controlsHidden: Boolean = false,
    seekAllowed: Boolean = true,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val s = LocalAppStrings.current
    val isLandscapePanel = screenWidthDp > screenHeightDp && screenWidthDp >= 500f
    var layoutCategory by remember { mutableIntStateOf(0) } // 0=唱片, 1=唱臂, 2=歌名, 3=按鍵/進度, 4=歌詞, 5=互動
    var dockAtTop by remember(isLandscapePanel) { mutableStateOf(!isLandscapePanel) }
    var activeScrubId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(seekAllowed) {
        if (!seekAllowed && layoutCategory == 5) {
            layoutCategory = 0
        }
    }
    LaunchedEffect(layoutCategory) {
        activeScrubId = null
    }

    val isScrubbing = activeScrubId != null
    val panelBgColor by animateColorAsState(
        targetValue = if (isScrubbing) {
            lerp(OledBlack, theme.surface, 0.65f).copy(alpha = 0.58f)
        } else {
            theme.surface.copy(alpha = 0.96f)
        },
        animationSpec = tween(durationMillis = 360, easing = GentleEase),
        label = "layoutPanelBg"
    )
    val chromeAlpha by animateFloatAsState(
        targetValue = if (isScrubbing) 0f else 1f,
        animationSpec = tween(durationMillis = 340, easing = GentleEase),
        label = "layoutChromeAlpha"
    )

    val isSquareProfile = profileKey == LayoutProfileKey.SQUARE_CLASSIC || profileKey == LayoutProfileKey.SQUARE_ZOOMED
    val isLandscapeProfile = profileKey == LayoutProfileKey.LANDSCAPE_CLASSIC || profileKey == LayoutProfileKey.LANDSCAPE_ZOOMED
    val stageW = stageWidthDp.coerceAtLeast(240f)
    val stageH = stageHeightDp.coerceAtLeast(240f)
    val rawAnchor = ZoomAnchor.fromId(tuning.zoomAnchor)
    val effectiveAnchor = if (!profileKey.isZoomed) {
        null
    } else if (rawAnchor != ZoomAnchor.AUTO) {
        rawAnchor
    } else {
        when {
            isLandscapeProfile -> ZoomAnchor.TOP_LEFT
            isSquareProfile -> ZoomAnchor.TOP_RIGHT
            else -> ZoomAnchor.RIGHT
        }
    }
    val isBottomAnchor = profileKey.isZoomed && effectiveAnchor == ZoomAnchor.BOTTOM
    val isCornerAnchor = profileKey.isZoomed && (effectiveAnchor == ZoomAnchor.TOP_LEFT || effectiveAnchor == ZoomAnchor.TOP_RIGHT)
    val compactSp = isSquareProfile || isLandscapeProfile
    val cornerM = when {
        isSquareProfile -> 16f
        isLandscapeProfile -> 32f
        else -> 24f
    }
    val landClassicSeekB = (stageH * 0.50f - 13f).coerceAtLeast(76f)
    val baseCtrlB = when {
        !profileKey.isZoomed && isLandscapeProfile -> (landClassicSeekB - 64f).coerceAtLeast(12f)
        !profileKey.isZoomed && isSquareProfile -> stageH * 0.205f
        !profileKey.isZoomed -> 68f
        isBottomAnchor -> (stageH * (if (isLandscapeProfile) 0.58f else 0.60f)).coerceIn(110f, (stageH - 180f).coerceAtLeast(110f))
        isCornerAnchor -> cornerM
        isLandscapeProfile -> (landClassicSeekB - 64f).coerceAtLeast(12f)
        isSquareProfile -> 14f
        else -> 56f
    }
    val baseSeekB = when {
        !profileKey.isZoomed && isLandscapeProfile -> landClassicSeekB
        !profileKey.isZoomed && isSquareProfile -> stageH * 0.205f + 44f
        !profileKey.isZoomed -> 126f
        isBottomAnchor -> baseCtrlB + (if (compactSp) 48f else 58f)
        isCornerAnchor -> cornerM + (if (compactSp) 44f else 56f)
        isLandscapeProfile -> landClassicSeekB
        isSquareProfile -> 58f
        else -> 114f
    }
    val baseTitleB = when {
        !profileKey.isZoomed && isLandscapeProfile -> landClassicSeekB + 40f
        !profileKey.isZoomed && isSquareProfile -> stageH * 0.205f + 72f
        !profileKey.isZoomed -> stageH * 0.34f
        isBottomAnchor -> baseCtrlB + (if (compactSp) 80f else 96f)
        isCornerAnchor -> cornerM + (if (compactSp) 74f else 92f)
        isLandscapeProfile -> landClassicSeekB + 40f
        isSquareProfile -> 86f
        else -> stageH * 0.68f
    }
    val baseLyricsB = when {
        !profileKey.isZoomed && isLandscapeProfile -> landClassicSeekB + 108f
        !profileKey.isZoomed && isSquareProfile -> stageH * 0.205f + 124f
        !profileKey.isZoomed -> baseSeekB + 56f
        isBottomAnchor -> baseTitleB + 78f
        isCornerAnchor -> baseTitleB + 72f
        isLandscapeProfile -> landClassicSeekB + 108f
        isSquareProfile -> 136f
        else -> baseSeekB + 64f
    }
    val closedDelta = if (isLyricsOpen) LyricsClosedDelta() else LayoutTuning.lyricsClosedDeltaFor(profileKey, rawAnchor)
    val effCtrlB = baseCtrlB + closedDelta.controlsOffsetY
    val effSeekB = baseSeekB + closedDelta.seekOffsetY
    val effTitleB = baseTitleB + closedDelta.titleOffsetY

    val discMaxX = (stageW * 0.60f).coerceAtLeast(160f)
    val discMaxY = (stageH * 0.65f).coerceAtLeast(180f)
    val titleMinY = minOf(4f - effTitleB, tuning.titleOffsetY)
    val titleMaxY = maxOf((stageH - 54f).coerceAtLeast(4f) - effTitleB, tuning.titleOffsetY, titleMinY + 20f)
    val seekMinY = minOf(0f - effSeekB, tuning.seekOffsetY)
    val seekMaxY = maxOf((stageH - 26f).coerceAtLeast(0f) - effSeekB, tuning.seekOffsetY, seekMinY + 20f)
    val ctrlMinY = minOf(0f - effCtrlB, tuning.controlsOffsetY)
    val ctrlMaxY = maxOf((stageH - 52f).coerceAtLeast(0f) - effCtrlB, tuning.controlsOffsetY, ctrlMinY + 20f)
    val lyricsMinY = minOf(0f - baseLyricsB, tuning.lyricsOffsetY)
    val lyricsMaxY = maxOf((stageH - 80f).coerceAtLeast(0f) - baseLyricsB, tuning.lyricsOffsetY, lyricsMinY + 20f)
    val marginMinX = if (isBottomAnchor) -(stageW * 0.42f).coerceAtLeast(120f) else -20f
    val marginMaxX = (stageW * 0.42f).coerceAtLeast(if (isBottomAnchor) 120f else 60f)
    val lyricsMaxX = (stageW * 0.48f).coerceAtLeast(90f)

    val catName = when (layoutCategory) {
        0 -> s.catDisc
        1 -> s.catTonearm
        2 -> s.catTitle
        3 -> if (controlsHidden) s.catProgress else s.catControls
        4 -> s.catLyrics
        else -> s.catGestures
    }

    val panelAlign = if (isLandscapePanel) {
        if (dockAtTop) Alignment.CenterStart else Alignment.CenterEnd
    } else {
        if (dockAtTop) Alignment.TopCenter else Alignment.BottomCenter
    }
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = panelAlign
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = panelBgColor,
            modifier = Modifier
                .widthIn(
                    max = if (isLandscapePanel) {
                        (screenWidthDp * 0.36f).coerceIn(308f, 430f).dp
                    } else {
                        (screenWidthDp * 0.88f).coerceIn(332f, 420f).dp
                    }
                )
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // 頂部標題與無文字純圖示操作鍵
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = chromeAlpha },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val titleLabel = if (profileKey.isZoomed) {
                        val aLbl = s.anchorLabel(ZoomAnchor.fromId(currentZoomAnchor))
                        if (s.isEnglish) "$catName · ${s.profileName(profileKey)} ($aLbl)"
                        else "$catName · ${s.profileName(profileKey)}（$aLbl）"
                    } else {
                        "$catName · ${s.profileName(profileKey)}"
                    }
                    Text(
                        text = titleLabel,
                        color = theme.soft,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    PanelHeaderIconButtons(
                        dockAtTop = dockAtTop,
                        theme = theme,
                        isHorizontalDock = isLandscapePanel,
                        onToggleDock = { if (!isScrubbing) dockAtTop = !dockAtTop },
                        onClose = { if (!isScrubbing) onClose() },
                        onReset = {
                            if (!isScrubbing) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                when (layoutCategory) {
                                    0 -> onResetCategory(0)
                                    5 -> onUpdateGesture(GestureConfig())
                                    else -> onResetCategory(layoutCategory)
                                }
                            }
                        }
                    )
                }

                val renderTabBar: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .graphicsLayer { alpha = chromeAlpha },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        ExpressiveIconTab(layoutCategory == 0, theme, {
                            if (!isScrubbing) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                layoutCategory = 0
                            }
                        }) { drawDiscGlyph(it) }

                        ExpressiveIconTab(layoutCategory == 1, theme, {
                            if (!isScrubbing) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                layoutCategory = 1
                            }
                        }) { drawTonearmGlyph(it) }

                        ExpressiveIconTab(layoutCategory == 2, theme, {
                            if (!isScrubbing) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                layoutCategory = 2
                            }
                        }) { drawTitleGlyph(it) }

                        ExpressiveIconTab(layoutCategory == 3, theme, {
                            if (!isScrubbing) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                layoutCategory = 3
                            }
                        }) { drawControlsGlyph(it, seekOnly = controlsHidden) }

                        ExpressiveIconTab(layoutCategory == 4, theme, {
                            if (!isScrubbing) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                layoutCategory = 4
                            }
                        }) { drawLyricsGlyph(it) }

                        if (seekAllowed) {
                            ExpressiveIconTab(layoutCategory == 5, theme, {
                                if (!isScrubbing) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    layoutCategory = 5
                                }
                            }) { drawGestureGlyph(it) }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (dockAtTop) {
                    renderTabBar()
                    Spacer(modifier = Modifier.height(10.dp))
                }

                // 可捲動內容區（套用與外觀面板一致的 AnimatedContent 高度平滑展開／收起動畫）
                val maxBodyHeight = (screenHeightDp * 0.54f).coerceIn(180f, 440f).dp
                AnimatedContent(
                    targetState = layoutCategory,
                    transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(
                            initialScale = 0.96f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
                        )) togetherWith fadeOut(tween(120))
                    },
                    label = "layoutTabSwitch"
                ) { activeCategory ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = maxBodyHeight)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when (activeCategory) {
                        0 -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = chromeAlpha }
                            ) {
                                ZoomAnchor.entries.chunked(3).forEachIndexed { rowIdx, rowItems ->
                                    if (rowIdx > 0) Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(40.dp),
                                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                                    ) {
                                        rowItems.forEach { anchor ->
                                            ExpressiveIconTab(
                                                selected = currentZoomAnchor == anchor.id,
                                                theme = theme,
                                                onClick = {
                                                    if (!isScrubbing) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        onSelectZoomAnchor(anchor)
                                                    }
                                                }
                                            ) { iconColor ->
                                                drawZoomAnchorGlyph(anchor, iconColor)
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            ExpressiveSlider(
                                label = s.lblSize,
                                value = tuning.discScale,
                                range = 0.40f..1.80f,
                                valueText = String.format(Locale.US, "%.2fx", tuning.discScale),
                                theme = theme,
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "大小" else if (activeScrubId == "大小") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(discScale = it)) }
                            )
                            ExpressiveSlider(
                                label = s.lblHorizontal,
                                value = tuning.discOffsetX,
                                range = -discMaxX..discMaxX,
                                valueText = String.format(Locale.US, "%+.0f", tuning.discOffsetX),
                                theme = theme,
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "左右" else if (activeScrubId == "左右") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(discOffsetX = it)) }
                            )
                            ExpressiveSlider(
                                label = s.lblVertical,
                                value = tuning.discOffsetY,
                                range = -discMaxY..discMaxY,
                                valueText = String.format(Locale.US, "%+.0f", tuning.discOffsetY),
                                theme = theme,
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "上下" else if (activeScrubId == "上下") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(discOffsetY = it)) }
                            )


                        }

                        1 -> {
                            Box(modifier = Modifier.graphicsLayer { alpha = chromeAlpha }) {
                                PanelToggleRow(
                                    label = s.toggleTonearm,
                                    checked = tuning.tonearmEnabled,
                                    theme = theme
                                ) {
                                    if (!isScrubbing) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateTuning(tuning.copy(tonearmEnabled = !tuning.tonearmEnabled))
                                    }
                                }
                            }
                            ExpressiveSlider(
                                label = s.lblAngle,
                                value = tuning.tonearmAngleDeg,
                                range = 0f..360f,
                                valueText = String.format(Locale.US, "%.0f°", tuning.tonearmAngleDeg),
                                theme = theme,
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "角度" else if (activeScrubId == "角度") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(tonearmAngleDeg = it)) }
                            )
                            ExpressiveSlider(
                                label = s.lblSize,
                                value = tuning.tonearmScale,
                                range = 0.50f..1.60f,
                                valueText = String.format(Locale.US, "%.2fx", tuning.tonearmScale),
                                theme = theme,
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "大小" else if (activeScrubId == "大小") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(tonearmScale = it)) }
                            )
                        }

                        2 -> {
                            ExpressiveSlider(
                                label = s.lblVertical,
                                value = tuning.titleOffsetY,
                                range = titleMinY..titleMaxY,
                                valueText = String.format(Locale.US, "%+.0f", tuning.titleOffsetY),
                                theme = theme,
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "上下" else if (activeScrubId == "上下") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(titleOffsetY = it)) }
                            )
                            ExpressiveSlider(
                                label = s.lblSize,
                                value = tuning.titleScale,
                                range = 0.55f..1.80f,
                                valueText = String.format(Locale.US, "%.2fx", tuning.titleScale),
                                theme = theme,
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "大小" else if (activeScrubId == "大小") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(titleScale = it)) }
                            )
                            ExpressiveSlider(
                                label = s.lblMargin,
                                value = tuning.marginOffsetX,
                                range = marginMinX..marginMaxX,
                                valueText = String.format(Locale.US, "%+.0f", tuning.marginOffsetX),
                                theme = theme,
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "邊距" else if (activeScrubId == "邊距") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(marginOffsetX = it)) }
                            )
                        }

                        3 -> {
                            // 第一行：進度條圖示
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp, bottom = 2.dp)
                                    .graphicsLayer { alpha = chromeAlpha },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Canvas(modifier = Modifier.size(16.dp)) {
                                    drawControlsGlyph(theme.accent, seekOnly = true)
                                }
                            }
                            // 第二行：上下圖示 + 進度條上下滑桿
                            ExpressiveSlider(
                                label = s.lblSeekY,
                                value = tuning.seekOffsetY,
                                range = seekMinY..seekMaxY,
                                valueText = String.format(Locale.US, "%+.0f", tuning.seekOffsetY),
                                theme = theme,
                                sliderId = "seekY",
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "seekY" else if (activeScrubId == "seekY") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(seekOffsetY = it)) }
                            )
                            // 第三行：大小圖示 + 進度條大小滑桿
                            ExpressiveSlider(
                                label = s.lblSeekW,
                                value = tuning.seekWidthScale,
                                range = 0.30f..1.60f,
                                valueText = String.format(Locale.US, "%.2fx", tuning.seekWidthScale),
                                theme = theme,
                                sliderId = "seekW",
                                activeScrubId = activeScrubId,
                                hiddenAlpha = chromeAlpha,
                                onScrubStateChange = { dragging ->
                                    activeScrubId = if (dragging) "seekW" else if (activeScrubId == "seekW") null else activeScrubId
                                },
                                onValueChange = { onUpdateTuning(tuning.copy(seekWidthScale = it)) }
                            )
                            if (!controlsHidden) {
                                // 第四行：按鈕圖示
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, bottom = 2.dp)
                                        .graphicsLayer { alpha = chromeAlpha },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Canvas(modifier = Modifier.size(16.dp)) {
                                        drawControlsGlyph(theme.accent, seekOnly = false)
                                    }
                                }
                                // 第五行：上下圖示 + 按鈕上下滑桿
                                ExpressiveSlider(
                                    label = s.lblCtrlY,
                                    value = tuning.controlsOffsetY,
                                    range = ctrlMinY..ctrlMaxY,
                                    valueText = String.format(Locale.US, "%+.0f", tuning.controlsOffsetY),
                                    theme = theme,
                                    sliderId = "ctrlY",
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "ctrlY" else if (activeScrubId == "ctrlY") null else activeScrubId
                                    },
                                    onValueChange = { onUpdateTuning(tuning.copy(controlsOffsetY = it)) }
                                )
                                // 第六行：大小圖示 + 按鈕大小滑桿
                                ExpressiveSlider(
                                    label = s.lblCtrlScale,
                                    value = tuning.controlsScale,
                                    range = 0.65f..1.50f,
                                    valueText = String.format(Locale.US, "%.2fx", tuning.controlsScale),
                                    theme = theme,
                                    sliderId = "ctrlS",
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "ctrlS" else if (activeScrubId == "ctrlS") null else activeScrubId
                                    },
                                    onValueChange = { onUpdateTuning(tuning.copy(controlsScale = it)) }
                                )
                            }
                        }

                        4 -> {
                            Box(modifier = Modifier.graphicsLayer { alpha = chromeAlpha }) {
                                PanelToggleRow(
                                    label = s.toggleLyrics,
                                    checked = tuning.lyricsEnabled,
                                    theme = theme
                                ) {
                                    if (!isScrubbing) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateTuning(tuning.copy(lyricsEnabled = !tuning.lyricsEnabled))
                                    }
                                }
                            }
                            if (tuning.lyricsEnabled) {
                                ExpressiveSlider(
                                    label = s.lblOpacity,
                                    value = tuning.lyricsAlpha,
                                    range = 0.05f..1.00f,
                                    valueText = String.format(Locale.US, "%.0f%%", tuning.lyricsAlpha * 100f),
                                    theme = theme,
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "透明" else if (activeScrubId == "透明") null else activeScrubId
                                    },
                                    onValueChange = { onUpdateTuning(tuning.copy(lyricsAlpha = it)) }
                                )
                                ExpressiveSlider(
                                    label = s.lblSize,
                                    value = tuning.lyricsScale,
                                    range = 0.60f..1.60f,
                                    valueText = String.format(Locale.US, "%.2fx", tuning.lyricsScale),
                                    theme = theme,
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "大小" else if (activeScrubId == "大小") null else activeScrubId
                                    },
                                    onValueChange = { onUpdateTuning(tuning.copy(lyricsScale = it)) }
                                )
                                ExpressiveSlider(
                                    label = s.lblLineGap,
                                    value = tuning.lyricsLineGap,
                                    range = 0f..36f,
                                    valueText = String.format(Locale.US, "%.0fdp", tuning.lyricsLineGap),
                                    theme = theme,
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "間距" else if (activeScrubId == "間距") null else activeScrubId
                                    },
                                    onValueChange = { onUpdateTuning(tuning.copy(lyricsLineGap = it.roundToInt().toFloat())) }
                                )
                                ExpressiveSlider(
                                    label = s.lblWeight,
                                    value = tuning.lyricsWeight.toFloat(),
                                    range = 300f..900f,
                                    valueText = "${tuning.lyricsWeight}",
                                    theme = theme,
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "粗細" else if (activeScrubId == "粗細") null else activeScrubId
                                    },
                                    onValueChange = { onUpdateTuning(tuning.copy(lyricsWeight = it.roundToInt().coerceIn(300, 900))) }
                                )
                                ExpressiveSlider(
                                    label = s.lblHorizontal,
                                    value = tuning.lyricsOffsetX,
                                    range = -lyricsMaxX..lyricsMaxX,
                                    valueText = String.format(Locale.US, "%+.0f", tuning.lyricsOffsetX),
                                    theme = theme,
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "左右" else if (activeScrubId == "左右") null else activeScrubId
                                    },
                                    onValueChange = { onUpdateTuning(tuning.copy(lyricsOffsetX = it)) }
                                )
                                ExpressiveSlider(
                                    label = s.lblVertical,
                                    value = tuning.lyricsOffsetY,
                                    range = lyricsMinY..lyricsMaxY,
                                    valueText = String.format(Locale.US, "%+.0f", tuning.lyricsOffsetY),
                                    theme = theme,
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "上下" else if (activeScrubId == "上下") null else activeScrubId
                                    },
                                    onValueChange = { onUpdateTuning(tuning.copy(lyricsOffsetY = it)) }
                                )
                            }
                        }

                        else -> {
                            Box(modifier = Modifier.graphicsLayer { alpha = chromeAlpha }) {
                                PanelToggleRow(
                                    label = s.toggleDiscScrub,
                                    checked = gestureConfig.discScrubEnabled,
                                    theme = theme
                                ) {
                                    if (!isScrubbing) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateGesture(gestureConfig.copy(discScrubEnabled = !gestureConfig.discScrubEnabled))
                                    }
                                }
                            }
                            if (gestureConfig.discScrubEnabled) {
                                ExpressiveSlider(
                                    label = s.lblScrubSpeed,
                                    value = gestureConfig.discScrubSecPerRev.toFloat(),
                                    range = 10f..60f,
                                    valueText = "${gestureConfig.discScrubSecPerRev}${s.unitSec}",
                                    theme = theme,
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "圈速" else if (activeScrubId == "圈速") null else activeScrubId
                                    },
                                    onValueChange = {
                                        onUpdateGesture(gestureConfig.copy(discScrubSecPerRev = it.roundToInt().coerceIn(10, 60)))
                                    }
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = chromeAlpha },
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                PanelToggleRow(
                                    label = s.toggleTonearmScrub,
                                    checked = gestureConfig.tonearmScrubEnabled,
                                    theme = theme
                                ) {
                                    if (!isScrubbing) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateGesture(gestureConfig.copy(tonearmScrubEnabled = !gestureConfig.tonearmScrubEnabled))
                                    }
                                }
                                PanelToggleRow(
                                    label = s.toggleHaptics,
                                    checked = gestureConfig.hapticsEnabled,
                                    theme = theme
                                ) {
                                    if (!isScrubbing) {
                                        val nextCfg = gestureConfig.copy(hapticsEnabled = !gestureConfig.hapticsEnabled)
                                        onUpdateGesture(nextCfg)
                                        if (nextCfg.hapticsEnabled) {
                                            triggerCustomHaptic(context, nextCfg, 20L)
                                        }
                                    }
                                }
                            }
                            if (gestureConfig.hapticsEnabled) {
                                var lastHapticPreviewMs by remember { mutableLongStateOf(0L) }
                                ExpressiveSlider(
                                    label = s.lblHaptics,
                                    value = gestureConfig.hapticStrength.toFloat(),
                                    range = 10f..100f,
                                    valueText = "${gestureConfig.hapticStrength}%",
                                    theme = theme,
                                    activeScrubId = activeScrubId,
                                    hiddenAlpha = chromeAlpha,
                                    onScrubStateChange = { dragging ->
                                        activeScrubId = if (dragging) "震度" else if (activeScrubId == "震度") null else activeScrubId
                                    },
                                    onValueChange = { raw ->
                                        val nextVal = raw.roundToInt().coerceIn(10, 100)
                                        val nextCfg = gestureConfig.copy(hapticStrength = nextVal)
                                        onUpdateGesture(nextCfg)
                                        val nowMs = SystemClock.elapsedRealtime()
                                        if (nowMs - lastHapticPreviewMs >= 180L) {
                                            lastHapticPreviewMs = nowMs
                                            triggerCustomHaptic(context, nextCfg, 18L)
                                        }
                                    }
                                )
                            }
                            Text(
                                text = s.gestureHint,
                                color = theme.muted,
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp,
                                modifier = Modifier.graphicsLayer { alpha = chromeAlpha }
                            )
                        }
                    }
                }
                }



                if (!dockAtTop) {
                    Spacer(modifier = Modifier.height(10.dp))
                    renderTabBar()
                }
            }
        }
    }
}

@Composable
internal fun PanelToggleRow(
    label: String,
    checked: Boolean,
    theme: VinylThemeColors,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            color = theme.soft.copy(alpha = 0.92f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp)
        )
        ExpressiveToggle(checked = checked, theme = theme, onToggle = onToggle)
    }
}

@Composable
internal fun ExpressiveChip(
    text: String,
    selected: Boolean,
    theme: VinylThemeColors,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
    horizontalPadding: Dp = 11.dp,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "chipScale"
    )
    val corner by animateDpAsState(
        targetValue = if (selected) 12.dp else 20.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "chipCorner"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            emphasized -> theme.accent
            selected -> theme.playPill
            else -> theme.trackBg
        },
        animationSpec = tween(200),
        label = "chipBg"
    )
    val textColor by animateColorAsState(
        targetValue = when {
            emphasized -> OledBlack
            selected -> theme.soft
            else -> theme.muted
        },
        animationSpec = tween(200),
        label = "chipTxt"
    )

    Surface(
        shape = RoundedCornerShape(corner),
        color = bgColor,
        modifier = modifier
            .scale(scale)
            .clip(RoundedCornerShape(corner))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Text(
            text = text,
            color = textColor,
            fontSize = 11.5.sp,
            maxLines = 1,
            softWrap = false,
            fontWeight = if (selected || emphasized) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = horizontalPadding, vertical = 6.dp)
        )
    }
}

@Composable
internal fun ExpressiveToggle(
    checked: Boolean,
    theme: VinylThemeColors,
    onToggle: () -> Unit
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) theme.accent else theme.trackBg,
        animationSpec = tween(220),
        label = "toggleTrack"
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) OledBlack else theme.muted,
        animationSpec = tween(220),
        label = "toggleThumb"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 18.dp else 3.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "toggleOffset"
    )
    val thumbSize by animateDpAsState(
        targetValue = if (checked) 18.dp else 14.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "toggleSize"
    )

    Box(
        modifier = Modifier
            .size(width = 40.dp, height = 24.dp)
            .clip(CircleShape)
            .background(trackColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(thumbSize)
                .clip(CircleShape)
                .background(thumbColor)
        )
    }
}

@Composable
internal fun ExpressiveSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: String,
    theme: VinylThemeColors,
    onValueChange: (Float) -> Unit,
    sliderId: String = label,
    activeScrubId: String? = null,
    hiddenAlpha: Float = 1f,
    onScrubStateChange: (Boolean) -> Unit = {}
) {
    val latestOnChange by rememberUpdatedState(onValueChange)
    val latestOnScrubChange by rememberUpdatedState(onScrubStateChange)
    var isDragging by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (isDragging) {
                isDragging = false
                latestOnScrubChange(false)
            }
        }
    }

    val isSelfScrubbing = isDragging || (activeScrubId != null && activeScrubId == sliderId)
    val rowAlpha = if (activeScrubId != null && activeScrubId != sliderId) hiddenAlpha else 1f
    val scrubShadow = if (isSelfScrubbing) {
        Shadow(color = OledBlack.copy(alpha = 0.55f), offset = Offset(0f, 1.5f), blurRadius = 8f)
    } else {
        null
    }

    val handleWidth by animateDpAsState(
        targetValue = if (isDragging) 3.dp else 4.5.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "sliderHandleW"
    )
    val handleHeight by animateDpAsState(
        targetValue = if (isDragging) 22.dp else 18.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "sliderHandleH"
    )

    val span = (range.endInclusive - range.start).coerceAtLeast(0.001f)
    val ratio = ((value - range.start) / span).coerceIn(0f, 1f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(32.dp)
            .graphicsLayer {
                alpha = rowAlpha
                clip = false
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.width(30.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Canvas(modifier = Modifier.size(16.dp)) {
                drawSliderGlyph(label, theme.soft.copy(alpha = if (isSelfScrubbing) 1f else 0.85f))
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .pointerInput(range) {
                    detectTapGestures { offset ->
                        val r = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestOnChange(range.start + span * r)
                    }
                }
                .pointerInput(range) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isDragging = true
                            latestOnScrubChange(true)
                            val r = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            latestOnChange(range.start + span * r)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val r = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            latestOnChange(range.start + span * r)
                        },
                        onDragEnd = {
                            isDragging = false
                            latestOnScrubChange(false)
                        },
                        onDragCancel = {
                            isDragging = false
                            latestOnScrubChange(false)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val trackH = 8.dp.toPx()
                val y = (size.height - trackH) / 2f
                val corner = CornerRadius(trackH / 2f, trackH / 2f)
                val gap = 5.dp.toPx()
                val hW = handleWidth.toPx()
                val hH = handleHeight.toPx()

                val thumbX = (size.width * ratio).coerceIn(hW / 2f, size.width - hW / 2f)

                val activeEnd = (thumbX - hW / 2f - gap).coerceAtLeast(0f)
                if (activeEnd > 2f) {
                    drawRoundRect(
                        color = theme.accent,
                        topLeft = Offset(0f, y),
                        size = Size(activeEnd, trackH),
                        cornerRadius = corner
                    )
                }

                val inactiveStart = (thumbX + hW / 2f + gap).coerceAtMost(size.width)
                val inactiveW = (size.width - inactiveStart).coerceAtLeast(0f)
                if (inactiveW > 2f) {
                    drawRoundRect(
                        color = theme.trackBg,
                        topLeft = Offset(inactiveStart, y),
                        size = Size(inactiveW, trackH),
                        cornerRadius = corner
                    )
                }

                drawRoundRect(
                    color = theme.soft,
                    topLeft = Offset(thumbX - hW / 2f, (size.height - hH) / 2f),
                    size = Size(hW, hH),
                    cornerRadius = CornerRadius(hW / 2f, hW / 2f)
                )
            }
        }

        val haptic = LocalHapticFeedback.current
        var showInputDialog by remember { mutableStateOf(false) }

        val isNormalizedPercent = valueText.endsWith("%") &&
                abs(range.endInclusive) <= 1.05f &&
                abs(range.start) <= 1.05f
        val displayScale = if (isNormalizedPercent) 100f else 1f
        val isDecimalUnit = valueText.endsWith("x") ||
                (!isNormalizedPercent && (range.endInclusive - range.start) <= 5f)
        val s = LocalAppStrings.current
        val unitSuffix = when {
            valueText.endsWith("%") -> "%"
            valueText.endsWith("x") -> "x"
            valueText.endsWith("°") -> "°"
            valueText.endsWith("dp") -> "dp"
            valueText.endsWith("px") -> "px"
            valueText.endsWith("秒") -> "秒"
            valueText.endsWith("s") -> "s"
            else -> ""
        }
        val displayMin = range.start * displayScale
        val displayMax = range.endInclusive * displayScale
        val fineStep = if (isDecimalUnit) 0.01f else 1f

        fun formatInputNum(displayVal: Float): String = if (isDecimalUnit) {
            String.format(Locale.US, "%.2f", displayVal)
        } else {
            displayVal.roundToInt().toString()
        }

        Box(
            modifier = Modifier
                .width(50.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    if (isSelfScrubbing) Color.Transparent
                    else theme.trackBg.copy(alpha = 0.55f)
                )
                .clickable(enabled = !isDragging && activeScrubId == null) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    showInputDialog = true
                }
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            Text(
                text = valueText,
                color = if (isSelfScrubbing) theme.soft else theme.soft.copy(alpha = 0.88f),
                fontSize = 11.sp,
                textAlign = TextAlign.End,
                maxLines = 1,
                style = TextStyle(shadow = scrubShadow)
            )
        }

        if (showInputDialog) {
            val initialText = formatInputNum(value * displayScale)
            var fieldValue by remember(showInputDialog) {
                mutableStateOf(
                    TextFieldValue(
                        text = initialText,
                        selection = TextRange(0, initialText.length)
                    )
                )
            }
            val focusRequester = remember { FocusRequester() }

            LaunchedEffect(Unit) {
                delay(60L)
                try {
                    focusRequester.requestFocus()
                } catch (_: Exception) {
                }
            }

            fun commitInput() {
                val cleaned = fieldValue.text
                    .trim()
                    .replace("＋", "+")
                    .replace("－", "-")
                    .replace("−", "-")
                    .replace("%", "")
                    .replace("x", "", ignoreCase = true)
                    .replace("°", "")
                    .replace("dp", "", ignoreCase = true)
                    .replace("px", "", ignoreCase = true)
                    .replace("秒", "")
                    .replace("s", "", ignoreCase = true)
                    .trim()
                val parsed = cleaned.toFloatOrNull()
                if (parsed != null) {
                    val raw = (parsed / displayScale).coerceIn(range.start, range.endInclusive)
                    latestOnChange(raw)
                }
                showInputDialog = false
            }

            fun nudgeInput(delta: Float) {
                val cur = fieldValue.text.trim().toFloatOrNull() ?: (value * displayScale)
                val next = (cur + delta).coerceIn(displayMin, displayMax)
                val nextStr = formatInputNum(next)
                fieldValue = TextFieldValue(nextStr, TextRange(nextStr.length))
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }

            val rangeHint = "${s.rangePrefix}${formatInputNum(displayMin)} ~ ${formatInputNum(displayMax)}$unitSuffix"

            Dialog(onDismissRequest = { showInputDialog = false }) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = theme.surface.copy(alpha = 0.98f),
                    modifier = Modifier
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(theme.trackBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Canvas(modifier = Modifier.size(16.dp)) {
                                        drawSliderGlyph(label, theme.accent)
                                    }
                                }
                                Column {
                                    Text(
                                        text = label,
                                        color = theme.soft,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = rangeHint,
                                        color = theme.muted,
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            BasicTextField(
                                value = fieldValue,
                                onValueChange = { next ->
                                    val filtered = next.text.filter {
                                        it.isDigit() || it == '.' || it == '-' || it == '+'
                                    }.take(10)
                                    fieldValue = next.copy(
                                        text = filtered,
                                        selection = TextRange(
                                            next.selection.start.coerceIn(0, filtered.length),
                                            next.selection.end.coerceIn(0, filtered.length)
                                        )
                                    )
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = if (isDecimalUnit) KeyboardType.Decimal else KeyboardType.Number,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { commitInput() }
                                ),
                                textStyle = TextStyle(
                                    color = theme.soft,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFamily = FontFamily.Monospace
                                ),
                                cursorBrush = SolidColor(theme.accent),
                                modifier = Modifier
                                    .weight(1f)
                                    .focusRequester(focusRequester),
                                decorationBox = { innerTextField ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(18.dp))
                                            .background(theme.trackBg)
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            innerTextField()
                                        }
                                        if (unitSuffix.isNotEmpty()) {
                                            Text(
                                                text = unitSuffix,
                                                color = theme.muted,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            )

                            if (range.start < 0f) {
                                val signInter = remember { MutableInteractionSource() }
                                val signPressed by signInter.collectIsPressedAsState()
                                val signScale by animateFloatAsState(
                                    targetValue = if (signPressed) 0.90f else 1f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                    label = "signScale"
                                )
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .scale(signScale)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(theme.trackBg)
                                        .clickable(interactionSource = signInter, indication = null) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            val t = fieldValue.text.trim()
                                            val toggled = when {
                                                t.startsWith("-") -> t.removePrefix("-")
                                                t.startsWith("+") -> "-${t.removePrefix("+")}"
                                                t.isEmpty() -> "-"
                                                else -> "-$t"
                                            }
                                            fieldValue = TextFieldValue(toggled, TextRange(toggled.length))
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "±",
                                        color = theme.accent,
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val stepLabel = if (isDecimalUnit) "0.01" else "1"
                            val minusInter = remember { MutableInteractionSource() }
                            val minusPressed by minusInter.collectIsPressedAsState()
                            val minusScale by animateFloatAsState(
                                targetValue = if (minusPressed) 0.93f else 1f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                label = "minusScale"
                            )
                            val plusInter = remember { MutableInteractionSource() }
                            val plusPressed by plusInter.collectIsPressedAsState()
                            val plusScale by animateFloatAsState(
                                targetValue = if (plusPressed) 0.93f else 1f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                label = "plusScale"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .scale(minusScale)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(theme.trackBg)
                                    .clickable(interactionSource = minusInter, indication = null) {
                                        nudgeInput(-fineStep)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "-$stepLabel",
                                    color = theme.soft,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .scale(plusScale)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(theme.trackBg)
                                    .clickable(interactionSource = plusInter, indication = null) {
                                        nudgeInput(fineStep)
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "+$stepLabel",
                                    color = theme.soft,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        // Material 3 Expressive 純圖示操作列（取消 × / 套用 ✓）
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val cancelInter = remember { MutableInteractionSource() }
                            val cancelPressed by cancelInter.collectIsPressedAsState()
                            val cancelScale by animateFloatAsState(
                                targetValue = if (cancelPressed) 0.92f else 1f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                label = "cancelScale"
                            )
                            val okInter = remember { MutableInteractionSource() }
                            val okPressed by okInter.collectIsPressedAsState()
                            val okScale by animateFloatAsState(
                                targetValue = if (okPressed) 0.92f else 1f,
                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                label = "okScale"
                            )

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .scale(cancelScale)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(theme.trackBg)
                                    .clickable(interactionSource = cancelInter, indication = null) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        showInputDialog = false
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(16.dp)) {
                                    val c = lerp(theme.muted, theme.soft, 0.72f)
                                    val sw = 2.dp.toPx()
                                    drawLine(c, Offset(size.width * 0.24f, size.height * 0.24f), Offset(size.width * 0.76f, size.height * 0.76f), sw, StrokeCap.Round)
                                    drawLine(c, Offset(size.width * 0.76f, size.height * 0.24f), Offset(size.width * 0.24f, size.height * 0.76f), sw, StrokeCap.Round)
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1.35f)
                                    .height(44.dp)
                                    .scale(okScale)
                                    .clip(RoundedCornerShape(22.dp))
                                    .background(theme.accent)
                                    .clickable(interactionSource = okInter, indication = null) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        commitInput()
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(18.dp)) {
                                    val p = Path().apply {
                                        moveTo(size.width * 0.18f, size.height * 0.52f)
                                        lineTo(size.width * 0.42f, size.height * 0.76f)
                                        lineTo(size.width * 0.84f, size.height * 0.26f)
                                    }
                                    drawPath(
                                        path = p,
                                        color = OledBlack,
                                        style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExpressivePlayPauseButton(
    isPlaying: Boolean,
    enabled: Boolean,
    compact: Boolean,
    theme: VinylThemeColors,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val cornerRadius by animateDpAsState(
        targetValue = if (isPlaying) (if (compact) 12.dp else 14.dp) else 26.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "playCorner"
    )

    val buttonWidth by animateDpAsState(
        targetValue = when {
            compact && isPlaying -> 48.dp
            compact && !isPlaying -> 40.dp
            isPlaying -> 56.dp
            else -> 46.dp
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "playWidth"
    )

    val buttonHeight by animateDpAsState(
        targetValue = if (compact) 36.dp else 40.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "playHeight"
    )

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.88f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "playPressScale"
    )

    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = Modifier
            .scale(pressScale)
            .requiredSize(width = buttonWidth, height = buttonHeight)
            .clip(shape)
            .background(theme.playPill)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                ((scaleIn(
                    initialScale = 0.55f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMedium
                    )
                ) + fadeIn(tween(150))) togetherWith
                        (scaleOut(targetScale = 0.55f, animationSpec = tween(120)) + fadeOut(tween(120)))) using
                        SizeTransform(clip = false)
            },
            label = "playPauseIcon"
        ) { playing ->
            if (playing) PauseIcon(theme.soft) else PlayIcon(theme.soft)
        }
    }
}

@Composable
fun SpringySkipButton(
    enabled: Boolean,
    compact: Boolean,
    theme: VinylThemeColors,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val btnSize by animateDpAsState(
        targetValue = if (compact) 34.dp else 40.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "skipSize"
    )

    val bgScale by animateFloatAsState(
        targetValue = if (isPressed) 1.18f else 0.72f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "skipBgScale"
    )

    val bgAlpha by animateFloatAsState(
        targetValue = if (isPressed) 0.42f else 0f,
        animationSpec = tween(140),
        label = "skipBgAlpha"
    )

    val iconScale by animateFloatAsState(
        targetValue = if (isPressed) 0.90f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "skipIconScale"
    )

    Box(
        modifier = Modifier
            .requiredSize(btnSize)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(if (compact) 30.dp else 34.dp)
                .scale(bgScale)
                .alpha(bgAlpha)
                .clip(CircleShape)
                .background(theme.accent)
        )
        Box(modifier = Modifier.scale(iconScale)) {
            content()
        }
    }
}

/**
 * 附帶單層原生高斯模糊微柔影的進度條（支援純顯示 readOnly 模式）
 */
@Composable
fun SeekableProgressBar(
    progress: Float,
    isDragging: Boolean,
    enabled: Boolean,
    theme: VinylThemeColors,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    scaleFactor: Float = 1f,
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit
) {
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDrag by rememberUpdatedState(onDrag)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val interactive = enabled && !readOnly
    val visualDragging = isDragging && !readOnly
    val sf = scaleFactor.coerceIn(0.85f, 1.80f)

    val trackHeight by animateDpAsState(
        targetValue = (if (visualDragging) 6.dp else 3.5.dp) * sf,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "trackHeight"
    )
    val thumbRadius by animateDpAsState(
        targetValue = (if (visualDragging) 6.5.dp else 0.dp) * sf,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "thumbRadius"
    )

    val shadowPaint = remember {
        AndroidPaint().apply {
            isAntiAlias = true
            style = AndroidPaint.Style.FILL
        }
    }
    val shadowCache = remember {
        object {
            var lastBlurPx = -1f
            var filter: BlurMaskFilter? = null
        }
    }

    var latestDragRatio by remember { mutableFloatStateOf(progress) }

    Box(
        modifier = modifier
            .height((26.dp * sf).coerceAtLeast(26.dp))
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectTapGestures { offset ->
                    val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestOnDragEnd(ratio)
                }
            }
            .pointerInput(interactive) {
                if (!interactive) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestDragRatio = ratio
                        latestOnDragStart(ratio)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val ratio = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        latestDragRatio = ratio
                        latestOnDrag(ratio)
                    },
                    onDragEnd = { latestOnDragEnd(latestDragRatio) },
                    onDragCancel = { latestOnDragEnd(latestDragRatio) }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val h = trackHeight.toPx()
            val y = (size.height - h) / 2f
            val corner = CornerRadius(h / 2f, h / 2f)

            val blurPx = 5.dp.toPx()
            if (abs(blurPx - shadowCache.lastBlurPx) > 0.5f) {
                shadowCache.lastBlurPx = blurPx
                shadowCache.filter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            }
            shadowPaint.color = OledBlack.copy(alpha = 0.42f).toArgb()
            shadowPaint.maskFilter = shadowCache.filter
            val shadowDy = 1.2.dp.toPx()
            drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawRoundRect(
                    0f,
                    y + shadowDy,
                    size.width,
                    y + h + shadowDy,
                    h / 2f,
                    h / 2f,
                    shadowPaint
                )
            }

            drawRoundRect(
                color = theme.trackBg,
                topLeft = Offset(0f, y),
                size = Size(size.width, h),
                cornerRadius = corner
            )
            val activeWidth = size.width * progress.coerceIn(0f, 1f)
            if (activeWidth > 0f) {
                drawRoundRect(
                    color = theme.accent.copy(alpha = if (visualDragging) 1f else 0.88f),
                    topLeft = Offset(0f, y),
                    size = Size(activeWidth, h),
                    cornerRadius = corner
                )
            }
            val r = thumbRadius.toPx()
            if (r > 0.5f) {
                val thumbCenter = Offset(activeWidth.coerceIn(r, size.width - r), size.height / 2f)
                shadowPaint.color = OledBlack.copy(alpha = 0.40f).toArgb()
                drawIntoCanvas { canvas ->
                    canvas.nativeCanvas.drawCircle(
                        thumbCenter.x,
                        thumbCenter.y + 1.2.dp.toPx(),
                        r * 1.05f,
                        shadowPaint
                    )
                }
                drawCircle(
                    color = theme.soft,
                    radius = r,
                    center = thumbCenter
                )
            }
        }
    }
}

@Composable
fun PermissionScreen(onRequestPermission: () -> Unit) {
    val s = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Quiet Vinyl",
            color = OceanThemeColors.accent,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = s.permissionMessage,
            color = OceanThemeColors.muted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onRequestPermission,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = OceanThemeColors.playPill,
                contentColor = OceanThemeColors.soft
            )
        ) {
            Text(text = s.permissionButton, fontSize = 13.sp)
        }
    }
}

@Composable
fun PlayIcon(color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.25f, size.height * 0.15f)
            lineTo(size.width * 0.85f, size.height * 0.50f)
            lineTo(size.width * 0.25f, size.height * 0.85f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun PauseIcon(color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val barWidth = size.width * 0.22f
        val barHeight = size.height * 0.68f
        val top = size.height * 0.16f
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.22f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(4f, 4f)
        )
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.56f, top),
            size = Size(barWidth, barHeight),
            cornerRadius = CornerRadius(4f, 4f)
        )
    }
}

@Composable
fun PrevIcon(color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.18f, size.height * 0.20f),
            size = Size(size.width * 0.13f, size.height * 0.60f),
            cornerRadius = CornerRadius(3f, 3f)
        )
        val path = Path().apply {
            moveTo(size.width * 0.82f, size.height * 0.20f)
            lineTo(size.width * 0.36f, size.height * 0.50f)
            lineTo(size.width * 0.82f, size.height * 0.80f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
fun NextIcon(color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val path = Path().apply {
            moveTo(size.width * 0.18f, size.height * 0.20f)
            lineTo(size.width * 0.64f, size.height * 0.50f)
            lineTo(size.width * 0.18f, size.height * 0.80f)
            close()
        }
        drawPath(path, color = color)
        drawRoundRect(
            color = color,
            topLeft = Offset(size.width * 0.69f, size.height * 0.20f),
            size = Size(size.width * 0.13f, size.height * 0.60f),
            cornerRadius = CornerRadius(3f, 3f)
        )
    }
}

/**
 * 放大落點（自動 / 左上 / 右上 / 左側 / 右側 / 底部）極簡幾何圖示
 */
internal fun DrawScope.drawZoomAnchorGlyph(anchor: ZoomAnchor, color: Color) {
    val sw = 1.6.dp.toPx()
    val w = size.width
    val h = size.height
    if (anchor == ZoomAnchor.AUTO) {
        // 四角星芒代表自動智慧落點
        val cx = w * 0.5f
        val cy = h * 0.5f
        val rOuter = size.minDimension * 0.40f
        val rInner = size.minDimension * 0.14f
        val p = Path().apply {
            moveTo(cx, cy - rOuter)
            quadraticTo(cx, cy, cx + rOuter, cy)
            quadraticTo(cx, cy, cx, cy + rOuter)
            quadraticTo(cx, cy, cx - rOuter, cy)
            quadraticTo(cx, cy, cx, cy - rOuter)
            close()
        }
        drawPath(p, color = color.copy(alpha = 0.22f))
        drawPath(p, color = color, style = Stroke(width = sw, join = StrokeJoin.Round))
        drawCircle(color, radius = rInner * 0.45f, center = Offset(cx, cy))
        return
    }
    // 螢幕外框
    val pad = size.minDimension * 0.14f
    val fw = w - pad * 2f
    val fh = h - pad * 2f
    drawRoundRect(
        color = color.copy(alpha = 0.48f),
        topLeft = Offset(pad, pad),
        size = Size(fw, fh),
        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
        style = Stroke(width = 1.3.dp.toPx())
    )
    val dotR = size.minDimension * 0.145f
    val dotCenter = when (anchor) {
        ZoomAnchor.TOP_LEFT -> Offset(pad + fw * 0.28f, pad + fh * 0.28f)
        ZoomAnchor.TOP_RIGHT -> Offset(pad + fw * 0.72f, pad + fh * 0.28f)
        ZoomAnchor.LEFT -> Offset(pad + fw * 0.25f, pad + fh * 0.50f)
        ZoomAnchor.RIGHT -> Offset(pad + fw * 0.75f, pad + fh * 0.50f)
        ZoomAnchor.BOTTOM -> Offset(pad + fw * 0.50f, pad + fh * 0.74f)
        else -> Offset(w * 0.5f, h * 0.5f)
    }
    drawCircle(color = color, radius = dotR, center = dotCenter)
}

/**
 * 滑桿左側極簡幾何圖示（取代重複中文標籤）
 */
internal fun DrawScope.drawSliderGlyph(label: String, color: Color) {
    val sw = 1.55.dp.toPx()
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    when (label) {
        "大小", "縮放", "鍵縮放", "進度條大小", "按鍵大小", "寬度", "條寬度", "Size", "Zoom", "Bar Width", "Controls Scale" -> {
            // 對角雙向縮放箭頭
            drawLine(color, Offset(w * 0.22f, h * 0.78f), Offset(w * 0.78f, h * 0.22f), sw, StrokeCap.Round)
            val p1 = Path().apply {
                moveTo(w * 0.54f, h * 0.22f)
                lineTo(w * 0.78f, h * 0.22f)
                lineTo(w * 0.78f, h * 0.46f)
            }
            val p2 = Path().apply {
                moveTo(w * 0.46f, h * 0.78f)
                lineTo(w * 0.22f, h * 0.78f)
                lineTo(w * 0.22f, h * 0.54f)
            }
            drawPath(p1, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(p2, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        "左右", "Horizontal" -> {
            // 水平雙向箭頭
            drawLine(color, Offset(w * 0.16f, cy), Offset(w * 0.84f, cy), sw, StrokeCap.Round)
            val p1 = Path().apply {
                moveTo(w * 0.34f, h * 0.30f); lineTo(w * 0.16f, cy); lineTo(w * 0.34f, h * 0.70f)
            }
            val p2 = Path().apply {
                moveTo(w * 0.66f, h * 0.30f); lineTo(w * 0.84f, cy); lineTo(w * 0.66f, h * 0.70f)
            }
            drawPath(p1, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(p2, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        "上下", "鍵上下", "進度條上下", "按鍵上下", "條上下", "Vertical", "Bar Position", "Controls Position" -> {
            // 垂直雙向箭頭
            drawLine(color, Offset(cx, h * 0.16f), Offset(cx, h * 0.84f), sw, StrokeCap.Round)
            val p1 = Path().apply {
                moveTo(w * 0.30f, h * 0.34f); lineTo(cx, h * 0.16f); lineTo(w * 0.70f, h * 0.34f)
            }
            val p2 = Path().apply {
                moveTo(w * 0.30f, h * 0.66f); lineTo(cx, h * 0.84f); lineTo(w * 0.70f, h * 0.66f)
            }
            drawPath(p1, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawPath(p2, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        "角度", "Angle" -> {
            val r = size.minDimension * 0.36f
            drawArc(color, -40f, 260f, false, Offset(cx - r, cy - r), Size(r * 2f, r * 2f), style = Stroke(sw, cap = StrokeCap.Round))
            drawCircle(color, 1.8.dp.toPx(), Offset(cx, cy))
        }
        "邊距", "Margin" -> {
            drawLine(color, Offset(w * 0.18f, h * 0.20f), Offset(w * 0.18f, h * 0.80f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.36f, cy), Offset(w * 0.84f, cy), sw, StrokeCap.Round)
            val p = Path().apply {
                moveTo(w * 0.66f, h * 0.32f); lineTo(w * 0.84f, cy); lineTo(w * 0.66f, h * 0.68f)
            }
            drawPath(p, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        "透明", "Opacity" -> {
            val r = size.minDimension * 0.34f
            drawCircle(color.copy(alpha = 0.35f), r, Offset(cx - r * 0.25f, cy))
            drawCircle(color, r, Offset(cx + r * 0.25f, cy), style = Stroke(sw))
        }
        "間距", "Line Gap" -> {
            drawLine(color, Offset(w * 0.18f, h * 0.24f), Offset(w * 0.82f, h * 0.24f), sw, StrokeCap.Round)
            drawLine(color, Offset(w * 0.18f, h * 0.76f), Offset(w * 0.82f, h * 0.76f), sw, StrokeCap.Round)
            drawLine(color.copy(alpha = 0.65f), Offset(cx, h * 0.38f), Offset(cx, h * 0.62f), sw, StrokeCap.Round)
        }
        "粗細", "Weight" -> {
            drawLine(color.copy(alpha = 0.5f), Offset(w * 0.20f, h * 0.32f), Offset(w * 0.80f, h * 0.32f), 1.1.dp.toPx(), StrokeCap.Round)
            drawLine(color, Offset(w * 0.20f, h * 0.68f), Offset(w * 0.80f, h * 0.68f), 2.8.dp.toPx(), StrokeCap.Round)
        }
        "圈速", "Scrub Speed" -> {
            val r = size.minDimension * 0.36f
            drawCircle(color.copy(alpha = 0.55f), r, Offset(cx, cy), style = Stroke(sw))
            drawLine(color, Offset(cx, cy), Offset(cx + r * 0.55f, cy - r * 0.45f), sw, StrokeCap.Round)
            drawCircle(color, 1.5.dp.toPx(), Offset(cx, cy))
        }
        "震度", "Haptics" -> {
            val p = Path().apply {
                moveTo(w * 0.14f, cy)
                lineTo(w * 0.32f, h * 0.24f)
                lineTo(w * 0.50f, h * 0.76f)
                lineTo(w * 0.68f, h * 0.24f)
                lineTo(w * 0.86f, cy)
            }
            drawPath(p, color, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        "模糊", "Blur" -> {
            drawCircle(color.copy(alpha = 0.25f), size.minDimension * 0.40f, Offset(cx, cy))
            drawCircle(color.copy(alpha = 0.55f), size.minDimension * 0.25f, Offset(cx, cy))
            drawCircle(color, size.minDimension * 0.12f, Offset(cx, cy))
        }
        "暗度", "Dimming" -> {
            val r = size.minDimension * 0.34f
            drawCircle(color, r, Offset(cx, cy), style = Stroke(sw))
            drawArc(color, -90f, 180f, true, Offset(cx - r, cy - r), Size(r * 2f, r * 2f))
        }
        "亮度", "Idle Brightness" -> {
            val r = size.minDimension * 0.19f
            drawCircle(color, r, Offset(cx, cy), style = Stroke(sw))
            for (k in 0 until 8) {
                val a = k * (PI.toFloat() / 4f)
                drawLine(
                    color,
                    Offset(cx + cos(a) * size.minDimension * 0.30f, cy + sin(a) * size.minDimension * 0.30f),
                    Offset(cx + cos(a) * size.minDimension * 0.44f, cy + sin(a) * size.minDimension * 0.44f),
                    1.3.dp.toPx(),
                    StrokeCap.Round
                )
            }
        }
        else -> {
            // 通用進度條/滑桿符號
            drawLine(color, Offset(w * 0.16f, cy), Offset(w * 0.84f, cy), sw, StrokeCap.Round)
            drawCircle(color, 2.4.dp.toPx(), Offset(w * 0.60f, cy))
        }
    }
}


/**
 * 首次開啟與設定頁共用的 Material 3 Expressive 極簡手勢教學彈窗（支援中英雙語）
 */
@Composable
fun GestureGuideDialog(
    theme: VinylThemeColors,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val s = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    val dismissInter = remember { MutableInteractionSource() }
    val dismissPressed by dismissInter.collectIsPressedAsState()
    val dismissScale by animateFloatAsState(
        targetValue = if (dismissPressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "guideDismissScale"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(OledBlack.copy(alpha = 0.72f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .padding(horizontal = 20.dp, vertical = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = theme.surface.copy(alpha = 0.98f),
            modifier = Modifier
                .widthIn(max = 380.dp)
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(theme.trackBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.size(19.dp)) {
                            drawDiscGlyph(theme.accent)
                        }
                    }
                    Text(
                        text = s.guideTitle,
                        color = theme.soft,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Text(
                    text = s.guideSubtitle,
                    color = theme.muted,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    GuideGestureRow(
                        title = s.guideDiscTitle,
                        desc = s.guideDiscDesc,
                        theme = theme
                    ) { drawDiscGlyph(it) }

                    GuideGestureRow(
                        title = s.guideArmTitle,
                        desc = s.guideArmDesc,
                        theme = theme
                    ) { drawTonearmGlyph(it) }

                    GuideGestureRow(
                        title = s.guideTitleTitle,
                        desc = s.guideTitleDesc,
                        theme = theme
                    ) { drawTitleGlyph(it) }

                    GuideGestureRow(
                        title = s.guideScrubTitle,
                        desc = s.guideScrubDesc,
                        theme = theme
                    ) { drawGestureGlyph(it) }
                }

                Spacer(modifier = Modifier.height(2.dp))

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .scale(dismissScale)
                        .clip(CircleShape)
                        .background(theme.accent)
                        .clickable(interactionSource = dismissInter, indication = null) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onDismiss()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = s.guideGotIt,
                        color = OledBlack,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun GuideGestureRow(
    title: String,
    desc: String,
    theme: VinylThemeColors,
    drawGlyph: DrawScope.(Color) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(theme.trackBg.copy(alpha = 0.72f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(theme.playPill),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(18.dp)) {
                drawGlyph(theme.accent)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                color = theme.soft,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = desc,
                color = theme.muted,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}
