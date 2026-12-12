package com.example.quietvinyl

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BlurMaskFilter
import android.graphics.Paint as AndroidPaint
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.LruCache
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.random.Random

private const val WAITING_TITLE = "等待播放中"
private const val WAITING_SUBTITLE = "請在背景開啟音樂播放"
private const val WAITING_TRACK_KEY = "$WAITING_TITLE|$WAITING_SUBTITLE"

data class TrackUiState(
    val title: String = WAITING_TITLE,
    val artist: String = WAITING_SUBTITLE,
    val albumArt: CachedArt? = null,
    val artUri: String? = null,
    val sourcePackage: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 1L,
    val lastUpdateElapsed: Long = 0L,
    val supportedActions: Long = -1L
) {
    val trackKey: String get() = "$title|$artist"
    fun toVisualSnapshot() = VinylVisualSnapshot(trackKey, title, artist, albumArt?.imageBitmap)
}

data class VinylVisualSnapshot(
    val trackKey: String,
    val title: String,
    val artist: String,
    val albumArt: ImageBitmap?
)

private data class Quad(val x1: Float, val y1: Float, val x2: Float, val y2: Float)

class MainActivity : ComponentActivity() {

    private var hasPermission by mutableStateOf(false)
    private var resumeTick by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableImmersiveFullscreen()
        hasPermission = isNotificationAccessGranted()

