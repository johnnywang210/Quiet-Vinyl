package com.example.quietvinyl

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SweepGradient
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import kotlin.math.roundToInt

/**
 * 統一管理桌面小工具（唱片機／純黑膠）的反光角度記憶、主題色上色與無縫接續旋轉：
 * - 暫停瞬間鎖定當下角度並直接繪製於靜態底盤上，光效不消失也不跳回 0°
 * - 恢復播放或切歌換色時自動從當下角度對應的 10° 起始角動畫接續旋轉（最大誤差 ≤ 5°）
 * - 使用與暫停靜態光效一致的主題強調色（palette.accent）＋ 柔和餘弦衰減漸層
 */
object WidgetSheenHelper {

    const val KEY_TURNTABLE = "tt"
    const val KEY_VINYL = "vn"
    const val SHEEN_DURATION_MS = 9000L

    private const val PREFS_NAME = "quiet_vinyl_prefs"
    private const val SLOT_COUNT = 36

    private val RECT_LAYOUTS = intArrayOf(
        R.layout.sheen_rect_000,
        R.layout.sheen_rect_010,
        R.layout.sheen_rect_020,
        R.layout.sheen_rect_030,
        R.layout.sheen_rect_040,
        R.layout.sheen_rect_050,
        R.layout.sheen_rect_060,
        R.layout.sheen_rect_070,
        R.layout.sheen_rect_080,
        R.layout.sheen_rect_090,
        R.layout.sheen_rect_100,
        R.layout.sheen_rect_110,
        R.layout.sheen_rect_120,
        R.layout.sheen_rect_130,
        R.layout.sheen_rect_140,
        R.layout.sheen_rect_150,
        R.layout.sheen_rect_160,
        R.layout.sheen_rect_170,
        R.layout.sheen_rect_180,
        R.layout.sheen_rect_190,
        R.layout.sheen_rect_200,
        R.layout.sheen_rect_210,
        R.layout.sheen_rect_220,
        R.layout.sheen_rect_230,
        R.layout.sheen_rect_240,
        R.layout.sheen_rect_250,
        R.layout.sheen_rect_260,
        R.layout.sheen_rect_270,
        R.layout.sheen_rect_280,
        R.layout.sheen_rect_290,
        R.layout.sheen_rect_300,
        R.layout.sheen_rect_310,
        R.layout.sheen_rect_320,
        R.layout.sheen_rect_330,
        R.layout.sheen_rect_340,
        R.layout.sheen_rect_350
    )

    private val SQ_LAYOUTS = intArrayOf(
        R.layout.sheen_sq_000,
        R.layout.sheen_sq_010,
        R.layout.sheen_sq_020,
        R.layout.sheen_sq_030,
        R.layout.sheen_sq_040,
        R.layout.sheen_sq_050,
        R.layout.sheen_sq_060,
        R.layout.sheen_sq_070,
        R.layout.sheen_sq_080,
        R.layout.sheen_sq_090,
        R.layout.sheen_sq_100,
        R.layout.sheen_sq_110,
        R.layout.sheen_sq_120,
        R.layout.sheen_sq_130,
        R.layout.sheen_sq_140,
        R.layout.sheen_sq_150,
        R.layout.sheen_sq_160,
        R.layout.sheen_sq_170,
        R.layout.sheen_sq_180,
        R.layout.sheen_sq_190,
        R.layout.sheen_sq_200,
        R.layout.sheen_sq_210,
        R.layout.sheen_sq_220,
        R.layout.sheen_sq_230,
        R.layout.sheen_sq_240,
        R.layout.sheen_sq_250,
        R.layout.sheen_sq_260,
        R.layout.sheen_sq_270,
        R.layout.sheen_sq_280,
        R.layout.sheen_sq_290,
        R.layout.sheen_sq_300,
        R.layout.sheen_sq_310,
        R.layout.sheen_sq_320,
        R.layout.sheen_sq_330,
        R.layout.sheen_sq_340,
        R.layout.sheen_sq_350
    )

    private data class SpinState(
        var baseAngleDeg: Float = 0f,
        var startUptimeMs: Long = 0L,
        var isSpinning: Boolean = false,
        var loaded: Boolean = false
    )

    private val states = HashMap<String, SpinState>()

    private fun normalizeDeg(deg: Float): Float = ((deg % 360f) + 360f) % 360f

    private fun slotForDeg(deg: Float): Int =
        ((normalizeDeg(deg) / 10f).roundToInt() % SLOT_COUNT + SLOT_COUNT) % SLOT_COUNT

