package io.github.morphling0717.canto.remote.core.design

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Native X-Axis linear motor acoustic haptic engine (`VibrationEffect.Composition` on Android 11+).
 * Delivers distinct mechanical feel for shortwave dial notches, fader detents, and vinyl landing.
 */
class CantoHaptics(context: Context) {
    private val vibrator: Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    /** Crisp mechanical notch tick (shortwave dial / button tap / ±50ms step). */
    fun tick() {
        val v = vibrator ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_TICK)) {
                val eff = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f)
                    .compose()
                v.vibrate(eff)
            } else {
                v.vibrate(VibrationEffect.createOneShot(10L, 90))
            }
        }
    }

    /** Deep tactile detent when passing 0% / 50% / 100% fader landmarks. */
    fun detent() {
        val v = vibrator ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
            ) {
                val eff = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, 0.72f)
                    .compose()
                v.vibrate(eff)
            } else {
                v.vibrate(VibrationEffect.createOneShot(16L, 145))
            }
        }
    }

    /** Authoritative tactile confirmation (play/pause, enqueue, switch theme). */
    fun commit() {
        val v = vibrator ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
            ) {
                val eff = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                    .compose()
                v.vibrate(eff)
            } else {
                v.vibrate(VibrationEffect.createOneShot(20L, 180))
            }
        }
    }

    /** Physical vinyl landing thud when a flying disc drops into `01 台前`. */
    fun vinylLand() {
        val v = vibrator ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                v.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_THUD,
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                )
            ) {
                val eff = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.82f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.45f, 36)
                    .compose()
                v.vibrate(eff)
            } else {
                v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 18, 30, 10), intArrayOf(0, 170, 0, 90), -1))
            }
        }
    }

    /** Double warning pulse (blacklist / delete / device revoked). */
    fun warning() {
        val v = vibrator ?: return
        runCatching {
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 26, 55, 26), intArrayOf(0, 200, 0, 160), -1))
        }
    }
}