        setContent {
            QuietVinylApp(
                hasPermission = hasPermission,
                resumeTick = resumeTick,
                onRequestPermission = {
                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveFullscreen()
        hasPermission = isNotificationAccessGranted()
        resumeTick++
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enableImmersiveFullscreen()
    }

    private fun enableImmersiveFullscreen() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lp = window.attributes
            lp.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            window.attributes = lp
        }
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    private fun isNotificationAccessGranted(): Boolean {
        val enabledListeners = Settings.Secure.getString(
            contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        return enabledListeners.contains(packageName)
    }
}

@Composable
fun QuietVinylApp(
    hasPermission: Boolean,
    resumeTick: Int,
    onRequestPermission: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("quiet_vinyl_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    var selectedThemeId by remember {
        mutableStateOf(prefs.getString("theme_id", "dynamic") ?: "dynamic")
    }
    var appLangMode by remember {
        mutableStateOf(prefs.getString("app_lang", "system") ?: "system")
    }
    val appStrings = remember(appLangMode) { resolveAppStrings(appLangMode) }
    var layoutTunings by remember { mutableStateOf(LayoutStorage.loadAll(prefs)) }
    var bgConfig by remember { mutableStateOf(BackgroundStorage.load(prefs)) }
    var burnInConfig by remember { mutableStateOf(BurnInStorage.load(prefs)) }
    var discStyle by remember { mutableStateOf(DiscStyleStorage.load(prefs)) }
    var gestureConfig by remember { mutableStateOf(GestureStorage.load(prefs)) }
    var pureViewEnabled by remember { mutableStateOf(PureViewStorage.load(prefs)) }

    var showCustomPanel by remember { mutableStateOf(false) }       // 長按歌名：排版工作台
    var showAppearancePanel by remember { mutableStateOf(false) }   // 長按唱臂：外觀與護螢幕
    var showGuideDialog by remember {
        mutableStateOf(!prefs.getBoolean("has_seen_guide_v1", false))
    }
    var isPreviewingBrightness by remember { mutableStateOf(false) }
    var previewJob by remember { mutableStateOf<Job?>(null) }

    if (!hasPermission) {
        CompositionLocalProvider(LocalAppStrings provides appStrings) {
            PermissionScreen(onRequestPermission)
        }
        return
    }

    val haptic = LocalHapticFeedback.current
    var trackState by remember { mutableStateOf(TrackUiState()) }
    var activeController by remember { mutableStateOf<MediaController?>(null) }
    var refreshSessions by remember { mutableStateOf<(() -> Unit)?>(null) }

    var slideDirection by remember { mutableIntStateOf(1) }
    var isZoomedMode by rememberSaveable { mutableStateOf(false) }

    // 播放／暫停樂觀即時狀態（避免等待系統回傳造成按鈕形變延遲或回彈）
    var pendingPlayState by remember { mutableStateOf<Boolean?>(null) }
    var pendingPlayUntilElapsed by remember { mutableLongStateOf(0L) }

    LaunchedEffect(trackState.isPlaying, pendingPlayState, pendingPlayUntilElapsed) {
        val target = pendingPlayState ?: return@LaunchedEffect
        if (trackState.isPlaying == target) {
            pendingPlayState = null
        } else {
            val remain = (pendingPlayUntilElapsed - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (remain > 0L) delay(remain)
            if (pendingPlayState == target) {
                pendingPlayState = null
            }
        }
    }

    val effectiveIsPlaying = pendingPlayState ?: trackState.isPlaying

    // 多平台動態權限判定（依當下播放器 PlaybackState.actions 位元遮罩精簡，不對所有 App 一刀切）
    val hasValidActions = trackState.supportedActions > 0L
    val canSkipPrev = !pureViewEnabled && (
            !hasValidActions || (trackState.supportedActions and PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0L
            )
    val canSkipNext = !pureViewEnabled && (
            !hasValidActions || (trackState.supportedActions and PlaybackState.ACTION_SKIP_TO_NEXT) != 0L
            )
    val canPlayPause = !pureViewEnabled && (
            !hasValidActions || (
                    trackState.supportedActions and (
                            PlaybackState.ACTION_PLAY_PAUSE or
                                    PlaybackState.ACTION_PLAY or
                                    PlaybackState.ACTION_PAUSE
                            )
                    ) != 0L
            )
    val canSeek = !pureViewEnabled && (
            !hasValidActions || (trackState.supportedActions and PlaybackState.ACTION_SEEK_TO) != 0L
            )
    val showControlsCapsule = canPlayPause || canSkipPrev || canSkipNext

    // 動態主題色
    val selectedPreset = remember(selectedThemeId) {
        ThemePresets.firstOrNull { it.id == selectedThemeId } ?: ThemePresets.first()
    }
    val targetThemeColors = remember(selectedPreset, trackState.albumArt) {
        if (selectedPreset.isDynamic) {
            val bmp = trackState.albumArt?.bitmap
            if (bmp != null) {
                extractDynamicTheme(bmp)
            } else {
                ThemePresets.firstOrNull { it.id == "mono" }?.colors ?: extractDynamicTheme(null)
            }
        } else {
            selectedPreset.colors
        }
    }
    val theme = rememberAnimatedTheme(targetThemeColors)

    // 1. 通用全 App 媒體監聽
    DisposableEffect(context) {
        val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val component = ComponentName(context, MediaNotificationListener::class.java)

        val trackedControllers = mutableListOf<Pair<MediaController, MediaController.Callback>>()
        var lastPreferredPackage: String? = null

        fun isPlayingOrBuffering(state: PlaybackState?): Boolean {
            val s = state?.state ?: return false
            return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
        }

        fun selectBestController(controllers: List<MediaController>): MediaController? {
            if (controllers.isEmpty()) return null
            controllers.firstOrNull { isPlayingOrBuffering(it.playbackState) }?.let { return it }
            lastPreferredPackage?.let { pkg ->
                controllers.firstOrNull { it.packageName == pkg }?.let { return it }
            }
            return controllers.firstOrNull {
                !it.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank()
            } ?: controllers.firstOrNull()
        }

        fun syncActive(target: MediaController?) {
            activeController = target
            if (target != null) {
                lastPreferredPackage = target.packageName
                trackState = extractTrackState(target, trackState)
            } else {
                trackState = TrackUiState()
            }
        }

        fun clearTracked() {
            trackedControllers.forEach { (ctrl, cb) ->
                try {
                    ctrl.unregisterCallback(cb)
                } catch (_: Exception) {
                }
            }
            trackedControllers.clear()
        }

        fun attachAll(controllers: List<MediaController>?) {
            clearTracked()
            val list = controllers.orEmpty()
            list.forEach { controller ->
                val cb = object : MediaController.Callback() {
                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        if (activeController?.sessionToken == controller.sessionToken) {
                            syncActive(controller)
                        } else if (isPlayingOrBuffering(controller.playbackState)) {
                            syncActive(controller)
                        }
                    }

                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        if (isPlayingOrBuffering(state)) {
                            syncActive(controller)
                        } else if (activeController?.sessionToken == controller.sessionToken) {
                            val otherPlaying = trackedControllers
                                .map { it.first }
                                .firstOrNull {
                                    it.sessionToken != controller.sessionToken &&
                                            isPlayingOrBuffering(it.playbackState)
                                }
                            syncActive(otherPlaying ?: controller)
                        }
                    }
                }
                try {
                    controller.registerCallback(cb)
                    trackedControllers.add(controller to cb)
                } catch (_: Exception) {
                }
            }
            syncActive(selectBestController(list))
        }

        val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            attachAll(controllers)
        }

        val reload = {
            try {
                attachAll(manager.getActiveSessions(component))
            } catch (_: SecurityException) {
            }
        }
        refreshSessions = reload

        try {
            reload()
            manager.addOnActiveSessionsChangedListener(sessionListener, component)
        } catch (_: SecurityException) {
        }

        onDispose {
            refreshSessions = null
            clearTracked()
            try {
                manager.removeOnActiveSessionsChangedListener(sessionListener)
            } catch (_: Exception) {
            }
        }
    }

    LaunchedEffect(resumeTick) {
        if (resumeTick > 0) refreshSessions?.invoke()
    }

    // 1.5 四層備援封面異步補抓與自動重試
    LaunchedEffect(trackState.trackKey, trackState.artUri, trackState.albumArt, resumeTick) {
        if (trackState.albumArt != null || trackState.title == WAITING_TITLE) return@LaunchedEffect

        val targetKey = trackState.trackKey
        val retryDelays = listOf(0L, 450L, 1200L, 2500L)

        for (waitMs in retryDelays) {
            if (waitMs > 0L) delay(waitMs)
            if (trackState.trackKey != targetKey || trackState.albumArt != null) break

            val resolved = withContext(Dispatchers.IO) {
                AlbumArtLoader.resolve(
                    context = context,
                    trackKey = targetKey,
                    expectedTitle = trackState.title,
                    controller = activeController,
                    artUri = trackState.artUri,
                    sourcePackage = trackState.sourcePackage
                )
            }
            if (resolved != null && trackState.trackKey == targetKey) {
                trackState = trackState.copy(albumArt = resolved)
                break
            }
        }
    }

    var hdArtEnabled by remember {
        mutableStateOf(prefs.getBoolean("hd_art_enabled", true))
    }
    val originalArtCache = remember { LruCache<String, CachedArt>(16) }

    // 1.6 背景無縫升級 1000x1000 高畫質封面（支援開關即時切回原版）
    LaunchedEffect(trackState.trackKey, hdArtEnabled) {
        if (trackState.title == WAITING_TITLE) return@LaunchedEffect
        val targetKey = trackState.trackKey

        if (!hdArtEnabled) {
            originalArtCache.get(targetKey)?.let { orig ->
                if (trackState.trackKey == targetKey) {
                    trackState = trackState.copy(albumArt = orig)
                }
            }
            return@LaunchedEffect
        }

        val currentArt = trackState.albumArt
        val currentBmp = currentArt?.bitmap
        if (currentArt != null && originalArtCache.get(targetKey) == null) {
            originalArtCache.put(targetKey, currentArt)
        }
        if (currentBmp != null && currentBmp.width >= 500 && currentBmp.height >= 500) {
            return@LaunchedEffect
        }

        val hdBitmap = HdArtUpgrader.getCached(targetKey) ?: withContext(Dispatchers.IO) {
            HdArtUpgrader.fetch(
                trackKey = targetKey,
                title = trackState.title,
                artist = trackState.artist
            )
        }
        if (hdBitmap != null && hdArtEnabled && trackState.trackKey == targetKey) {
            val upgraded = AlbumArtLoader.put(targetKey, hdBitmap)
            trackState = trackState.copy(albumArt = upgraded)
        }
    }

    // 2. 螢幕常亮控制
    LaunchedEffect(effectiveIsPlaying) {
        val window = (context as? Activity)?.window ?: return@LaunchedEffect
        if (effectiveIsPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // 3. 即時進度條與歌詞時間軸推算（120ms 精準對拍＋搓碟／拖臂連動）
    var progressRatio by remember { mutableFloatStateOf(0f) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var isDraggingSeek by remember { mutableStateOf(false) }
    var canvasScrubMode by remember { mutableStateOf<String?>(null) } // null | "disc" | "tonearm"
    var dragProgressRatio by remember { mutableFloatStateOf(0f) }
    var pendingSeekTargetMs by remember { mutableStateOf<Long?>(null) }
    var pendingSeekStartElapsed by remember { mutableLongStateOf(0L) }
    var wasPlayingBeforeSeek by remember { mutableStateOf(false) }

    var lyricsData by remember { mutableStateOf<LyricsData?>(null) }

    LaunchedEffect(canSeek) {
        if (!canSeek && (isDraggingSeek || canvasScrubMode != null)) {
            isDraggingSeek = false
            canvasScrubMode = null
        }
    }

    LaunchedEffect(trackState.trackKey) {
        pendingSeekTargetMs = null
        pendingPlayState = null
        wasPlayingBeforeSeek = false
        if (trackState.title == WAITING_TITLE) {
            lyricsData = null
        } else {
            lyricsData = LyricsRepository.getCached(trackState.trackKey)
        }
    }

    LaunchedEffect(trackState.trackKey, trackState.durationMs) {
        if (trackState.title == WAITING_TITLE) return@LaunchedEffect
        val targetKey = trackState.trackKey
        val cached = LyricsRepository.getCached(targetKey)
        if (cached != null) {
            lyricsData = cached
            return@LaunchedEffect
        }
        val fetched = withContext(Dispatchers.IO) {
            LyricsRepository.fetch(
                trackKey = targetKey,
                title = trackState.title,
                artist = trackState.artist,
                durationMs = trackState.durationMs
            )
        }
        if (trackState.trackKey == targetKey) {
            lyricsData = fetched
        }
    }

    LaunchedEffect(trackState, pendingSeekTargetMs, pendingSeekStartElapsed, effectiveIsPlaying) {
        while (true) {
            if (!isDraggingSeek) {
                val duration = trackState.durationMs.coerceAtLeast(1L)
                val now = SystemClock.elapsedRealtime()
                val reportedPos = if (trackState.isPlaying && trackState.lastUpdateElapsed > 0L) {
                    trackState.positionMs + (now - trackState.lastUpdateElapsed)
                } else {
                    trackState.positionMs
                }

                val pendingTarget = pendingSeekTargetMs
                if (pendingTarget != null) {
                    val elapsedSinceSeek = (now - pendingSeekStartElapsed).coerceAtLeast(0L)
                    val optimisticPos = if (effectiveIsPlaying || wasPlayingBeforeSeek) {
                        pendingTarget + elapsedSinceSeek
                    } else {
                        pendingTarget
                    }
                    val synced = abs(reportedPos - optimisticPos) <= 2500L
                    if (synced || elapsedSinceSeek >= 2000L) {
                        pendingSeekTargetMs = null
                        val clamped = reportedPos.coerceIn(0L, duration)
                        currentPositionMs = clamped
                        progressRatio = (clamped.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    } else {
                        val clamped = optimisticPos.coerceIn(0L, duration)
                        currentPositionMs = clamped
                        progressRatio = (clamped.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                    }
                } else {
                    val clamped = reportedPos.coerceIn(0L, duration)
                    currentPositionMs = clamped
                    progressRatio = (clamped.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                }
            }
            if (!effectiveIsPlaying && pendingSeekTargetMs == null) break
            delay(120L)
        }
    }

    // 4. 真實唱機切歌連動
    val committedTrackRef = remember { arrayOfNulls<VinylVisualSnapshot>(1) }
    var outgoingSnapshot by remember { mutableStateOf<VinylVisualSnapshot?>(null) }
    val slideProgress = remember { Animatable(1f) }
    val outgoingScale = remember { Animatable(1f) }
    var isSwitchingTrack by remember { mutableStateOf(false) }
    var activeSlideDir by remember { mutableIntStateOf(1) }

    val currentSnapshot = trackState.toVisualSnapshot()

    SideEffect {
        val prev = committedTrackRef[0]
        if (prev == null || prev.trackKey == currentSnapshot.trackKey) {
            committedTrackRef[0] = currentSnapshot
        }
    }

    LaunchedEffect(trackState.trackKey) {
        val prev = committedTrackRef[0]
        val newKey = trackState.trackKey
        if (prev == null || prev.trackKey == WAITING_TRACK_KEY || newKey == WAITING_TRACK_KEY) {
            committedTrackRef[0] = currentSnapshot
            outgoingSnapshot = null
            isSwitchingTrack = false
            outgoingScale.snapTo(1f)
            slideProgress.snapTo(1f)
            slideDirection = 1
        } else if (prev.trackKey != newKey) {
            outgoingSnapshot = prev
            committedTrackRef[0] = currentSnapshot
            activeSlideDir = slideDirection
            slideDirection = 1

            isSwitchingTrack = true
            slideProgress.snapTo(0f)
            outgoingScale.snapTo(1f)

            outgoingScale.animateTo(
                targetValue = 0.91f,
                animationSpec = tween(durationMillis = 150)
            )

            slideProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 200f)
            )

            outgoingSnapshot = null
            outgoingScale.snapTo(1f)
            isSwitchingTrack = false
        }
    }

    // 5. 可自訂防烙印機制
    val anyPanelOpen = showCustomPanel || showAppearancePanel || showGuideDialog
    var lastTouchTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var isIdle by remember { mutableStateOf(false) }

    LaunchedEffect(lastTouchTime, effectiveIsPlaying, isDraggingSeek, anyPanelOpen, burnInConfig.enabled) {
        isIdle = false
        if (burnInConfig.enabled && effectiveIsPlaying && !isDraggingSeek && !anyPanelOpen) {
            delay(12_000L)
            isIdle = true
        }
    }

    LaunchedEffect(Unit) {
        val act = context as? Activity ?: return@LaunchedEffect
        val lp = act.window.attributes
        if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
            lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            act.window.attributes = lp
        }
    }

    DisposableEffect(context) {
        onDispose {
            val window = (context as? Activity)?.window ?: return@onDispose
            val lp = window.attributes
            if (lp.screenBrightness != WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE) {
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
    }

    val controlsAlpha by animateFloatAsState(if (isIdle) 0f else 1f, tween(850), label = "ctrlAlpha")
    val bgIdleDimFactor by animateFloatAsState(
        targetValue = if (isIdle && burnInConfig.pureBlackIdle) 0f else 1f,
        animationSpec = tween(1100),
        label = "bgIdleDim"
    )

    // 6. 黑膠旋轉（含物理慣性啟停：加速啟動 ~0.5s、煞停滑行 ~0.7s；搓唱片時交由手指 1:1 控制）
    var rotationDeg by remember { mutableFloatStateOf(0f) }
    var spinSpeedDegPerSec by remember { mutableFloatStateOf(0f) }
    var hasUserInteracted by remember { mutableStateOf(false) }
    val latestPlayingForSpin by rememberUpdatedState(effectiveIsPlaying)
    val latestScrubForSpin by rememberUpdatedState(canvasScrubMode)

    LaunchedEffect(Unit) {
        val fullSpinDegPerSec = 360f / 26f
        var lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dt = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                    if (latestScrubForSpin == "disc") {
                        spinSpeedDegPerSec = 0f
                    } else {
                        val targetSpin = if (latestPlayingForSpin) fullSpinDegPerSec else 0f
                        val inertiaRate = if (targetSpin > spinSpeedDegPerSec) 5.6f else 3.8f
                        spinSpeedDegPerSec += (targetSpin - spinSpeedDegPerSec) * (dt * inertiaRate).coerceAtMost(1f)
                        if (targetSpin == 0f && spinSpeedDegPerSec < 0.08f) {
                            spinSpeedDegPerSec = 0f
                        }
                        if (spinSpeedDegPerSec > 0.001f) {
                            rotationDeg = (rotationDeg + spinSpeedDegPerSec * dt) % 360f
                        }
                    }
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    val latestCommitSeek by rememberUpdatedState<(Float) -> Unit> { finalRatio ->
        if (!canSeek || trackState.durationMs <= 1L) return@rememberUpdatedState
        val clampedRatio = finalRatio.coerceIn(0f, 1f)
        val targetMs = (clampedRatio * trackState.durationMs).toLong()
        pendingSeekTargetMs = targetMs
        pendingSeekStartElapsed = SystemClock.elapsedRealtime()
        currentPositionMs = targetMs
        progressRatio = clampedRatio
        activeController?.transportControls?.seekTo(targetMs)
        lastTouchTime = System.currentTimeMillis()
    }

    CompositionLocalProvider(LocalAppStrings provides appStrings) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(OledBlack)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        hasUserInteracted = true
                        lastTouchTime = System.currentTimeMillis()
                    }
                }
            }
    ) {
        val baseDensity = LocalDensity.current
        val realWidth = maxWidth
        val realHeight = maxHeight
        val minSide = minOf(realWidth, realHeight)
        val maxSide = maxOf(realWidth, realHeight)
        val aspectRatio = maxSide / minSide.coerceAtLeast(1.dp)

        // 三態螢幕辨識：近正方形小外螢幕 vs 橫向 vs 直向
        val isSquareScreen = aspectRatio < 1.22f && minSide < 520.dp
        val isLandscape = !isSquareScreen && realWidth > realHeight

        // 全局單一等比畫布縮放（Canvas Scaler）：
        // 以三星 S25 Ultra（直向 412×900dp / 橫向 900×412dp / 外螢幕 380×380dp）為唯一設計基準，
        // 透過覆寫播放器舞台的 LocalDensity，讓字體、歌詞、間距、按鍵與偏移以同一倍率無損放大，
        // 100% 鎖死視覺協調感，絕不被不同螢幕長寬比拉扯走樣
        val refW = when {
            isSquareScreen -> 380f
            isLandscape -> 900f
            else -> 412f
        }
        val refH = when {
            isSquareScreen -> 380f
            isLandscape -> 412f
            else -> 900f
        }
        val rw = realWidth.value / refW
        val rh = realHeight.value / refH
        val stageScale = when {
            isSquareScreen -> minOf(rw, rh)
            isLandscape -> if (rh > rw) minOf(rh, rw * 1.10f) else minOf(rw, rh)
            else -> minOf(rw, rh)
        }.coerceIn(0.72f, 2.40f)
        val stageWidthDp = realWidth.value / stageScale
        val stageHeightDp = realHeight.value / stageScale
        val stageDensity = remember(baseDensity, stageScale) {
            Density(
                density = baseDensity.density * stageScale,
                fontScale = baseDensity.fontScale
            )
        }

        val profileKey = LayoutProfileKey.resolve(isSquareScreen, isLandscape, isZoomedMode)
        val tuning = layoutTunings[profileKey] ?: LayoutTuning.defaultFor(profileKey)
        val zoomedProfileKey = LayoutProfileKey.resolve(isSquareScreen, isLandscape, true)
        val zoomedTuning = layoutTunings[zoomedProfileKey] ?: LayoutTuning.defaultFor(zoomedProfileKey)

        val targetDimAlpha = when {
            isPreviewingBrightness -> (1f - burnInConfig.idleBrightness).coerceIn(0f, 0.90f)
            isIdle && burnInConfig.enabled -> (1f - burnInConfig.idleBrightness).coerceIn(0f, 0.90f)
            else -> 0f
        }
        val animatedDimAlpha by animateFloatAsState(
            targetValue = targetDimAlpha,
            animationSpec = tween(durationMillis = if (isPreviewingBrightness) 240 else 900),
            label = "burnInDimAlpha"
        )


        // ============================================================
        // 圖層 0：專輯背景層（原生解析度全螢幕鋪滿，不受等比縮放裁切）
        // ============================================================
        FrostedAlbumBackground(
            albumArt = currentSnapshot.albumArt,
            config = bgConfig,
            theme = theme,
            idleDimFactor = bgIdleDimFactor
        )

        // ============================================================
        // 播放器主舞台（圖層 1 ~ 4）：套用全局單一等比 LocalDensity
        // ============================================================
        CompositionLocalProvider(LocalDensity provides stageDensity) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val compactControls = isSquareScreen || isLandscape

        val capsuleShadowPaint = remember {
            AndroidPaint().apply {
                isAntiAlias = true
                style = AndroidPaint.Style.FILL
            }
        }
        val capsuleShadowFilter = remember(density) {
            BlurMaskFilter(with(density) { 14.dp.toPx() }, BlurMaskFilter.Blur.NORMAL)
        }

        // 防烙印像素微移
        var shiftXTarget by remember { mutableStateOf(0.dp) }
        var shiftYTarget by remember { mutableStateOf(0.dp) }
        LaunchedEffect(isSquareScreen, anyPanelOpen, burnInConfig.enabled) {
            if (anyPanelOpen || !burnInConfig.enabled) {
                shiftXTarget = 0.dp
                shiftYTarget = 0.dp
            } else {
                while (true) {
                    delay(40_000L)
                    shiftXTarget = Random.nextInt(-5, 6).dp
                    shiftYTarget = if (isSquareScreen) Random.nextInt(-3, 4).dp else Random.nextInt(-6, 7).dp
                }
            }
        }
        val shiftX by animateDpAsState(shiftXTarget, tween(2000), label = "shiftX")
        val shiftY by animateDpAsState(shiftYTarget, tween(2000), label = "shiftY")

        val previewLyricsData = remember(context, appStrings.isEnglish) {
            val verName = try {
                context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0"
            } catch (_: Exception) {
                "1.0.0"
            }
            LyricsRepository.previewLyrics(verName, appStrings.isEnglish)
        }
        val activeLyrics = lyricsData ?: if (showCustomPanel) previewLyricsData else null
        val isLyricsLayoutOpen = tuning.lyricsEnabled && activeLyrics != null

        // 獨立且固定節奏的歌詞展開／收起彈簧（完全不受面板開關狀態或協程競態影響，速度始終均勻柔和）
        val lyricsOpenProgress by animateFloatAsState(
            targetValue = if (isLyricsLayoutOpen) 1f else 0f,
            animationSpec = spring(
                dampingRatio = 0.95f,
                stiffness = 52f
            ),
            label = "lyricsOpenProgress"
        )
        val lyricsClosedFactor = (1f - lyricsOpenProgress).coerceIn(0f, 1f)

        val layoutDpSpring = spring<Dp>(
            dampingRatio = if (showCustomPanel) Spring.DampingRatioNoBouncy else Spring.DampingRatioLowBouncy,
            stiffness = if (showCustomPanel) Spring.StiffnessHigh else Spring.StiffnessLow
        )
        val layoutFloatSpring = spring<Float>(
            dampingRatio = if (showCustomPanel) Spring.DampingRatioNoBouncy else Spring.DampingRatioLowBouncy,
            stiffness = if (showCustomPanel) Spring.StiffnessHigh else Spring.StiffnessLow
        )
        val effectiveAnchor = if (!isZoomedMode) {
            null
        } else {
            val chosen = ZoomAnchor.fromId(tuning.zoomAnchor)
            if (chosen != ZoomAnchor.AUTO) {
                chosen
            } else {
                when {
                    isLandscape -> ZoomAnchor.TOP_LEFT
                    isSquareScreen -> ZoomAnchor.TOP_RIGHT
                    else -> ZoomAnchor.RIGHT
                }
            }
        }

        // --- A. 唱片尺寸與圓心 ---
        val baseDiscSize = if (isZoomedMode) {
            when {
                isLandscape && effectiveAnchor == ZoomAnchor.BOTTOM -> minOf(maxWidth * 0.88f, maxHeight * 1.48f)
                isLandscape && (effectiveAnchor == ZoomAnchor.LEFT || effectiveAnchor == ZoomAnchor.RIGHT) ->
                    minOf(maxHeight * 1.38f, maxWidth * 0.90f)
                isLandscape -> minOf(maxHeight * 1.42f, maxWidth * 0.92f)
                isSquareScreen -> minOf(maxWidth, maxHeight) * 1.66f
                else -> minOf(maxWidth * 1.64f, maxHeight * 0.68f)
            }
        } else {
            when {
                isLandscape -> minOf(maxHeight * 0.80f, maxWidth * 0.43f)
                isSquareScreen -> minOf(maxWidth, maxHeight) * 0.37f
                else -> minOf(maxWidth * 0.66f, maxHeight * 0.34f, 250.dp)
            }
        }

        val baseCenterX = if (isZoomedMode) {
            when (effectiveAnchor) {
                ZoomAnchor.TOP_LEFT -> if (isLandscape) maxWidth * 0.34f else 0.dp
                ZoomAnchor.TOP_RIGHT -> if (isLandscape) maxWidth * 0.66f else maxWidth
                ZoomAnchor.LEFT -> 0.dp
                ZoomAnchor.BOTTOM -> maxWidth * 0.50f
                else -> maxWidth
            }
        } else {
            if (isLandscape) maxWidth * 0.305f else maxWidth / 2f
        }

        val baseCenterY = if (isZoomedMode) {
            when (effectiveAnchor) {
                ZoomAnchor.TOP_LEFT, ZoomAnchor.TOP_RIGHT -> if (isLandscape) maxHeight * 0.24f else 0.dp
                ZoomAnchor.LEFT, ZoomAnchor.RIGHT -> if (isLandscape) maxHeight * 0.50f else maxHeight * 0.52f
                ZoomAnchor.BOTTOM -> maxHeight * 1.02f
                else -> maxHeight * 0.52f
            }
        } else {
            when {
                isLandscape -> maxHeight * 0.50f
                isSquareScreen -> maxHeight * 0.295f
                else -> maxHeight * 0.36f
            }
        }


        val animatedDiscSize by animateDpAsState(
            targetValue = (baseDiscSize * tuning.discScale).coerceAtLeast(48.dp),
            animationSpec = layoutDpSpring,
            label = "discSize"
        )
        val animatedCenterX by animateDpAsState(
            targetValue = baseCenterX + tuning.discOffsetX.dp,
            animationSpec = layoutDpSpring,
            label = "discCenterX"
        )
        val animatedCenterY by animateDpAsState(
            targetValue = baseCenterY - tuning.discOffsetY.dp,
            animationSpec = layoutDpSpring,
            label = "discCenterY"
        )

        // --- B. 對齊與左右邊距 ---
        val alignBias by animateFloatAsState(
            targetValue = when {
                !isZoomedMode -> 0f
                effectiveAnchor == ZoomAnchor.TOP_LEFT || effectiveAnchor == ZoomAnchor.LEFT -> 1f
                effectiveAnchor == ZoomAnchor.TOP_RIGHT || effectiveAnchor == ZoomAnchor.RIGHT -> -1f
                else -> 0f
            },
            animationSpec = layoutFloatSpring,
            label = "alignBias"
        )
        val textAlign = when {
            !isZoomedMode -> TextAlign.Center
            effectiveAnchor == ZoomAnchor.TOP_LEFT || effectiveAnchor == ZoomAnchor.LEFT -> TextAlign.End
            effectiveAnchor == ZoomAnchor.TOP_RIGHT || effectiveAnchor == ZoomAnchor.RIGHT -> TextAlign.Start
            else -> TextAlign.Center
        }

        val cornerMargin = when {
            isSquareScreen -> 16.dp
            isLandscape -> 32.dp
            else -> 24.dp
        }
        val baseMargin = when {
            isZoomedMode && isSquareScreen -> 16.dp
            isZoomedMode && !isSquareScreen -> 24.dp
            else -> 20.dp
        }

        val rawStartPadding by animateDpAsState(
            targetValue = when {
                !isZoomedMode && isLandscape -> (maxWidth * 0.56f + tuning.marginOffsetX.dp)
                    .coerceIn(0.dp, (maxWidth * 0.80f).coerceAtLeast(0.dp))
                !isZoomedMode -> (baseMargin + tuning.marginOffsetX.dp)
                    .coerceIn(0.dp, (maxWidth * 0.42f).coerceAtLeast(8.dp))
                effectiveAnchor == ZoomAnchor.TOP_RIGHT -> (cornerMargin + tuning.marginOffsetX.dp)
                    .coerceIn(0.dp, (maxWidth * 0.55f).coerceAtLeast(8.dp))
                effectiveAnchor == ZoomAnchor.RIGHT -> ((if (isLandscape) 32.dp else baseMargin) + tuning.marginOffsetX.dp)
                    .coerceIn(0.dp, (maxWidth * 0.55f).coerceAtLeast(8.dp))
                effectiveAnchor == ZoomAnchor.TOP_LEFT || effectiveAnchor == ZoomAnchor.LEFT -> 16.dp
                effectiveAnchor == ZoomAnchor.BOTTOM -> 20.dp
                else -> (20.dp + tuning.marginOffsetX.dp)
                    .coerceIn(0.dp, (maxWidth * 0.42f).coerceAtLeast(8.dp))
            },
            animationSpec = layoutDpSpring,
            label = "startPad"
        )
        val rawEndPadding by animateDpAsState(
            targetValue = when {
                !isZoomedMode && isLandscape -> (28.dp - tuning.marginOffsetX.dp * 0.5f)
                    .coerceIn(8.dp, (maxWidth * 0.35f).coerceAtLeast(8.dp))
                !isZoomedMode -> (baseMargin + tuning.marginOffsetX.dp)
                    .coerceIn(0.dp, (maxWidth * 0.42f).coerceAtLeast(8.dp))
                effectiveAnchor == ZoomAnchor.TOP_LEFT -> (cornerMargin + tuning.marginOffsetX.dp)
                    .coerceIn(0.dp, (maxWidth * 0.55f).coerceAtLeast(8.dp))
                effectiveAnchor == ZoomAnchor.LEFT -> ((if (isLandscape) 32.dp else baseMargin) + tuning.marginOffsetX.dp)
                    .coerceIn(0.dp, (maxWidth * 0.55f).coerceAtLeast(8.dp))
                effectiveAnchor == ZoomAnchor.TOP_RIGHT || effectiveAnchor == ZoomAnchor.RIGHT -> 16.dp
                effectiveAnchor == ZoomAnchor.BOTTOM -> 20.dp
                else -> (20.dp + tuning.marginOffsetX.dp)
                    .coerceIn(0.dp, (maxWidth * 0.42f).coerceAtLeast(8.dp))
            },
            animationSpec = layoutDpSpring,
            label = "endPad"
        )
        val contentStartPadding = rawStartPadding.coerceAtLeast(0.dp)
        val contentEndPadding = rawEndPadding.coerceAtLeast(0.dp)
        val animatedBottomShiftX by animateDpAsState(
            targetValue = if (isZoomedMode && effectiveAnchor == ZoomAnchor.BOTTOM) {
                tuning.marginOffsetX.dp.coerceIn(-maxWidth * 0.42f, maxWidth * 0.42f)
            } else {
                0.dp
            },
            animationSpec = layoutDpSpring,
            label = "bottomShiftX"
        )

        // --- C. 按鍵、進度條、歌名與歌詞位置（全部在 S25 Ultra 虛擬畫布內原生計算，LocalDensity 自動等比縮放） ---
        val landscapeClassicSeekBase = (maxHeight * 0.50f - 13.dp).coerceAtLeast(76.dp)
        val isCornerAnchor = effectiveAnchor == ZoomAnchor.TOP_LEFT || effectiveAnchor == ZoomAnchor.TOP_RIGHT

        val baseControlsBottom = when {
            !isZoomedMode && isLandscape -> (landscapeClassicSeekBase - 64.dp).coerceAtLeast(12.dp)
            !isZoomedMode && isSquareScreen -> maxHeight * 0.205f
            !isZoomedMode -> 68.dp
            effectiveAnchor == ZoomAnchor.BOTTOM -> (maxHeight * (if (isLandscape) 0.58f else 0.60f))
                .coerceIn(110.dp, (maxHeight - 180.dp).coerceAtLeast(110.dp))
            isCornerAnchor -> cornerMargin
            isLandscape -> (landscapeClassicSeekBase - 64.dp).coerceAtLeast(12.dp)
            isSquareScreen -> 14.dp
            else -> 56.dp
        }
        val baseSeekBarBottom = when {
            !isZoomedMode && isLandscape -> landscapeClassicSeekBase
            !isZoomedMode && isSquareScreen -> maxHeight * 0.205f + 44.dp
            !isZoomedMode -> 126.dp
            effectiveAnchor == ZoomAnchor.BOTTOM -> baseControlsBottom + (if (compactControls) 48.dp else 58.dp)
            isCornerAnchor -> cornerMargin + (if (compactControls) 44.dp else 56.dp)
            isLandscape -> landscapeClassicSeekBase
            isSquareScreen -> 58.dp
            else -> 114.dp
        }
        val baseTitleBottom = when {
            !isZoomedMode && isLandscape -> landscapeClassicSeekBase + 40.dp
            !isZoomedMode && isSquareScreen -> maxHeight * 0.205f + 72.dp
            !isZoomedMode -> maxHeight * 0.34f
            effectiveAnchor == ZoomAnchor.BOTTOM -> baseControlsBottom + (if (compactControls) 80.dp else 96.dp)
            isCornerAnchor -> cornerMargin + (if (compactControls) 74.dp else 92.dp)
            isLandscape -> landscapeClassicSeekBase + 40.dp
            isSquareScreen -> 86.dp
            else -> maxHeight * 0.68f
        }
        val baseSeekBarWidth = when {
            !isZoomedMode && isLandscape -> maxWidth * 0.34f
            !isZoomedMode && isSquareScreen -> maxWidth * 0.68f
            !isZoomedMode -> maxWidth * 0.72f
            effectiveAnchor == ZoomAnchor.BOTTOM -> if (isLandscape) maxWidth * 0.40f else maxWidth * 0.70f
            isLandscape && isCornerAnchor -> maxWidth * 0.30f
            isLandscape -> maxWidth * 0.34f
            isSquareScreen -> maxWidth * 0.45f
            else -> maxWidth * 0.54f
        }
        val baseLyricsBottom = when {
            !isZoomedMode && isLandscape -> landscapeClassicSeekBase + 108.dp
            !isZoomedMode && isSquareScreen -> maxHeight * 0.205f + 124.dp
            !isZoomedMode -> baseSeekBarBottom + 56.dp
            effectiveAnchor == ZoomAnchor.BOTTOM -> baseTitleBottom + 78.dp
            isCornerAnchor -> baseTitleBottom + 72.dp
            isLandscape -> landscapeClassicSeekBase + 108.dp
            isSquareScreen -> 136.dp
            else -> baseSeekBarBottom + 64.dp
        }

        val rawAnchor = ZoomAnchor.fromId(tuning.zoomAnchor)
        val profileClosedDelta = LayoutTuning.lyricsClosedDeltaFor(profileKey, rawAnchor)

        val rawControlsBottom by animateDpAsState(
            targetValue = baseControlsBottom + tuning.controlsOffsetY.dp,
            animationSpec = layoutDpSpring,
            label = "ctrlBottom"
        )
        val rawSeekBarBottom by animateDpAsState(
            targetValue = baseSeekBarBottom + tuning.seekOffsetY.dp,
            animationSpec = layoutDpSpring,
            label = "seekBottom"
        )
        val rawTitleBottom by animateDpAsState(
            targetValue = baseTitleBottom + tuning.titleOffsetY.dp,
            animationSpec = layoutDpSpring,
            label = "titleBottom"
        )
        val animatedClosedCtrlDelta by animateDpAsState(
            targetValue = profileClosedDelta.controlsOffsetY.dp,
            animationSpec = layoutDpSpring,
            label = "closedCtrlDelta"
        )
        val animatedClosedSeekDelta by animateDpAsState(
            targetValue = profileClosedDelta.seekOffsetY.dp,
            animationSpec = layoutDpSpring,
            label = "closedSeekDelta"
        )
        val animatedClosedTitleDelta by animateDpAsState(
            targetValue = profileClosedDelta.titleOffsetY.dp,
            animationSpec = layoutDpSpring,
            label = "closedTitleDelta"
        )
        val animatedClosedTitleScaleDelta by animateFloatAsState(
            targetValue = profileClosedDelta.titleScale,
            animationSpec = layoutFloatSpring,
            label = "closedTitleScaleDelta"
        )
        val rawLyricsBottom by animateDpAsState(
            targetValue = (baseLyricsBottom + tuning.lyricsOffsetY.dp)
                .coerceIn(0.dp, (maxHeight - 80.dp).coerceAtLeast(0.dp)),
            animationSpec = layoutDpSpring,
            label = "lyricsBottom"
        )
        val animatedLyricsOffsetX by animateDpAsState(
            targetValue = tuning.lyricsOffsetX.dp,
            animationSpec = layoutDpSpring,
            label = "lyricsOffsetX"
        )
        val rawSeekBarWidth by animateDpAsState(
            targetValue = (baseSeekBarWidth * tuning.seekWidthScale)
                .coerceIn(48.dp, (maxWidth - 16.dp).coerceAtLeast(48.dp)),
            animationSpec = layoutDpSpring,
            label = "seekWidth"
        )
        val rawTitleMaxWidth by animateDpAsState(
            targetValue = when {
                isZoomedMode && effectiveAnchor == ZoomAnchor.BOTTOM ->
                    if (isLandscape) maxWidth * 0.60f else maxWidth * 0.88f
                isLandscape && !isZoomedMode -> maxWidth * 0.38f
                isLandscape && isZoomedMode -> maxWidth * 0.36f
                isZoomedMode && isSquareScreen -> maxWidth * 0.56f
                isZoomedMode && !isSquareScreen -> maxWidth * 0.72f
                else -> maxWidth * 0.90f
            },
            animationSpec = layoutDpSpring,
            label = "titleWidth"
        )
        val rawLyricsMaxWidth by animateDpAsState(
            targetValue = when {
                isLandscape -> maxWidth * 0.42f
                isZoomedMode && !isSquareScreen -> maxWidth * 0.84f
                isSquareScreen -> maxWidth * 0.78f
                else -> maxWidth * 0.86f
            },
            animationSpec = layoutDpSpring,
            label = "lyricsMaxW"
        )

        val targetControlsBottom = (rawControlsBottom + animatedClosedCtrlDelta * lyricsClosedFactor)
            .coerceIn(0.dp, (maxHeight - 52.dp).coerceAtLeast(0.dp))
        val targetSeekBarBottom = (rawSeekBarBottom + animatedClosedSeekDelta * lyricsClosedFactor)
            .coerceIn(0.dp, (maxHeight - 26.dp).coerceAtLeast(0.dp))
        val targetTitleBottom = (rawTitleBottom + animatedClosedTitleDelta * lyricsClosedFactor)
            .coerceIn(4.dp, (maxHeight - 54.dp).coerceAtLeast(4.dp))
        val targetLyricsBottom = rawLyricsBottom.coerceAtLeast(0.dp)
        val targetSeekBarWidth = rawSeekBarWidth.coerceAtLeast(24.dp)
        val targetTitleMaxWidth = rawTitleMaxWidth.coerceAtLeast(48.dp)
        val targetLyricsMaxWidth = rawLyricsMaxWidth.coerceAtLeast(120.dp)

        val animatedControlsScale by animateFloatAsState(
            targetValue = tuning.controlsScale,
            animationSpec = layoutFloatSpring,
            label = "ctrlScale"
        )
        val animatedLyricsScale by animateFloatAsState(
            targetValue = tuning.lyricsScale,
            animationSpec = layoutFloatSpring,
            label = "lyricsScale"
        )
        val animatedLyricsAlpha by animateFloatAsState(
            targetValue = tuning.lyricsAlpha,
            animationSpec = layoutFloatSpring,
            label = "lyricsAlpha"
        )

        val baseTitleSp = when {
            isLandscape && !isZoomedMode -> 21f
            isLandscape && isZoomedMode -> 19f
            isZoomedMode && isSquareScreen -> 20f
            !isZoomedMode && isSquareScreen -> 17f
            isZoomedMode && !isSquareScreen -> 22f
            else -> 18f
        }
        val baseArtistSp = when {
            isLandscape -> 13f
            isZoomedMode -> 13.5f
            else -> 12.5f
        }
        val animatedBaseTitleSp by animateFloatAsState(
            targetValue = baseTitleSp,
            animationSpec = layoutFloatSpring,
            label = "baseTitleSp"
        )
        val animatedBaseArtistSp by animateFloatAsState(
            targetValue = baseArtistSp,
            animationSpec = layoutFloatSpring,
            label = "baseArtistSp"
        )
        val animatedTitleScale by animateFloatAsState(
            targetValue = tuning.titleScale,
            animationSpec = layoutFloatSpring,
            label = "titleScaleBase"
        )
        val effectiveTitleScale = (animatedTitleScale + animatedClosedTitleScaleDelta * lyricsClosedFactor)
            .coerceIn(0.55f, 1.80f)
        val titleFontSizeSp = animatedBaseTitleSp * effectiveTitleScale
        val artistFontSizeSp = animatedBaseArtistSp * effectiveTitleScale

        // --- D. 無裁切完整唱片切歌滑動與升降縮放 ---
        val screenWidthPx = with(density) { maxWidth.toPx() }
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val discSizePx = with(density) { animatedDiscSize.roundToPx().coerceAtLeast(1) }
        val baseCenterXPx = with(density) { (animatedCenterX + shiftX).toPx() }
        val baseCenterYPx = with(density) { (animatedCenterY + shiftY).toPx() }

        val p = slideProgress.value
        val outT = (p * 1.22f).coerceIn(0f, 1f)
        val inT = ((p - 0.08f) / 0.92f).coerceAtLeast(0f)
        val halfDisc = discSizePx * 0.54f
        val incomingScale = if (outgoingSnapshot != null) {
            (0.91f + 0.09f * inT).coerceIn(0.91f, 1.02f)
        } else {
            1f
        }

        val (outCenterX, outCenterY, inCenterX, inCenterY) = when {
            outgoingSnapshot == null -> Quad(baseCenterXPx, baseCenterYPx, baseCenterXPx, baseCenterYPx)

            isZoomedMode && effectiveAnchor == ZoomAnchor.BOTTOM -> {
                val travelX = screenWidthPx * 0.5f + halfDisc + 24f
                Quad(
                    baseCenterXPx - activeSlideDir * travelX * outT,
                    baseCenterYPx,
                    baseCenterXPx + activeSlideDir * travelX * (1f - inT),
                    baseCenterYPx
                )
            }

            isLandscape || (isZoomedMode && (effectiveAnchor == ZoomAnchor.TOP_LEFT || effectiveAnchor == ZoomAnchor.LEFT)) -> {
                val offBottomY = screenHeightPx + halfDisc
                val offTopY = -halfDisc
                if (activeSlideDir >= 0) {
                    Quad(
                        baseCenterXPx,
                        baseCenterYPx + (offBottomY - baseCenterYPx) * outT,
                        baseCenterXPx,
                        offTopY + (baseCenterYPx - offTopY) * inT
                    )
                } else {
                    Quad(
                        baseCenterXPx,
                        baseCenterYPx + (offTopY - baseCenterYPx) * outT,
                        baseCenterXPx,
                        offBottomY + (baseCenterYPx - offBottomY) * inT
                    )
                }
            }

            isZoomedMode && effectiveAnchor == ZoomAnchor.TOP_RIGHT -> {
                val offBottomLeftX = -halfDisc
                val offBottomLeftY = screenHeightPx + halfDisc
                val offTopRightX = baseCenterXPx + halfDisc * 1.05f
                val offTopRightY = baseCenterYPx - halfDisc * 1.05f

                if (activeSlideDir >= 0) {
                    Quad(
                        baseCenterXPx + (offBottomLeftX - baseCenterXPx) * outT,
                        baseCenterYPx + (offBottomLeftY - baseCenterYPx) * outT,
                        offTopRightX + (baseCenterXPx - offTopRightX) * inT,
                        offTopRightY + (baseCenterYPx - offTopRightY) * inT
                    )
                } else {
                    Quad(
                        baseCenterXPx + (offTopRightX - baseCenterXPx) * outT,
                        baseCenterYPx + (offTopRightY - baseCenterYPx) * outT,
                        offBottomLeftX + (baseCenterXPx - offBottomLeftX) * inT,
                        offBottomLeftY + (baseCenterYPx - offBottomLeftY) * inT
                    )
                }
            }

            isZoomedMode && effectiveAnchor == ZoomAnchor.RIGHT -> {
                val offLeftX = -halfDisc
                val offRightX = baseCenterXPx + halfDisc * 1.05f
                if (activeSlideDir >= 0) {
                    Quad(
                        baseCenterXPx + (offLeftX - baseCenterXPx) * outT,
                        baseCenterYPx,
                        offRightX + (baseCenterXPx - offRightX) * inT,
                        baseCenterYPx
                    )
                } else {
                    Quad(
                        baseCenterXPx + (offRightX - baseCenterXPx) * outT,
                        baseCenterYPx,
                        offLeftX + (baseCenterXPx - offLeftX) * inT,
                        baseCenterYPx
                    )
                }
            }

            else -> {
                val travelX = screenWidthPx * 0.5f + halfDisc + 24f
                Quad(
                    baseCenterXPx - activeSlideDir * travelX * outT,
                    baseCenterYPx,
                    baseCenterXPx + activeSlideDir * travelX * (1f - inT),
                    baseCenterYPx
                )
            }
        }
        val displayRatio = if (isDraggingSeek) dragProgressRatio else progressRatio

        // ============================================================
        // 圖層 1：全螢幕無裁切黑膠唱片層（統一分流長按／雙擊／搓唱片／拖唱臂）
        // ============================================================
        val isSeekActive = isDraggingSeek || pendingSeekTargetMs != null
        val isTonearmEngaged = (
                canvasScrubMode == "tonearm" ||
                        effectiveIsPlaying ||
                        (isSeekActive && wasPlayingBeforeSeek)
                ) && !isSwitchingTrack

        val latestDiscCenterX by rememberUpdatedState(baseCenterXPx)
        val latestDiscCenterY by rememberUpdatedState(baseCenterYPx)
        val latestDiscSizePx by rememberUpdatedState(discSizePx)
        val latestDiscHitRadius by rememberUpdatedState(discSizePx * 0.58f)
        val latestTonearmEnabled by rememberUpdatedState(tuning.tonearmEnabled)
        val latestTonearmAngle by rememberUpdatedState(tuning.tonearmAngleDeg)
        val latestTonearmScale by rememberUpdatedState(tuning.tonearmScale)
        val latestProgress by rememberUpdatedState(displayRatio)
        val latestTonearmEngaged by rememberUpdatedState(isTonearmEngaged)
        val latestCanSeek by rememberUpdatedState(canSeek)
        val latestDurationMs by rememberUpdatedState(trackState.durationMs)
        val latestIsSwitching by rememberUpdatedState(isSwitchingTrack)
        val latestAnyPanelOpen by rememberUpdatedState(anyPanelOpen)
        val latestGestureConfig by rememberUpdatedState(gestureConfig)
        val latestEffectivePlaying by rememberUpdatedState(effectiveIsPlaying)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    val slopPx = 12.dp.toPx()
                    val armHitPx = 34.dp.toPx()
                    val minScrubRadiusPx = 16.dp.toPx()
                    val doubleTapDistPx = 48.dp.toPx()

                    var lastTapUpElapsed = 0L
                    var lastTapPos = Offset.Zero
                    var lastScrubEndElapsed = 0L

                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        lastTouchTime = System.currentTimeMillis()

                        val startPos = down.position
                        val cx0 = latestDiscCenterX
                        val cy0 = latestDiscCenterY
                        val size0 = latestDiscSizePx

                        val downHitArm = latestTonearmEnabled && isPointOnTonearm(
                            touch = startPos,
                            discCenterX = cx0,
                            discCenterY = cy0,
                            discSizePx = size0,
                            anchorAngleDeg = latestTonearmAngle,
                            tonearmScale = latestTonearmScale,
                            progress = latestProgress,
                            isEngaged = latestTonearmEngaged,
                            hitRadiusPx = armHitPx
                        )
                        val downHitDisc = hypot(startPos.x - cx0, startPos.y - cy0) <= latestDiscHitRadius

                        var longPressFired = false
                        var dragMode: String? = null
                        var lastScrubAngle = 0f
                        var lastScrubBucket = -1
                        var lastHapticElapsed = 0L

                        val longPressJob = scope.launch {
                            delay(380L)
                            if (dragMode != null) return@launch
                            longPressFired = true
                            if (downHitArm) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                showCustomPanel = false
                                showAppearancePanel = !showAppearancePanel
                                if (!showAppearancePanel) {
                                    previewJob?.cancel()
                                    isPreviewingBrightness = false
                                }
                            } else if (downHitDisc) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                isZoomedMode = !isZoomedMode
                            }
                        }

                        var committed = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break

                                if (!change.pressed) {
                                    longPressJob.cancel()
                                    if (dragMode != null) {
                                        val endedMode = dragMode
                                        val finalRatio = dragProgressRatio
                                        dragMode = null
                                        canvasScrubMode = null
                                        isDraggingSeek = false
                                        committed = true
                                        lastScrubEndElapsed = SystemClock.elapsedRealtime()
                                        if (endedMode == "tonearm") {
                                            triggerCustomHaptic(context, latestGestureConfig, 24L)
                                        }
                                        latestCommitSeek(finalRatio)
                                    } else if (!longPressFired && downHitDisc && !downHitArm && !latestAnyPanelOpen) {
                                        val now = SystemClock.elapsedRealtime()
                                        val isDoubleTap = (now - lastTapUpElapsed <= 320L) &&
                                                (now - lastScrubEndElapsed > 450L) &&
                                                hypot(
                                                    change.position.x - lastTapPos.x,
                                                    change.position.y - lastTapPos.y
                                                ) <= doubleTapDistPx
                                        if (isDoubleTap) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            isZoomedMode = !isZoomedMode
                                            lastTapUpElapsed = 0L
                                        } else {
                                            lastTapUpElapsed = now
                                            lastTapPos = change.position
                                        }
                                    }
                                    break
                                }

                                if (longPressFired) continue

                                val cx = latestDiscCenterX
                                val cy = latestDiscCenterY
                                val dSize = latestDiscSizePx

                                if (dragMode == null) {
                                    val moveDist = hypot(
                                        change.position.x - startPos.x,
                                        change.position.y - startPos.y
                                    )
                                    if (moveDist <= slopPx) continue

                                    longPressJob.cancel()

                                    val canScrub = latestCanSeek &&
                                            latestDurationMs > 1L &&
                                            !latestIsSwitching &&
                                            !latestAnyPanelOpen

                                    if (!canScrub) continue

                                    if (downHitArm && latestGestureConfig.tonearmScrubEnabled) {
                                        dragMode = "tonearm"
                                        canvasScrubMode = "tonearm"
                                        wasPlayingBeforeSeek = latestEffectivePlaying
                                        isDraggingSeek = true
                                        val initRatio = computeTonearmProgressFromPoint(
                                            touch = change.position,
                                            discCenterX = cx,
                                            discCenterY = cy,
                                            discSizePx = dSize,
                                            anchorAngleDeg = latestTonearmAngle
                                        )
                                        dragProgressRatio = initRatio ?: latestProgress
                                        lastScrubBucket = (dragProgressRatio * 20f).toInt()
                                        lastHapticElapsed = SystemClock.elapsedRealtime()
                                        triggerCustomHaptic(context, latestGestureConfig, 18L)
                                        change.consume()
                                    } else if (downHitDisc && latestGestureConfig.discScrubEnabled) {
                                        dragMode = "disc"
                                        canvasScrubMode = "disc"
                                        wasPlayingBeforeSeek = latestEffectivePlaying
                                        isDraggingSeek = true
                                        dragProgressRatio = latestProgress
                                        lastScrubAngle = atan2(change.position.y - cy, change.position.x - cx)
                                        lastScrubBucket = ((dragProgressRatio * latestDurationMs.coerceAtLeast(1L)) / 5000f).toInt()
                                        lastHapticElapsed = SystemClock.elapsedRealtime()
                                        triggerCustomHaptic(context, latestGestureConfig, 18L)
                                        change.consume()
                                    }
                                } else {
                                    change.consume()
                                    lastTouchTime = System.currentTimeMillis()

                                    if (dragMode == "tonearm") {
                                        computeTonearmProgressFromPoint(
                                            touch = change.position,
                                            discCenterX = cx,
                                            discCenterY = cy,
                                            discSizePx = dSize,
                                            anchorAngleDeg = latestTonearmAngle
                                        )?.let { ratio ->
                                            dragProgressRatio = ratio
                                            val bucket = (ratio * 20f).toInt()
                                            val nowMs = SystemClock.elapsedRealtime()
                                            if (bucket != lastScrubBucket && nowMs - lastHapticElapsed >= 65L) {
                                                lastScrubBucket = bucket
                                                lastHapticElapsed = nowMs
                                                triggerCustomHaptic(context, latestGestureConfig, 14L)
                                            }
                                        }
                                    } else if (dragMode == "disc") {
                                        val dist = hypot(change.position.x - cx, change.position.y - cy)
                                        if (dist >= minScrubRadiusPx) {
                                            val ang = atan2(change.position.y - cy, change.position.x - cx)
                                            var dRad = ang - lastScrubAngle
                                            if (dRad > PI.toFloat()) dRad -= (PI * 2.0).toFloat()
                                            if (dRad < -PI.toFloat()) dRad += (PI * 2.0).toFloat()
                                            lastScrubAngle = ang

                                            val dDeg = dRad * (180f / PI.toFloat())
                                            rotationDeg = (rotationDeg + dDeg + 360f) % 360f

                                            val secPerRev = latestGestureConfig.discScrubSecPerRev.coerceIn(10, 60)
                                            val deltaMs = (dRad / (PI * 2.0).toFloat()) * (secPerRev * 1000f)
                                            dragProgressRatio = (
                                                    dragProgressRatio +
                                                            deltaMs / latestDurationMs.coerceAtLeast(1L).toFloat()
                                                    ).coerceIn(0f, 1f)
                                            val bucket = ((dragProgressRatio * latestDurationMs.coerceAtLeast(1L)) / 5000f).toInt()
                                            val nowMs = SystemClock.elapsedRealtime()
                                            if (bucket != lastScrubBucket && nowMs - lastHapticElapsed >= 55L) {
                                                lastScrubBucket = bucket
                                                lastHapticElapsed = nowMs
                                                triggerCustomHaptic(context, latestGestureConfig, 15L)
                                            }
                                        }
                                    }
                                }
                            }
                        } finally {
                            longPressJob.cancel()
                            if (dragMode != null && !committed) {
                                canvasScrubMode = null
                                isDraggingSeek = false
                            }
                        }
                    }
                }
        ) {
            val outgoing = outgoingSnapshot
            if (outgoing != null && outT < 0.999f) {
                UnclippedDiscLayer(outCenterX, outCenterY, discSizePx) {
                    VinylDiscVisual(
                        albumArt = outgoing.albumArt,
                        discSize = animatedDiscSize,
                        rotationProvider = { rotationDeg },
                        theme = theme,
                        alpha = 1f,
                        scale = outgoingScale.value,
                        showSoftShadow = bgConfig.enabled && bgIdleDimFactor > 0.05f,
                        discStyle = discStyle,
                        durationMs = trackState.durationMs
                    )
                }
            }

            if (outgoing == null || p > 0.01f) {
                UnclippedDiscLayer(inCenterX, inCenterY, discSizePx) {
                    VinylDiscVisual(
                        albumArt = currentSnapshot.albumArt,
                        discSize = animatedDiscSize,
                        rotationProvider = { rotationDeg },
                        theme = theme,
                        alpha = 1f,
                        scale = incomingScale,
                        showSoftShadow = bgConfig.enabled && bgIdleDimFactor > 0.05f,
                        discStyle = discStyle,
                        durationMs = trackState.durationMs
                    )
                }
            }
        }

        // ============================================================
        // 圖層 1.5：360° 軌道消光極簡唱臂
        // ============================================================
        if (tuning.tonearmEnabled) {
            VinylTonearmOverlay(
                discCenterX = baseCenterXPx,
                discCenterY = baseCenterYPx,
                discSizePx = discSizePx,
                anchorAngleDeg = tuning.tonearmAngleDeg,
                tonearmScale = tuning.tonearmScale,
                progress = displayRatio,
                isEngaged = isTonearmEngaged,
                isEditing = showCustomPanel,
                theme = theme,
                alpha = 1f,
                isDraggingArm = canvasScrubMode == "tonearm",
                onTonearmLanded = {
                    if (hasUserInteracted) {
                        triggerCustomHaptic(context, gestureConfig, 22L)
                    }
                }
            )
        }

        // ============================================================
        // 圖層 2：歌名與歌手（無裁切柔和羽化柔影，長按喚出排版工作台）
        // ============================================================
        val textShadow = if (bgConfig.enabled) {
            Shadow(
                color = OledBlack.copy(alpha = 0.44f),
                offset = Offset(0f, 2f),
                blurRadius = 14f
            )
        } else {
            null
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .offset(x = shiftX + animatedBottomShiftX, y = shiftY)
                .padding(start = contentStartPadding, end = contentEndPadding)
                .padding(bottom = targetTitleBottom)
                .graphicsLayer { clip = false },
            contentAlignment = BiasAlignment(horizontalBias = alignBias, verticalBias = 1f)
        ) {
            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = 120.dp, minHeight = 48.dp)
                    .widthIn(max = targetTitleMaxWidth)
                    .graphicsLayer { clip = false }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onLongPress = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                previewJob?.cancel()
                                isPreviewingBrightness = false
                                showAppearancePanel = false
                                showCustomPanel = !showCustomPanel
                            }
                        )
                    }
                    .padding(vertical = 6.dp, horizontal = 6.dp),
                contentAlignment = BiasAlignment(horizontalBias = alignBias, verticalBias = 1f)
            ) {
                AnimatedContent(
                    targetState = currentSnapshot,
                    contentKey = { it.trackKey },
                    transitionSpec = {
                        (fadeIn(tween(300)) togetherWith fadeOut(tween(200))) using SizeTransform(clip = false)
                    },
                    label = "TextTransition"
                ) { visual ->
                    Column(
                        horizontalAlignment = BiasAlignment.Horizontal(alignBias),
                        modifier = Modifier.graphicsLayer { clip = false }
                    ) {
                        val displayTitle = when (visual.title) {
                            WAITING_TITLE -> appStrings.waitingTitle
                            "音樂播放中" -> appStrings.nowPlayingFallback
                            else -> visual.title
                        }
                        val displayArtist = when (visual.artist) {
                            WAITING_SUBTITLE -> appStrings.waitingSubtitle
                            "音樂播放中" -> appStrings.nowPlayingFallback
                            else -> visual.artist
                        }
                        Text(
                            text = displayTitle,
                            color = theme.soft.copy(alpha = 0.96f),
                            fontSize = titleFontSizeSp.sp,
                            lineHeight = (titleFontSizeSp * 1.24f).sp,
                            fontWeight = if (isZoomedMode || isLandscape) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = if (isZoomedMode || isLandscape) 2 else 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = textAlign,
                            style = TextStyle(shadow = textShadow)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = displayArtist,
                            color = theme.muted,
                            fontSize = artistFontSizeSp.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = textAlign,
                            style = TextStyle(shadow = textShadow)
                        )
                    }
                }
            }
        }

        // ============================================================
        // 圖層 2.5：四層非對稱滾動同步歌詞（中大中小、獨立間距與粗細）
        // ============================================================
        val displayPositionMs = if (isDraggingSeek) {
            (dragProgressRatio * trackState.durationMs).toLong()
        } else {
            currentPositionMs
        }
        val activeLyricIndex = remember(activeLyrics, displayPositionMs, trackState.durationMs, showCustomPanel) {
            when {
                activeLyrics == null -> -1
                activeLyrics.isPreview -> 1
                else -> LyricsRepository.findActiveLineIndex(activeLyrics, displayPositionMs, trackState.durationMs)
            }
        }

        var lastRenderedLyrics by remember { mutableStateOf<LyricsData?>(null) }
        var lastRenderedLyricIndex by remember { mutableIntStateOf(1) }
        if (activeLyrics != null) {
            lastRenderedLyrics = activeLyrics
            lastRenderedLyricIndex = activeLyricIndex
        }

        val switchLyricsAlpha by animateFloatAsState(
            targetValue = if (isSwitchingTrack) 0f else 1f,
            animationSpec = tween(durationMillis = 180),
            label = "switchLyricsAlpha"
        )
        val lyricsCombinedAlpha = (lyricsOpenProgress * switchLyricsAlpha).coerceIn(0f, 1f)
        val shownLyrics = activeLyrics ?: lastRenderedLyrics

        if (lyricsCombinedAlpha > 0.004f && shownLyrics != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .offset(x = shiftX + animatedBottomShiftX + animatedLyricsOffsetX, y = shiftY)
                    .padding(start = contentStartPadding, end = contentEndPadding)
                    .padding(bottom = targetLyricsBottom)
                    .graphicsLayer {
                        alpha = lyricsCombinedAlpha
                        translationY = (1f - lyricsOpenProgress) * 20.dp.toPx()
                        clip = false
                    },
                contentAlignment = BiasAlignment(horizontalBias = alignBias, verticalBias = 1f)
            ) {
                SyncedLyricsOverlay(
                    lyrics = shownLyrics,
                    activeIndex = if (activeLyrics != null) activeLyricIndex else lastRenderedLyricIndex,
                    scale = animatedLyricsScale,
                    baseAlpha = animatedLyricsAlpha,
                    lineGapDp = tuning.lyricsLineGap,
                    fontWeightValue = tuning.lyricsWeight,
                    alignBias = alignBias,
                    textAlign = textAlign,
                    theme = theme,
                    textShadow = textShadow,
                    modifier = Modifier.widthIn(max = targetLyricsMaxWidth)
                )
            }
        }

        // ============================================================
        // 圖層 3：進度條（不支援跳轉時自動鎖定為純顯示，不顯圓點）
        // ============================================================
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .offset(x = shiftX + animatedBottomShiftX, y = shiftY)
                .graphicsLayer {
                    alpha = controlsAlpha
                    compositingStrategy = if (controlsAlpha < 0.999f) {
                        CompositingStrategy.Offscreen
                    } else {
                        CompositingStrategy.Auto
                    }
                }
                .padding(start = contentStartPadding, end = contentEndPadding)
                .padding(bottom = targetSeekBarBottom),
            contentAlignment = BiasAlignment(horizontalBias = alignBias, verticalBias = 0f)
        ) {
            SeekableProgressBar(
                progress = displayRatio,
                isDragging = isDraggingSeek,
                enabled = !isIdle && trackState.durationMs > 1L,
                readOnly = !canSeek,
                theme = theme,
                modifier = Modifier.width(targetSeekBarWidth),
                onDragStart = { ratio ->
                    if (!canSeek) return@SeekableProgressBar
                    wasPlayingBeforeSeek = effectiveIsPlaying || wasPlayingBeforeSeek
                    isDraggingSeek = true
                    dragProgressRatio = ratio
                    lastTouchTime = System.currentTimeMillis()
                },
                onDrag = { ratio ->
                    if (!canSeek) return@SeekableProgressBar
                    dragProgressRatio = ratio
                    lastTouchTime = System.currentTimeMillis()
                },
                onDragEnd = { finalRatio ->
                    if (!canSeek) return@SeekableProgressBar
                    if (!isDraggingSeek) {
                        wasPlayingBeforeSeek = effectiveIsPlaying
                    }
                    isDraggingSeek = false
                    latestCommitSeek(finalRatio)
                }
            )
        }

        // ============================================================
        // 圖層 4：Material 3 純色控制膠囊（依播放器權限動態顯示可用按鍵）
        // ============================================================
        if (showControlsCapsule) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .offset(x = shiftX + animatedBottomShiftX, y = shiftY)
                    .padding(start = contentStartPadding, end = contentEndPadding)
                    .padding(bottom = targetControlsBottom),
                contentAlignment = BiasAlignment(horizontalBias = alignBias, verticalBias = 0f)
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            scaleX = animatedControlsScale
                            scaleY = animatedControlsScale
                            transformOrigin = TransformOrigin(
                                pivotFractionX = (alignBias + 1f) / 2f,
                                pivotFractionY = 0.5f
                            )
                        }
                        .layout { measurable, constraints ->
                            val bleedPx = 24.dp.roundToPx()
                            val placeable = measurable.measure(
                                constraints.copy(
                                    minWidth = 0,
                                    minHeight = 0,
                                    maxWidth = Constraints.Infinity,
                                    maxHeight = Constraints.Infinity
                                )
                            )
                            val coreW = (placeable.width - bleedPx * 2).coerceAtLeast(0)
                            val coreH = (placeable.height - bleedPx * 2).coerceAtLeast(0)
                            layout(coreW, coreH) {
                                placeable.place(-bleedPx, -bleedPx)
                            }
                        }
                        .graphicsLayer {
                            alpha = controlsAlpha
                            compositingStrategy = if (controlsAlpha < 0.999f) {
                                CompositingStrategy.Offscreen
                            } else {
                                CompositingStrategy.Auto
                            }
                        }
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (bgConfig.enabled) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            capsuleShadowPaint.color = OledBlack.copy(alpha = 0.42f).toArgb()
                            capsuleShadowPaint.maskFilter = capsuleShadowFilter
                            val r = size.height / 2f
                            val dy = 4.dp.toPx()
                            drawIntoCanvas { canvas ->
                                canvas.nativeCanvas.drawRoundRect(
                                    0f,
                                    dy,
                                    size.width,
                                    size.height + dy,
                                    r,
                                    r,
                                    capsuleShadowPaint
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(theme.surface)
                            .padding(
                                horizontal = if (compactControls) 8.dp else 10.dp,
                                vertical = if (compactControls) 5.dp else 6.dp
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (compactControls) 7.dp else 10.dp)
                    ) {
                        if (canSkipPrev) {
                            SpringySkipButton(
                                enabled = !isIdle,
                                compact = compactControls,
                                theme = theme,
                                onClick = {
                                    pendingPlayState = null
                                    slideDirection = -1
                                    activeController?.transportControls?.skipToPrevious()
                                }
                            ) {
                                PrevIcon(theme.accent)
                            }
                        }

                        if (canPlayPause) {
                            ExpressivePlayPauseButton(
                                isPlaying = effectiveIsPlaying,
                                enabled = !isIdle,
                                compact = compactControls,
                                theme = theme,
                                onClick = {
                                    val nextPlaying = !effectiveIsPlaying
                                    pendingSeekTargetMs = null
                                    pendingPlayState = nextPlaying
                                    pendingPlayUntilElapsed = SystemClock.elapsedRealtime() + 2000L
                                    wasPlayingBeforeSeek = nextPlaying
                                    togglePlayback(activeController, effectiveIsPlaying)
                                }
                            )
                        }

                        if (canSkipNext) {
                            SpringySkipButton(
                                enabled = !isIdle,
                                compact = compactControls,
                                theme = theme,
                                onClick = {
                                    pendingPlayState = null
                                    slideDirection = 1
                                    activeController?.transportControls?.skipToNext()
                                }
                            ) {
                                NextIcon(theme.accent)
                            }
                        }
                    }
                }
            }
        }

            }
        }

        // 防烙印相對亮度遮罩（原生解析度全螢幕覆蓋）
        if (animatedDimAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = animatedDimAlpha))
            )
        }

        // ============================================================
        // 圖層 5：Material 3 Expressive 排版工作台（長按歌名）
        // ============================================================
        AnimatedVisibility(
            visible = showCustomPanel,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.fillMaxSize()
        ) {
            CustomizationPanel(
                theme = theme,
                profileKey = profileKey,
                tuning = tuning,
                currentZoomAnchor = zoomedTuning.zoomAnchor,
                screenWidthDp = realWidth.value,
                screenHeightDp = realHeight.value,
                stageWidthDp = stageWidthDp,
                stageHeightDp = stageHeightDp,
                isLyricsOpen = tuning.lyricsEnabled,
                onSelectZoomAnchor = { anchor ->
                    LayoutStorage.save(prefs, zoomedProfileKey, zoomedTuning)
                    val restored = LayoutStorage.loadForAnchor(prefs, zoomedProfileKey, anchor)
                    layoutTunings = layoutTunings + (zoomedProfileKey to restored)
                    LayoutStorage.save(prefs, zoomedProfileKey, restored)
                    if (!isZoomedMode) isZoomedMode = true
                },
                onUpdateTuning = { newTuning ->
                    layoutTunings = layoutTunings + (profileKey to newTuning)
                    LayoutStorage.save(prefs, profileKey, newTuning)
                },
                onResetCategory = { category ->
                    val updated = LayoutStorage.resetCategory(
                        prefs = prefs,
                        key = profileKey,
                        current = tuning,
                        category = category,
                        seekOnly = !showControlsCapsule
                    )
                    layoutTunings = layoutTunings + (profileKey to updated)
                },
                onClose = { showCustomPanel = false },
                discStyle = discStyle,
                onUpdateDiscStyle = { newStyle ->
                    discStyle = newStyle
                    DiscStyleStorage.save(prefs, newStyle)
                },
                gestureConfig = gestureConfig,
                onUpdateGesture = { newGesture ->
                    gestureConfig = newGesture
                    GestureStorage.save(prefs, newGesture)
                },
                controlsHidden = !showControlsCapsule,
                seekAllowed = canSeek
            )
        }

        // ============================================================
        // 圖層 6：Material 3 Expressive 外觀與護螢幕面板（長按唱臂）
        // ============================================================
        AnimatedVisibility(
            visible = showAppearancePanel,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.fillMaxSize()
        ) {
            AppearancePanel(
                theme = theme,
                selectedThemeId = selectedThemeId,
                bgConfig = bgConfig,
                burnInConfig = burnInConfig,
                isPreviewingBrightness = isPreviewingBrightness,
                onSelectTheme = { id ->
                    selectedThemeId = id
                    prefs.edit().putString("theme_id", id).apply()
                    VinylWidgetProvider.syncFromSystem(context, forceRender = true)
                    TurntableWidgetProvider.syncFromSystem(context, forceRender = true)
                },
                onUpdateBg = { newBg ->
                    bgConfig = newBg
                    BackgroundStorage.save(prefs, newBg)
                },
                onResetBg = {
                    bgConfig = BackgroundStorage.reset(prefs)
                },
                onUpdateBurnIn = { newBurnIn ->
                    burnInConfig = newBurnIn
                    BurnInStorage.save(prefs, newBurnIn)
                    if (!newBurnIn.enabled) {
                        previewJob?.cancel()
                        isPreviewingBrightness = false
                    }
                },
                onPreviewBrightness = {
                    if (isPreviewingBrightness) {
                        previewJob?.cancel()
                        isPreviewingBrightness = false
                    } else {
                        previewJob?.cancel()
                        previewJob = scope.launch {
                            isPreviewingBrightness = true
                            delay(3000L)
                            isPreviewingBrightness = false
                        }
                    }
                },
                hdArtEnabled = hdArtEnabled,
                onToggleHdArt = { enabled ->
                    hdArtEnabled = enabled
                    prefs.edit().putBoolean("hd_art_enabled", enabled).apply()
                },
                onClose = {
                    previewJob?.cancel()
                    isPreviewingBrightness = false
                    showAppearancePanel = false
                },
                pureViewEnabled = pureViewEnabled,
                onTogglePureView = { enabled ->
                    pureViewEnabled = enabled
                    PureViewStorage.save(prefs, enabled)
                },
                discStyle = discStyle,
                onUpdateDiscStyle = { newStyle ->
                    discStyle = newStyle
                    DiscStyleStorage.save(prefs, newStyle)
                },
                onResetDiscStyle = {
                    discStyle = DiscStyleStorage.reset(prefs)
                },
                onExportPreset = {
                    PresetBackupManager.exportCode(prefs)
                },
                onImportPreset = { code ->
                    val ok = PresetBackupManager.importCode(prefs, code)
                    if (ok) {
                        layoutTunings = LayoutStorage.loadAll(prefs)
                        discStyle = DiscStyleStorage.load(prefs)
                        gestureConfig = GestureStorage.load(prefs)
                        bgConfig = BackgroundStorage.load(prefs)
                        burnInConfig = BurnInStorage.load(prefs)
                        selectedThemeId = prefs.getString("theme_id", "dynamic") ?: "dynamic"
                        pureViewEnabled = PureViewStorage.load(prefs)
                        hdArtEnabled = prefs.getBoolean("hd_art_enabled", true)
                        VinylWidgetProvider.syncFromSystem(context, forceRender = true)
                        TurntableWidgetProvider.syncFromSystem(context, forceRender = true)
                    }
                    ok
                },
                appLangMode = appLangMode,
                onSelectLanguage = { mode ->
                    appLangMode = mode
                    prefs.edit().putString("app_lang", mode).apply()
                },
                onOpenGuide = {
                    showAppearancePanel = false
                    showCustomPanel = false
                    showGuideDialog = true
                }
            )
        }

        // ============================================================
        // 圖層 7：首次開啟手勢教學彈窗（可隨時於唱臂設定分頁重開）
        // ============================================================
        AnimatedVisibility(
            visible = showGuideDialog,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(180)),
            modifier = Modifier.fillMaxSize()
        ) {
            GestureGuideDialog(
                theme = theme,
                onDismiss = {
                    showGuideDialog = false
                    prefs.edit().putBoolean("has_seen_guide_v1", true).apply()
                }
            )
        }
    }
    }
}

