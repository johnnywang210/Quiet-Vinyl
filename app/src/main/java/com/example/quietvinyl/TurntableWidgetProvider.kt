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
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.util.SizeF
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

enum class TurntableFormFactor(val id: String, val label: String) {
    SQUARE("square", "方形"),
    MEDIUM("medium", "橫中"),
    FULL("full", "橫寬"),
    ULTRA_WIDE("ultra_wide", "超寬"),
    PORTRAIT_MEDIUM("portrait_medium", "直中"),
    PORTRAIT_TALL("portrait_tall", "直長");

    fun isPortrait(): Boolean = this == PORTRAIT_MEDIUM || this == PORTRAIT_TALL
}

data class TurntablePreviewTrack(
    val title: String,
    val artist: String,
    val albumArt: Bitmap?
)

class TurntableWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        syncFromSystem(context, forceRender = true)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        syncFromSystem(context, forceRender = true)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PREV -> sendTransportControl(context, ACTION_PREV)
            ACTION_PLAY_PAUSE -> sendTransportControl(context, ACTION_PLAY_PAUSE)
            ACTION_NEXT -> sendTransportControl(context, ACTION_NEXT)
        }
    }

    companion object {
        private const val PREFS_NAME = "quiet_vinyl_prefs"
        private const val ACTION_PREV = "com.example.quietvinyl.TT_PREV"
        private const val ACTION_PLAY_PAUSE = "com.example.quietvinyl.TT_PLAY_PAUSE"
        private const val ACTION_NEXT = "com.example.quietvinyl.TT_NEXT"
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
        private var lastValidTitle: String = ""
        private var lastValidArtist: String = ""
        private var trackChangedAtMs: Long = 0L
        private var userInitiatedPauseAtMs: Long = 0L
        private var currentArmProgress: Float = 0f

        private val ALL_BUTTON_IDS = intArrayOf(
            R.id.tt_med_btn_prev, R.id.tt_med_btn_play_pause, R.id.tt_med_btn_next,
            R.id.tt_ws_btn_prev, R.id.tt_ws_btn_play_pause, R.id.tt_ws_btn_next,
            R.id.tt_btn_prev, R.id.tt_btn_play_pause, R.id.tt_btn_next,
            R.id.tt_pm_btn_prev, R.id.tt_pm_btn_play_pause, R.id.tt_pm_btn_next,
            R.id.tt_pt_btn_prev, R.id.tt_pt_btn_play_pause, R.id.tt_pt_btn_next
        )

        private data class WidgetBoxDp(val widthDp: Float, val heightDp: Float)

        private data class DeckPalette(
            val accent: Int,
            val surface: Int,
            val discLight: Int,
            val discMid: Int,
            val discDark: Int
        )

        private val PRESETS: Map<String, DeckPalette> = mapOf(
            "ocean" to DeckPalette(
                Color.parseColor("#A8C7FA"), Color.parseColor("#0D1B2A"),
                Color.parseColor("#132438"), Color.parseColor("#101F30"), Color.parseColor("#070C14")
            ),
            "mono" to DeckPalette(
                Color.parseColor("#E6E8EC"), Color.parseColor("#181A1D"),
                Color.parseColor("#282B30"), Color.parseColor("#1B1D21"), Color.parseColor("#0B0C0E")
            ),
            "gold" to DeckPalette(
                Color.parseColor("#F3D5A5"), Color.parseColor("#221A10"),
                Color.parseColor("#332615"), Color.parseColor("#251B0F"), Color.parseColor("#100B06")
            ),
            "mint" to DeckPalette(
                Color.parseColor("#A7E3C6"), Color.parseColor("#0E2019"),
                Color.parseColor("#183328"), Color.parseColor("#11261E"), Color.parseColor("#07110D")
            ),
            "lavender" to DeckPalette(
                Color.parseColor("#D4BDFD"), Color.parseColor("#1B1429"),
                Color.parseColor("#2C2042"), Color.parseColor("#201730"), Color.parseColor("#0C0814")
            ),
            "rose" to DeckPalette(
                Color.parseColor("#F8BBD0"), Color.parseColor("#26131A"),
                Color.parseColor("#3B1D27"), Color.parseColor("#2B141C"), Color.parseColor("#12080B")
            ),
            "crimson" to DeckPalette(
                Color.parseColor("#F29B9B"), Color.parseColor("#261010"),
                Color.parseColor("#3D1717"), Color.parseColor("#2B1010"), Color.parseColor("#120606")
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
            palette: DeckPalette,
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

                    var rectArmBmp: Bitmap? = null
                    var sqArmBmp: Bitmap? = null

                    ids.forEach { widgetId ->
                        val box = readWidgetBoxDp(manager, widgetId)
                        val formFactor = classifyFormFactor(box.widthDp, box.heightDp)
                        val partial = RemoteViews(context.packageName, R.layout.widget_turntable)
                        when {
                            formFactor == TurntableFormFactor.SQUARE -> {
                                if (sqArmBmp == null) {
                                    sqArmBmp = drawSquareTonearmBitmap(armProgress = progress, palette = palette)
                                }
                                partial.setImageViewBitmap(R.id.tt_sq_arm_image, sqArmBmp)
                            }
                            formFactor.isPortrait() -> {
                                if (sqArmBmp == null) {
                                    sqArmBmp = drawSquareTonearmBitmap(armProgress = progress, palette = palette)
                                }
                                partial.setImageViewBitmap(R.id.tt_port_arm_image, sqArmBmp)
                            }
                            else -> {
                                if (rectArmBmp == null) {
                                    rectArmBmp = drawTonearmOnlyBitmap(armProgress = progress, palette = palette)
                                }
                                partial.setImageViewBitmap(R.id.tt_arm_image, rectArmBmp)
                            }
                        }
                        manager.partiallyUpdateAppWidget(widgetId, partial)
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

        fun detectFormFactorForWidget(context: Context, appWidgetId: Int): TurntableFormFactor {
            val manager = AppWidgetManager.getInstance(context)
            val box = readWidgetBoxDp(manager, appWidgetId)
            return classifyFormFactor(box.widthDp, box.heightDp)
        }

        private fun readWidgetBoxDp(manager: AppWidgetManager, appWidgetId: Int): WidgetBoxDp {
            val opts = manager.getAppWidgetOptions(appWidgetId)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                @Suppress("DEPRECATION")
                val sizes = opts.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                if (!sizes.isNullOrEmpty()) {
                    val portrait = sizes.minByOrNull { it.width / maxOf(it.height, 1f) } ?: sizes.first()
                    if (portrait.width > 10f && portrait.height > 10f) {
                        return WidgetBoxDp(portrait.width, portrait.height)
                    }
                }
            }
            val w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 320).coerceAtLeast(100).toFloat()
            val h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 220).coerceAtLeast(100).toFloat()
            return WidgetBoxDp(w, h)
        }

        private fun classifyFormFactor(widthDp: Float, heightDp: Float): TurntableFormFactor {
            val aspect = widthDp / maxOf(heightDp, 1f)
            val extraH = heightDp - widthDp
            return when {
                aspect < 0.85f -> {
                    if (aspect < 0.60f || extraH >= 135f) TurntableFormFactor.PORTRAIT_TALL
                    else TurntableFormFactor.PORTRAIT_MEDIUM
                }
                aspect < 1.22f -> TurntableFormFactor.SQUARE
                aspect >= 1.85f -> TurntableFormFactor.ULTRA_WIDE
                heightDp < 245f -> TurntableFormFactor.MEDIUM
                else -> TurntableFormFactor.FULL
            }
        }

        fun readCurrentTrackForPreview(context: Context): TurntablePreviewTrack {
            val snap = readPlaybackState(context)
            return TurntablePreviewTrack(
                title = snap.title.ifBlank { lastValidTitle.ifBlank { "Quiet Vinyl" } },
                artist = snap.artist.ifBlank { lastValidArtist },
                albumArt = snap.albumArt ?: lastValidArt
            )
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
            track: TurntablePreviewTrack,
            formFactor: TurntableFormFactor = TurntableFormFactor.FULL,
            includeSheen: Boolean = true,
            staticSheenAngleDeg: Float = 0f
        ): Bitmap {
            val showDisc = isPlaying || !config.hideDiscWhenPaused
            val drawStaticSheen = includeSheen && !(isPlaying && config.showSheen)
            val appThemeId = readSelectedAppThemeId(context)
            val palette = resolvePalette(config, appThemeId, if (showDisc) track.albumArt else null)
            val previewArmProgress = if (isPlaying) 1f else 0f
            val chassisAlpha = config.chassisAlphaPercent.coerceIn(0, 100) / 100f
            val buttonAlpha = config.buttonAlphaPercent.coerceIn(0, 100) / 100f

            // 1. 正方形預覽（480×480）
            if (formFactor == TurntableFormFactor.SQUARE) {
                val s = 480
                val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)

                drawChassisBackground(canvas, s.toFloat(), s.toFloat(), 56f, chassisAlpha)

                val sqDisc = drawSquareDiscOrPlatterBitmap(
                    showDisc = showDisc,
                    albumArt = track.albumArt,
                    palette = palette,
                    monochromeArt = config.colorMode == WidgetColorMode.FULL_BW,
                    includeStaticSheen = drawStaticSheen,
                    staticSheenAngleDeg = staticSheenAngleDeg
                )
                canvas.drawBitmap(sqDisc, 0f, 0f, null)
                sqDisc.recycle()

                val sqArm = drawSquareTonearmBitmap(armProgress = previewArmProgress, palette = palette)
                canvas.drawBitmap(sqArm, 0f, 0f, null)
                sqArm.recycle()
                return bmp
            }

            // 2. 直立中長（480×648）與直立長型（480×840）預覽
            if (formFactor.isPortrait()) {
                val isTall = formFactor == TurntableFormFactor.PORTRAIT_TALL
                val w = 480
                val h = if (isTall) 840 else 648
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)

                drawChassisBackground(canvas, w.toFloat(), h.toFloat(), 56f, chassisAlpha)

                val sqDisc = drawSquareDiscOrPlatterBitmap(
                    showDisc = showDisc,
                    albumArt = track.albumArt,
                    palette = palette,
                    monochromeArt = config.colorMode == WidgetColorMode.FULL_BW,
                    includeStaticSheen = drawStaticSheen,
                    staticSheenAngleDeg = staticSheenAngleDeg
                )
                canvas.drawBitmap(sqDisc, 0f, 0f, null)
                sqDisc.recycle()

                val sqArm = drawSquareTonearmBitmap(armProgress = previewArmProgress, palette = palette)
                canvas.drawBitmap(sqArm, 0f, 0f, null)
                sqArm.recycle()

                if (buttonAlpha > 0.004f) {
                    val btnR = 38f
                    val btnStep = 116f
                    val btnCy = if (isTall) 756f else 544f
                    val startCx = w / 2f - btnStep
                    drawStealthButtonsPreview(
                        canvas = canvas,
                        centers = (0..2).map { Offset(startCx + it * btnStep, btnCy) },
                        radius = btnR,
                        strokeWidth = 2.8f,
                        alpha = buttonAlpha
                    )
                }

                if (isTall) {
                    val maxTextW = 404f
                    val centerX = w / 2f
                    val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#8A92A0")
                        textSize = 27f
                        textAlign = Paint.Align.CENTER
                    }
                    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.parseColor("#ECEFF4")
                        textSize = 37f
                        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        textAlign = Paint.Align.CENTER
                    }

                    val displayTitle = if (showDisc) track.title.ifBlank { "Quiet Vinyl" } else "Quiet Vinyl"
                    val displayArtist = if (showDisc) track.artist else ""
                    val ellipsizedArtist = TextUtils.ellipsize(displayArtist, artistPaint, maxTextW, TextUtils.TruncateAt.END).toString()
                    val ellipsizedTitle = TextUtils.ellipsize(displayTitle, titlePaint, maxTextW, TextUtils.TruncateAt.END).toString()

                    if (ellipsizedArtist.isNotEmpty()) {
                        canvas.drawText(ellipsizedArtist, centerX, 680f, artistPaint)
                        canvas.drawText(ellipsizedTitle, centerX, 636f, titlePaint)
                    } else {
                        canvas.drawText(ellipsizedTitle, centerX, 668f, titlePaint)
                    }
                }

                return bmp
            }

            // 3. 超寬長方形預覽（960×420）
            if (formFactor == TurntableFormFactor.ULTRA_WIDE) {
                val w = 960
                val h = 420
                val deckPad = 16f
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)

                drawChassisBackground(canvas, w.toFloat(), h.toFloat(), 58f, chassisAlpha)

                val innerH = h - deckPad * 2f
                val scale = innerH / 440f

                val discBmp = drawDiscOrPlatterBitmap(
                    showDisc = showDisc,
                    albumArt = track.albumArt,
                    palette = palette,
                    monochromeArt = config.colorMode == WidgetColorMode.FULL_BW,
                    includeStaticSheen = drawStaticSheen,
                    staticSheenAngleDeg = staticSheenAngleDeg
                )
                canvas.drawBitmap(
                    discBmp,
                    null,
                    RectF(deckPad, deckPad, deckPad + 440f * scale, deckPad + innerH),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                )
                discBmp.recycle()

                val armBmp = drawTonearmOnlyBitmap(armProgress = previewArmProgress, palette = palette)
                canvas.drawBitmap(
                    armBmp,
                    null,
                    RectF(deckPad, deckPad, deckPad + 560f * scale, deckPad + innerH),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                )
                armBmp.recycle()

                if (buttonAlpha > 0.004f) {
                    val btnR = 37f
                    val btnCx = w - 52f - btnR
                    val btnStep = 100f
                    val firstCy = h / 2f - btnStep
                    drawStealthButtonsPreview(
                        canvas = canvas,
                        centers = (0..2).map { Offset(btnCx, firstCy + it * btnStep) },
                        radius = btnR,
                        strokeWidth = 3.0f,
                        alpha = buttonAlpha
                    )
                }

                val rightX = 781f
                val bottomY = 368f
                val maxTextW = 410f

                val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#8A92A0")
                    textSize = 31f
                    textAlign = Paint.Align.RIGHT
                }
                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#ECEFF4")
                    textSize = 43f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.RIGHT
                }

                val displayTitle = if (showDisc) track.title.ifBlank { "Quiet Vinyl" } else "Quiet Vinyl"
                val displayArtist = if (showDisc) track.artist else ""
                val ellipsizedArtist = TextUtils.ellipsize(displayArtist, artistPaint, maxTextW, TextUtils.TruncateAt.END).toString()
                val ellipsizedTitle = TextUtils.ellipsize(displayTitle, titlePaint, maxTextW, TextUtils.TruncateAt.END).toString()

                if (ellipsizedArtist.isNotEmpty()) {
                    canvas.drawText(ellipsizedArtist, rightX, bottomY - 2f, artistPaint)
                    canvas.drawText(ellipsizedTitle, rightX, bottomY - 46f, titlePaint)
                } else {
                    canvas.drawText(ellipsizedTitle, rightX, bottomY - 6f, titlePaint)
                }

                return bmp
            }

            // 4. 橫向中長（620×496）與橫向寬長（720×496）預覽
            val isMedium = formFactor == TurntableFormFactor.MEDIUM
            val w = if (isMedium) 620 else 720
            val h = 496
            val deckPad = 16f
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            drawChassisBackground(canvas, w.toFloat(), h.toFloat(), 52f, chassisAlpha)

            val innerH = h - deckPad * 2f
            val scale = innerH / 440f

            val discBmp = drawDiscOrPlatterBitmap(
                showDisc = showDisc,
                albumArt = track.albumArt,
                palette = palette,
                monochromeArt = config.colorMode == WidgetColorMode.FULL_BW,
                includeStaticSheen = drawStaticSheen,
                    staticSheenAngleDeg = staticSheenAngleDeg
            )
            canvas.drawBitmap(
                discBmp,
                null,
                RectF(deckPad, deckPad, deckPad + 440f * scale, deckPad + innerH),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            discBmp.recycle()

            val armBmp = drawTonearmOnlyBitmap(armProgress = previewArmProgress, palette = palette)
            canvas.drawBitmap(
                armBmp,
                null,
                RectF(deckPad, deckPad, deckPad + 560f * scale, deckPad + innerH),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            )
            armBmp.recycle()

            if (buttonAlpha > 0.004f) {
                val btnR = if (isMedium) 27f else 29f
                val btnCx = if (isMedium) (w - 32f - btnR) else (w - 48f - btnR)
                val btnStep = if (isMedium) 74f else 81f
                val firstCy = if (isMedium) (h / 2f - btnStep) else (58f + btnR)
                drawStealthButtonsPreview(
                    canvas = canvas,
                    centers = (0..2).map { Offset(btnCx, firstCy + it * btnStep) },
                    radius = btnR,
                    strokeWidth = 2.6f,
                    alpha = buttonAlpha
                )
            }

            if (!isMedium) {
                val titlePad = 36f
                val maxTextW = 284f
                val rightX = w - titlePad
                val bottomY = h - titlePad

                val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#8A92A0")
                    textSize = 24f
                    textAlign = Paint.Align.RIGHT
                }
                val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.parseColor("#ECEFF4")
                    textSize = 33f
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    textAlign = Paint.Align.RIGHT
                }

                val displayTitle = if (showDisc) track.title.ifBlank { "Quiet Vinyl" } else "Quiet Vinyl"
                val displayArtist = if (showDisc) track.artist else ""

                val ellipsizedArtist = TextUtils.ellipsize(displayArtist, artistPaint, maxTextW, TextUtils.TruncateAt.END).toString()
                val ellipsizedTitle = TextUtils.ellipsize(displayTitle, titlePaint, maxTextW, TextUtils.TruncateAt.END).toString()

                if (ellipsizedArtist.isNotEmpty()) {
                    canvas.drawText(ellipsizedArtist, rightX, bottomY - 2f, artistPaint)
                    canvas.drawText(ellipsizedTitle, rightX, bottomY - 38f, titlePaint)
                } else {
                    canvas.drawText(ellipsizedTitle, rightX, bottomY - 4f, titlePaint)
                }
            }

            return bmp
        }

        private data class Offset(val x: Float, val y: Float)

        private fun drawStealthButtonsPreview(
            canvas: Canvas,
            centers: List<Offset>,
            radius: Float,
            strokeWidth: Float,
            alpha: Float
        ) {
            val a255 = (alpha.coerceIn(0f, 1f) * 255f).toInt()
            if (a255 <= 0) return

            val btnFill = Paint(Paint.ANTI_ALIAS_FLAG)
            val btnStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                this.strokeWidth = strokeWidth
                color = Color.argb((230 * alpha).toInt(), 6, 7, 9)
            }
            val topColor = Color.argb(a255, 0x1C, 0x1D, 0x22)
            val bottomColor = Color.argb(a255, 0x15, 0x16, 0x1A)

            for (c in centers) {
                btnFill.shader = LinearGradient(
                    c.x, c.y - radius, c.x, c.y + radius,
                    intArrayOf(topColor, bottomColor),
                    null,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(c.x, c.y, radius, btnFill)
                canvas.drawCircle(c.x, c.y, radius - strokeWidth / 2f, btnStroke)
            }
        }

        private fun drawChassisBackground(
            canvas: Canvas,
            w: Float,
            h: Float,
            cornerRadius: Float,
            alpha: Float
        ) {
            val a255 = (alpha.coerceIn(0f, 1f) * 255f).toInt()
            if (a255 <= 0) return
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(
                        Color.argb(a255, 0x1B, 0x1C, 0x20),
                        Color.argb(a255, 0x14, 0x15, 0x18)
                    ),
                    null,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRoundRect(RectF(0f, 0f, w, h), cornerRadius, cornerRadius, bodyPaint)
        }

        private fun sendTransportControl(context: Context, action: String) {
            val appCtx = context.applicationContext
            try {
                val msm = appCtx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                val listener = ComponentName(appCtx, MediaNotificationListener::class.java)
                val controllers = msm?.getActiveSessions(listener).orEmpty()
                val target = controllers.firstOrNull {
                    it.playbackState?.state == PlaybackState.STATE_PLAYING
                } ?: controllers.firstOrNull()

                if (target != null) {
                    when (action) {
                        ACTION_PREV -> target.transportControls.skipToPrevious()
                        ACTION_NEXT -> target.transportControls.skipToNext()
                        ACTION_PLAY_PAUSE -> {
                            if (target.playbackState?.state == PlaybackState.STATE_PLAYING) {
                                markUserInitiatedPause()
                                VinylWidgetProvider.markUserInitiatedPause()
                                target.transportControls.pause()
                            } else {
                                target.transportControls.play()
                            }
                        }
                    }
                } else if (action == ACTION_PLAY_PAUSE) {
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
                    VinylWidgetProvider.syncFromSystem(appCtx)
                }, 180L)
            } catch (_: Exception) {
            }
        }

        fun syncFromSystem(context: Context, forceRender: Boolean = false) {
            val appCtx = context.applicationContext
            val manager = AppWidgetManager.getInstance(appCtx)
            val ids = manager.getAppWidgetIds(ComponentName(appCtx, TurntableWidgetProvider::class.java))
            if (ids.isEmpty()) return

            val track = readPlaybackState(appCtx)
            val config = VinylWidgetProvider.loadWidgetConfig(appCtx)
            val appThemeId = readSelectedAppThemeId(appCtx)
            val now = System.currentTimeMillis()

            val sizeSig = ids.joinToString(",") { id ->
                val box = readWidgetBoxDp(manager, id)
                "$id:${box.widthDp.toInt()}x${box.heightDp.toInt()}"
            }

            if (track.isPlaying) {
                pendingPauseRunnable?.let { mainHandler.removeCallbacks(it) }
                pendingPauseRunnable = null

                if (track.trackKey != lastTrackKey) {
                    lastTrackKey = track.trackKey
                    trackChangedAtMs = now
                }
                if (track.albumArt != null) lastValidArt = track.albumArt
                if (track.title.isNotBlank()) lastValidTitle = track.title
                if (track.artist.isNotBlank()) lastValidArtist = track.artist

                if (!forceRender && isAnimatingArm && animTargetPlaying == true) {
                    return
                }

                val effectiveArt = track.albumArt
                    ?: if (now - trackChangedAtMs < 1200L) lastValidArt else null
                val artHash = effectiveArt?.let { "${it.width}x${it.height}_${it.hashCode()}" } ?: "none"
                val sig = "PLAY|$sizeSig|${config.signatureKey()}|$appThemeId|${track.trackKey}|$artHash"

                if (forceRender || sig != lastRenderedSignature) {
                    val palette = resolvePalette(config, appThemeId, effectiveArt)
                    val shouldAnimateEngage = !forceRender && (!lastStablePlaying || currentArmProgress < 0.99f)
                    lastRenderedSignature = sig
                    lastStablePlaying = true

                    if (shouldAnimateEngage) {
                        val startP = currentArmProgress.coerceIn(0f, 1f)
                        pushViewsPerWidget(
                            context = appCtx,
                            manager = manager,
                            ids = ids,
                            config = config,
                            isPlaying = true,
                            armProgress = startP,
                            title = track.title,
                            artist = track.artist,
                            albumArt = effectiveArt,
                            palette = palette
                        )
                        animateTonearm(appCtx, manager, ids, palette, startP, 1f, targetPlaying = true)
                    } else {
                        cancelArmAnimation()
                        currentArmProgress = 1f
                        pushViewsPerWidget(
                            context = appCtx,
                            manager = manager,
                            ids = ids,
                            config = config,
                            isPlaying = true,
                            armProgress = 1f,
                            title = track.title,
                            artist = track.artist,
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
                    val keepDisc = !config.hideDiscWhenPaused
                    val pausedArt = if (keepDisc) (track.albumArt ?: lastValidArt) else null
                    val pausedTitle = if (keepDisc) track.title.ifBlank { lastValidTitle.ifBlank { "Quiet Vinyl" } } else "Quiet Vinyl"
                    val pausedArtist = if (keepDisc) track.artist.ifBlank { lastValidArtist } else ""
                    val artHash = pausedArt?.let { "${it.width}x${it.height}_${it.hashCode()}" } ?: "none"
                    val sig = "PAUSE|$sizeSig|${config.signatureKey()}|$appThemeId|$pausedTitle|$artHash"
                    if (forceRender || sig != lastRenderedSignature) {
                        lastRenderedSignature = sig
                        lastStablePlaying = false
                        val palette = resolvePalette(config, appThemeId, pausedArt)
                        val frozenAngle = WidgetSheenHelper.freeze(appCtx, WidgetSheenHelper.KEY_TURNTABLE)
                        pushViewsPerWidget(
                            context = appCtx,
                            manager = manager,
                            ids = ids,
                            config = config,
                            isPlaying = false,
                            armProgress = 0f,
                            title = pausedTitle,
                            artist = pausedArtist,
                            albumArt = pausedArt,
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
                            val curCfg = VinylWidgetProvider.loadWidgetConfig(appCtx)
                            val curTheme = readSelectedAppThemeId(appCtx)
                            val keepDisc = !curCfg.hideDiscWhenPaused
                            val animArt = recheck.albumArt ?: lastValidArt
                            val pausedArt = if (keepDisc) animArt else null
                            val pausedTitle = if (keepDisc) recheck.title.ifBlank { lastValidTitle.ifBlank { "Quiet Vinyl" } } else "Quiet Vinyl"
                            val pausedArtist = if (keepDisc) recheck.artist.ifBlank { lastValidArtist } else ""
                            val artHash = pausedArt?.let { "${it.width}x${it.height}_${it.hashCode()}" } ?: "none"

                            val currentIds = manager.getAppWidgetIds(
                                ComponentName(appCtx, TurntableWidgetProvider::class.java)
                            )
                            val curSizeSig = currentIds.joinToString(",") { id ->
                                val box = readWidgetBoxDp(manager, id)
                                "$id:${box.widthDp.toInt()}x${box.heightDp.toInt()}"
                            }
                            lastRenderedSignature = "PAUSE|$curSizeSig|${curCfg.signatureKey()}|$curTheme|$pausedTitle|$artHash"

                            if (currentIds.isNotEmpty()) {
                                val animPalette = resolvePalette(curCfg, curTheme, animArt)
                                val finalPalette = resolvePalette(curCfg, curTheme, pausedArt)
                                val monoArt = curCfg.colorMode == WidgetColorMode.FULL_BW

                                val frozenAngle = WidgetSheenHelper.freeze(appCtx, WidgetSheenHelper.KEY_TURNTABLE)
                                var stoppedRectDisc: Bitmap? = null
                                var stoppedSqDisc: Bitmap? = null
                                currentIds.forEach { wid ->
                                    val box = readWidgetBoxDp(manager, wid)
                                    val ff = classifyFormFactor(box.widthDp, box.heightDp)
                                    val freeze = RemoteViews(appCtx.packageName, R.layout.widget_turntable).apply {
                                        WidgetSheenHelper.clearSpinner(this, R.id.tt_sheen_host)
                                        WidgetSheenHelper.clearSpinner(this, R.id.tt_sq_sheen_host)
                                        WidgetSheenHelper.clearSpinner(this, R.id.tt_port_sheen_host)
                                        when {
                                            ff == TurntableFormFactor.SQUARE -> {
                                                if (stoppedSqDisc == null) {
                                                    stoppedSqDisc = drawSquareDiscOrPlatterBitmap(
                                                        showDisc = true,
                                                        albumArt = animArt,
                                                        palette = animPalette,
                                                        monochromeArt = monoArt,
                                                        includeStaticSheen = true,
                                                        staticSheenAngleDeg = frozenAngle
                                                    )
                                                }
                                                setImageViewBitmap(R.id.tt_sq_disc_image, stoppedSqDisc)
                                            }
                                            ff.isPortrait() -> {
                                                if (stoppedSqDisc == null) {
                                                    stoppedSqDisc = drawSquareDiscOrPlatterBitmap(
                                                        showDisc = true,
                                                        albumArt = animArt,
                                                        palette = animPalette,
                                                        monochromeArt = monoArt,
                                                        includeStaticSheen = true,
                                                        staticSheenAngleDeg = frozenAngle
                                                    )
                                                }
                                                setImageViewBitmap(R.id.tt_port_disc_image, stoppedSqDisc)
                                            }
                                            else -> {
                                                if (stoppedRectDisc == null) {
                                                    stoppedRectDisc = drawDiscOrPlatterBitmap(
                                                        showDisc = true,
                                                        albumArt = animArt,
                                                        palette = animPalette,
                                                        monochromeArt = monoArt,
                                                        includeStaticSheen = true,
                                                        staticSheenAngleDeg = frozenAngle
                                                    )
                                                }
                                                setImageViewBitmap(R.id.tt_disc_image, stoppedRectDisc)
                                            }
                                        }
                                    }
                                    manager.partiallyUpdateAppWidget(wid, freeze)
                                }

                                animateTonearm(
                                    context = appCtx,
                                    manager = manager,
                                    ids = currentIds,
                                    palette = animPalette,
                                    fromProgress = currentArmProgress.coerceIn(0f, 1f),
                                    toProgress = 0f,
                                    targetPlaying = false,
                                    onComplete = {
                                        if (!keepDisc) lastValidArt = null
                                        pushViewsPerWidget(
                                            context = appCtx,
                                            manager = manager,
                                            ids = currentIds,
                                            config = curCfg,
                                            isPlaying = false,
                                            armProgress = 0f,
                                            title = pausedTitle,
                                            artist = pausedArtist,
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

        private fun actionPendingIntent(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, TurntableWidgetProvider::class.java).apply { this.action = action }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun pushViewsPerWidget(
            context: Context,
            manager: AppWidgetManager,
            ids: IntArray,
            config: WidgetConfig,
            isPlaying: Boolean,
            armProgress: Float,
            title: String,
            artist: String,
            albumArt: Bitmap?,
            palette: DeckPalette,
            staticSheenAngleDeg: Float? = null
        ) {
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openAppPi = PendingIntent.getActivity(
                context, 10, openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val prevPi = actionPendingIntent(context, ACTION_PREV, 11)
            val playPi = actionPendingIntent(context, ACTION_PLAY_PAUSE, 12)
            val nextPi = actionPendingIntent(context, ACTION_NEXT, 13)

            val showDisc = isPlaying || !config.hideDiscWhenPaused
            val showRotatingSheen = isPlaying && config.showSheen
            val monoArt = config.colorMode == WidgetColorMode.FULL_BW

            val spinSlot = if (showRotatingSheen) {
                WidgetSheenHelper.startOrContinue(context, WidgetSheenHelper.KEY_TURNTABLE)
            } else {
                0
            }
            val frozenAngle = if (!showRotatingSheen) {
                staticSheenAngleDeg ?: WidgetSheenHelper.freeze(context, WidgetSheenHelper.KEY_TURNTABLE)
            } else {
                0f
            }

            // 獨立機身與按鈕透明度（0~255），設為 0 時仍保持 View.VISIBLE 以保留完整觸控功能
            val chassisAlpha255 = ((config.chassisAlphaPercent.coerceIn(0, 100) / 100f) * 255f).toInt()
            val btnAlpha255 = ((config.buttonAlphaPercent.coerceIn(0, 100) / 100f) * 255f).toInt()

            var rectDiscBmp: Bitmap? = null
            var rectArmBmp: Bitmap? = null
            var sqDiscBmp: Bitmap? = null
            var sqArmBmp: Bitmap? = null

            ids.forEach { widgetId ->
                val box = readWidgetBoxDp(manager, widgetId)
                val formFactor = classifyFormFactor(box.widthDp, box.heightDp)
                val safeTitle = title.ifBlank { "Quiet Vinyl" }

                val views = RemoteViews(context.packageName, R.layout.widget_turntable).apply {
                    setOnClickPendingIntent(R.id.tt_root, openAppPi)
                    setInt(R.id.tt_chassis_bg, "setImageAlpha", chassisAlpha255)
                    for (btnId in ALL_BUTTON_IDS) {
                        setInt(btnId, "setImageAlpha", btnAlpha255)
                    }

                    when {
                        formFactor == TurntableFormFactor.SQUARE -> {
                            if (sqDiscBmp == null) {
                                sqDiscBmp = drawSquareDiscOrPlatterBitmap(
                                    showDisc = showDisc,
                                    albumArt = albumArt,
                                    palette = palette,
                                    monochromeArt = monoArt,
                                    includeStaticSheen = !showRotatingSheen,
                                    staticSheenAngleDeg = frozenAngle
                                )
                            }
                            if (sqArmBmp == null) {
                                sqArmBmp = drawSquareTonearmBitmap(armProgress = armProgress, palette = palette)
                            }

                            setViewVisibility(R.id.tt_mode_square, View.VISIBLE)
                            setViewVisibility(R.id.tt_mode_rect, View.GONE)
                            setViewVisibility(R.id.tt_mode_portrait, View.GONE)
                            setImageViewBitmap(R.id.tt_sq_disc_image, sqDiscBmp)
                            setImageViewBitmap(R.id.tt_sq_arm_image, sqArmBmp)
                            WidgetSheenHelper.clearSpinner(this, R.id.tt_sheen_host)
                            WidgetSheenHelper.clearSpinner(this, R.id.tt_port_sheen_host)
                            if (showRotatingSheen) {
                                WidgetSheenHelper.attachSpinner(
                                    context, this, R.id.tt_sq_sheen_host,
                                    isRect = false, slot = spinSlot, accentColor = palette.accent
                                )
                            } else {
                                WidgetSheenHelper.clearSpinner(this, R.id.tt_sq_sheen_host)
                            }
                            setOnClickPendingIntent(R.id.tt_sq_arm_hitbox, playPi)
                        }
                        formFactor.isPortrait() -> {
                            if (sqDiscBmp == null) {
                                sqDiscBmp = drawSquareDiscOrPlatterBitmap(
                                    showDisc = showDisc,
                                    albumArt = albumArt,
                                    palette = palette,
                                    monochromeArt = monoArt,
                                    includeStaticSheen = !showRotatingSheen,
                                    staticSheenAngleDeg = frozenAngle
                                )
                            }
                            if (sqArmBmp == null) {
                                sqArmBmp = drawSquareTonearmBitmap(armProgress = armProgress, palette = palette)
                            }

                            setViewVisibility(R.id.tt_mode_square, View.GONE)
                            setViewVisibility(R.id.tt_mode_rect, View.GONE)
                            setViewVisibility(R.id.tt_mode_portrait, View.VISIBLE)
                            setImageViewBitmap(R.id.tt_port_disc_image, sqDiscBmp)
                            setImageViewBitmap(R.id.tt_port_arm_image, sqArmBmp)
                            WidgetSheenHelper.clearSpinner(this, R.id.tt_sheen_host)
                            WidgetSheenHelper.clearSpinner(this, R.id.tt_sq_sheen_host)
                            if (showRotatingSheen) {
                                WidgetSheenHelper.attachSpinner(
                                    context, this, R.id.tt_port_sheen_host,
                                    isRect = false, slot = spinSlot, accentColor = palette.accent
                                )
                            } else {
                                WidgetSheenHelper.clearSpinner(this, R.id.tt_port_sheen_host)
                            }

                            if (formFactor == TurntableFormFactor.PORTRAIT_MEDIUM) {
                                setViewVisibility(R.id.tt_port_btns_medium, View.VISIBLE)
                                setViewVisibility(R.id.tt_port_controls_tall, View.GONE)
                                setOnClickPendingIntent(R.id.tt_pm_btn_prev, prevPi)
                                setOnClickPendingIntent(R.id.tt_pm_btn_play_pause, playPi)
                                setOnClickPendingIntent(R.id.tt_pm_btn_next, nextPi)
                            } else {
                                setViewVisibility(R.id.tt_port_btns_medium, View.GONE)
                                setViewVisibility(R.id.tt_port_controls_tall, View.VISIBLE)
                                setTextViewText(R.id.tt_pt_title, safeTitle)
                                setTextViewText(R.id.tt_pt_artist, artist)
                                setOnClickPendingIntent(R.id.tt_pt_btn_prev, prevPi)
                                setOnClickPendingIntent(R.id.tt_pt_btn_play_pause, playPi)
                                setOnClickPendingIntent(R.id.tt_pt_btn_next, nextPi)
                            }
                        }
                        else -> {
                            if (rectDiscBmp == null) {
                                rectDiscBmp = drawDiscOrPlatterBitmap(
                                    showDisc = showDisc,
                                    albumArt = albumArt,
                                    palette = palette,
                                    monochromeArt = monoArt,
                                    includeStaticSheen = !showRotatingSheen,
                                    staticSheenAngleDeg = frozenAngle
                                )
                            }
                            if (rectArmBmp == null) {
                                rectArmBmp = drawTonearmOnlyBitmap(armProgress = armProgress, palette = palette)
                            }

                            setViewVisibility(R.id.tt_mode_square, View.GONE)
                            setViewVisibility(R.id.tt_mode_rect, View.VISIBLE)
                            setViewVisibility(R.id.tt_mode_portrait, View.GONE)
                            setImageViewBitmap(R.id.tt_disc_image, rectDiscBmp)
                            setImageViewBitmap(R.id.tt_arm_image, rectArmBmp)
                            WidgetSheenHelper.clearSpinner(this, R.id.tt_sq_sheen_host)
                            WidgetSheenHelper.clearSpinner(this, R.id.tt_port_sheen_host)
                            if (showRotatingSheen) {
                                WidgetSheenHelper.attachSpinner(
                                    context, this, R.id.tt_sheen_host,
                                    isRect = true, slot = spinSlot, accentColor = palette.accent
                                )
                            } else {
                                WidgetSheenHelper.clearSpinner(this, R.id.tt_sheen_host)
                            }

                            when (formFactor) {
                                TurntableFormFactor.MEDIUM -> {
                                    setViewVisibility(R.id.tt_btns_medium, View.VISIBLE)
                                    setViewVisibility(R.id.tt_controls_wide_short, View.GONE)
                                    setViewVisibility(R.id.tt_controls_full_tall, View.GONE)
                                    setOnClickPendingIntent(R.id.tt_med_btn_prev, prevPi)
                                    setOnClickPendingIntent(R.id.tt_med_btn_play_pause, playPi)
                                    setOnClickPendingIntent(R.id.tt_med_btn_next, nextPi)
                                }
                                TurntableFormFactor.ULTRA_WIDE -> {
                                    setViewVisibility(R.id.tt_btns_medium, View.GONE)
                                    setViewVisibility(R.id.tt_controls_wide_short, View.VISIBLE)
                                    setViewVisibility(R.id.tt_controls_full_tall, View.GONE)
                                    setTextViewText(R.id.tt_ws_title, safeTitle)
                                    setTextViewText(R.id.tt_ws_artist, artist)
                                    setOnClickPendingIntent(R.id.tt_ws_btn_prev, prevPi)
                                    setOnClickPendingIntent(R.id.tt_ws_btn_play_pause, playPi)
                                    setOnClickPendingIntent(R.id.tt_ws_btn_next, nextPi)
                                }
                                else -> {
                                    setViewVisibility(R.id.tt_btns_medium, View.GONE)
                                    setViewVisibility(R.id.tt_controls_wide_short, View.GONE)
                                    setViewVisibility(R.id.tt_controls_full_tall, View.VISIBLE)
                                    setTextViewText(R.id.tt_title, safeTitle)
                                    setTextViewText(R.id.tt_artist, artist)
                                    setOnClickPendingIntent(R.id.tt_btn_prev, prevPi)
                                    setOnClickPendingIntent(R.id.tt_btn_play_pause, playPi)
                                    setOnClickPendingIntent(R.id.tt_btn_next, nextPi)
                                }
                            }
                        }
                    }
                }

                manager.updateAppWidget(widgetId, views)
            }
        }

        private data class TrackSnapshot(
            val isPlaying: Boolean,
            val trackKey: String,
            val title: String,
            val artist: String,
            val albumArt: Bitmap?
        )

        private fun readPlaybackState(context: Context): TrackSnapshot {
            return try {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                    ?: return TrackSnapshot(false, "", "", "", null)
                val listener = ComponentName(context, MediaNotificationListener::class.java)
                val controllers = msm.getActiveSessions(listener)
                val active = controllers.firstOrNull { c ->
                    val st = c.playbackState?.state
                    st == PlaybackState.STATE_PLAYING ||
                            st == PlaybackState.STATE_BUFFERING ||
                            st == PlaybackState.STATE_CONNECTING
                } ?: controllers.firstOrNull() ?: return TrackSnapshot(false, "", "", "", null)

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

                TrackSnapshot(isPlaying, trackKey, title, artist, rawArt)
            } catch (_: Exception) {
                TrackSnapshot(false, "", "", "", null)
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

        private fun resolvePalette(config: WidgetConfig, appThemeId: String, art: Bitmap?): DeckPalette {
            val mono = PRESETS.getValue("mono")
            return when (config.colorMode) {
                WidgetColorMode.FULL_BW, WidgetColorMode.MONO_DISC -> mono
                WidgetColorMode.DYNAMIC -> extractDynamic(art)
                WidgetColorMode.FOLLOW_APP -> {
                    if (appThemeId != "dynamic") PRESETS[appThemeId] ?: extractDynamic(art)
                    else extractDynamic(art)
                }
            }
        }

        private fun extractDynamic(bitmap: Bitmap?): DeckPalette {
            val fallbackOcean = PRESETS.getValue("ocean")
            val fallbackMono = PRESETS.getValue("mono")
            if (bitmap == null) return fallbackOcean
            return try {
                val scaled = Bitmap.createScaledBitmap(bitmap, 48, 48, true)
                val pixels = IntArray(48 * 48)
                scaled.getPixels(pixels, 0, 48, 0, 0, 48, 48)
                if (scaled !== bitmap) scaled.recycle()

                val binCount = 36
                val binW = FloatArray(binCount)
                val binSin = FloatArray(binCount)
                val binCos = FloatArray(binCount)
                val binSat = FloatArray(binCount)
                var totalW = 0f
                val hsv = FloatArray(3)

                for (i in pixels.indices step 2) {
                    Color.colorToHSV(pixels[i], hsv)
                    if (hsv[2] > 0.14f && hsv[1] > 0.14f) {
                        val w = (hsv[1] * hsv[1]) * (0.35f + 0.65f * hsv[2])
                        val bin = ((hsv[0] / 10f).toInt() % binCount + binCount) % binCount
                        val rad = Math.toRadians(hsv[0].toDouble())
                        binW[bin] += w
                        binSin[bin] += sin(rad).toFloat() * w
                        binCos[bin] += cos(rad).toFloat() * w
                        binSat[bin] += hsv[1] * w
                        totalW += w
                    }
                }
                if (totalW < 0.6f) return fallbackMono

                var bestBin = 0
                var bestW = -1f
                for (i in 0 until binCount) {
                    val w = binW[(i + binCount - 1) % binCount] + binW[i] + binW[(i + 1) % binCount]
                    if (w > bestW) { bestW = w; bestBin = i }
                }
                val p = (bestBin + binCount - 1) % binCount
                val n = (bestBin + 1) % binCount
                val cSin = binSin[p] + binSin[bestBin] + binSin[n]
                val cCos = binCos[p] + binCos[bestBin] + binCos[n]
                val cSat = (binSat[p] + binSat[bestBin] + binSat[n]) / maxOf(bestW, 0.001f)
                val hue = ((Math.toDegrees(atan2(cSin.toDouble(), cCos.toDouble())).toFloat()) + 360f) % 360f
                val sat = (cSat * 1.18f).coerceIn(0.48f, 0.86f)

                DeckPalette(
                    accent = Color.HSVToColor(floatArrayOf(hue, sat.coerceIn(0.52f, 0.78f), 0.98f)),
                    surface = Color.HSVToColor(floatArrayOf(hue, (sat * 0.88f).coerceIn(0.50f, 0.78f), 0.21f)),
                    discLight = Color.HSVToColor(floatArrayOf(hue, (sat * 0.86f).coerceIn(0.48f, 0.76f), 0.30f)),
                    discMid = Color.HSVToColor(floatArrayOf(hue, (sat * 0.86f).coerceIn(0.48f, 0.76f), 0.20f)),
                    discDark = Color.HSVToColor(floatArrayOf(hue, (sat * 0.86f).coerceIn(0.48f, 0.76f), 0.09f))
                )
            } catch (_: Exception) {
                fallbackOcean
            }
        }

        private fun withAlpha(color: Int, alpha: Float): Int =
            Color.argb((alpha.coerceIn(0f, 1f) * 255f).toInt(), Color.red(color), Color.green(color), Color.blue(color))

        private fun lerpColor(a: Int, b: Int, t: Float): Int {
            val k = t.coerceIn(0f, 1f)
            return Color.rgb(
                (Color.red(a) + (Color.red(b) - Color.red(a)) * k).toInt(),
                (Color.green(a) + (Color.green(b) - Color.green(a)) * k).toInt(),
                (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * k).toInt()
            )
        }

        private fun drawPlatterCore(
            canvas: Canvas,
            cx: Float,
            cy: Float,
            outerR: Float,
            platterR: Float,
            showDisc: Boolean,
            albumArt: Bitmap?,
            palette: DeckPalette,
            monochromeArt: Boolean,
            includeStaticSheen: Boolean,
            staticSheenAngleDeg: Float = 0f
        ) {
            canvas.drawCircle(cx, cy, outerR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(7, 8, 10)
            })

            if (!showDisc) {
                val platterGrad = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx, cy, platterR,
                        intArrayOf(
                            Color.rgb(20, 21, 25),
                            Color.rgb(15, 16, 19),
                            Color.rgb(24, 26, 30),
                            Color.rgb(11, 12, 14)
                        ),
                        floatArrayOf(0f, 0.65f, 0.91f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawCircle(cx, cy, platterR, platterGrad)

                val metalSweep = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = SweepGradient(
                        cx, cy,
                        intArrayOf(
                            Color.TRANSPARENT, Color.argb(24, 255, 255, 255), Color.TRANSPARENT,
                            Color.TRANSPARENT, Color.argb(18, 255, 255, 255), Color.TRANSPARENT, Color.TRANSPARENT
                        ),
                        floatArrayOf(0f, 0.11f, 0.22f, 0.50f, 0.61f, 0.72f, 1f)
                    )
                }
                canvas.drawCircle(cx, cy, platterR, metalSweep)

                canvas.drawCircle(cx, cy, platterR - 1f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.6f
                    color = Color.argb(72, 215, 220, 230)
                })

                val matRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.2f
                    color = Color.argb(18, 255, 255, 255)
                }
                for (f in floatArrayOf(0.72f, 0.42f)) {
                    canvas.drawCircle(cx, cy, platterR * f, matRing)
                }

                canvas.drawCircle(cx, cy, platterR * 0.094f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(30, 32, 37) })
                canvas.drawCircle(cx, cy, platterR * 0.04f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(210, 215, 224) })
            } else {
                val r = platterR - 2f
                val discPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx, cy, r,
                        intArrayOf(palette.discDark, palette.discMid, palette.discLight, palette.discMid, palette.discDark),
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

                canvas.drawCircle(cx, cy, r - 0.9f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.6f
                    color = withAlpha(palette.accent, 0.34f)
                })
                val groovePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.15f
                    color = withAlpha(palette.accent, 0.14f)
                }
                for (f in floatArrayOf(0.93f, 0.87f, 0.81f, 0.75f, 0.69f, 0.63f)) {
                    canvas.drawCircle(cx, cy, r * f, groovePaint)
                }

                val artR = r * 0.53f
                canvas.drawCircle(cx, cy, artR * 1.18f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        cx, cy, artR * 1.18f,
                        intArrayOf(withAlpha(palette.discLight, 0.52f), withAlpha(palette.accent, 0.16f), Color.TRANSPARENT),
                        floatArrayOf(0.71f, 0.86f, 1.00f),
                        Shader.TileMode.CLAMP
                    )
                })

                if (albumArt != null) {
                    val save = canvas.save()
                    val clip = Path().apply { addCircle(cx, cy, artR, Path.Direction.CW) }
                    canvas.clipPath(clip)
                    val srcSide = minOf(albumArt.width, albumArt.height)
                    val sx = (albumArt.width - srcSide) / 2
                    val sy = (albumArt.height - srcSide) / 2
                    val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    if (monochromeArt) {
                        artPaint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
                    }
                    canvas.drawBitmap(
                        albumArt,
                        Rect(sx, sy, sx + srcSide, sy + srcSide),
                        RectF(cx - artR, cy - artR, cx + artR, cy + artR),
                        artPaint
                    )
                    canvas.restoreToCount(save)

                    canvas.drawCircle(cx, cy, artR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(
                            cx, cy, artR,
                            intArrayOf(Color.TRANSPARENT, withAlpha(palette.discDark, 0.24f)),
                            floatArrayOf(0.82f, 1.00f),
                            Shader.TileMode.CLAMP
                        )
                    })
                } else {
                    canvas.drawCircle(cx, cy, artR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.surface })
                }

                val holeR = r * 0.054f
                canvas.drawCircle(cx, cy, holeR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.discDark })
                canvas.drawCircle(cx, cy, holeR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 1.5f
                    color = withAlpha(palette.accent, 0.34f)
                })
            }
        }

        private fun drawTonearmGeometry(
            canvas: Canvas,
            pivotX: Float,
            pivotY: Float,
            armLen: Float,
            tailLen: Float,
            headLen: Float,
            armProgress: Float,
            playDeg: Float,
            pauseDeg: Float,
            palette: DeckPalette,
            recessRadius: Float = 34f,
            baseRadius: Float = 21f
        ) {
            val p = armProgress.coerceIn(0f, 1f)
            val armAngleDeg = pauseDeg + (playDeg - pauseDeg) * p
            val armRad = Math.toRadians(armAngleDeg.toDouble())
            val tipX = pivotX + (armLen * cos(armRad)).toFloat()
            val tipY = pivotY + (armLen * sin(armRad)).toFloat()

            val matteBase = lerpColor(Color.rgb(20, 22, 26), palette.surface, 0.25f)
            val matteShaft = lerpColor(Color.rgb(52, 58, 68), palette.accent, 0.16f)
            val matteWeight = lerpColor(Color.rgb(30, 34, 42), palette.discLight, 0.30f)
            val matteHead = lerpColor(Color.rgb(60, 66, 78), palette.accent, 0.22f)

            val headRad = Math.toRadians((armAngleDeg + 20f).toDouble())
            val headStartX = tipX - (headLen * 0.30f * cos(headRad)).toFloat()
            val headStartY = tipY - (headLen * 0.30f * sin(headRad)).toFloat()
            val headEndX = tipX + (headLen * 0.70f * cos(headRad)).toFloat()
            val headEndY = tipY + (headLen * 0.70f * sin(headRad)).toFloat()

            canvas.drawCircle(pivotX, pivotY, recessRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.0f
                color = Color.argb(195, 5, 6, 8)
            })

            canvas.drawLine(
                pivotX + 3f, pivotY + 5f, tipX + 3f, tipY + 5f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 5.6f
                    color = Color.argb(150, 0, 0, 0)
                }
            )
            canvas.drawLine(
                pivotX, pivotY, tipX, tipY,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 4.4f
                    color = withAlpha(matteShaft, 0.96f)
                }
            )
            canvas.drawLine(
                pivotX, pivotY,
                pivotX - (tailLen * cos(armRad)).toFloat(),
                pivotY - (tailLen * sin(armRad)).toFloat(),
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 7.8f
                    color = withAlpha(matteWeight, 0.96f)
                }
            )
            canvas.drawCircle(pivotX, pivotY, baseRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = matteBase
                setShadowLayer(8f, 0f, 3f, Color.argb(165, 0, 0, 0))
            })
            canvas.drawCircle(pivotX, pivotY, baseRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.0f
                color = Color.argb(215, 4, 5, 7)
            })
            canvas.drawCircle(pivotX, pivotY, baseRadius * 0.34f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = matteShaft })

            canvas.drawLine(
                headStartX, headStartY, headEndX, headEndY,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 7.4f
                    color = withAlpha(matteHead, 0.98f)
                }
            )
            val dotAlpha = ((p - 0.80f) / 0.20f).coerceIn(0f, 1f)
            if (dotAlpha > 0.01f) {
                canvas.drawCircle(headEndX, headEndY, 3.0f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = withAlpha(palette.accent, 0.65f * dotAlpha)
                })
            }
        }

        private fun drawDiscOrPlatterBitmap(
            showDisc: Boolean,
            albumArt: Bitmap?,
            palette: DeckPalette,
            monochromeArt: Boolean,
            includeStaticSheen: Boolean,
            staticSheenAngleDeg: Float = 0f
        ): Bitmap {
            val bmp = Bitmap.createBitmap(440, 440, Bitmap.Config.ARGB_8888)
            drawPlatterCore(
                canvas = Canvas(bmp),
                cx = 220f,
                cy = 220f,
                outerR = 217f,
                platterR = 213f,
                showDisc = showDisc,
                albumArt = albumArt,
                palette = palette,
                monochromeArt = monochromeArt,
                includeStaticSheen = includeStaticSheen,
                staticSheenAngleDeg = staticSheenAngleDeg
            )
            return bmp
        }

        private fun drawTonearmOnlyBitmap(armProgress: Float, palette: DeckPalette): Bitmap {
            val bmp = Bitmap.createBitmap(560, 440, Bitmap.Config.ARGB_8888)
            drawTonearmGeometry(
                canvas = Canvas(bmp),
                pivotX = 472f,
                pivotY = 88f,
                armLen = 190f,
                tailLen = 28f,
                headLen = 28f,
                armProgress = armProgress,
                playDeg = 122f,
                pauseDeg = 90f,
                palette = palette
            )
            return bmp
        }

        private fun drawSquareDiscOrPlatterBitmap(
            showDisc: Boolean,
            albumArt: Bitmap?,
            palette: DeckPalette,
            monochromeArt: Boolean,
            includeStaticSheen: Boolean,
            staticSheenAngleDeg: Float = 0f
        ): Bitmap {
            val bmp = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
            drawPlatterCore(
                canvas = Canvas(bmp),
                cx = 240f,
                cy = 240f,
                outerR = 196f,
                platterR = 192f,
                showDisc = showDisc,
                albumArt = albumArt,
                palette = palette,
                monochromeArt = monochromeArt,
                includeStaticSheen = includeStaticSheen,
                staticSheenAngleDeg = staticSheenAngleDeg
            )
            return bmp
        }

        private fun drawSquareTonearmBitmap(armProgress: Float, palette: DeckPalette): Bitmap {
            val bmp = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
            drawTonearmGeometry(
                canvas = Canvas(bmp),
                pivotX = 420f,
                pivotY = 60f,
                armLen = 114f,
                tailLen = 20f,
                headLen = 20f,
                armProgress = armProgress,
                playDeg = 118f,
                pauseDeg = 80f,
                palette = palette,
                recessRadius = 29f,
                baseRadius = 18f
            )
            return bmp
        }
    }
}