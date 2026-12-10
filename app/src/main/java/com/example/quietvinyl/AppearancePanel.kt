package com.example.quietvinyl

import android.content.SharedPreferences
import androidx.compose.animation.AnimatedContent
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * 防燒屏設定（改用系統硬體視窗亮度壓暗，保留 OLED 色彩與唱片一體感）
 */
data class BurnInConfig(
    val enabled: Boolean = true,          // false = 桌搭常亮模式，true = 閒置 12 秒啟動護屏
    val idleBrightness: Float = 0.16f,    // 待機硬體亮度 (0.02 ~ 0.85)
    val pureBlackIdle: Boolean = false    // true = 待機時毛玻璃淡出回純黑省電，false = 保留氛圍僅降硬體亮度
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

/**
 * 長按唱臂喚出的 Material 3 Expressive「外觀與護屏」面板：
 * - 「背景」分頁：毛玻璃開關、模糊度 (0~100)、暗度 (0~95%)、縮放與取景位置
 * - 「配色」分頁：7 款 OLED 質感主題＋專輯封面自動取色
 * - 「護屏」分頁：防燒屏總開關、待機硬體亮度＋3 秒預覽、待機純黑開關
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
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var activeTab by remember { mutableIntStateOf(0) }     // 0 = 背景, 1 = 配色, 2 = 護屏
    var bgCategory by remember { mutableIntStateOf(0) }    // 0 = 質感, 1 = 取景
    var dockAtTop by remember { mutableStateOf(false) }

    val selectedPreset = remember(selectedThemeId) {
        ThemePresets.firstOrNull { it.id == selectedThemeId } ?: ThemePresets.first()
    }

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
                // 頂部標題與位置控制列
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "外觀與護屏",
                        color = theme.soft,
                        fontSize = 12.5.sp,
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

                // 三分頁切換：背景 / 配色 / 護屏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ExpressiveChip("背景", activeTab == 0, theme, Modifier.weight(1f)) { activeTab = 0 }
                    ExpressiveChip("配色", activeTab == 1, theme, Modifier.weight(1f)) { activeTab = 1 }
                    ExpressiveChip("護屏", activeTab == 2, theme, Modifier.weight(1f)) { activeTab = 2 }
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
                                    modifier = Modifier.fillMaxWidth(),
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
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onUpdateBg(bgConfig.copy(enabled = !bgConfig.enabled))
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
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onResetBg()
                                            }
                                            .padding(horizontal = 10.dp, vertical = 3.dp)
                                    )
                                }

                                if (bgConfig.enabled) {
                                    Spacer(modifier = Modifier.height(8.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        ExpressiveChip(
                                            text = "質感",
                                            selected = bgCategory == 0,
                                            theme = theme,
                                            modifier = Modifier.weight(1f),
                                            onClick = { bgCategory = 0 }
                                        )
                                        ExpressiveChip(
                                            text = "取景比例",
                                            selected = bgCategory == 1,
                                            theme = theme,
                                            modifier = Modifier.weight(1f),
                                            onClick = { bgCategory = 1 }
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    if (bgCategory == 0) {
                                        ExpressiveSlider(
                                            label = "模糊",
                                            value = bgConfig.blurDp,
                                            range = 0f..100f,
                                            valueText = if (bgConfig.blurDp < 1f) "無" else String.format(Locale.US, "%.0f", bgConfig.blurDp),
                                            theme = theme,
                                            onValueChange = { onUpdateBg(bgConfig.copy(blurDp = it)) }
                                        )
                                        ExpressiveSlider(
                                            label = "暗度",
                                            value = bgConfig.darkness,
                                            range = 0f..0.95f,
                                            valueText = String.format(Locale.US, "%.0f%%", bgConfig.darkness * 100f),
                                            theme = theme,
                                            onValueChange = { onUpdateBg(bgConfig.copy(darkness = it)) }
                                        )
                                    } else {
                                        ExpressiveSlider(
                                            label = "縮放",
                                            value = bgConfig.zoom,
                                            range = 1.00f..2.60f,
                                            valueText = String.format(Locale.US, "%.2fx", bgConfig.zoom),
                                            theme = theme,
                                            onValueChange = { onUpdateBg(bgConfig.copy(zoom = it)) }
                                        )
                                        ExpressiveSlider(
                                            label = "左右",
                                            value = bgConfig.panX,
                                            range = -1f..1f,
                                            valueText = String.format(Locale.US, "%+.0f%%", bgConfig.panX * 100f),
                                            theme = theme,
                                            onValueChange = { onUpdateBg(bgConfig.copy(panX = it)) }
                                        )
                                        ExpressiveSlider(
                                            label = "上下",
                                            value = bgConfig.panY,
                                            range = -1f..1f,
                                            valueText = String.format(Locale.US, "%+.0f%%", bgConfig.panY * 100f),
                                            theme = theme,
                                            onValueChange = { onUpdateBg(bgConfig.copy(panY = it)) }
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "目前為純黑 OLED 模式，開啟後可將專輯封面設為毛玻璃背景",
                                        color = theme.soft.copy(alpha = 0.72f),
                                        fontSize = 11.5.sp
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(
                                            text = "清晰專輯封面 (1000×1000)",
                                            color = theme.soft,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = if (hdArtEnabled) "已開啟外部高清封面；若與原版不同，關閉即切回" else "目前為系統原版封面；開啟可自動補抓高清圖",
                                            color = theme.soft.copy(alpha = 0.78f),
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp
                                        )
                                    }
                                    Switch(
                                        checked = hdArtEnabled,
                                        onCheckedChange = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleHdArt(it)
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
                                    modifier = Modifier.fillMaxWidth(),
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
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onUpdateBurnIn(burnInConfig.copy(enabled = !burnInConfig.enabled))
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
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onPreviewBrightness()
                                                }
                                                .padding(horizontal = 10.dp, vertical = 3.dp)
                                        )
                                    }
                                }

                                if (burnInConfig.enabled) {
                                    Spacer(modifier = Modifier.height(10.dp))

                                    ExpressiveSlider(
                                        label = "亮度",
                                        value = burnInConfig.idleBrightness,
                                        range = 0.02f..0.85f,
                                        valueText = String.format(Locale.US, "%.0f%%", burnInConfig.idleBrightness * 100f),
                                        theme = theme,
                                        onValueChange = {
                                            onUpdateBurnIn(burnInConfig.copy(idleBrightness = it))
                                        }
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "待機退回純黑背景",
                                            color = theme.soft.copy(alpha = 0.9f),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        ExpressiveToggle(
                                            checked = burnInConfig.pureBlackIdle,
                                            theme = theme,
                                            onToggle = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onUpdateBurnIn(burnInConfig.copy(pureBlackIdle = !burnInConfig.pureBlackIdle))
                                            }
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "閒置 12 秒後直接壓低螢幕硬體亮度、隱藏按鈕並啟用像素微移，保留色彩原貌不分裂",
                                        color = theme.muted,
                                        fontSize = 11.sp,
                                        lineHeight = 15.5.sp
                                    )
                                } else {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = "已關閉防燒屏：螢幕維持目前系統亮度與完整按鈕顯示，適合當作常亮桌搭擺設",
                                        color = theme.muted,
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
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