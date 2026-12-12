package com.example.quietvinyl

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * 計算觸控點是否落在唱臂（軸心到唱頭針尖的線段範圍內），供主畫布統一分流長按與拖曳手勢
 */
fun isPointOnTonearm(
    touch: Offset,
    discCenterX: Float,
    discCenterY: Float,
    discSizePx: Int,
    anchorAngleDeg: Float,
    tonearmScale: Float,
    progress: Float,
    isEngaged: Boolean,
    hitRadiusPx: Float,
    actualSwingOverride: Float? = null
): Boolean {
    val radius = (discSizePx / 2f).coerceAtLeast(1f)
    val s = tonearmScale.coerceIn(0.5f, 1.6f)
    val anchorRad = anchorAngleDeg * (PI.toFloat() / 180f)
    val orbitRadius = radius * 1.02f
    val pivotX = discCenterX + orbitRadius * cos(anchorRad)
    val pivotY = discCenterY + orbitRadius * sin(anchorRad)

    val swingOffset = actualSwingOverride
        ?: if (isEngaged) (60f - 30f * progress.coerceIn(0f, 1f)) else 106f
    val armAngleDeg = anchorAngleDeg + 180f + swingOffset
    val armRad = armAngleDeg * (PI.toFloat() / 180f)
    val armLength = radius * 0.62f * s
    val tipX = pivotX + armLength * cos(armRad)
    val tipY = pivotY + armLength * sin(armRad)

    // 延伸涵蓋唱頭針尖，讓手指抓住唱頭也能流暢拖曳
    val headRad = (armAngleDeg - 22f) * (PI.toFloat() / 180f)
    val headLen = (radius * 0.11f * s).coerceIn(10f, 70f)
    val endX = tipX + headLen * 0.65f * cos(headRad)
    val endY = tipY + headLen * 0.65f * sin(headRad)

    val dx = endX - pivotX
    val dy = endY - pivotY
    val lenSq = dx * dx + dy * dy
    val t = if (lenSq > 0f) {
        (((touch.x - pivotX) * dx + (touch.y - pivotY) * dy) / lenSq).coerceIn(0f, 1f)
    } else {
        0f
    }
    val projX = pivotX + t * dx
    val projY = pivotY + t * dy
    val distSq = (touch.x - projX) * (touch.x - projX) + (touch.y - projY) * (touch.y - projY)
    return distSq <= hitRadiusPx * hitRadiusPx
}

/**
 * 依手指座標與唱臂軸心的夾角，反算對應的曲目進度百分比 (0f..1f)
 */
fun computeTonearmProgressFromPoint(
    touch: Offset,
    discCenterX: Float,
    discCenterY: Float,
    discSizePx: Int,
    anchorAngleDeg: Float
): Float? {
    val radius = (discSizePx / 2f).coerceAtLeast(1f)
    val anchorRad = anchorAngleDeg * (PI.toFloat() / 180f)
    val orbitRadius = radius * 1.02f
    val pivotX = discCenterX + orbitRadius * cos(anchorRad)
    val pivotY = discCenterY + orbitRadius * sin(anchorRad)

    if (hypot(touch.x - pivotX, touch.y - pivotY) < 14f) return null

    val pointerDeg = atan2(touch.y - pivotY, touch.x - pivotX) * (180f / PI.toFloat())
    var diff = ((pointerDeg - (anchorAngleDeg + 180f)) % 360f + 360f) % 360f
    if (diff > 270f) diff -= 360f
    return ((60f - diff) / 30f).coerceIn(0f, 1f)
}

/**
 * 360° 軌道消光深色唱臂（純視覺層，絕不攔截底下畫布手勢）
 */
