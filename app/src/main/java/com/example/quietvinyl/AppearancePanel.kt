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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.window.Dialog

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
 * 長按唱臂喚出的 Material 3 Expressive「外觀與護螢幕」面板（對齊網頁版 v21）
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
    discStyle: DiscStyleConfig = DiscStyleConfig(),
    onUpdateDiscStyle: (DiscStyleConfig) -> Unit = {},
    onResetDiscStyle: () -> Unit = {},
    onExportPreset: () -> String = { "" },
    onImportPreset: (String) -> Boolean = { false },
    appLangMode: String = "system",
    onSelectLanguage: (String) -> Unit = {},
    onOpenGuide: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val s = LocalAppStrings.current
    var activeTab by remember { mutableIntStateOf(0) }     // 0 = 背景, 1 = 盤面, 2 = 配色, 3 = 護螢幕, 4 = 設定
    var bgCategory by remember { mutableIntStateOf(0) }    // 0 = 質感, 1 = 取景
    var activeScrubId by remember { mutableStateOf<String?>(null) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importInputText by remember { mutableStateOf("") }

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
        0 -> s.tabBg
        1 -> s.tabDisc
        2 -> s.tabTheme
        3 -> s.tabDisplay
        else -> s.tabSettings
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 12.dp)
    ) {
        val isLandscapePanel = maxWidth > maxHeight && maxWidth >= 500.dp
        var dockAtTop by remember(isLandscapePanel) { mutableStateOf(!isLandscapePanel) }
        val panelAlign = if (isLandscapePanel) {
            if (dockAtTop) Alignment.CenterStart else Alignment.CenterEnd
        } else {
            if (dockAtTop) Alignment.TopCenter else Alignment.BottomCenter
        }
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = panelBgColor,
            modifier = Modifier
                .align(panelAlign)
                .widthIn(
                    max = if (isLandscapePanel) {
                        (maxWidth.value * 0.36f).coerceIn(308f, 430f).dp
                    } else {
                        (maxWidth.value * 0.88f).coerceIn(332f, 420f).dp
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
                    Text(
                        text = tabTitle,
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
                        onReset = when (activeTab) {
                            0 -> ({
                                if (!isScrubbing) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onResetBg()
                                }
                            })
                            1 -> ({
                                if (!isScrubbing) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onResetDiscStyle()
                                }
                            })
                            else -> null
                        }
                    )
                }

                val renderTabBar: @Composable () -> Unit = {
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
                        }) { drawDiscGlyph(it) }

                        ExpressiveIconTab(activeTab == 2, theme, {
                            if (!isScrubbing) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeTab = 2
                            }
                        }) { drawPaletteGlyph(it) }

                        ExpressiveIconTab(activeTab == 3, theme, {
                            if (!isScrubbing) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeTab = 3
                            }
                        }) { drawShieldGlyph(it) }

                        ExpressiveIconTab(activeTab == 4, theme, {
                            if (!isScrubbing) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeTab = 4
                            }
                        }) { drawSettingsGlyph(it) }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                if (dockAtTop) {
                    renderTabBar()
                    Spacer(modifier = Modifier.height(10.dp))
                }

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
                                            text = s.albumBackdrop,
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
                                            text = s.bgAtmosphere,
                                            selected = bgCategory == 0,
                                            theme = theme,
                                            modifier = Modifier.weight(1f),
                                            onClick = { if (!isScrubbing) bgCategory = 0 }
                                        )
                                        ExpressiveChip(
                                            text = s.bgFraming,
                                            selected = bgCategory == 1,
                                            theme = theme,
                                            modifier = Modifier.weight(1f),
                                            onClick = { if (!isScrubbing) bgCategory = 1 }
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    if (bgCategory == 0) {
                                        ExpressiveSlider(
                                            label = s.lblBlur,
                                            value = bgConfig.blurDp,
                                            range = 0f..100f,
                                            valueText = if (bgConfig.blurDp < 1f) s.unitOff else String.format(Locale.US, "%.0f", bgConfig.blurDp),
                                            theme = theme,
                                            activeScrubId = activeScrubId,
                                            hiddenAlpha = chromeAlpha,
                                            onScrubStateChange = { dragging ->
                                                activeScrubId = if (dragging) "模糊" else if (activeScrubId == "模糊") null else activeScrubId
                                            },
                                            onValueChange = { onUpdateBg(bgConfig.copy(blurDp = it)) }
                                        )
                                        ExpressiveSlider(
                                            label = s.lblDimming,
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
                                            label = s.lblZoom,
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
                                            label = s.lblHorizontal,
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
                                            label = s.lblVertical,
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
                                        text = s.bgOledHint,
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
                                            text = s.hdAlbumArt,
                                            color = theme.soft,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = if (hdArtEnabled) s.hdArtOnHint else s.hdArtOffHint,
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .graphicsLayer { alpha = chromeAlpha },
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = s.vinylFinish,
                                        color = theme.soft,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                }

                                PanelToggleRow(
                                    label = s.sheenBreath,
                                    checked = discStyle.sheenBreath,
                                    theme = theme
                                ) {
                                    if (!isScrubbing) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateDiscStyle(discStyle.copy(sheenBreath = !discStyle.sheenBreath))
                                    }
                                }

                                PanelToggleRow(
                                    label = s.translucentVinyl,
                                    checked = discStyle.translucentVinyl,
                                    theme = theme
                                ) {
                                    if (!isScrubbing) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateDiscStyle(discStyle.copy(translucentVinyl = !discStyle.translucentVinyl))
                                    }
                                }

                                PanelToggleRow(
                                    label = s.deadWaxArc,
                                    checked = discStyle.deadWaxArc,
                                    theme = theme
                                ) {
                                    if (!isScrubbing) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onUpdateDiscStyle(discStyle.copy(deadWaxArc = !discStyle.deadWaxArc))
                                    }
                                }

                                Text(
                                    text = s.deadWaxEtching,
                                    color = theme.soft.copy(alpha = 0.9f),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    DeadWaxMode.entries.forEach { mode ->
                                        ExpressiveIconTab(
                                            selected = discStyle.deadWaxMode == mode.id,
                                            theme = theme,
                                            onClick = {
                                                if (!isScrubbing) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onUpdateDiscStyle(discStyle.copy(deadWaxMode = mode.id))
                                                }
                                            }
                                        ) { iconColor ->
                                            drawDeadWaxModeGlyph(mode, iconColor)
                                        }
                                    }
                                }

                                if (discStyle.deadWaxMode == DeadWaxMode.CUSTOM.id) {
                                    BasicTextField(
                                        value = discStyle.deadWaxCustom,
                                        onValueChange = { next ->
                                            onUpdateDiscStyle(discStyle.copy(deadWaxCustom = next.take(28)))
                                        },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = theme.soft,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            letterSpacing = 0.8.sp
                                        ),
                                        cursorBrush = SolidColor(theme.accent),
                                        decorationBox = { innerTextField ->
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(16.dp))
                                                    .background(theme.trackBg)
                                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                                            ) {
                                                if (discStyle.deadWaxCustom.isEmpty()) {
                                                    Text(
                                                        text = s.deadWaxPlaceholder,
                                                        color = theme.muted.copy(alpha = 0.7f),
                                                        fontSize = 12.sp,
                                                        fontFamily = FontFamily.Monospace
                                                    )
                                                }
                                                innerTextField()
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        2 -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = "${s.themeHeaderPrefix}${s.themeLabel(selectedPreset)}",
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

                        3 -> {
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
                                            text = s.burnInGuard,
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
                                            text = if (isPreviewingBrightness) s.restoreBrightness else s.preview3s,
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
                                        label = s.lblBrightness,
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
                                            label = s.pureBlackIdle,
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
                                        label = s.pureViewMode,
                                        checked = pureViewEnabled,
                                        theme = theme
                                    ) {
                                        if (!isScrubbing) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onTogglePureView(!pureViewEnabled)
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        val copyInter = remember { MutableInteractionSource() }
                                        val copyPressed by copyInter.collectIsPressedAsState()
                                        val copyScale by animateFloatAsState(
                                            targetValue = if (copyPressed) 0.94f else 1f,
                                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                            label = "copyPresetScale"
                                        )
                                        val importInter = remember { MutableInteractionSource() }
                                        val importPressed by importInter.collectIsPressedAsState()
                                        val importScale by animateFloatAsState(
                                            targetValue = if (importPressed) 0.94f else 1f,
                                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                            label = "importPresetScale"
                                        )

                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp)
                                                .scale(copyScale)
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(theme.trackBg)
                                                .clickable(interactionSource = copyInter, indication = null) {
                                                    if (!isScrubbing) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        val code = onExportPreset()
                                                        if (code.isNotEmpty()) {
                                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                            cm?.setPrimaryClip(ClipData.newPlainText("Quiet Vinyl Preset", code))
                                                            Toast.makeText(context, s.toastPresetCopied, Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                                        ) {
                                            Canvas(modifier = Modifier.size(14.dp)) {
                                                val sw = 1.5.dp.toPx()
                                                val c = theme.accent
                                                drawRoundRect(
                                                    color = c.copy(alpha = 0.55f),
                                                    topLeft = Offset(size.width * 0.14f, size.height * 0.14f),
                                                    size = Size(size.width * 0.52f, size.height * 0.56f),
                                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                                                    style = Stroke(sw)
                                                )
                                                drawRoundRect(
                                                    color = c,
                                                    topLeft = Offset(size.width * 0.34f, size.height * 0.30f),
                                                    size = Size(size.width * 0.52f, size.height * 0.56f),
                                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                                                    style = Stroke(sw)
                                                )
                                            }
                                            Text(
                                                text = s.copyPresetCode,
                                                color = theme.soft,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }

                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(40.dp)
                                                .scale(importScale)
                                                .clip(RoundedCornerShape(20.dp))
                                                .background(theme.trackBg)
                                                .clickable(interactionSource = importInter, indication = null) {
                                                    if (!isScrubbing) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        importInputText = ""
                                                        showImportDialog = true
                                                    }
                                                },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                                        ) {
                                            Canvas(modifier = Modifier.size(14.dp)) {
                                                val sw = 1.6.dp.toPx()
                                                val c = theme.accent
                                                drawLine(c, Offset(size.width * 0.5f, size.height * 0.14f), Offset(size.width * 0.5f, size.height * 0.66f), sw, StrokeCap.Round)
                                                val p = Path().apply {
                                                    moveTo(size.width * 0.28f, size.height * 0.46f)
                                                    lineTo(size.width * 0.50f, size.height * 0.68f)
                                                    lineTo(size.width * 0.72f, size.height * 0.46f)
                                                }
                                                drawPath(p, c, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                                drawLine(c, Offset(size.width * 0.20f, size.height * 0.86f), Offset(size.width * 0.80f, size.height * 0.86f), sw, StrokeCap.Round)
                                            }
                                            Text(
                                                text = s.importPresetCode,
                                                color = theme.soft,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Text(
                                        text = if (burnInConfig.enabled) {
                                            s.burnInOnHint
                                        } else {
                                            s.burnInOffHint
                                        },
                                        color = theme.muted,
                                        fontSize = 11.sp,
                                        lineHeight = 15.5.sp
                                    )
                                }
                            }
                        }

                        else -> {
                            // 設定分頁（語言選擇等全域偏好）
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = s.settingsLanguageTitle,
                                    color = theme.soft.copy(alpha = 0.92f),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(42.dp),
                                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                                ) {
                                    val langOptions = listOf(
                                        "system" to s.langSystem,
                                        "zh" to s.langZh,
                                        "en" to s.langEn
                                    )
                                    langOptions.forEach { (modeId, labelText) ->
                                        val isSelected = appLangMode == modeId
                                        val btnInter = remember { MutableInteractionSource() }
                                        val btnPressed by btnInter.collectIsPressedAsState()
                                        val btnScale by animateFloatAsState(
                                            targetValue = if (btnPressed) 0.93f else 1f,
                                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                            label = "langScale_$modeId"
                                        )
                                        val btnCorner by animateDpAsState(
                                            targetValue = if (isSelected) 21.dp else 13.dp,
                                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                            label = "langCorner_$modeId"
                                        )
                                        val btnBg by animateColorAsState(
                                            targetValue = if (isSelected) theme.accent else theme.trackBg,
                                            animationSpec = tween(200),
                                            label = "langBg_$modeId"
                                        )
                                        val btnFg by animateColorAsState(
                                            targetValue = if (isSelected) OledBlack else theme.soft.copy(alpha = 0.85f),
                                            animationSpec = tween(200),
                                            label = "langFg_$modeId"
                                        )
                                        Box(
                                            modifier = Modifier
                                                .weight(if (isSelected) 1.18f else 1f)
                                                .fillMaxHeight()
                                                .scale(btnScale)
                                                .clip(RoundedCornerShape(btnCorner))
                                                .background(btnBg)
                                                .clickable(interactionSource = btnInter, indication = null) {
                                                    if (!isScrubbing) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                        onSelectLanguage(modeId)
                                                    }
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = labelText,
                                                color = btnFg,
                                                fontSize = 12.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = s.settingsLanguageHint,
                                    color = theme.muted,
                                    fontSize = 11.sp,
                                    lineHeight = 15.5.sp
                                )

                                val guideInter = remember { MutableInteractionSource() }
                                val guidePressed by guideInter.collectIsPressedAsState()
                                val guideScale by animateFloatAsState(
                                    targetValue = if (guidePressed) 0.96f else 1f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                                    label = "openGuideScale"
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(40.dp)
                                        .scale(guideScale)
                                        .clip(RoundedCornerShape(20.dp))
                                        .background(theme.playPill)
                                        .clickable(interactionSource = guideInter, indication = null) {
                                            if (!isScrubbing) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onOpenGuide()
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = s.openGestureGuide,
                                        color = theme.soft,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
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

    if (showImportDialog) {
        Dialog(onDismissRequest = { showImportDialog = false }) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = theme.surface.copy(alpha = 0.98f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 標題列：圖示徽章 + 精簡說明 + 右側一鍵貼上剪貼簿按鈕
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(theme.trackBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Canvas(modifier = Modifier.size(16.dp)) {
                                    val sw = 1.7.dp.toPx()
                                    val c = theme.accent
                                    drawLine(c, Offset(size.width * 0.5f, size.height * 0.14f), Offset(size.width * 0.5f, size.height * 0.66f), sw, StrokeCap.Round)
                                    val p = Path().apply {
                                        moveTo(size.width * 0.28f, size.height * 0.46f)
                                        lineTo(size.width * 0.50f, size.height * 0.68f)
                                        lineTo(size.width * 0.72f, size.height * 0.46f)
                                    }
                                    drawPath(p, c, style = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                    drawLine(c, Offset(size.width * 0.20f, size.height * 0.86f), Offset(size.width * 0.80f, size.height * 0.86f), sw, StrokeCap.Round)
                                }
                            }
                            Column {
                                Text(
                                    text = s.importPresetCode,
                                    color = theme.soft,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = s.importSubtitle,
                                    color = theme.muted,
                                    fontSize = 11.sp
                                )
                            }
                        }

                        // 一鍵從剪貼簿貼上
                        val pasteInter = remember { MutableInteractionSource() }
                        val pastePressed by pasteInter.collectIsPressedAsState()
                        val pasteScale by animateFloatAsState(
                            targetValue = if (pastePressed) 0.90f else 1f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "pasteBtnScale"
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .scale(pasteScale)
                                .clip(RoundedCornerShape(14.dp))
                                .background(theme.trackBg)
                                .clickable(interactionSource = pasteInter, indication = null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val clipText = cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                    if (clipText.isNotBlank()) {
                                        importInputText = clipText
                                    } else {
                                        Toast.makeText(context, s.toastClipboardEmpty, Toast.LENGTH_SHORT).show()
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.size(16.dp)) {
                                val sw = 1.55.dp.toPx()
                                val c = theme.accent
                                // 剪貼簿外框 + 頂部夾片
                                drawRoundRect(
                                    color = c,
                                    topLeft = Offset(size.width * 0.20f, size.height * 0.22f),
                                    size = Size(size.width * 0.60f, size.height * 0.66f),
                                    cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                                    style = Stroke(sw)
                                )
                                drawRoundRect(
                                    color = c,
                                    topLeft = Offset(size.width * 0.36f, size.height * 0.10f),
                                    size = Size(size.width * 0.28f, size.height * 0.16f),
                                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                                )
                            }
                        }
                    }

                    // 無描邊純色塊設定碼輸入框（支援捲動長設定碼）
                    BasicTextField(
                        value = importInputText,
                        onValueChange = { importInputText = it },
                        textStyle = TextStyle(
                            color = theme.soft,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 16.sp
                        ),
                        cursorBrush = SolidColor(theme.accent),
                        maxLines = 5,
                        decorationBox = { innerTextField ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 84.dp, max = 124.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(theme.trackBg)
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                if (importInputText.isEmpty()) {
                                    Text(
                                        text = s.importPlaceholder,
                                        color = theme.muted.copy(alpha = 0.68f),
                                        fontSize = 12.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                innerTextField()
                            }
                        }
                    )

                    // Material 3 Expressive 純圖示底部操作列（取消 × / 套用 ✓）
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        val cancelInter = remember { MutableInteractionSource() }
                        val cancelPressed by cancelInter.collectIsPressedAsState()
                        val cancelScale by animateFloatAsState(
                            targetValue = if (cancelPressed) 0.92f else 1f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "impCancelScale"
                        )
                        val okInter = remember { MutableInteractionSource() }
                        val okPressed by okInter.collectIsPressedAsState()
                        val okScale by animateFloatAsState(
                            targetValue = if (okPressed) 0.92f else 1f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                            label = "impOkScale"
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
                                    showImportDialog = false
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
                                    val ok = onImportPreset(importInputText)
                                    showImportDialog = false
                                    Toast.makeText(
                                        context,
                                        if (ok) s.toastImportOk else s.toastImportFail,
                                        Toast.LENGTH_SHORT
                                    ).show()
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

/**
 * 空白蠟區刻字模式（無 / 規格 / 曲長 / 自訂）Material 3 Expressive 純圖示
 */
private fun DrawScope.drawDeadWaxModeGlyph(mode: DeadWaxMode, color: Color) {
    val sw = 1.75.dp.toPx()
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    when (mode) {
        DeadWaxMode.NONE -> {
            // 禁止圓環＋斜線
            val r = size.minDimension * 0.35f
            drawCircle(color, radius = r, center = Offset(cx, cy), style = Stroke(sw))
            val d = r * 0.68f
            drawLine(color, Offset(cx - d, cy - d), Offset(cx + d, cy + d), sw, StrokeCap.Round)
        }
        DeadWaxMode.SPEC -> {
            // 唱片刻紋弧線＋軸心點（代表 33⅓ RPM 規格）
            val rOut = size.minDimension * 0.39f
            val rIn = size.minDimension * 0.24f
            drawArc(color, startAngle = -145f, sweepAngle = 110f, useCenter = false, topLeft = Offset(cx - rOut, cy - rOut), size = Size(rOut * 2f, rOut * 2f), style = Stroke(sw, cap = StrokeCap.Round))
            drawArc(color, startAngle = 35f, sweepAngle = 110f, useCenter = false, topLeft = Offset(cx - rOut, cy - rOut), size = Size(rOut * 2f, rOut * 2f), style = Stroke(sw, cap = StrokeCap.Round))
            drawArc(color.copy(alpha = 0.65f), startAngle = -135f, sweepAngle = 90f, useCenter = false, topLeft = Offset(cx - rIn, cy - rIn), size = Size(rIn * 2f, rIn * 2f), style = Stroke(sw * 0.85f, cap = StrokeCap.Round))
            drawArc(color.copy(alpha = 0.65f), startAngle = 45f, sweepAngle = 90f, useCenter = false, topLeft = Offset(cx - rIn, cy - rIn), size = Size(rIn * 2f, rIn * 2f), style = Stroke(sw * 0.85f, cap = StrokeCap.Round))
            drawCircle(color, radius = 2.dp.toPx(), center = Offset(cx, cy))
        }
        DeadWaxMode.DURATION -> {
            // 極簡時鐘（代表曲長）
            val r = size.minDimension * 0.36f
            drawCircle(color, radius = r, center = Offset(cx, cy), style = Stroke(sw))
            drawLine(color, Offset(cx, cy), Offset(cx, cy - r * 0.56f), sw, StrokeCap.Round)
            drawLine(color, Offset(cx, cy), Offset(cx + r * 0.44f, cy + r * 0.24f), sw, StrokeCap.Round)
        }
        DeadWaxMode.CUSTOM -> {
            // 極簡刻字筆尖（代表自訂文字）
            val p = Path().apply {
                moveTo(w * 0.22f, h * 0.78f)
                lineTo(w * 0.30f, h * 0.54f)
                lineTo(w * 0.68f, h * 0.16f)
                lineTo(w * 0.84f, h * 0.32f)
                lineTo(w * 0.46f, h * 0.70f)
                close()
            }
            drawPath(p, color = color.copy(alpha = 0.18f))
            drawPath(p, color = color, style = Stroke(sw * 0.92f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            drawLine(color, Offset(w * 0.58f, h * 0.84f), Offset(w * 0.84f, h * 0.84f), sw, StrokeCap.Round)
        }
    }
}

/**
 * 設定分頁極簡齒輪圖示（Material 3 Expressive 風格）
 */
private fun DrawScope.drawSettingsGlyph(color: Color) {
    val w = size.width
    val h = size.height
    val cx = w * 0.5f
    val cy = h * 0.5f
    val rRing = size.minDimension * 0.25f
    val rToothIn = size.minDimension * 0.30f
    val rToothOut = size.minDimension * 0.42f
    val sw = 2.0.dp.toPx()

    drawCircle(
        color = color,
        radius = rRing,
        center = Offset(cx, cy),
        style = Stroke(width = sw)
    )
    for (k in 0 until 8) {
        val a = k * (PI.toFloat() / 4f)
        drawLine(
            color = color,
            start = Offset(cx + cos(a) * rToothIn, cy + sin(a) * rToothIn),
            end = Offset(cx + cos(a) * rToothOut, cy + sin(a) * rToothOut),
            strokeWidth = 2.3.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
