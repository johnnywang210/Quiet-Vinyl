package com.example.quietvinyl

import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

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

/**
 * 單一 Canvas 實體感黑膠唱片：
 * - 內建原生高斯模糊柔影（BlurMaskFilter），零階梯斷層、自然融入任何背景
 * - 100% 不透明實體繪製，搭配硬體亮度防燒屏，唱片與封面永遠保持同一物理質感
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
    onLongPress: (() -> Unit)? = null
) {
    val latestLongPress by rememberUpdatedState(onLongPress)
    val artClipPath = remember { Path() }
    val dimFactor = alpha.coerceIn(0f, 1f)

    // 快取原生高斯陰影畫筆與濾鏡，避免 120Hz 旋轉時重複分配記憶體
    val discShadowPaint = remember {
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

        // 1. 原生高斯模糊柔影（僅在開啟專輯背景時繪製，純自然羽化無斷層）
        if (showSoftShadow) {
            val blurPx = (diameter * 0.085f).coerceIn(14.dp.toPx(), 42.dp.toPx())
            if (abs(blurPx - shadowCache.lastBlurPx) > 0.5f) {
                shadowCache.lastBlurPx = blurPx
                shadowCache.filter = BlurMaskFilter(blurPx, BlurMaskFilter.Blur.NORMAL)
            }
            val offsetY = (diameter * 0.025f).coerceIn(4.dp.toPx(), 11.dp.toPx())
            discShadowPaint.color = OledBlack.copy(alpha = 0.42f * dimFactor).toArgb()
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

        // 2. 不透明黑膠底盤漸層
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to theme.discDark,
                    0.56f to theme.discMid,
                    0.74f to theme.discLight,
                    0.88f to theme.discMid,
                    1.00f to theme.discDark
                ),
                center = center,
                radius = radius
            ),
            radius = radius,
            center = center
        )

        // 3. 固定角度對角反光（模擬真實黑膠溝槽承接環境光澤）
        drawCircle(
            brush = Brush.sweepGradient(
                colorStops = arrayOf(
                    0.00f to Color.Transparent,
                    0.10f to theme.accent.copy(alpha = 0.16f),
                    0.20f to Color.Transparent,
                    0.50f to Color.Transparent,
                    0.60f to theme.accent.copy(alpha = 0.14f),
                    0.70f to Color.Transparent,
                    1.00f to Color.Transparent
                ),
                center = center
            ),
            radius = radius,
            center = center
        )

        // 4. 外框高光與細緻溝槽紋理
        drawCircle(
            color = theme.accent.copy(alpha = 0.30f),
            radius = (radius - 0.6.dp.toPx()).coerceAtLeast(1f),
            center = center,
            style = Stroke(width = 1.2.dp.toPx())
        )

        listOf(0.93f, 0.87f, 0.81f, 0.75f, 0.69f, 0.63f).forEach { factor ->
            drawCircle(
                color = theme.accent.copy(alpha = 0.11f),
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

        // 6. 隨唱盤旋轉的中央專輯封面
        rotate(degrees = rotationProvider(), pivot = center) {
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

/**
 * 長按歌名喚出的 Material 3 Expressive「排版微調」工作台
 * - 依目前螢幕寬高動態展開滑桿範圍，所有小組件皆可自由移動到螢幕頂端或底部
 */
