package com.example.quietvinyl

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

enum class WidgetColorMode(
    val id: String,
    val label: String,
    val desc: String
) {
    DYNAMIC("dynamic", "彩色取色", "唱片與唱臂自動跟隨封面變色"),
    FULL_BW("full_bw", "全黑白", "唱片、唱臂與封面全轉為極簡黑白"),
    MONO_DISC("mono_disc", "純黑膠", "經典純黑銀唱片，保留彩色封面"),
    FOLLOW_APP("follow_app", "跟隨 App", "同步套用 App 內選擇的主題色");

    companion object {
        fun fromId(id: String?): WidgetColorMode =
            entries.firstOrNull { it.id == id } ?: DYNAMIC
    }
}

data class WidgetConfig(
    val colorMode: WidgetColorMode = WidgetColorMode.DYNAMIC,
    val showSheen: Boolean = true,
    val hideDiscWhenPaused: Boolean = true,
    val chassisAlphaPercent: Int = 100,
    val buttonAlphaPercent: Int = 100
) {
    fun signatureKey(): String =
        "${colorMode.id}|$showSheen|$hideDiscWhenPaused|$chassisAlphaPercent|$buttonAlphaPercent"
}

class VinylWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        syncFromSystem(context, forceRender = true)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_TOGGLE_PLAY_PAUSE) {
            togglePlaybackFromArm(context)
        }
    }

    companion object {
        private const val PREFS_NAME = "quiet_vinyl_prefs"
        private const val ACTION_TOGGLE_PLAY_PAUSE = "com.example.quietvinyl.VINYL_ARM_TOGGLE"
        private const val ARM_ANIM_STEPS = 6
        private const val ARM_FRAME_INTERVAL_MS = 45L

        private val mainHandler = Handler(Looper.getMainLooper())
        private var pendingPauseRunnable: Runnable? = null
        private val activeArmRunnables = mutableListOf<Runnable>()

        private var isAnimatingArm: Boolean = false
        private var animTargetPlaying: Boolean? = null

        private var lastRenderedSignature: String? = null
        private var lastStablePlaying: Boolean = false
        private var lastTrackKey: String = ""
        private var lastValidArt: Bitmap? = null
        private var trackChangedAtMs: Long = 0L
        private var userInitiatedPauseAtMs: Long = 0L
        private var currentArmProgress: Float = 0f

        private data class WidgetPalette(
            val accent: Int,
            val surface: Int,
            val discLight: Int,
            val discMid: Int,
            val discDark: Int
        )

        private val PRESET_PALETTES: Map<String, WidgetPalette> = mapOf(
            "ocean" to WidgetPalette(
                accent = Color.parseColor("#A8C7FA"),
                surface = Color.parseColor("#0D1B2A"),
                discLight = Color.parseColor("#132438"),
                discMid = Color.parseColor("#101F30"),
                discDark = Color.parseColor("#070C14")
            ),
            "mono" to WidgetPalette(
                accent = Color.parseColor("#E6E8EC"),
                surface = Color.parseColor("#181A1D"),
                discLight = Color.parseColor("#282B30"),
                discMid = Color.parseColor("#1B1D21"),
                discDark = Color.parseColor("#0B0C0E")
            ),
            "gold" to WidgetPalette(
                accent = Color.parseColor("#F3D5A5"),
                surface = Color.parseColor("#221A10"),
                discLight = Color.parseColor("#332615"),
                discMid = Color.parseColor("#251B0F"),
                discDark = Color.parseColor("#100B06")
            ),
            "mint" to WidgetPalette(
                accent = Color.parseColor("#A7E3C6"),
                surface = Color.parseColor("#0E2019"),
                discLight = Color.parseColor("#183328"),
                discMid = Color.parseColor("#11261E"),
                discDark = Color.parseColor("#07110D")
            ),
            "lavender" to WidgetPalette(
                accent = Color.parseColor("#D4BDFD"),
                surface = Color.parseColor("#1B1429"),
                discLight = Color.parseColor("#2C2042"),
                discMid = Color.parseColor("#201730"),
                discDark = Color.parseColor("#0C0814")
            ),
            "rose" to WidgetPalette(
                accent = Color.parseColor("#F8BBD0"),
                surface = Color.parseColor("#26131A"),
                discLight = Color.parseColor("#3B1D27"),
                discMid = Color.parseColor("#2B141C"),
                discDark = Color.parseColor("#12080B")
            ),
            "crimson" to WidgetPalette(
                accent = Color.parseColor("#F29B9B"),
                surface = Color.parseColor("#261010"),
                discLight = Color.parseColor("#3D1717"),
                discMid = Color.parseColor("#2B1010"),
                discDark = Color.parseColor("#120606")
            )
        )

        fun markUserInitiatedPause() {
            userInitiatedPauseAtMs = System.currentTimeMillis()
        }

        private fun cancelArmAnimation() {
            activeArmRunnables.forEach { mainHandler.removeCallbacks(it) }
            activeArmRunnables.clear()
            isAnimatingArm = false
            animTargetPlaying = null
        }

        private fun easeOutCubic(t: Float): Float {
            val inv = 1f - t.coerceIn(0f, 1f)
            return 1f - inv * inv * inv
        }

        private fun animateTonearm(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            palette: WidgetPalette,
            fromProgress: Float,
            toProgress: Float,
            targetPlaying: Boolean,
            onComplete: (() -> Unit)? = null
        ) {
            cancelArmAnimation()
            if (abs(toProgress - fromProgress) < 0.01f) {
                currentArmProgress = toProgress
                onComplete?.invoke()
                return
            }

            isAnimatingArm = true
            animTargetPlaying = targetPlaying

            for (step in 1..ARM_ANIM_STEPS) {
                val r = Runnable {
                    val t = easeOutCubic(step.toFloat() / ARM_ANIM_STEPS.toFloat())
                    val progress = fromProgress + (toProgress - fromProgress) * t
                    currentArmProgress = progress

                    val armBmp = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888).also {
                        drawTonearmOnCanvas(Canvas(it), 480, progress, palette)
                    }
                    val partial = RemoteViews(context.packageName, R.layout.widget_quiet_vinyl).apply {
                        setImageViewBitmap(R.id.widget_arm_image, armBmp)
                    }
                    ids.forEach { id ->
                        manager.partiallyUpdateAppWidget(id, partial)
                    }

                    if (step == ARM_ANIM_STEPS) {
                        activeArmRunnables.clear()
                        isAnimatingArm = false
                        animTargetPlaying = null
                        onComplete?.invoke()
                    }
                }
                activeArmRunnables.add(r)
                mainHandler.postDelayed(r, step * ARM_FRAME_INTERVAL_MS)
            }
        }

        private fun togglePlaybackFromArm(context: Context) {
            val appCtx = context.applicationContext
            try {
                val msm = appCtx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                val listener = ComponentName(appCtx, MediaNotificationListener::class.java)
                val controllers = msm?.getActiveSessions(listener).orEmpty()
                val target = controllers.firstOrNull {
                    it.playbackState?.state == PlaybackState.STATE_PLAYING
                } ?: controllers.firstOrNull()

                if (target != null) {
                    if (target.playbackState?.state == PlaybackState.STATE_PLAYING) {
                        markUserInitiatedPause()
                        TurntableWidgetProvider.markUserInitiatedPause()
                        target.transportControls.pause()
                    } else {
                        target.transportControls.play()
                    }
                } else {
                    val audioManager = appCtx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    if (audioManager != null) {
                        val now = SystemClock.uptimeMillis()
                        audioManager.dispatchMediaKeyEvent(
                            KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0)
                        )
                        audioManager.dispatchMediaKeyEvent(
                            KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, 0)
                        )
                    }
                }

                mainHandler.postDelayed({
                    syncFromSystem(appCtx)
                    TurntableWidgetProvider.syncFromSystem(appCtx)
                }, 180L)
            } catch (_: Exception) {
            }
        }

        fun loadWidgetConfig(context: Context): WidgetConfig {
            return try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                WidgetConfig(
                    colorMode = WidgetColorMode.fromId(prefs.getString("widget_color_mode", WidgetColorMode.DYNAMIC.id)),
                    showSheen = prefs.getBoolean("widget_show_sheen", true),
                    hideDiscWhenPaused = prefs.getBoolean("widget_hide_disc_paused", true),
                    chassisAlphaPercent = prefs.getInt("widget_chassis_alpha", 100).coerceIn(0, 100),
                    buttonAlphaPercent = prefs.getInt("widget_button_alpha", 100).coerceIn(0, 100)
                )
            } catch (_: Exception) {
                WidgetConfig()
            }
        }

        fun saveWidgetConfig(context: Context, config: WidgetConfig) {
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.edit()
                    .putString("widget_color_mode", config.colorMode.id)
                    .putBoolean("widget_show_sheen", config.showSheen)
                    .putBoolean("widget_hide_disc_paused", config.hideDiscWhenPaused)
                    .putInt("widget_chassis_alpha", config.chassisAlphaPercent.coerceIn(0, 100))
                    .putInt("widget_button_alpha", config.buttonAlphaPercent.coerceIn(0, 100))
                    .apply()
            } catch (_: Exception) {
            }
        }

        fun readCurrentArtForPreview(context: Context): Bitmap? {
            return readPlaybackState(context).albumArt ?: lastValidArt
        }

        fun resolvePreviewAccentColor(
            context: Context,
            config: WidgetConfig,
            albumArt: Bitmap?
        ): Int {
            val appThemeId = readSelectedAppThemeId(context)
            return resolvePalette(config, appThemeId, albumArt).accent
        }

        fun renderPreviewBitmap(
            context: Context,
            config: WidgetConfig,
            isPlaying: Boolean,
            albumArt: Bitmap?,
            includeSheen: Boolean = true,
            staticSheenAngleDeg: Float = 0f
        ): Bitmap {
            val size = 480
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val appThemeId = readSelectedAppThemeId(context)
            val palette = resolvePalette(config, appThemeId, albumArt)
            val showDisc = isPlaying || !config.hideDiscWhenPaused
            val drawStaticSheen = includeSheen && !(isPlaying && config.showSheen)
            if (showDisc) {
                drawDiscOnCanvas(
                    canvas = canvas,
                    size = size,
                    albumArt = albumArt,
                    palette = palette,
                    monochromeArt = config.colorMode == WidgetColorMode.FULL_BW,
                    includeStaticSheen = drawStaticSheen,
                    staticSheenAngleDeg = staticSheenAngleDeg
                )
            }
            drawTonearmOnCanvas(
                canvas = canvas,
                size = size,
                armProgress = if (isPlaying) 1f else 0f,
                palette = palette
            )
            return bmp
        }

        fun syncFromSystem(context: Context, forceRender: Boolean = false) {
            val appCtx = context.applicationContext
            val manager = AppWidgetManager.getInstance(appCtx)
            val ids = manager.getAppWidgetIds(ComponentName(appCtx, VinylWidgetProvider::class.java))
            if (ids.isEmpty()) return

            val track = readPlaybackState(appCtx)
            val config = loadWidgetConfig(appCtx)
            val appThemeId = readSelectedAppThemeId(appCtx)
            val now = System.currentTimeMillis()

            if (track.isPlaying) {
                pendingPauseRunnable?.let { mainHandler.removeCallbacks(it) }
                pendingPauseRunnable = null

                if (track.trackKey != lastTrackKey) {
                    lastTrackKey = track.trackKey
                    trackChangedAtMs = now
                }
                if (track.albumArt != null) {
                    lastValidArt = track.albumArt
                }

                if (!forceRender && isAnimatingArm && animTargetPlaying == true) {
                    return
                }

                val effectiveArt = track.albumArt
                    ?: if (now - trackChangedAtMs < 1200L) lastValidArt else null
                val artHash = effectiveArt?.let { "${it.width}x${it.height}_${it.hashCode()}" } ?: "none"
                val signature = "PLAY|${config.signatureKey()}|$appThemeId|${track.trackKey}|$artHash"

                if (forceRender || signature != lastRenderedSignature) {
                    val palette = resolvePalette(config, appThemeId, effectiveArt)
                    val shouldAnimateEngage = !forceRender && (!lastStablePlaying || currentArmProgress < 0.99f)
                    lastRenderedSignature = signature
                    lastStablePlaying = true

                    if (shouldAnimateEngage) {
                        val startP = currentArmProgress.coerceIn(0f, 1f)
                        pushWidgetViews(
                            context = appCtx,
                            manager = manager,
                            ids = ids,
                            config = config,
                            isPlaying = true,
                            armProgress = startP,
                            albumArt = effectiveArt,
                            palette = palette
                        )
                        animateTonearm(appCtx, manager, ids, palette, startP, 1f, targetPlaying = true)
                    } else {
                        cancelArmAnimation()
                        currentArmProgress = 1f
                        pushWidgetViews(
                            context = appCtx,
                            manager = manager,
                            ids = ids,
                            config = config,
                            isPlaying = true,
                            armProgress = 1f,
                            albumArt = effectiveArt,
                            palette = palette
                        )
                    }
                }
            } else {
                if (!forceRender && isAnimatingArm && animTargetPlaying == false) {
                    return
                }

                if (!lastStablePlaying || forceRender) {
                    cancelArmAnimation()
                    currentArmProgress = 0f
                    val effectiveArt = if (config.hideDiscWhenPaused) null else (track.albumArt ?: lastValidArt)
                    val artHash = effectiveArt?.let { "${it.width}x${it.height}_${it.hashCode()}" } ?: "none"
                    val signature = "PAUSE|${config.signatureKey()}|$appThemeId|$artHash"
                    if (forceRender || signature != lastRenderedSignature) {
                        lastRenderedSignature = signature
                        lastStablePlaying = false
                        val palette = resolvePalette(config, appThemeId, effectiveArt)
                        val frozenAngle = WidgetSheenHelper.freeze(appCtx, WidgetSheenHelper.KEY_VINYL)
                        pushWidgetViews(
                            context = appCtx,
                            manager = manager,
                            ids = ids,
                            config = config,
                            isPlaying = false,
                            armProgress = 0f,
                            albumArt = effectiveArt,
                            palette = palette,
                            staticSheenAngleDeg = frozenAngle
                        )
                    }
                    return
                }

                val immediatePause = (now - userInitiatedPauseAtMs) < 2500L
                val delayMs = if (immediatePause) 0L else 900L

                if (immediatePause) {
                    pendingPauseRunnable?.let { mainHandler.removeCallbacks(it) }
                    pendingPauseRunnable = null
                }

                if (pendingPauseRunnable == null) {
                    val runnable = Runnable {
                        pendingPauseRunnable = null
                        val recheck = readPlaybackState(appCtx)
                        if (!recheck.isPlaying) {
                            lastStablePlaying = false
                            val curConfig = loadWidgetConfig(appCtx)
                            val curAppThemeId = readSelectedAppThemeId(appCtx)
                            val animArt = recheck.albumArt ?: lastValidArt
                            val pausedArt = if (curConfig.hideDiscWhenPaused) null else animArt
                            val artHash = pausedArt?.let { "${it.width}x${it.height}_${it.hashCode()}" } ?: "none"
                            lastRenderedSignature = "PAUSE|${curConfig.signatureKey()}|$curAppThemeId|$artHash"

                            val currentIds = manager.getAppWidgetIds(
                                ComponentName(appCtx, VinylWidgetProvider::class.java)
                            )
                            if (currentIds.isNotEmpty()) {
                                val animPalette = resolvePalette(curConfig, curAppThemeId, animArt)
                                val finalPalette = resolvePalette(curConfig, curAppThemeId, pausedArt)

                                val frozenAngle = WidgetSheenHelper.freeze(appCtx, WidgetSheenHelper.KEY_VINYL)
                                val stoppedDiscBmp = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888).also {
                                    drawDiscOnCanvas(
                                        canvas = Canvas(it),
                                        size = 480,
                                        albumArt = animArt,
                                        palette = animPalette,
                                        monochromeArt = curConfig.colorMode == WidgetColorMode.FULL_BW,
                                        includeStaticSheen = true,
                                        staticSheenAngleDeg = frozenAngle
                                    )
                                }
                                val freezeSheen = RemoteViews(appCtx.packageName, R.layout.widget_quiet_vinyl).apply {
                                    WidgetSheenHelper.clearSpinner(this, R.id.widget_sheen_host)
                                    setImageViewBitmap(R.id.widget_disc_image, stoppedDiscBmp)
                                }
                                currentIds.forEach { manager.partiallyUpdateAppWidget(it, freezeSheen) }

                                animateTonearm(
                                    context = appCtx,
                                    manager = manager,
                                    ids = currentIds,
                                    palette = animPalette,
                                    fromProgress = currentArmProgress.coerceIn(0f, 1f),
                                    toProgress = 0f,
                                    targetPlaying = false,
                                    onComplete = {
                                        if (curConfig.hideDiscWhenPaused) lastValidArt = null
                                        pushWidgetViews(
                                            context = appCtx,
                                            manager = manager,
                                            ids = currentIds,
                                            config = curConfig,
                                            isPlaying = false,
                                            armProgress = 0f,
                                            albumArt = pausedArt,
                                            palette = finalPalette,
                                            staticSheenAngleDeg = frozenAngle
                                        )
                                    }
                                )
                            }
                        }
                    }
                    pendingPauseRunnable = runnable
                    if (delayMs == 0L) {
                        runnable.run()
                    } else {
                        mainHandler.postDelayed(runnable, delayMs)
                    }
                }
            }
        }

        private fun readSelectedAppThemeId(context: Context): String {
            return try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                prefs.getString("selected_theme_id", null)
                    ?: prefs.getString("theme_id", null)
                    ?: "dynamic"
            } catch (_: Exception) {
                "dynamic"
            }
        }

        private fun resolvePalette(
            config: WidgetConfig,
            appThemeId: String,
            albumArt: Bitmap?
        ): WidgetPalette {
            val mono = PRESET_PALETTES.getValue("mono")
            return when (config.colorMode) {
                WidgetColorMode.FULL_BW,
                WidgetColorMode.MONO_DISC -> mono
                WidgetColorMode.DYNAMIC -> extractDynamicPalette(albumArt)
                WidgetColorMode.FOLLOW_APP -> {
                    if (appThemeId != "dynamic") {
                        PRESET_PALETTES[appThemeId] ?: extractDynamicPalette(albumArt)
                    } else {
                        extractDynamicPalette(albumArt)
                    }
                }
            }
        }

        private fun extractDynamicPalette(bitmap: Bitmap?): WidgetPalette {
            val fallbackOcean = PRESET_PALETTES.getValue("ocean")
            val fallbackMono = PRESET_PALETTES.getValue("mono")
            if (bitmap == null) return fallbackOcean

            return try {
                val scaled = Bitmap.createScaledBitmap(bitmap, 48, 48, true)
                val pixels = IntArray(48 * 48)
                scaled.getPixels(pixels, 0, 48, 0, 0, 48, 48)
                if (scaled !== bitmap) scaled.recycle()

                val binCount = 36
                val binWeight = FloatArray(binCount)
                val binSin = FloatArray(binCount)
                val binCos = FloatArray(binCount)
                val binSat = FloatArray(binCount)
                var totalW = 0f
                val hsv = FloatArray(3)

                for (i in pixels.indices step 2) {
                    Color.colorToHSV(pixels[i], hsv)
                    val h = hsv[0]
                    val s = hsv[1]
                    val v = hsv[2]
                    if (v > 0.14f && s > 0.14f) {
                        val w = (s * s) * (0.35f + 0.65f * v)
                        val bin = ((h / 10f).toInt() % binCount + binCount) % binCount
                        val rad = Math.toRadians(h.toDouble())
                        binWeight[bin] += w
                        binSin[bin] += sin(rad).toFloat() * w
                        binCos[bin] += cos(rad).toFloat() * w
                        binSat[bin] += s * w
                        totalW += w
                    }
                }

                if (totalW < 0.6f) return fallbackMono

                var bestBin = 0
                var bestClusterW = -1f
                for (i in 0 until binCount) {
                    val prev = (i + binCount - 1) % binCount
                    val next = (i + 1) % binCount
                    val w = binWeight[prev] + binWeight[i] + binWeight[next]
                    if (w > bestClusterW) {
                        bestClusterW = w
                        bestBin = i
                    }
                }

                val prevBin = (bestBin + binCount - 1) % binCount
                val nextBin = (bestBin + 1) % binCount
                val cSin = binSin[prevBin] + binSin[bestBin] + binSin[nextBin]
                val cCos = binCos[prevBin] + binCos[bestBin] + binCos[nextBin]
                val cSat = (binSat[prevBin] + binSat[bestBin] + binSat[nextBin]) / maxOf(bestClusterW, 0.001f)

                val bestHue = ((Math.toDegrees(atan2(cSin.toDouble(), cCos.toDouble())).toFloat()) + 360f) % 360f
                val vividSat = (cSat * 1.18f).coerceIn(0.48f, 0.86f)

                WidgetPalette(
                    accent = Color.HSVToColor(floatArrayOf(bestHue, vividSat.coerceIn(0.52f, 0.78f), 0.98f)),
                    surface = Color.HSVToColor(floatArrayOf(bestHue, (vividSat * 0.88f).coerceIn(0.50f, 0.78f), 0.21f)),
                    discLight = Color.HSVToColor(floatArrayOf(bestHue, (vividSat * 0.86f).coerceIn(0.48f, 0.76f), 0.30f)),
                    discMid = Color.HSVToColor(floatArrayOf(bestHue, (vividSat * 0.86f).coerceIn(0.48f, 0.76f), 0.20f)),
                    discDark = Color.HSVToColor(floatArrayOf(bestHue, (vividSat * 0.86f).coerceIn(0.48f, 0.76f), 0.09f))
                )
            } catch (_: Exception) {
                fallbackOcean
            }
        }

        private fun withAlpha(color: Int, alpha: Float): Int {
            val a = (alpha.coerceIn(0f, 1f) * 255f).toInt()
            return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
        }

        private fun lerpColor(a: Int, b: Int, t: Float): Int {
            val k = t.coerceIn(0f, 1f)
            return Color.rgb(
                (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
                (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
                (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
            )
        }

        private fun pushWidgetViews(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            config: WidgetConfig,
            isPlaying: Boolean,
            armProgress: Float,
            albumArt: Bitmap?,
            palette: WidgetPalette,
            staticSheenAngleDeg: Float? = null
        ) {
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openAppPi = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val toggleIntent = Intent(context, VinylWidgetProvider::class.java).apply {
                action = ACTION_TOGGLE_PLAY_PAUSE
            }
            val armTogglePi = PendingIntent.getBroadcast(
                context,
                1,
                toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val showDisc = isPlaying || !config.hideDiscWhenPaused
            val showRotatingSheen = isPlaying && config.showSheen
            val spinSlot = if (showRotatingSheen) {
                WidgetSheenHelper.startOrContinue(context, WidgetSheenHelper.KEY_VINYL)
            } else {
                0
            }
            val frozenAngle = if (!showRotatingSheen) {
                staticSheenAngleDeg ?: WidgetSheenHelper.freeze(context, WidgetSheenHelper.KEY_VINYL)
            } else {
                0f
            }

            val armBmp = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888).also {
                drawTonearmOnCanvas(Canvas(it), 480, armProgress, palette)
            }

            val views = RemoteViews(context.packageName, R.layout.widget_quiet_vinyl).apply {
                setOnClickPendingIntent(R.id.widget_root, openAppPi)
                setOnClickPendingIntent(R.id.widget_arm_hitbox, armTogglePi)
                setImageViewBitmap(R.id.widget_arm_image, armBmp)

                if (showDisc) {
                    val discBmp = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888).also {
                        drawDiscOnCanvas(
                            canvas = Canvas(it),
                            size = 480,
                            albumArt = albumArt,
                            palette = palette,
                            monochromeArt = config.colorMode == WidgetColorMode.FULL_BW,
                            includeStaticSheen = !showRotatingSheen,
                            staticSheenAngleDeg = frozenAngle
                        )
                    }
                    setViewVisibility(R.id.widget_disc_image, View.VISIBLE)
                    setImageViewBitmap(R.id.widget_disc_image, discBmp)
                } else {
                    setViewVisibility(R.id.widget_disc_image, View.GONE)
                }

                if (showRotatingSheen) {
                    WidgetSheenHelper.attachSpinner(
                        context, this, R.id.widget_sheen_host,
                        isRect = false, slot = spinSlot, accentColor = palette.accent
                    )
                } else {
                    WidgetSheenHelper.clearSpinner(this, R.id.widget_sheen_host)
                }
            }

            ids.forEach { id ->
                manager.updateAppWidget(id, views)
            }
        }

        private data class WidgetTrack(
            val isPlaying: Boolean,
            val trackKey: String,
            val albumArt: Bitmap?
        )

        private fun readPlaybackState(context: Context): WidgetTrack {
            return try {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                    ?: return WidgetTrack(false, "", null)
                val listener = ComponentName(context, MediaNotificationListener::class.java)
                val controllers = msm.getActiveSessions(listener)

                val active = controllers.firstOrNull { c ->
                    val st = c.playbackState?.state
                    st == PlaybackState.STATE_PLAYING ||
                            st == PlaybackState.STATE_BUFFERING ||
                            st == PlaybackState.STATE_CONNECTING
                } ?: controllers.firstOrNull()

                if (active == null) return WidgetTrack(false, "", null)

                val st = active.playbackState?.state
                val isPlaying = st == PlaybackState.STATE_PLAYING ||
                        (lastStablePlaying && (st == PlaybackState.STATE_BUFFERING || st == PlaybackState.STATE_CONNECTING))

                val meta = active.metadata
                val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
                val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
                val trackKey = "$title|$artist"

                val hdArt = HdArtUpgrader.getCached(trackKey)
                val rawArt = hdArt
                    ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                    ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)

                WidgetTrack(isPlaying = isPlaying, trackKey = trackKey, albumArt = rawArt)
            } catch (_: Exception) {
                WidgetTrack(false, "", null)
            }
        }

        private fun drawDiscOnCanvas(
            canvas: Canvas,
            size: Int,
            albumArt: Bitmap?,
            palette: WidgetPalette,
            monochromeArt: Boolean,
            includeStaticSheen: Boolean = true,
            staticSheenAngleDeg: Float = 0f
        ) {
            val cx = size * 0.50f
            val cy = size * 0.50f
            val r = size * (188f / 480f)

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.discDark
                setShadowLayer(20f, 0f, 6f, Color.argb(120, 0, 0, 0))
            }
            canvas.drawCircle(cx, cy, r * 0.985f, shadowPaint)

            val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, r,
                    intArrayOf(
                        palette.discDark,
                        palette.discMid,
                        palette.discLight,
                        palette.discMid,
                        palette.discDark
                    ),
                    floatArrayOf(0.00f, 0.56f, 0.74f, 0.88f, 1.00f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, r, discPaint)

            if (includeStaticSheen) {
                WidgetSheenHelper.drawStaticSheen(
                    canvas = canvas,
                    cx = cx,
                    cy = cy,
                    radius = r,
                    accentColor = palette.accent,
                    angleDeg = staticSheenAngleDeg
                )
            }

            val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
                color = withAlpha(palette.accent, 0.32f)
            }
            canvas.drawCircle(cx, cy, r - 0.8f, rimPaint)

            val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.1f
                color = withAlpha(palette.accent, 0.13f)
            }
            for (f in floatArrayOf(0.93f, 0.87f, 0.81f, 0.75f, 0.69f, 0.63f)) {
                canvas.drawCircle(cx, cy, r * f, groovePaint)
            }

            val artR = r * 0.53f
            val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, artR * 1.18f,
                    intArrayOf(
                        withAlpha(palette.discLight, 0.52f),
                        withAlpha(palette.accent, 0.16f),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0.71f, 0.86f, 1.00f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawCircle(cx, cy, artR * 1.18f, haloPaint)

            if (albumArt != null) {
                val save = canvas.save()
                val clipPath = Path().apply { addCircle(cx, cy, artR, Path.Direction.CW) }
                canvas.clipPath(clipPath)

                val srcSide = minOf(albumArt.width, albumArt.height)
                val sx = (albumArt.width - srcSide) / 2
                val sy = (albumArt.height - srcSide) / 2
                val srcRect = Rect(sx, sy, sx + srcSide, sy + srcSide)
                val dstRect = RectF(cx - artR, cy - artR, cx + artR, cy + artR)

                val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                if (monochromeArt) {
                    val cm = ColorMatrix().apply { setSaturation(0f) }
                    artPaint.colorFilter = ColorMatrixColorFilter(cm)
                }
                canvas.drawBitmap(albumArt, srcRect, dstRect, artPaint)
                canvas.restoreToCount(save)

                val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx, cy, artR,
                        intArrayOf(Color.TRANSPARENT, withAlpha(palette.discDark, 0.24f)),
                        floatArrayOf(0.82f, 1.00f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawCircle(cx, cy, artR, vigPaint)

                val innerBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.6f
                    color = palette.discDark
                }
                canvas.drawCircle(cx, cy, artR, innerBorder)

                val outerAccentRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.0f
                    color = withAlpha(palette.accent, 0.24f)
                }
                canvas.drawCircle(cx, cy, artR + 1.0f, outerAccentRing)
            } else {
                val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = palette.surface
                }
                canvas.drawCircle(cx, cy, r * 0.51f, fallbackPaint)
            }

            val spindleR = 11f
            val spindleFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.discDark }
            val spindleRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.4f
                color = withAlpha(palette.accent, 0.30f)
            }
            canvas.drawCircle(cx, cy, spindleR, spindleFill)
            canvas.drawCircle(cx, cy, spindleR, spindleRing)
        }

        private fun drawTonearmOnCanvas(
            canvas: Canvas,
            size: Int,
            armProgress: Float,
            palette: WidgetPalette
        ) {
            val p = armProgress.coerceIn(0f, 1f)
            val cx = size * 0.50f
            val cy = size * 0.50f
            val radius = size * (188f / 480f)

            val anchorDeg = 158f
            val anchorRad = Math.toRadians(anchorDeg.toDouble())
            val orbitRadius = radius * 1.02f
            val pivotX = cx + (orbitRadius * cos(anchorRad)).toFloat()
            val pivotY = cy + (orbitRadius * sin(anchorRad)).toFloat()

            val swingOffset = 94f + (45f - 94f) * p
            val armAngleDeg = anchorDeg + 180f + swingOffset
            val armRad = Math.toRadians(armAngleDeg.toDouble())
            val armLength = radius * 0.62f
            val tipX = pivotX + (armLength * cos(armRad)).toFloat()
            val tipY = pivotY + (armLength * sin(armRad)).toFloat()

            val matteBase = lerpColor(Color.rgb(20, 22, 26), palette.surface, 0.40f)
            val matteShaft = lerpColor(Color.rgb(43, 48, 56), palette.accent, 0.16f)
            val matteCounterweight = lerpColor(Color.rgb(29, 33, 40), palette.discLight, 0.35f)
            val matteHeadshell = lerpColor(Color.rgb(52, 58, 68), palette.accent, 0.22f)

            val headRad = Math.toRadians((armAngleDeg - 22f).toDouble())
            val headLen = radius * 0.11f
            val headStartX = tipX - (headLen * 0.35f * cos(headRad)).toFloat()
            val headStartY = tipY - (headLen * 0.35f * sin(headRad)).toFloat()
            val headEndX = tipX + (headLen * 0.65f * cos(headRad)).toFloat()
            val headEndY = tipY + (headLen * 0.65f * sin(headRad)).toFloat()

            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = 4.2f
                color = Color.argb(185, 0, 0, 0)
            }
            canvas.drawLine(pivotX + 2.2f, pivotY + 3.6f, tipX + 2.2f, tipY + 3.6f, shadowPaint)

            val shaftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = 3.3f
                color = withAlpha(matteShaft, 0.94f)
            }
            canvas.drawLine(pivotX, pivotY, tipX, tipY, shaftPaint)

            val tailLen = radius * 0.11f
            val tailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = 5.6f
                color = withAlpha(matteCounterweight, 0.96f)
            }
            canvas.drawLine(
                pivotX,
                pivotY,
                pivotX - (tailLen * cos(armRad)).toFloat(),
                pivotY - (tailLen * sin(armRad)).toFloat(),
                tailPaint
            )

            val baseRadius = radius * 0.085f
            val baseFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(matteBase, 0.97f)
                setShadowLayer(6f, 0f, 2f, Color.argb(140, 0, 0, 0))
            }
            val baseStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.6f
                color = withAlpha(palette.accent, 0.30f)
            }
            val baseCap = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = withAlpha(matteShaft, 0.88f)
            }
            canvas.drawCircle(pivotX, pivotY, baseRadius, baseFill)
            canvas.drawCircle(pivotX, pivotY, baseRadius, baseStroke)
            canvas.drawCircle(pivotX, pivotY, baseRadius * 0.34f, baseCap)

            val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeWidth = 5.6f
                color = withAlpha(matteHeadshell, 0.96f)
            }
            canvas.drawLine(headStartX, headStartY, headEndX, headEndY, headPaint)

            val dotAlpha = ((p - 0.80f) / 0.20f).coerceIn(0f, 1f)
            if (dotAlpha > 0.01f) {
                val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(palette.accent, 0.58f * dotAlpha)
                }
                canvas.drawCircle(headEndX, headEndY, 2.7f, dotPaint)
            }
        }
    }
}