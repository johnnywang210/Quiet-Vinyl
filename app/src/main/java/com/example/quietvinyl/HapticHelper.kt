package com.example.quietvinyl

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.math.roundToInt

/**
 * 依使用者自訂震度 (10%..100%) 觸發細膩的落針與搓碟微觸覺回饋
 */
fun triggerCustomHaptic(
    context: Context,
    gestureConfig: GestureConfig,
    baseMs: Long
) {
    if (!gestureConfig.hapticsEnabled) return
    val strength = gestureConfig.hapticStrength.coerceIn(10, 100)
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        if (!vibrator.hasVibrator()) return

        val scaledMs = (baseMs * (0.45f + 0.55f * (strength / 100f))).roundToInt().coerceAtLeast(6).toLong()
        val amplitude = if (vibrator.hasAmplitudeControl()) {
            ((strength / 100f) * 255f).roundToInt().coerceIn(22, 255)
        } else {
            VibrationEffect.DEFAULT_AMPLITUDE
        }
        vibrator.vibrate(VibrationEffect.createOneShot(scaledMs, amplitude))
    } catch (_: Exception) {
    }
}