@Composable
fun CustomizationPanel(
    theme: VinylThemeColors,
    profileKey: LayoutProfileKey,
    tuning: LayoutTuning,
    currentZoomAnchor: String,
    screenWidthDp: Float,
    screenHeightDp: Float,
    onSelectZoomAnchor: (ZoomAnchor) -> Unit,
    onUpdateTuning: (LayoutTuning) -> Unit,
    onResetCategory: (Int) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var layoutCategory by remember { mutableIntStateOf(0) }   // 0 = 唱片, 1 = 唱臂, 2 = 歌名, 3 = 按鍵
    var dockAtTop by remember { mutableStateOf(true) }

    val discMaxX = (screenWidthDp * 0.65f).coerceAtLeast(160f)
    val discMaxY = (screenHeightDp * 0.65f).coerceAtLeast(180f)
    val titleRangeY = (screenHeightDp * 0.78f).coerceAtLeast(220f)
    val seekMinY = -(screenHeightDp * 0.35f).coerceAtLeast(120f)
    val seekMaxY = (screenHeightDp * 0.90f).coerceAtLeast(240f)
    val ctrlMinY = -(screenHeightDp * 0.30f).coerceAtLeast(100f)
    val ctrlMaxY = (screenHeightDp * 0.92f).coerceAtLeast(240f)
    val marginMaxX = (screenWidthDp * 0.42f).coerceAtLeast(60f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        contentAlignment = if (dockAtTop) Alignment.TopCenter else Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = theme.surface.copy(alpha = 0.96f),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 370.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val titleLabel = if (profileKey.isZoomed) {
                        "排版 · ${profileKey.displayName}（${ZoomAnchor.fromId(currentZoomAnchor).label}）"
                    } else {
                        "排版 · ${profileKey.displayName}"
                    }
                    Text(
                        text = titleLabel,
                        color = theme.soft,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExpressiveChip(if (dockAtTop) "↓ 置底" else "↑ 置頂", false, theme) {
                            dockAtTop = !dockAtTop
                        }
                        ExpressiveChip("完成", true, theme, emphasized = true, onClick = onClose)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("唱片", "唱臂", "歌名", "按鍵").forEachIndexed { idx, label ->
                        ExpressiveChip(
                            text = label,
                            selected = layoutCategory == idx,
                            theme = theme,
                            modifier = Modifier.weight(1f),
                            onClick = { layoutCategory = idx }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                when (layoutCategory) {
                    0 -> {
                        Text(
                            text = "放大落點（唱片飛向位置）",
                            color = theme.soft.copy(alpha = 0.9f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                        ZoomAnchor.entries.chunked(3).forEachIndexed { rowIdx, rowItems ->
                            if (rowIdx > 0) Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                rowItems.forEach { anchor ->
                                    ExpressiveChip(
                                        text = anchor.label,
                                        selected = currentZoomAnchor == anchor.id,
                                        theme = theme,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSelectZoomAnchor(anchor)
                                        }
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        ExpressiveSlider(
                            label = "大小",
                            value = tuning.discScale,
                            range = 0.40f..1.80f,
                            valueText = String.format(Locale.US, "%.2fx", tuning.discScale),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(discScale = it)) }
                        )
                        ExpressiveSlider(
                            label = "左右",
                            value = tuning.discOffsetX,
                            range = -discMaxX..discMaxX,
                            valueText = String.format(Locale.US, "%+.0f", tuning.discOffsetX),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(discOffsetX = it)) }
                        )
                        ExpressiveSlider(
                            label = "上下",
                            value = tuning.discOffsetY,
                            range = -discMaxY..discMaxY,
                            valueText = String.format(Locale.US, "%+.0f", tuning.discOffsetY),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(discOffsetY = it)) }
                        )
                    }

                    1 -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "顯示極簡唱臂",
                                color = theme.soft,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            ExpressiveToggle(
                                checked = tuning.tonearmEnabled,
                                theme = theme,
                                onToggle = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onUpdateTuning(tuning.copy(tonearmEnabled = !tuning.tonearmEnabled))
                                }
                            )
                        }
                        ExpressiveSlider(
                            label = "角度",
                            value = tuning.tonearmAngleDeg,
                            range = 0f..360f,
                            valueText = String.format(Locale.US, "%.0f°", tuning.tonearmAngleDeg),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(tonearmAngleDeg = it)) }
                        )
                        ExpressiveSlider(
                            label = "大小",
                            value = tuning.tonearmScale,
                            range = 0.50f..1.60f,
                            valueText = String.format(Locale.US, "%.2fx", tuning.tonearmScale),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(tonearmScale = it)) }
                        )
                    }

                    2 -> {
                        ExpressiveSlider(
                            label = "上下",
                            value = tuning.titleOffsetY,
                            range = -titleRangeY..titleRangeY,
                            valueText = String.format(Locale.US, "%+.0f", tuning.titleOffsetY),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(titleOffsetY = it)) }
                        )
                        ExpressiveSlider(
                            label = "字體",
                            value = tuning.titleScale,
                            range = 0.55f..1.80f,
                            valueText = String.format(Locale.US, "%.2fx", tuning.titleScale),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(titleScale = it)) }
                        )
                        ExpressiveSlider(
                            label = "邊距",
                            value = tuning.marginOffsetX,
                            range = -20f..marginMaxX,
                            valueText = String.format(Locale.US, "%+.0f", tuning.marginOffsetX),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(marginOffsetX = it)) }
                        )
                    }

                    else -> {
                        ExpressiveSlider(
                            label = "條上下",
                            value = tuning.seekOffsetY,
                            range = seekMinY..seekMaxY,
                            valueText = String.format(Locale.US, "%+.0f", tuning.seekOffsetY),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(seekOffsetY = it)) }
                        )
                        ExpressiveSlider(
                            label = "條寬度",
                            value = tuning.seekWidthScale,
                            range = 0.30f..1.60f,
                            valueText = String.format(Locale.US, "%.2fx", tuning.seekWidthScale),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(seekWidthScale = it)) }
                        )
                        ExpressiveSlider(
                            label = "鍵上下",
                            value = tuning.controlsOffsetY,
                            range = ctrlMinY..ctrlMaxY,
                            valueText = String.format(Locale.US, "%+.0f", tuning.controlsOffsetY),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(controlsOffsetY = it)) }
                        )
                        ExpressiveSlider(
                            label = "鍵縮放",
                            value = tuning.controlsScale,
                            range = 0.65f..1.50f,
                            valueText = String.format(Locale.US, "%.2fx", tuning.controlsScale),
                            theme = theme,
                            onValueChange = { onUpdateTuning(tuning.copy(controlsScale = it)) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    val resetLabel = when (layoutCategory) {
                        0 -> "重置唱片位置"
                        1 -> "重置唱臂設定"
                        2 -> "重置歌名設定"
                        else -> "重置按鍵與進度條"
                    }
                    Text(
                        text = resetLabel,
                        color = theme.accent,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(theme.trackBg.copy(alpha = 0.8f))
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onResetCategory(layoutCategory)
                            }
                            .padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun ExpressiveChip(
    text: String,
    selected: Boolean,
    theme: VinylThemeColors,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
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
            fontWeight = if (selected || emphasized) FontWeight.SemiBold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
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
    onValueChange: (Float) -> Unit
) {
    val latestOnChange by rememberUpdatedState(onValueChange)
    var isDragging by remember { mutableStateOf(false) }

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
            .height(32.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = theme.soft.copy(alpha = 0.9f),
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.width(42.dp)
        )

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
                            val r = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            latestOnChange(range.start + span * r)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val r = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            latestOnChange(range.start + span * r)
                        },
                        onDragEnd = { isDragging = false },
                        onDragCancel = { isDragging = false }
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

        Text(
            text = valueText,
            color = theme.muted,
            fontSize = 11.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.width(42.dp)
        )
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
 * 附帶單層原生高斯模糊微柔影的進度條（無斷層，壓在唱片或亮封面上自然清晰）
 */
@Composable
fun SeekableProgressBar(
    progress: Float,
    isDragging: Boolean,
    enabled: Boolean,
    theme: VinylThemeColors,
    modifier: Modifier = Modifier,
    onDragStart: (Float) -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: (Float) -> Unit
) {
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDrag by rememberUpdatedState(onDrag)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 6.dp else 3.5.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "trackHeight"
    )
    val thumbRadius by animateDpAsState(
        targetValue = if (isDragging) 6.5.dp else 0.dp,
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
            .height(26.dp)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures { offset ->
                    val ratio = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    latestOnDragEnd(ratio)
                }
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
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

            // 單層原生高斯模糊微柔影：純自然羽化、零階梯斷層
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
                    color = theme.accent.copy(alpha = if (isDragging) 1f else 0.88f),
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
            text = "請開啟「通知讀取權限」\n以同步背景音樂播放（Spotify、YT Music 等）",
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
            Text(text = "前往開啟權限", fontSize = 13.sp)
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