    private fun ensureLoaded(context: Context, key: String): SpinState {
        val st = states.getOrPut(key) { SpinState() }
        if (!st.loaded) {
            try {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                st.baseAngleDeg = normalizeDeg(prefs.getFloat("sheen_${key}_angle", 0f))
                st.startUptimeMs = prefs.getLong("sheen_${key}_start_uptime", 0L)
                st.isSpinning = prefs.getBoolean("sheen_${key}_spinning", false)
                val now = SystemClock.uptimeMillis()
                if (st.isSpinning && (st.startUptimeMs <= 0L || st.startUptimeMs > now)) {
                    st.isSpinning = false
                    st.startUptimeMs = 0L
                }
            } catch (_: Exception) {
            }
            st.loaded = true
        }
        return st
    }

    private fun persist(context: Context, key: String, st: SpinState) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putFloat("sheen_${key}_angle", st.baseAngleDeg)
                .putLong("sheen_${key}_start_uptime", st.startUptimeMs)
                .putBoolean("sheen_${key}_spinning", st.isSpinning)
                .apply()
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun currentAngleDeg(context: Context, key: String): Float {
        val st = ensureLoaded(context, key)
        if (st.isSpinning && st.startUptimeMs > 0L) {
            val elapsed = (SystemClock.uptimeMillis() - st.startUptimeMs).coerceAtLeast(0L)
            return normalizeDeg(st.baseAngleDeg + (elapsed.toFloat() / SHEEN_DURATION_MS) * 360f)
        }
        return normalizeDeg(st.baseAngleDeg)
    }

    /**
     * 開始或接續旋轉：讀取目前即時角度（若剛從暫停恢復則為暫停時定格的角度），
     * 對應到最接近的 10° 起始角並記錄新起點，回傳 slot (0..35)
     */
    @Synchronized
    fun startOrContinue(context: Context, key: String): Int {
        val liveAngle = currentAngleDeg(context, key)
        val slot = slotForDeg(liveAngle)
        val st = ensureLoaded(context, key)
        st.baseAngleDeg = slot * 10f
        st.startUptimeMs = SystemClock.uptimeMillis()
        st.isSpinning = true
        persist(context, key, st)
        return slot
    }

    /**
     * 暫停定格：凍結在目前精確角度並存檔，回傳供靜態黑膠繪製的角度
     */
    @Synchronized
    fun freeze(context: Context, key: String): Float {
        val frozenAngle = currentAngleDeg(context, key)
        val st = ensureLoaded(context, key)
        st.baseAngleDeg = frozenAngle
        st.startUptimeMs = 0L
        st.isSpinning = false
        persist(context, key, st)
        return frozenAngle
    }

    fun attachSpinner(
        context: Context,
        parent: RemoteViews,
        hostId: Int,
        isRect: Boolean,
        slot: Int,
        accentColor: Int
    ) {
        val safeSlot = ((slot % SLOT_COUNT) + SLOT_COUNT) % SLOT_COUNT
        val layoutRes = if (isRect) RECT_LAYOUTS[safeSlot] else SQ_LAYOUTS[safeSlot]
        val child = RemoteViews(context.packageName, layoutRes)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            child.setColorStateList(
                R.id.sheen_progress,
                "setIndeterminateTintList",
                ColorStateList.valueOf(accentColor)
            )
        }
        parent.removeAllViews(hostId)
        parent.addView(hostId, child)
        parent.setViewVisibility(hostId, View.VISIBLE)
    }

    fun clearSpinner(parent: RemoteViews, hostId: Int) {
        parent.removeAllViews(hostId)
        parent.setViewVisibility(hostId, View.GONE)
    }

    private fun withAlpha(color: Int, alpha: Float): Int = Color.argb(
        (alpha.coerceIn(0f, 1f) * 255f).toInt(),
        Color.red(color),
        Color.green(color),
        Color.blue(color)
    )

    /**
     * 繪製與動態旋轉光效完全同色、同漸層曲線的靜態定格光效
     */
    fun drawStaticSheen(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        accentColor: Int,
        angleDeg: Float
    ) {
        val save = canvas.save()
        canvas.rotate(normalizeDeg(angleDeg), cx, cy)
        val sweepPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = SweepGradient(
                cx, cy,
                intArrayOf(
                    Color.TRANSPARENT,
                    withAlpha(accentColor, 0.07f),
                    withAlpha(accentColor, 0.20f),
                    withAlpha(accentColor, 0.07f),
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    withAlpha(accentColor, 0.06f),
                    withAlpha(accentColor, 0.17f),
                    withAlpha(accentColor, 0.06f),
                    Color.TRANSPARENT,
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.00f, 0.04f, 0.10f, 0.16f, 0.20f, 0.50f, 0.54f, 0.60f, 0.66f, 0.70f, 1.00f)
            )
        }
        canvas.drawCircle(cx, cy, radius, sweepPaint)
        canvas.restoreToCount(save)
    }
}
