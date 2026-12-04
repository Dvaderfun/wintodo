package com.univera.wintodo

import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToInt

internal fun interface SwipeTexture {
    val minIntervalMillis: Int get() = 0
    /** One short pulse; progress is the fraction of the distance needed to arm the swipe. */
    fun pulse(progress: Float)
}

private val SilentTexture = SwipeTexture {}
internal val LocalSwipeTexture = staticCompositionLocalOf { SilentTexture }

@Composable
internal fun rememberSwipeTexture(): SwipeTexture {
    val view = LocalView.current
    return remember(view) {
        val scaled = if (Build.VERSION.SDK_INT >= 31) lowTicks(view) else null
        scaled ?: if (Build.VERSION.SDK_INT >= 34) SwipeTexture { progress ->
            // Android may leave this silent if the actuator can't produce a suitably soft tick.
            if (progress > 0f) view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        } else SilentTexture
    }
}

@RequiresApi(31)
private fun lowTicks(view: View): SwipeTexture? {
    val vibrator = view.context.getSystemService(VibratorManager::class.java)?.defaultVibrator ?: return null
    val primitive = VibrationEffect.Composition.PRIMITIVE_LOW_TICK
    // Zero means unsupported. Pulse length varies by actuator, even for the same primitive.
    val duration = vibrator.getPrimitiveDurations(primitive).single()
    if (duration <= 0) return null

    // Leave headroom for the separate ready and saved cues. Cache effects outside the input path.
    val levels = 12
    val effects = Array(levels) { level ->
        val strength = 0.12f + 0.48f * level / (levels - 1)
        VibrationEffect.startComposition().addPrimitive(primitive, strength).compose()
    }
    val play = touchPlayer(vibrator, view)
    return object : SwipeTexture {
        override val minIntervalMillis = duration
        override fun pulse(progress: Float) {
            if (progress > 0f && view.isAttachedToWindow && view.isHapticFeedbackEnabled) {
                play(effects[(progress.coerceAtMost(1f) * effects.lastIndex).roundToInt()])
            }
        }
    }
}

private fun touchPlayer(vibrator: Vibrator, view: View): (VibrationEffect) -> Unit {
    if (Build.VERSION.SDK_INT >= 33) {
        // The system applies the user's touch-feedback intensity, including Off.
        val touch = VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH)
        return { effect -> vibrator.vibrate(effect, touch) }
    }
    val touch = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    @Suppress("DEPRECATION")
    return { effect ->
        // On 31–32 the vibrator service applies intensity, but the separate touch on/off
        // switch is checked by the window manager only when using View.performHapticFeedback.
        if (Settings.System.getInt(view.context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 0) != 0) {
            vibrator.vibrate(effect, touch)
        }
    }
}
