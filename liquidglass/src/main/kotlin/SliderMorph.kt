package studio.mubilabs.glass.live

import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.runtime.*
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.flow.collect
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** The center is controlled by the finger. Only the mass of the glass lags.
 * Track direction separately from energy so crossing zero during a reversal
 * doesn't collapse the outline for a single frame. All distances are in dp.
 */
internal class SliderMorph(initialX: Float) {
    private val contact = SelectorTail(0f, FloatSpringSpec(.67f, 1450f, .0015f))
    private var pulse = 0.0
    private var previous = initialX
    var lift by mutableFloatStateOf(0f)
        private set
    var direction by mutableFloatStateOf(0f)
        private set
    var travel by mutableFloatStateOf(0f)
        private set

    fun advance(x: Float, held: Boolean, tap: Boolean, dt: Long, scale: Float): Boolean {
        if (scale <= 0f || !scale.isFinite() || !x.isFinite()) {
            pulse = 0.0
            previous = if (x.isFinite()) x else 0f
            contact.advance(0f,0L,0f)
            lift = 0f
            direction = 0f
            travel = 0f
            return false
        }
        val elapsed = dt.coerceAtLeast(0L)
        val seconds = elapsed / (scale * 1e9f)
        if (tap) pulse = 82_000_000.0 * scale
        val hold = minOf(elapsed, pulse.toLong())
        pulse -= hold
        if (hold > 0L) contact.advance(1f, hold, scale)
        val springing = contact.advance(if (held || pulse >= 1.0) 1f else 0f, elapsed - hold, scale)
        lift = contact.position.coerceIn(-.07f, 1.06f)

        val speed = if (seconds > .2f) 0f else (x-previous) / seconds.coerceAtLeast(.001f)
        previous = x
        val target = speed / sqrt(275f*275f + speed*speed)
        val blend = 1f - exp(-seconds / .032f)
        val signed = direction + (target-direction)*blend
        val amount = abs(target)
        val carry = if (amount > travel) blend else 1f - exp(-seconds / .059f)
        val body = travel + (amount-travel)*carry
        direction = if (abs(signed) < .001f) 0f else signed
        travel = if (body < .001f) 0f else body
        return springing || pulse >= 1.0 || travel != 0f || direction != 0f
    }
}

@Composable
internal fun rememberSliderMorph(
    track: SliderTrack, animate: Boolean, rate: Float, held: Boolean, taps: Int, position: () -> Float
): SliderMorph {
    val nowHeld by rememberUpdatedState(held)
    val tapsNow by rememberUpdatedState(taps)
    val speed by rememberUpdatedState(rate)
    val sample by rememberUpdatedState(position)
    // Read the seek state in an effect and draw, never subscribe composition
    // to its frame-by-frame position.
    val morph = remember(track, animate) { SliderMorph(track.x(sample())) }
    val view = LocalView.current
    if (animate) LaunchedEffect(morph, view) {
        val clock = coroutineContext[MotionDurationScale]
        var previousTap = tapsNow
        snapshotFlow { Triple(track.x(sample()), nowHeld, tapsNow) }.collect {
            var last = -1L
            do {
                val now = withFrameNanos { it }
                val delta = view.motionStepNs(last, now)
                last = now
                val serial = tapsNow
                val active = morph.advance(track.x(sample()), nowHeld, serial != previousTap,
                    delta, navTimeScale(clock?.scaleFactor ?: 1f, speed))
                previousTap = serial
            } while (active)
        }
    }
    return morph
}
