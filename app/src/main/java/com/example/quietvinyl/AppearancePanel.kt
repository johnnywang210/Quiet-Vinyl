package com.example.quietvinyl

import android.content.SharedPreferences
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

data class BurnInConfig(
    val enabled: Boolean = true,
    val idleBrightness: Float = 0.16f,
    val pureBlackIdle: Boolean = false
)

object BurnInStorage {
    fun load(prefs: SharedPreferences): BurnInConfig = BurnInConfig(
        enabled = prefs.getBoolean("burnin_enabled", true),
        idleBrightness = prefs.getFloat("burnin_brightness", 0.16f).coerceIn(0.02f, 0.85f),
        pureBlackIdle = prefs.getBoolean("burnin_pure_black", false)
    )

    fun save(prefs: SharedPreferences, config: BurnInConfig) {
        prefs.edit()
            .putBoolean("burnin_enabled", config.enabled)
            .putFloat("burnin_brightness", config.idleBrightness)
            .putBoolean("burnin_pure_black", config.pureBlackIdle)
            .apply()
    }
}

private fun DrawScope.drawBackgroundGlyph(color: Color) {
    val w = size.width
    val h = size.height
    drawRoundRect(
        color = color,
        topLeft = Offset(w * 0.17f, h * 0.21f),
        size = Size(w * 0.66f, h * 0.58f),
        cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
        style = Stroke(width = w * 0.088f)
    )
    drawCircle(color = color, radius = w * 0.062f, center = Offset(w * 0.38f, h * 0.40f))
    val p = Path().apply {
        moveTo(w * 0.24f, h * 0.69f)
        lineTo(w * 0.43f, h * 0.50f)
        lineTo(w * 0.56f, h * 0.62f)
        lineTo(w * 0.66f, h * 0.53f)
        lineTo(w * 0.77f, h * 0.69f)
    }
    drawPath(p, color = color, style = Stroke(width = w * 0.082f, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawPaletteGlyph(color: Color) {
    val w = size.width
    val h = size.height
    val dotR = w * 0.095f
    drawCircle(color, dotR, Offset(w * 0.50f, h * 0.27f))
    drawCircle(color, dotR, Offset(w * 0.73f, h * 0.50f))
    drawCircle(color, dotR, Offset(w * 0.50f, h * 0.73f))
    drawCircle(color, dotR, Offset(w * 0.27f, h * 0.50f))
}

private fun DrawScope.drawShieldGlyph(color: Color) {
    val w = size.width
    val h = size.height
    val p = Path().apply {
        moveTo(w * 0.50f, h * 0.16f)
        lineTo(w * 0.77f, h * 0.27f)
        lineTo(w * 0.77f, h * 0.49f)
        cubicTo(w * 0.77f, h * 0.67f, w * 0.65f, h * 0.81f, w * 0.50f, h * 0.87f)
        cubicTo(w * 0.35f, h * 0.81f, w * 0.23f, h * 0.67f, w * 0.23f, h * 0.49f)
        lineTo(w * 0.23f, h * 0.27f)
        close()
    }
    drawPath(p, color = color, style = Stroke(width = w * 0.088f, join = StrokeJoin.Round))
    drawCircle(color = color.copy(alpha = 0.82f), radius = w * 0.088f, center = Offset(w * 0.50f, h * 0.50f))
}

/**
 * 長按唱臂喚出的 Material 3 Expressive「外觀與護屏」面板（對齊網頁版 v21）
 */
@Composable
fun AppearancePanel(
    theme: VinylThemeColors,
    selectedThemeId: String,
    bgConfig: BackgroundConfig,
    burnInConfig: BurnInConfig,
    isPreviewingBrightness: Boolean,
    onSelectTheme: (String) -> Unit,
    onUpdateBg: (BackgroundConfig) -> Unit,
    onResetBg: () -> Unit,
    onUpdateBurnIn: (BurnInConfig) -> Unit,
    onPreviewBrightness: () -> Unit,
    hdArtEnabled: Boolean,
    onToggleHdArt: (Boolean) -> Unit,
    onClose: () -> Unit,
    pureViewEnabled: Boolean = false,
    onTogglePureView: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var activeTab by remember { mutableIntStateOf(0) }     // 0 = 背景, 1 = 配色, 2 = 護屏
    var bgCategory by remember { mutableIntStateOf(0) }    // 0 = 質感, 1 = 取景
    var dockAtTop by remember { mutableStateOf(false) }
    var activeScrubId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(activeTab, bgCategory) {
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
        label = "appPanelBg"
    )
    val chromeAlpha by animateFloatAsState(
        targetValue = if (isScrubbing) 0f else 1f,
        animationSpec = tween(durationMillis = 340, easing = GentleEase),
        label = "appChromeAlpha"
    )

    val selectedPreset = remember(selectedThemeId) {
        ThemePresets.firstOrNull { it.id == selectedThemeId } ?: ThemePresets.first()
    }
    val tabTitle = when (activeTab) {
        0 -> "背景"
        1 -> "配色"
        else -> "護屏"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 14.dp),
        contentAlignment = if (dockAtTop) Alignment.TopCenter else Alignment.BottomCenter
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = panelBgColor,
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 376.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {}
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // 頂部標題與無文字純圖標操作鍵
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = chromeAlpha },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tabTitle,
                        color = theme.soft,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    PanelHeaderIconButtons(
                        dockAtTop = dockAtTop,
                        theme = theme,
                        onToggleDock = { if (!isScrubbing) dockAtTop = !dockAtTop },
                        onClose = { if (!isScrubbing) onClose() }
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 3 格 Material 3 Expressive 形變純圖標分頁列：背景 / 配色 / 護屏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .graphicsLayer { alpha = chromeAlpha },
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    ExpressiveIconTab(activeTab == 0, theme, {
                        if (!isScrubbing) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeTab = 0
                        }
                    }) { drawBackgroundGlyph(it) }

                    ExpressiveIconTab(activeTab == 1, theme, {
                        if (!isScrubbing) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeTab = 1
                        }
                    }) { drawPaletteGlyph(it) }

                    ExpressiveIconTab(activeTab == 2, theme, {
                        if (!isScrubbing) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeTab = 2
                        }
                    }) { drawShieldGlyph(it) }
                }

                Spacer(modifier = Modifier.height(10.dp))

                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        (fadeIn(tween(180)) + scaleIn(
                            initialScale = 0.96f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
                        )) togetherWith fadeOut(tween(120))
                    },
                    label = "appearanceTabSwitch"
                ) { tab ->
                    when (tab) {
                        0 -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer { alpha = chromeAlpha },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "專輯背景",
                                            color = theme.soft,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        ExpressiveToggle(
                                            checked = bgConfig.enabled,
                                            theme = theme,
                                            onToggle = {
                                                if (!isScrubbing) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onUpdateBg(bgConfig.copy(enabled = !bgConfig.enabled))
                                                }
                                            }
                                        )
                                    }

                                    Text(
                                        text = "重置背景",
                                        color = theme.accent,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(theme.trackBg.copy(alpha = 0.8f))
                                            .clickable {
                                                if (!isScrubbing) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onResetBg()
                                                }
                                            }
                                            .padding(horizontal = 10.dp, vertical = 3.dp)
                                    )
                                }

                                if (bgConfig.enabled) {
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .graphicsLayer { alpha = chromeAlpha },
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        ExpressiveChip(
                                            text = "質感",
                                            selected = bgCategory == 0,
                                            theme = theme,
                                            modifier = Modifier.weight(1f),
                                            onClick = { if (!isScrubbing) bgCategory = 0 }
                                        )
                                        ExpressiveChip(
                                            text = "取景比例",
                                            selected = bgCategory == 1,
                                            theme = theme,
                                            modifier = Modifier.weight(1f),
                                            onClick = { if (!isScrubbing) bgCategory = 1 }
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    if (bgCategory == 0) {
                                        ExpressiveSlider(
                                            label = "模糊",
                                            value = bgConfig.blurDp,
                                            range = 0f..100f,
                                            valueText = if (bgConfig.blurDp < 1f) "無" else String.format(Locale.US, "%.0f", bgConfig.blurDp),
                                            theme = theme,
                                            activeScrubId = activeScrubId,
                                            hiddenAlpha = chromeAlpha,
                                            onScrubStateChange = { dragging ->
                                                activeScrubId = if (dragging) "模糊" else if (activeScrubId == "模糊") null else activeScrubId
                                            },
                                            onValueChange = { onUpdateBg(bgConfig.copy(blurDp = it)) }
                                        )
                                        ExpressiveSlider(
                                            label = "暗度",
                                            value = bgConfig.darkness,
                                            range = 0f..0.95f,
                                            valueText = String.format(Locale.US, "%.0f%%", bgConfig.darkness * 100f),
                                            theme = theme,
                                            activeScrubId = activeScrubId,
                                            hiddenAlpha = chromeAlpha,
                                            onScrubStateChange = { dragging ->
                                                activeScrubId = if (dragging) "暗度" else if (activeScrubId == "暗度") null else activeScrubId
                                            },
                                            onValueChange = { onUpdateBg(bgConfig.copy(darkness = it)) }
                                        )
                                    } else {
                                        ExpressiveSlider(
                                            label = "縮放",
                                            value = bgConfig.zoom,
                                            range = 1.00f..2.60f,
                                            valueText = String.format(Locale.US, "%.2fx", bgConfig.zoom),
                                            theme = theme,
                                            activeScrubId = activeScrubId,
                                            hiddenAlpha = chromeAlpha,
                                            onScrubStateChange = { dragging ->
                                                activeScrubId = if (dragging) "縮放" else if (activeScrubId == "縮放") null else activeScrubId
                                            },
                                            onValueChange = { onUpdateBg(bgConfig.copy(zoom = it)) }
                                        )
                                        ExpressiveSlider(
                                            label = "左右",
                                            value = bgConfig.panX,
                                            range = -1f..1f,
                                            valueText = String.format(Locale.US, "%+.0f%%", bgConfig.panX * 100f),
                                            theme = theme,
                                            activeScrubId = activeScrubId,
                                            hiddenAlpha = chromeAlpha,
                                            onScrubStateChange = { dragging ->
                                                activeScrubId = if (dragging) "左右" else if (activeScrubId == "左右") null else activeScrubId
                                            },
                                            onValueChange = { onUpdateBg(bgConfig.copy(panX = it)) }
                                        )
                                        ExpressiveSlider(
                                            label = "上下",
                                            value = bgConfig.panY,
                                            range = -1f..1f,
                                            valueText = String.format(Locale.US, "%+.0f%%", bgConfig.panY * 100f),
                                            theme = theme,
                                            activeScrubId = activeScrubId,
                                            hiddenAlpha = chromeAlpha,
                                            onScrubStateChange = { dragging ->
                                                activeScrubId = if (dragging) "上下" else if (activeScrubId == "上下") null else activeScrubId
                                            },
                                            onValueChange = { onUpdateBg(bgConfig.copy(panY = it)) }
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "目前為純黑 OLED 模式，開啟後可將專輯封面設為毛玻璃背景",
                                        color = theme.soft.copy(alpha = 0.72f),
                                        fontSize = 11.5.sp,
                                        modifier = Modifier.graphicsLayer { alpha = chromeAlpha }
                                    )
                                }

                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer { alpha = chromeAlpha },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = "清晰專輯封面 (1000×1000)",
                                            color = theme.soft,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = if (hdArtEnabled) "已開啟外部高清封面；若與原版不同，關閉即切回" else "目前為系統原版封面；開啟可自動補抓高清圖",
                                            color = theme.muted,
                                            fontSize = 11.sp,
                                            lineHeight = 14.5.sp
                                        )
                                    }
                                    ExpressiveToggle(
                                        checked = hdArtEnabled,
                                        theme = theme,
                                        onToggle = {
                                            if (!isScrubbing) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onToggleHdArt(!hdArtEnabled)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        1 -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "主題與玻璃色 · ${selectedPreset.label}",
                                    color = theme.soft,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(12.dp))

                                ThemePresets.chunked(4).forEachIndexed { rowIdx, rowItems ->
                                    if (rowIdx > 0) Spacer(modifier = Modifier.height(12.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        rowItems.forEach { preset ->
                                            val isSelected = preset.id == selectedThemeId
                                            val swatchScale by animateFloatAsState(
                                                targetValue = if (isSelected) 1.16f else 1f,
                                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                                label = "swatchScale"
                                            )
                                            val swatchCorner by animateDpAsState(
                                                targetValue = if (isSelected) 12.dp else 20.dp,
                                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                                label = "swatchCorner"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .scale(swatchScale)
                                                    .clip(RoundedCornerShape(swatchCorner))
                                                    .then(
                                                        if (preset.isDynamic) {
                                                            Modifier.background(
                                                                Brush.sweepGradient(
                                                                    listOf(
                                                                        Color(0xFF7CB2FF),
                                                                        Color(0xFFC59BFF),
                                                                        Color(0xFFF79DB7),
                                                                        Color(0xFFF5CA87),
                                                                        Color(0xFF8AD8B5),
                                                                        Color(0xFF7CB2FF)
                                                                    )
                                                                )
                                                            )
                                                        } else {
                                                            Modifier.background(preset.swatchColor)
                                                        }
                                                    )
                                                    .border(
                                                        width = if (isSelected) 2.5.dp else 0.dp,
                                                        color = if (isSelected) Color.White else Color.Transparent,
                                                        shape = RoundedCornerShape(swatchCorner)
                                                    )
                                                    .clickable {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        onSelectTheme(preset.id)
                                                    },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (preset.isDynamic) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(12.dp)
                                                            .clip(CircleShape)
                                                            .background(theme.surface)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                            }
                        }

                        else -> {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer { alpha = chromeAlpha },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "防燒屏保護",
                                            color = theme.soft,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        ExpressiveToggle(
                                            checked = burnInConfig.enabled,
                                            theme = theme,
                                            onToggle = {
                                                if (!isScrubbing) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onUpdateBurnIn(burnInConfig.copy(enabled = !burnInConfig.enabled))
                                                }
                                            }
                                        )
                                    }

                                    if (burnInConfig.enabled) {
                                        Text(
                                            text = if (isPreviewingBrightness) "恢復亮度" else "預覽 3 秒",
                                            color = if (isPreviewingBrightness) OledBlack else theme.accent,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(
                                                    if (isPreviewingBrightness) theme.accent
                                                    else theme.trackBg.copy(alpha = 0.8f)
                                                )
                                                .clickable {
                                                    if (!isScrubbing) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        onPreviewBrightness()
                                                    }
                                                }
                                                .padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                if (burnInConfig.enabled) {
                                    Spacer(modifier = Modifier.height(8.dp))

                                    ExpressiveSlider(
                                        label = "亮度",
                                        value = burnInConfig.idleBrightness,
                                        range = 0.02f..0.85f,
                                        valueText = String.format(Locale.US, "%.0f%%", burnInConfig.idleBrightness * 100f),
                                        theme = theme,
                                        activeScrubId = activeScrubId,
                                        hiddenAlpha = chromeAlpha,
                                        onScrubStateChange = { dragging ->
                                            activeScrubId = if (dragging) "亮度" else if (activeScrubId == "亮度") null else activeScrubId
                                        },
                                        onValueChange = {
                                            onUpdateBurnIn(burnInConfig.copy(idleBrightness = it))
                                        }
                                    )

                                    Spacer(modifier = Modifier.height(4.dp))
                                    Box(modifier = Modifier.graphicsLayer { alpha = chromeAlpha }) {
                                        PanelToggleRow(
                                            label = "待機退回純黑背景",
                                            checked = burnInConfig.pureBlackIdle,
                                            theme = theme
                                        ) {
                                            if (!isScrubbing) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onUpdateBurnIn(burnInConfig.copy(pureBlackIdle = !burnInConfig.pureBlackIdle))
                                            }
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .graphicsLayer { alpha = chromeAlpha },
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    PanelToggleRow(
                                        label = "純觀賞模式（隱藏按鍵／鎖定進度）",
                                        checked = pureViewEnabled,
                                        theme = theme
                                    ) {
                                        if (!isScrubbing) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onTogglePureView(!pureViewEnabled)
                                        }
                                    }
                                    Text(
                                        text = if (burnInConfig.enabled) {
                                            "閒置 12 秒後統一壓低畫面亮度、隱藏控制列並啟用像素微移，防止 OLED 烙印且保留色彩原貌"
                                        } else {
                                            "已關閉防燒屏：維持完整亮度與常駐顯示，適合當作桌搭擺設"
                                        },
                                        color = theme.muted,
                                        fontSize = 11.sp,
                                        lineHeight = 15.5.sp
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