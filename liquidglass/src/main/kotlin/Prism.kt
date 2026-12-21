package studio.mubilabs.glass.live

import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.flow.collect
import kotlin.math.exp

// Explicit opt-in for hosts of the 0.3 components.
internal val LocalPrism = compositionLocalOf { 0f }

/** Motion-dependent highlights and edge dispersion. Set strength to zero to disable. */
@Composable
fun GlassPrism(strength: Float, content: @Composable () -> Unit) {
    require(strength in 0f..1f)
    CompositionLocalProvider(LocalPrism provides strength, content = content)
}

/**
 * The display can redraw the same touch sample several times. Treat short gaps
 * as part of the next displacement, then filter speed before mapping it to light.
 * Keep strength separate from direction so a reversal never cancels the flash.
 */
internal class PrismResponse {
    private var heading = Offset.Zero
    private var speed = 0f
    private var strength = 0f
    private var quiet = 0f

    private fun reset(): Offset {
        heading = Offset.Zero
        speed = 0f
        strength = 0f
        quiet = 0f
        return Offset.Zero
    }

    fun advance(delta: Offset, seconds: Float, scale: Float = 1f): Offset {
        if (!seconds.isFinite() || seconds <= 0f || seconds > .20f ||
            !scale.isFinite() || scale <= 0f || !delta.x.isFinite() || !delta.y.isFinite()) {
            return reset()
        }
        val timeScale = scale.coerceIn(.25f, 2f)
        // Up to three unchanged frames at 120 Hz can separate two 30 Hz events.
        // A longer pause starts a fresh estimate, without replaying stale motion.
        val gap = .025001f
        val fresh = quiet > gap || heading == Offset.Zero
        val span = seconds + if (quiet <= gap) quiet else 0f
        val distance = delta.getDistance()
        val observed = distance / span
        if (!observed.isFinite()) return reset()
        if (observed < 2f) {
            quiet += seconds
            if (strength == 0f) return Offset.Zero
            // Integrate only the part of the frame past the grace interval.
            val release = (quiet - gap).coerceIn(0f, seconds)
            strength *= exp(-release / (.074f * timeScale))
            return if (strength < .01f) reset() else heading * strength
        }
        quiet = 0f
        val direction = delta / distance
        val dot = heading.x * direction.x + heading.y * direction.y
        val reverse = dot < 0f
        if (fresh || reverse) {
            heading = direction
            speed = observed
        } else {
            // Time-weighted filtering avoids alternating fast/slow flashes when
            // e.g. 60 Hz input lands on successive 11 and 22 ms display intervals.
            speed += (observed - speed) * (1f - exp(-span / .034f))
            val mixed = heading + (direction - heading) * (1f - exp(-span / .009f))
            heading = mixed / mixed.getDistance().coerceAtLeast(.0001f)
        }
        val target = 1f - exp(-(speed - 2f).coerceAtLeast(0f) / 205f)
        // A tiny recoil at the end of a fast spring should not inherit its glare.
        if (reverse) strength = minOf(strength, target)
        val tau = if (target > strength) .022f else .043f
        strength += (target - strength) * (1f - exp(-span / (tau * timeScale)))
        return heading * strength.coerceAtMost(.99999f)
    }
}

@Composable
internal fun rememberPrismMotion(
    key: Any, intensity: Float, speed: Float = 1f, positionDp: () -> Offset
): State<Offset> {
    val gain = rememberUpdatedState(intensity)
    val rate by rememberUpdatedState(speed)
    val sample by rememberUpdatedState(positionDp)
    val on = intensity > 0f
    val result = remember(key, on) { mutableStateOf(Offset.Zero) }
    val view = LocalView.current
    if (on) LaunchedEffect(key, view) {
        val clockScale = coroutineContext[MotionDurationScale]
        val response = PrismResponse()
        var prev = sample()
        // Sleep until a placement changes. Read the actual spring position, so
        // interrupted movements, drags and the settling bounce all share a clock.
        snapshotFlow { sample() }.collect {
            if (prev == sample()) return@collect
            var last = -1L
            do {
                val now = withFrameNanos { it }
                val seconds = view.motionStepNs(last, now) / 1e9f
                last = now
                val here = sample()
                val vector = response.advance(here - prev, seconds * rate, clockScale?.scaleFactor ?: 1f)
                result.value = vector * gain.value
                prev = here
            } while (vector != Offset.Zero)
        }
    }
    return result
}