@Composable
fun VinylTonearmOverlay(
    discCenterX: Float,
    discCenterY: Float,
    discSizePx: Int,
    anchorAngleDeg: Float,
    tonearmScale: Float,
    progress: Float,
    isEngaged: Boolean,
    isEditing: Boolean,
    theme: VinylThemeColors,
    alpha: Float,
    isDraggingArm: Boolean = false,
    onTonearmLanded: (() -> Unit)? = null
) {
    val animatedAnchorDeg by animateFloatAsState(
        targetValue = anchorAngleDeg,
        animationSpec = spring(
            dampingRatio = if (isEditing) Spring.DampingRatioNoBouncy else Spring.DampingRatioLowBouncy,
            stiffness = if (isEditing) Spring.StiffnessHigh else Spring.StiffnessLow
        ),
        label = "tonearmOrbit"
    )

    val animatedScale by animateFloatAsState(
        targetValue = tonearmScale.coerceIn(0.5f, 1.6f),
        animationSpec = spring(
            dampingRatio = if (isEditing) Spring.DampingRatioNoBouncy else Spring.DampingRatioMediumBouncy,
            stiffness = if (isEditing) Spring.StiffnessHigh else Spring.StiffnessLow
        ),
        label = "tonearmScale"
    )

    val clampedProgress = progress.coerceIn(0f, 1f)
    val targetSwingOffset = if (isEngaged) (60f - 30f * clampedProgress) else 106f

    val animatedSwingOffset by animateFloatAsState(
        targetValue = targetSwingOffset,
        animationSpec = spring(
            dampingRatio = if (isDraggingArm) 0.94f else Spring.DampingRatioLowBouncy,
            stiffness = if (isDraggingArm) 380f else Spring.StiffnessLow
        ),
        label = "tonearmSwing"
    )

    val latestOnLanded by rememberUpdatedState(onTonearmLanded)
    var wasLanded by remember { mutableStateOf(isEngaged) }
    LaunchedEffect(isEngaged, isDraggingArm, animatedSwingOffset) {
        if (isEngaged && !isDraggingArm) {
            if (!wasLanded && abs(animatedSwingOffset - targetSwingOffset) < 3.5f) {
                wasLanded = true
                latestOnLanded?.invoke()
            }
        } else if (!isEngaged && animatedSwingOffset > 78f) {
            wasLanded = false
        }
    }

    val radius = (discSizePx / 2f).coerceAtLeast(1f)
    val anchorRad = animatedAnchorDeg * (PI.toFloat() / 180f)
    val orbitRadius = radius * 1.02f
    val pivotX = discCenterX + orbitRadius * cos(anchorRad)
    val pivotY = discCenterY + orbitRadius * sin(anchorRad)

    val armAngleDeg = animatedAnchorDeg + 180f + animatedSwingOffset
    val armRad = armAngleDeg * (PI.toFloat() / 180f)
    val armLength = radius * 0.62f * animatedScale

    val tipX = pivotX + armLength * cos(armRad)
    val tipY = pivotY + armLength * sin(armRad)

    val matteBase = lerp(Color(0xFF14161A), theme.surface, 0.40f)
    val matteShaft = lerp(Color(0xFF2B3038), theme.accent, 0.16f)
    val matteCounterweight = lerp(Color(0xFF1D2128), theme.discLight, 0.35f)
    val matteHeadshell = lerp(Color(0xFF343A44), theme.accent, 0.22f)
    val subtleRim = theme.accent.copy(alpha = 0.26f)
    val dimPin = theme.accent.copy(alpha = 0.42f)

    Canvas(modifier = Modifier.fillMaxSize()) {
        val a = alpha.coerceIn(0f, 1f)
        val pivot = Offset(pivotX, pivotY)
        val tip = Offset(tipX, tipY)

        val headRad = (armAngleDeg - 22f) * (PI.toFloat() / 180f)
        val headLen = (radius * 0.11f * animatedScale).coerceIn(10.dp.toPx(), 26.dp.toPx())
        val headStart = Offset(
            x = tipX - headLen * 0.35f * cos(headRad),
            y = tipY - headLen * 0.35f * sin(headRad)
        )
        val headEnd = Offset(
            x = tipX + headLen * 0.65f * cos(headRad),
            y = tipY + headLen * 0.65f * sin(headRad)
        )

        // 1. 柔和投影
        val shadowOffset = Offset(1.5.dp.toPx(), 2.5.dp.toPx())
        drawLine(
            color = OledBlack.copy(alpha = 0.72f * a),
            start = pivot + shadowOffset,
            end = tip + shadowOffset,
            strokeWidth = (2.8.dp * animatedScale).toPx(),
            cap = StrokeCap.Round
        )

        // 2. 深消光唱臂桿身
        drawLine(
            color = matteShaft.copy(alpha = 0.92f * a),
            start = pivot,
            end = tip,
            strokeWidth = (2.2.dp * animatedScale).toPx(),
            cap = StrokeCap.Round
        )

        // 3. 尾端霧黑配重塊
        val tailLen = (radius * 0.11f * animatedScale).coerceIn(7.dp.toPx(), 18.dp.toPx())
        val tailEnd = Offset(
            x = pivotX - tailLen * cos(armRad),
            y = pivotY - tailLen * sin(armRad)
        )
        drawLine(
            color = matteCounterweight.copy(alpha = 0.95f * a),
            start = pivot,
            end = tailEnd,
            strokeWidth = (3.8.dp * animatedScale).toPx(),
            cap = StrokeCap.Round
        )

        // 4. 軸心底座
        val baseRadius = (radius * 0.085f * animatedScale).coerceIn(7.dp.toPx(), 18.dp.toPx())
        drawCircle(
            color = matteBase.copy(alpha = 0.96f * a),
            radius = baseRadius,
            center = pivot
        )
        drawCircle(
            color = subtleRim.copy(alpha = subtleRim.alpha * a),
            radius = baseRadius,
            center = pivot,
            style = Stroke(width = 1.1.dp.toPx())
        )
        drawCircle(
            color = matteShaft.copy(alpha = 0.85f * a),
            radius = baseRadius * 0.34f,
            center = pivot
        )

        // 5. 深金屬唱頭＋唱針點
        drawLine(
            color = matteHeadshell.copy(alpha = 0.95f * a),
            start = headStart,
            end = headEnd,
            strokeWidth = (3.8.dp * animatedScale).toPx(),
            cap = StrokeCap.Round
        )
        if (isEngaged) {
            drawCircle(
                color = dimPin.copy(alpha = dimPin.alpha * a),
                radius = (1.8.dp * animatedScale).toPx(),
                center = headEnd
            )
        }
    }
}