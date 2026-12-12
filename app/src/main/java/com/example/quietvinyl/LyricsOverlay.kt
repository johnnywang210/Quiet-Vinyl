package com.example.quietvinyl

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 四層非對稱滾動同步歌詞：
 * - 外框固定預留主句 2 行高度（reservedStageH），任何時候總高度不變、絕不往上擠壓歌名或唱片
 * - 內部由上往下緊湊排列：單行時依間距貼緊（多出的 1 行預留空間藏在最底部），折成 2 行時僅順滑往下推開下句
 */
@Composable
fun SyncedLyricsOverlay(
    lyrics: LyricsData,
    activeIndex: Int,
    scale: Float,
    baseAlpha: Float,
    lineGapDp: Float,
    fontWeightValue: Int,
    alignBias: Float,
    textAlign: TextAlign,
    theme: VinylThemeColors,
    textShadow: Shadow?,
    uiScale: Float = 1f,
    modifier: Modifier = Modifier
) {
    val safeScale = scale.coerceIn(0.60f, 1.60f)
    val safeUiScale = uiScale.coerceIn(0.72f, 2.40f)
    val safeAlpha = baseAlpha.coerceIn(0f, 1f)
    val gap = lineGapDp.coerceIn(0f, 36f) * safeUiScale
    val mainWeight = FontWeight(fontWeightValue.coerceIn(300, 900))
    val subWeight = FontWeight((fontWeightValue - 200).coerceIn(200, 700))

    val baseFontSp = 20f * safeScale * safeUiScale
    val activeLineHeightSp = baseFontSp * 1.34f
    val singleLineHeightSp = baseFontSp * 1.42f
    val pivotX = ((alignBias + 1f) / 2f).coerceIn(0f, 1f)

    // 追蹤當前主句是否折成兩行，僅調整內部下句位置，不改變外框總高度
    var isActiveTwoLine by remember(lyrics, activeIndex) { mutableStateOf(false) }

    val hPrev = baseFontSp * 1.24f * 0.76f
    val hCurrActual = baseFontSp * (if (isActiveTwoLine) 2.58f else 1.28f)
    val hCurrReserved = baseFontSp * 2.58f
    val hNext = baseFontSp * 1.24f * 0.76f
    val hNext2 = baseFontSp * 1.24f * 0.56f
    val gapBottom = gap * 0.85f

    val yPrev = hPrev / 2f
    val yCurr = hPrev + gap + hCurrActual / 2f
    val yNext = hPrev + gap + hCurrActual + gap + hNext / 2f
    val yNext2 = hPrev + gap + hCurrActual + gap + hNext + gapBottom + hNext2 / 2f
    val reservedStageH = hPrev + gap + hCurrReserved + gap + hNext + gapBottom + hNext2

    val animatedStageHeight by animateDpAsState(
        targetValue = reservedStageH.dp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 280f),
        label = "lyricsStageH"
    )

    val startIdx = (activeIndex - 2).coerceAtLeast(0)
    val endIdx = (activeIndex + 3).coerceAtMost(lyrics.lines.lastIndex)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(animatedStageHeight)
            .graphicsLayer { clip = false },
        contentAlignment = BiasAlignment(horizontalBias = alignBias, verticalBias = -1f)
    ) {
        if (startIdx <= endIdx) {
            for (idx in startIdx..endIdx) {
                key(idx) {
                    val rel = idx - activeIndex
                    val line = lyrics.lines[idx]
                    val isActive = rel == 0

                    val targetCenterY = when {
                        rel <= -2 -> (-hPrev / 2f - gap).dp
                        rel == -1 -> yPrev.dp
                        rel == 0 -> yCurr.dp
                        rel == 1 -> yNext.dp
                        rel == 2 -> yNext2.dp
                        else -> (reservedStageH + hNext2 / 2f + gapBottom).dp
                    }

                    val targetScale = when (rel) {
                        0 -> 1.00f
                        -1, 1 -> 0.76f
                        2 -> 0.56f
                        else -> 0.48f
                    }

                    val targetAlpha = when (rel) {
                        0 -> 0.98f * safeAlpha
                        -1 -> 0.46f * safeAlpha
                        1 -> 0.48f * safeAlpha
                        2 -> 0.28f * safeAlpha
                        else -> 0f
                    }

                    val animCenterY by animateDpAsState(
                        targetValue = targetCenterY,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 240f),
                        label = "lyricY_$idx"
                    )
                    val animScale by animateFloatAsState(
                        targetValue = targetScale,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = 260f
                        ),
                        label = "lyricScale_$idx"
                    )
                    val animAlpha by animateFloatAsState(
                        targetValue = targetAlpha,
                        animationSpec = tween(durationMillis = 280),
                        label = "lyricAlpha_$idx"
                    )

                    val slotBoxHeight = (baseFontSp * 3.1f).dp

                    if (animAlpha > 0.004f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(slotBoxHeight)
                                .offset(y = animCenterY - slotBoxHeight / 2f)
                                .graphicsLayer {
                                    scaleX = animScale
                                    scaleY = animScale
                                    alpha = animAlpha
                                    clip = false
                                    transformOrigin = TransformOrigin(pivotX, 0.5f)
                                },
                            contentAlignment = BiasAlignment(horizontalBias = alignBias, verticalBias = 0f)
                        ) {
                            Text(
                                text = line.text,
                                color = if (isActive) theme.soft else theme.soft.copy(alpha = 0.94f),
                                fontSize = baseFontSp.sp,
                                lineHeight = if (isActive) activeLineHeightSp.sp else singleLineHeightSp.sp,
                                fontWeight = if (isActive) mainWeight else subWeight,
                                maxLines = if (isActive) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = textAlign,
                                style = TextStyle(shadow = textShadow),
                                onTextLayout = { layoutResult ->
                                    if (isActive) {
                                        isActiveTwoLine = layoutResult.lineCount > 1
                                    }
                                },
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
