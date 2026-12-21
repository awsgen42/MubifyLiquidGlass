package studio.mubilabs.glass.live

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.View
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign
import kotlin.math.sqrt

enum class TiltSource { Off, Gyroscope, Gravity, Accelerometer, Unavailable }

@Stable
class GlassTilt internal constructor() {
    private var displacement by mutableStateOf(Offset.Zero)
    private var input by mutableStateOf(TiltSource.Off)

    /** Read in the draw phase. Positive X is right, positive Y is down. */
    val offset: Offset get() = displacement
    val source: TiltSource get() = input

    internal fun switchTo(source: TiltSource) {
        input = source
        displacement = Offset.Zero
    }

    internal fun move(value: Offset) {
        // Avoid invalidating every pane for subpixel sensor noise.
        if (value == Offset.Zero || (value - displacement).getDistanceSquared() >= 0.004f * 0.004f) {
            displacement = value
        }
    }
}

/** Share one instance across panes. The first sample after resume or rotation is neutral. */
@Composable
fun rememberGlassTilt(enabled: Boolean): GlassTilt {
    val tilt = remember(enabled) { GlassTilt() }
    if (enabled) {
        val view = LocalView.current
        LifecycleResumeEffect(view, tilt) {
            val manager = view.context.getSystemService(SensorManager::class.java)
            val listener = TiltListener(view, tilt)
            tilt.switchTo(listener.start(manager))
            onPauseOrDispose {
                listener.stop(manager)
                tilt.switchTo(TiltSource.Off)
            }
        }
    }
    return tilt
}

private class TiltListener(private val view: View, private val tilt: GlassTilt) : SensorEventListener {
    private val matrix = FloatArray(9)
    private val filter = TiltFilter()
    private var active: Sensor? = null

    fun start(manager: SensorManager?): TiltSource {
        if (manager == null) return TiltSource.Unavailable
        val candidates = listOf(
            Sensor.TYPE_GAME_ROTATION_VECTOR to TiltSource.Gyroscope,
            Sensor.TYPE_GRAVITY to TiltSource.Gravity,
            Sensor.TYPE_ACCELEROMETER to TiltSource.Accelerometer
        )
        for ((type, source) in candidates) {
            try {
                val sensor = manager.getDefaultSensor(type) ?: continue
                if (manager.registerListener(this, sensor, 20_000)) {
                    active = sensor
                    return source
                }
            } catch (_: SecurityException) {
                // A restricted sensor must not disable the remaining choices.
            }
        }
        return TiltSource.Unavailable
    }

    fun stop(manager: SensorManager?) {
        active = null
        manager?.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (event.sensor !== active || event.values.size < 3) return
        val rotation = view.display?.rotation ?: return
        val sample = if (event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
            SensorManager.getRotationMatrixFromVector(matrix, event.values)
            filter.rotation(matrix, rotation, event.timestamp)
        } else {
            filter.gravity(event.values, rotation, event.timestamp,
                noisy = event.sensor.type == Sensor.TYPE_ACCELEROMETER)
        }
        tilt.move(sample)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}

/** Pure relative orientation math. Recreated for each resumed sensor subscription. */
internal class TiltFilter {
    private var orientation = -1
    private var neutralX = 0f
    private var neutralY = 0f
    private var neutralZ = 0f
    private var time = 0L
    private var output = Offset.Zero

    private fun center(x: Float, y: Float, z: Float, display: Int, timestamp: Long): Offset {
        neutralX = x
        neutralY = y
        neutralZ = z
        orientation = display
        time = timestamp
        output = Offset.Zero
        return output
    }

    fun rotation(m: FloatArray, display: Int, timestamp: Long): Offset {
        if (m.size < 9 || (0..8).any { !m[it].isFinite() }) return output
        // Store the starting screen normal in world coordinates. Project it onto
        // the current device axes, avoiding Euler-angle wrap and pitch singularities.
        if (display != orientation) return center(m[2], m[5], m[8], display, timestamp)
        val x = neutralX * m[0] + neutralY * m[3] + neutralZ * m[6]
        val y = neutralX * m[1] + neutralY * m[4] + neutralZ * m[7]
        return smooth(screen(x, y, display), timestamp, false)
    }

    fun gravity(g: FloatArray, display: Int, timestamp: Long, noisy: Boolean): Offset {
        if (g.size < 3) return output
        val length = sqrt(g[0]*g[0] + g[1]*g[1] + g[2]*g[2])
        if (length !in 6.5f..13.5f) return output
        val xy = screen(g[0] / length, g[1] / length, display)
        val z = g[2] / length
        if (display != orientation) return center(xy.x, xy.y, z, display, timestamp)
        // Relative pitch still responds when the phone starts upright.
        return smooth(Offset(xy.x - neutralX, xy.y * neutralZ - z * neutralY), timestamp, noisy)
    }

    private fun screen(x: Float, y: Float, display: Int) = when (display) {
        Surface.ROTATION_90 -> Offset(-y, -x)
        Surface.ROTATION_180 -> Offset(-x, y)
        Surface.ROTATION_270 -> Offset(y, x)
        else -> Offset(x, -y)
    }

    private fun smooth(raw: Offset, timestamp: Long, noisy: Boolean): Offset {
        if (timestamp <= time) return output
        val elapsed = (timestamp - time).coerceAtMost(150_000_000L)
        time = timestamp
        val alpha = 1f - exp(-elapsed / (if (noisy) 140_000_000f else 65_000_000f))
        val deadZone = if (noisy) .035f else .012f
        fun axis(old: Float, value: Float): Float {
            val target = sign(value) * ((abs(value) - deadZone) / .36f).coerceIn(0f, 1f)
            val next = old + (target - old) * alpha
            return if (abs(next - target) < .002f) target else next
        }
        output = Offset(axis(output.x, raw.x), axis(output.y, raw.y))
        return output
    }
}
