package com.jrs8205.appletvremote.ui

import android.content.Context
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import com.jrs8205.appletvremote.data.HapticStrength

/** Plays every press at the strength the user chose; the light one is left to the phone. */
class StrengthHaptics(context: Context, private val strength: HapticStrength, private val phone: HapticFeedback) : HapticFeedback {

    private val vibrator = context.getSystemService(VibratorManager::class.java)?.defaultVibrator

    override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
        val held = hapticFeedbackType == HapticFeedbackType.LongPress
        val effect = when (strength) {
            HapticStrength.OFF -> return
            HapticStrength.LIGHT -> return phone.performHapticFeedback(hapticFeedbackType)
            HapticStrength.MEDIUM -> VibrationEffect.createPredefined(if (held) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_CLICK)
            HapticStrength.STRONG -> if (held) VibrationEffect.createOneShot(50, FULL) else VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            HapticStrength.MAX -> if (held) VibrationEffect.createWaveform(longArrayOf(0, 45, 50, 60), intArrayOf(0, FULL, 0, FULL), -1) else VibrationEffect.createOneShot(40, FULL)
        }
        // As media, so that the phone's own touch feedback setting does not turn the chosen strength down again.
        vibrator?.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_MEDIA))
    }

    private companion object {
        const val FULL = 255
    }
}

@Composable
fun WithHaptics(strength: HapticStrength, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val phone = LocalHapticFeedback.current
    CompositionLocalProvider(LocalHapticFeedback provides remember(strength, phone) { StrengthHaptics(context, strength, phone) }, content = content)
}
