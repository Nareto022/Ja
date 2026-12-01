package com.example.engine.audio

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.example.engine.settings.HapticStrength

class HapticFeedbackHelper(context: Context) {

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    fun pulseNoteHit(strength: HapticStrength) {
        if (strength == HapticStrength.OFF) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createOneShot(strength.durationMs, strength.amplitude))
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(strength.durationMs)
        }
    }

    fun pulseMine(strength: HapticStrength) {
        if (strength == HapticStrength.OFF) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib.vibrate(VibrationEffect.createOneShot(45L, 255))
        } else {
            @Suppress("DEPRECATION")
            vib.vibrate(45L)
        }
    }
}
