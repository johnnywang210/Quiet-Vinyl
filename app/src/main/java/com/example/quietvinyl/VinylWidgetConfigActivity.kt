package com.example.quietvinyl

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

class VinylWidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        setResult(Activity.RESULT_CANCELED)

        val isTurntableWidget = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)
            info?.provider?.className == TurntableWidgetProvider::class.java.name
        } else {
            false
        }

        val detectedFormFactor = if (isTurntableWidget && appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            TurntableWidgetProvider.detectFormFactorForWidget(this, appWidgetId)
        } else {
            TurntableFormFactor.FULL
        }

        val initialConfig = VinylWidgetProvider.loadWidgetConfig(this)
        val currentArt = VinylWidgetProvider.readCurrentArtForPreview(this)
        val turntableTrack = TurntableWidgetProvider.readCurrentTrackForPreview(this)

        setContent {
            val ctx = LocalContext.current
            val haptic = LocalHapticFeedback.current

            val colorScheme = remember(ctx) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    dynamicDarkColorScheme(ctx)
                } else {
                    darkColorScheme(
                        primary = Color(0xFFD0BCFF),
                        onPrimary = Color(0xFF381E72),
                        primaryContainer = Color(0xFF4F378B),
                        onPrimaryContainer = Color(0xFFEADDFF),
                        secondary = Color(0xFFCCC2DC),
                        onSecondary = Color(0xFF332D41),
                        secondaryContainer = Color(0xFF4A4458),
                        onSecondaryContainer = Color(0xFFE8DEF8),
                        background = Color(0xFF111114),
                        surface = Color(0xFF141318),
                        surfaceVariant = Color(0xFF2B2930),
                        onSurface = Color(0xFFE6E1E5),
                        onSurfaceVariant = Color(0xFFCAC4D0),
                        outline = Color(0xFF938F99)
                    )
                }
            }

            MaterialTheme(colorScheme = colorScheme) {
                val cs = MaterialTheme.colorScheme
                val surfaceContainerLow = lerp(cs.background, cs.surfaceVariant, 0.34f)
                val surfaceContainer = lerp(cs.background, cs.surfaceVariant, 0.56f)
                val surfaceContainerHigh = lerp(cs.background, cs.surfaceVariant, 0.80f)

                var config by remember { mutableStateOf(initialConfig) }
                var previewPlaying by remember { mutableStateOf(true) }
                var previewFormFactor by remember { mutableStateOf(detectedFormFactor) }

                val previewShowDisc = previewPlaying || !config.hideDiscWhenPaused
                val previewAccentColor = remember(isTurntableWidget, config, previewShowDisc, currentArt, turntableTrack) {
                    val art = if (previewShowDisc) {
                        if (isTurntableWidget) turntableTrack.albumArt else currentArt
                    } else {
                        null
                    }
                    val argb = if (isTurntableWidget) {
                        TurntableWidgetProvider.resolvePreviewAccentColor(
                            context = this@VinylWidgetConfigActivity,
                            config = config,
                            albumArt = art
                        )
                    } else {
                        VinylWidgetProvider.resolvePreviewAccentColor(
                            context = this@VinylWidgetConfigActivity,
                            config = config,
                            albumArt = art
                        )
                    }
                    Color(argb)
                }

                val vinylPreviewBitmap = remember(isTurntableWidget, config, previewPlaying, currentArt) {
                    if (isTurntableWidget) null
                    else VinylWidgetProvider.renderPreviewBitmap(
                        context = this@VinylWidgetConfigActivity,
                        config = config,
                        isPlaying = previewPlaying,
                        albumArt = currentArt,
                        includeSheen = false
                    )
                }

                val turntablePreviewBitmap = remember(
                    isTurntableWidget,
                    config,
                    previewPlaying,
                    turntableTrack,
                    previewFormFactor
                ) {
                    if (!isTurntableWidget) null
                    else TurntableWidgetProvider.renderPreviewBitmap(
                        context = this@VinylWidgetConfigActivity,
                        config = config,
                        isPlaying = previewPlaying,
                        track = turntableTrack,
                        formFactor = previewFormFactor,
                        includeSheen = false
                    )
                }

                val previewScale by animateFloatAsState(
                    targetValue = if (previewPlaying) 1f else 0.96f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    ),
                    label = "previewScale"
                )

                // 與桌面小工具同步起始角度：暫停時原地定格，繼續播放時從停住的角度順接旋轉
                var sheenAngle by remember {
                    mutableFloatStateOf(
                        WidgetSheenHelper.currentAngleDeg(
                            this@VinylWidgetConfigActivity,
                            if (isTurntableWidget) WidgetSheenHelper.KEY_TURNTABLE else WidgetSheenHelper.KEY_VINYL
                        )
                    )
                }
                LaunchedEffect(previewPlaying, config.showSheen) {
                    if (!previewPlaying || !config.showSheen) return@LaunchedEffect
                    var lastFrameNanos = 0L
                    while (true) {
                        withFrameNanos { frameNanos ->
                            if (lastFrameNanos != 0L) {
                                val dtSec = (frameNanos - lastFrameNanos) / 1_000_000_000f
                                sheenAngle = (sheenAngle + dtSec * (360f / 9f)) % 360f
                            }
                            lastFrameNanos = frameNanos
                        }
                    }
                }

                val s = remember {
                    val appPrefs = getSharedPreferences("quiet_vinyl_prefs", Context.MODE_PRIVATE)
                    resolveAppStrings(appPrefs.getString("app_lang", "system") ?: "system")
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = cs.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .systemBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                    ) {
                        Text(
                            text = if (isTurntableWidget) s.widgetTurntableTitle else s.widgetVinylTitle,
                            color = cs.onSurface,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        // 即時預覽容器（內建 M3 Tonal 點陣底紋，調整透明度時可即時透出底層效果）
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(32.dp))
                                .background(surfaceContainerLow)
                        ) {
                            if (isTurntableWidget) {
                                val dotColor = cs.onSurfaceVariant.copy(alpha = 0.14f)
                                Canvas(modifier = Modifier.matchParentSize()) {
                                    val step = 14.dp.toPx()
                                    val dotR = 1.4.dp.toPx()
                                    var x = step / 2f
                                    while (x < size.width) {
                                        var y = step / 2f
                                        while (y < size.height) {
                                            drawCircle(color = dotColor, radius = dotR, center = Offset(x, y))
                                            y += step
                                        }
                                        x += step
                                    }
                                }
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                if (isTurntableWidget && turntablePreviewBitmap != null) {
                                    val aspectRatio = when (previewFormFactor) {
                                        TurntableFormFactor.SQUARE -> 1f
                                        TurntableFormFactor.MEDIUM -> 620f / 496f
                                        TurntableFormFactor.FULL -> 720f / 496f
                                        TurntableFormFactor.ULTRA_WIDE -> 960f / 420f
                                        TurntableFormFactor.PORTRAIT_MEDIUM -> 480f / 648f
                                        TurntableFormFactor.PORTRAIT_TALL -> 480f / 840f
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(176.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val previewBoxModifier = if (previewFormFactor == TurntableFormFactor.ULTRA_WIDE) {
                                            Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(aspectRatio)
                                                .scale(previewScale)
                                        } else {
                                            Modifier
                                                .fillMaxHeight()
                                                .aspectRatio(aspectRatio)
                                                .scale(previewScale)
                                        }

                                        Box(
                                            modifier = previewBoxModifier,
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Image(
                                                bitmap = turntablePreviewBitmap.asImageBitmap(),
                                                contentDescription = "Turntable Widget Preview",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier.fillMaxSize()
                                            )

                                            if (previewShowDisc) {
                                                Canvas(modifier = Modifier.fillMaxSize()) {
                                                    val discCenter = when (previewFormFactor) {
                                                        TurntableFormFactor.SQUARE -> center
                                                        TurntableFormFactor.MEDIUM -> Offset(size.width * 0.40f, size.height * 0.50f)
                                                        TurntableFormFactor.FULL -> Offset(size.width * 0.344444f, size.height * 0.50f)
                                                        TurntableFormFactor.ULTRA_WIDE -> Offset(size.width * 0.21875f, size.height * 0.50f)
                                                        TurntableFormFactor.PORTRAIT_MEDIUM -> Offset(size.width * 0.50f, size.height * (240f / 648f))
                                                        TurntableFormFactor.PORTRAIT_TALL -> Offset(size.width * 0.50f, size.height * (240f / 840f))
                                                    }
                                                    val discRadius = when (previewFormFactor) {
                                                        TurntableFormFactor.SQUARE -> size.minDimension * (190f / 480f)
                                                        TurntableFormFactor.ULTRA_WIDE -> size.height * 0.443009f
                                                        TurntableFormFactor.PORTRAIT_MEDIUM,
                                                        TurntableFormFactor.PORTRAIT_TALL -> size.width * (190f / 480f)
                                                        else -> size.height * 0.448607f
                                                    }
                                                    val innerR = discRadius * 0.535f
                                                    val outerR = discRadius * 0.99f
                                                    val midR = (innerR + outerR) / 2f
                                                    val ringWidth = outerR - innerR

                                                    rotate(degrees = sheenAngle, pivot = discCenter) {
                                                        drawCircle(
                                                            brush = Brush.sweepGradient(
                                                                0.00f to Color.Transparent,
                                                                0.04f to previewAccentColor.copy(alpha = 0.07f),
                                                                0.10f to previewAccentColor.copy(alpha = 0.20f),
                                                                0.16f to previewAccentColor.copy(alpha = 0.07f),
                                                                0.20f to Color.Transparent,
                                                                0.50f to Color.Transparent,
                                                                0.54f to previewAccentColor.copy(alpha = 0.06f),
                                                                0.60f to previewAccentColor.copy(alpha = 0.17f),
                                                                0.66f to previewAccentColor.copy(alpha = 0.06f),
                                                                0.70f to Color.Transparent,
                                                                1.00f to Color.Transparent,
                                                                center = discCenter
                                                            ),
                                                            radius = midR,
                                                            center = discCenter,
                                                            style = Stroke(width = ringWidth)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(10.dp))

                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(surfaceContainerHigh)
                                            .padding(4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        TurntableFormFactor.entries.forEach { ff ->
                                            FlatSegmentTab(
                                                label = s.formFactorLabel(ff),
                                                selected = previewFormFactor == ff,
                                                horizontalPad = 9,
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    previewFormFactor = ff
                                                }
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))
                                } else if (vinylPreviewBitmap != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(184.dp)
                                            .scale(previewScale),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            bitmap = vinylPreviewBitmap.asImageBitmap(),
                                            contentDescription = "Vinyl Widget Preview",
                                            modifier = Modifier.fillMaxSize()
                                        )

                                        if (previewShowDisc) {
                                            Canvas(modifier = Modifier.fillMaxSize()) {
                                                val discRadius = size.minDimension * (188f / 480f)
                                                val innerR = discRadius * 0.535f
                                                val outerR = discRadius * 0.99f
                                                val midR = (innerR + outerR) / 2f
                                                val ringWidth = outerR - innerR

                                                rotate(degrees = sheenAngle, pivot = center) {
                                                    drawCircle(
                                                        brush = Brush.sweepGradient(
                                                            0.00f to Color.Transparent,
                                                            0.04f to previewAccentColor.copy(alpha = 0.07f),
                                                            0.10f to previewAccentColor.copy(alpha = 0.20f),
                                                            0.16f to previewAccentColor.copy(alpha = 0.07f),
                                                            0.20f to Color.Transparent,
                                                            0.50f to Color.Transparent,
                                                            0.54f to previewAccentColor.copy(alpha = 0.06f),
                                                            0.60f to previewAccentColor.copy(alpha = 0.17f),
                                                            0.66f to previewAccentColor.copy(alpha = 0.06f),
                                                            0.70f to Color.Transparent,
                                                            1.00f to Color.Transparent,
                                                            center = center
                                                        ),
                                                        radius = midR,
                                                        center = center,
                                                        style = Stroke(width = ringWidth)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))
                                }

                                Row(
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(surfaceContainerHigh)
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    FlatSegmentTab(
                                        label = s.widgetPlaying,
                                        selected = previewPlaying,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            previewPlaying = true
                                        }
                                    )
                                    FlatSegmentTab(
                                        label = s.widgetPaused,
                                        selected = !previewPlaying,
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            previewPlaying = false
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // 四顆純平面形變色彩按鈕
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(68.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                WidgetColorMode.entries.forEach { mode ->
                                    val selected = config.colorMode == mode
                                    val animatedWeight by animateFloatAsState(
                                        targetValue = if (selected) 1.48f else 1.0f,
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioMediumBouncy,
                                            stiffness = Spring.StiffnessMediumLow
                                        ),
                                        label = "btnWeight_${mode.id}"
                                    )
                                    ExpressiveModeButton(
                                        mode = mode,
                                        selected = selected,
                                        unselectedBg = surfaceContainer,
                                        modifier = Modifier
                                            .weight(animatedWeight)
                                            .fillMaxHeight(),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            config = config.copy(colorMode = mode)
                                        }
                                    )
                                }
                            }

                            // 唱片機專屬：機身透明度與按鈕透明度（0%～100% 獨立調整）
                            if (isTurntableWidget) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    FlatM3SliderRow(
                                        title = s.widgetChassisAlpha,
                                        valuePercent = config.chassisAlphaPercent,
                                        containerColor = surfaceContainer,
                                        shape = RoundedCornerShape(
                                            topStart = 24.dp,
                                            topEnd = 24.dp,
                                            bottomStart = 4.dp,
                                            bottomEnd = 4.dp
                                        ),
                                        onValueChange = { newVal ->
                                            if (newVal != config.chassisAlphaPercent && (newVal == 0 || newVal == 50 || newVal == 100)) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            config = config.copy(chassisAlphaPercent = newVal)
                                        }
                                    )

                                    FlatM3SliderRow(
                                        title = s.widgetButtonAlpha,
                                        valuePercent = config.buttonAlphaPercent,
                                        containerColor = surfaceContainer,
                                        shape = RoundedCornerShape(
                                            topStart = 4.dp,
                                            topEnd = 4.dp,
                                            bottomStart = 24.dp,
                                            bottomEnd = 24.dp
                                        ),
                                        onValueChange = { newVal ->
                                            if (newVal != config.buttonAlphaPercent && (newVal == 0 || newVal == 50 || newVal == 100)) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                            config = config.copy(buttonAlphaPercent = newVal)
                                        }
                                    )
                                }
                            }

                            // 開關群組
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                FlatM3ToggleRow(
                                    title = s.widgetSheen,
                                    checked = config.showSheen,
                                    containerColor = surfaceContainer,
                                    shape = RoundedCornerShape(
                                        topStart = 24.dp,
                                        topEnd = 24.dp,
                                        bottomStart = 4.dp,
                                        bottomEnd = 4.dp
                                    ),
                                    onCheckedChange = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        config = config.copy(showSheen = it)
                                    }
                                )

                                FlatM3ToggleRow(
                                    title = s.widgetHideWhenPaused,
                                    checked = config.hideDiscWhenPaused,
                                    containerColor = surfaceContainer,
                                    shape = RoundedCornerShape(
                                        topStart = 4.dp,
                                        topEnd = 4.dp,
                                        bottomStart = 24.dp,
                                        bottomEnd = 24.dp
                                    ),
                                    onCheckedChange = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        config = config.copy(hideDiscWhenPaused = it)
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Button(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                VinylWidgetProvider.saveWidgetConfig(this@VinylWidgetConfigActivity, config)
                                VinylWidgetProvider.syncFromSystem(this@VinylWidgetConfigActivity, forceRender = true)
                                TurntableWidgetProvider.syncFromSystem(this@VinylWidgetConfigActivity, forceRender = true)
                                if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                                    val resultValue = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                                    setResult(Activity.RESULT_OK, resultValue)
                                }
                                finish()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp),
                            shape = CircleShape,
                            elevation = ButtonDefaults.buttonElevation(
                                defaultElevation = 0.dp,
                                pressedElevation = 0.dp
                            ),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = cs.primary,
                                contentColor = cs.onPrimary
                            )
                        ) {
                            Text(
                                text = s.widgetApply,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlatM3SliderRow(
    title: String,
    valuePercent: Int,
    containerColor: Color,
    shape: RoundedCornerShape,
    onValueChange: (Int) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                color = cs.onSurface,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(cs.secondaryContainer)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "$valuePercent%",
                    color = cs.onSecondaryContainer,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Slider(
            value = valuePercent.toFloat(),
            onValueChange = { onValueChange(it.roundToInt().coerceIn(0, 100)) },
            valueRange = 0f..100f,
            modifier = Modifier.fillMaxWidth(),
            colors = SliderDefaults.colors(
                thumbColor = cs.primary,
                activeTrackColor = cs.primary,
                inactiveTrackColor = cs.surfaceVariant
            )
        )
    }
}

@Composable
private fun FlatSegmentTab(
    label: String,
    selected: Boolean,
    horizontalPad: Int = 20,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(
        targetValue = if (selected) cs.secondaryContainer else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "segBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) cs.onSecondaryContainer else cs.onSurfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "segFg"
    )
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = horizontalPad.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
        )
    }
}

@Composable
private fun ExpressiveModeButton(
    mode: WidgetColorMode,
    selected: Boolean,
    unselectedBg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val cornerRadius by animateDpAsState(
        targetValue = if (selected) 34.dp else 18.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "modeCorner"
    )
    val containerColor by animateColorAsState(
        targetValue = if (selected) cs.primary else unselectedBg,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "modeBg"
    )
    val glyphColor by animateColorAsState(
        targetValue = if (selected) cs.onPrimary else cs.onSurfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "modeGlyph"
    )
    val glyphScale by animateFloatAsState(
        targetValue = if (selected) 1.12f else 0.94f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "modeScale"
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(containerColor)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(
            modifier = Modifier
                .size(26.dp)
                .scale(glyphScale)
        ) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f
            val r = minOf(w, h) * 0.42f
            val strokeW = w * 0.095f

            when (mode) {
                WidgetColorMode.DYNAMIC -> {
                    val dotR = r * 0.34f
                    val dist = r * 0.64f
                    drawCircle(color = glyphColor, radius = dotR, center = Offset(cx, cy - dist))
                    drawCircle(color = glyphColor, radius = dotR, center = Offset(cx + dist, cy))
                    drawCircle(color = glyphColor, radius = dotR, center = Offset(cx, cy + dist))
                    drawCircle(color = glyphColor, radius = dotR, center = Offset(cx - dist, cy))
                }
                WidgetColorMode.FULL_BW -> {
                    drawCircle(
                        color = glyphColor,
                        radius = r,
                        center = Offset(cx, cy),
                        style = Stroke(width = strokeW)
                    )
                    drawArc(
                        color = glyphColor,
                        startAngle = 90f,
                        sweepAngle = 180f,
                        useCenter = true,
                        topLeft = Offset(cx - r, cy - r),
                        size = Size(r * 2f, r * 2f)
                    )
                }
                WidgetColorMode.MONO_DISC -> {
                    drawCircle(
                        color = glyphColor,
                        radius = r * 0.86f,
                        center = Offset(cx, cy),
                        style = Stroke(width = r * 0.42f)
                    )
                    drawCircle(
                        color = glyphColor,
                        radius = r * 0.24f,
                        center = Offset(cx, cy)
                    )
                }
                WidgetColorMode.FOLLOW_APP -> {
                    val outerSize = r * 1.9f
                    val innerSize = r * 0.86f
                    drawRoundRect(
                        color = glyphColor,
                        topLeft = Offset(cx - outerSize / 2f, cy - outerSize / 2f),
                        size = Size(outerSize, outerSize),
                        cornerRadius = CornerRadius(r * 0.48f, r * 0.48f),
                        style = Stroke(width = strokeW)
                    )
                    drawRoundRect(
                        color = glyphColor,
                        topLeft = Offset(cx - innerSize / 2f, cy - innerSize / 2f),
                        size = Size(innerSize, innerSize),
                        cornerRadius = CornerRadius(r * 0.26f, r * 0.26f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FlatM3ToggleRow(
    title: String,
    checked: Boolean,
    containerColor: Color,
    shape: RoundedCornerShape,
    onCheckedChange: (Boolean) -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = cs.onSurface,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.Medium
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = cs.onPrimary,
                checkedTrackColor = cs.primary,
                uncheckedThumbColor = cs.outline,
                uncheckedTrackColor = cs.surfaceVariant,
                uncheckedBorderColor = cs.outline
            )
        )
    }
}