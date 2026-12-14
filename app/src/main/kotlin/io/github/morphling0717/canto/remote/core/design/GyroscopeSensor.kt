package io.github.morphling0717.canto.remote.core.design

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

@Stable
class GyroTiltState {
    var tiltX by mutableFloatStateOf(0f) // -1..1 (roll left/right)
    var tiltY by mutableFloatStateOf(0f) // -1..1 (pitch forward/back)
}

/**
 * Low-power `TYPE_GAME_ROTATION_VECTOR` sensor hook for 3D gyroscope vinyl song-box parallax.
 * Automatically unregisters whenever `enabled` is false (ECO mode, hidden tab, or backgrounded).
 */
@Composable
fun rememberGyroTiltState(enabled: Boolean): GyroTiltState {
    val context = LocalContext.current
    val state = remember { GyroTiltState() }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            state.tiltX = 0f
            state.tiltY = 0f
            return@DisposableEffect onDispose {}
        }

        val mgr = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = mgr?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: mgr?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (mgr == null || sensor == null) {
            return@DisposableEffect onDispose {}
        }

        val rotMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        var basePitch: Float? = null
        var baseRoll: Float? = null

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotMatrix, event.values)
                SensorManager.getOrientation(rotMatrix, orientation)
                val pitch = orientation[1]
                val roll = orientation[2]
                if (basePitch == null) {
                    basePitch = pitch
                    baseRoll = roll
                }
                // Slowly re-center neutral hand posture so holding at any comfortable angle feels natural
                basePitch = basePitch!! * 0.992f + pitch * 0.008f
                baseRoll = baseRoll!! * 0.992f + roll * 0.008f

                val rawX = ((roll - baseRoll!!) / 0.42f).coerceIn(-1f, 1f)
                val rawY = ((pitch - basePitch!!) / 0.42f).coerceIn(-1f, 1f)
                state.tiltX += (rawX - state.tiltX) * 0.16f
                state.tiltY += (rawY - state.tiltY) * 0.16f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }

        mgr.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose {
            mgr.unregisterListener(listener)
        }
    }

    return state
}