private fun togglePlayback(controller: MediaController?, isPlaying: Boolean) {
    if (isPlaying) {
        controller?.transportControls?.pause()
    } else {
        controller?.transportControls?.play()
    }
}

private fun friendlyAppName(packageName: String?): String = when {
    packageName.isNullOrBlank() -> "音樂播放中"
    packageName.contains("youtube.music", ignoreCase = true) -> "YouTube Music"
    packageName.contains("youtube", ignoreCase = true) -> "YouTube"
    packageName.contains("spotify", ignoreCase = true) -> "Spotify"
    packageName.contains("apple.android.music", ignoreCase = true) -> "Apple Music"
    packageName.contains("kkbox", ignoreCase = true) -> "KKBOX"
    packageName.contains("soundcloud", ignoreCase = true) -> "SoundCloud"
    packageName.contains("samsung.android.app.music", ignoreCase = true) -> "Samsung Music"
    else -> "音樂播放中"
}

private fun extractTrackState(
    controller: MediaController,
    previous: TrackUiState? = null
): TrackUiState {
    val meta = controller.metadata
    val state = controller.playbackState
    val playing = when (state?.state) {
        PlaybackState.STATE_PLAYING -> true
        PlaybackState.STATE_BUFFERING -> previous?.isPlaying ?: true
        else -> false
    }

    val rawActions = state?.actions ?: 0L
    val preservedActions = when {
        rawActions > 0L -> rawActions
        previous != null && previous.sourcePackage == controller.packageName && previous.supportedActions > 0L ->
            previous.supportedActions
        else -> -1L
    }

    if (meta == null && previous != null &&
        previous.sourcePackage == controller.packageName &&
        previous.title != WAITING_TITLE
    ) {
        return previous.copy(
            isPlaying = playing,
            positionMs = state?.position ?: previous.positionMs,
            lastUpdateElapsed = state?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(),
            supportedActions = preservedActions
        )
    }

    val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
        ?.takeIf { it.isNotBlank() } ?: WAITING_TITLE
    val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
        ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.takeIf { it.isNotBlank() }
        ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)?.takeIf { it.isNotBlank() }
        ?: if (title == WAITING_TITLE) WAITING_SUBTITLE else friendlyAppName(controller.packageName)
    val trackKey = "$title|$artist"

    val inlineArt = AlbumArtLoader.extractInlineBitmap(meta)?.let { raw ->
        AlbumArtLoader.put(trackKey, raw)
    }

    val resolvedArt = inlineArt
        ?: AlbumArtLoader.get(trackKey)
        ?: if (previous?.trackKey == trackKey) previous.albumArt else null

    val artUri = AlbumArtLoader.extractArtUri(meta)
        ?: if (previous?.trackKey == trackKey) previous.artUri else null

    val duration = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 } ?: 1L
    val finalActions = if (title == WAITING_TITLE) -1L else preservedActions

    return TrackUiState(
        title = title,
        artist = artist,
        albumArt = resolvedArt,
        artUri = artUri,
        sourcePackage = controller.packageName,
        isPlaying = playing,
        positionMs = state?.position ?: 0L,
        durationMs = duration,
        lastUpdateElapsed = state?.lastPositionUpdateTime ?: SystemClock.elapsedRealtime(),
        supportedActions = finalActions
    )
}