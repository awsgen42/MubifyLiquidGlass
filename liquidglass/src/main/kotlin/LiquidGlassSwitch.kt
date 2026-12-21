package studio.mubilabs.glass.live

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collect
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** Logical progress runs from off to on. Only physical coordinates mirror in RTL. */
internal class SwitchRail(private val unit: Float, private val rtl: Boolean) {
    val width = 54f * unit
    val height = 32f * unit
    val inset = 2.25f * unit
    val diameter = height - 2 * inset
    private val travel = width - height

    fun drag(start: Float, dx: Float): Float {
        if (travel <= 0f || !dx.isFinite()) return start
        return (start + (if (rtl) -dx else dx) / travel).coerceIn(0f, 1f)
    }

    // A finger can stop at the midpoint or reverse before releasing.
    fun resolve(fraction: Float, checked: Boolean) = when {
        fraction > .54f -> true
        fraction < .46f -> false
        else -> checked
    }

    // A 39.5 dp peak leaves 4.25 dp for the shadow at each vertical
    // edge of the 48 dp touch area. Only the glass changes dimensions.
    fun heightAt(lift: Float) = diameter + 12f * lift.coerceIn(0f, 1f) * unit

    fun widthAt(fraction: Float, lift: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        val bridge = 4 * t * (1f - t)
        return diameter + (12.5f + 9f * bridge) * lift.coerceIn(0f, 1f) * unit
    }

    fun left(fraction: Float, thumbWidth: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        val x = inset + travel * t - .5f * (thumbWidth - diameter)
        val edge = -1.5f * unit
        val start = x.coerceIn(edge, width - thumbWidth - edge)
        return if (rtl) width - start - thumbWidth else start
    }
}

// The touch target stays 62 by 48 dp. Limit the moving face separately
// so the outward half of its shadow still fits at both extremes.
internal fun SwitchRail.face(t: Float, lift: Float, gain: Float,
                             widthScale: Float, heightScale: Float): Size {
    val w = (diameter + (widthAt(t,lift)-diameter)*gain) * widthScale
    val h = (diameter + (heightAt(lift)-diameter)*gain) * heightScale
    return Size(minOf(width,w), minOf(height * 1.32f,h))
}

// One contact spring and one lagging mass. A committed value gives the
// glass a short impulse even when a tap fits entirely between two frames.
internal class SwitchMorph(initial: Float) {
    private val press = SelectorTail(0f, FloatSpringSpec(.73f, 1950f, .0015f))
    private val tail = SelectorTail(initial, FloatSpringSpec(.82f, 970f, .0015f))
    private var remaining = 0.0
    var lift by mutableFloatStateOf(0f)
        private set
    var wake by mutableFloatStateOf(0f)
        private set

    // Signed motion steers the shoulders and prism. Energy decays over
    // a longer interval, keeping volume while the direction crosses zero.
    var flow by mutableFloatStateOf(0f)
        private set
    var energy by mutableFloatStateOf(0f)
        private set

    fun advance(t: Float, held: Boolean, changed: Boolean, nanos: Long, scale: Float): Boolean {
        if (scale <= 0f || !scale.isFinite()) {
            remaining = 0.0
            press.advance(0f, 0L, 0f)
            tail.advance(t, 0L, 0f)
            lift = 0f
            wake = 0f
            flow = 0f
            energy = 0f
            return false
        }
        if (changed) remaining = 90_000_000.0 * scale
        val dt = nanos.coerceAtLeast(0L)
        val rise = minOf(remaining.toLong(), dt)
        remaining -= rise
        if (rise > 0L) press.advance(1f, rise, scale)
        val moving = press.advance(if (remaining >= 1.0 || held) 1f else 0f, dt - rise, scale)
        val flowing = tail.advance(t, dt, scale)
        val lag = t - tail.position
        lift = press.position.coerceIn(0f, 1f)
        wake = lift * lag / sqrt(lag*lag + .19f*.19f)
        val ms = dt / (1_000_000f * scale)
        val speed = abs(wake)
        val glide = 1f - exp(-ms / (if (speed > .02f) 15f else 24f))
        val volume = 1f - exp(-ms / (if (speed > energy) 20f else 45f))
        val bend = flow + (wake-flow)*glide
        val stretch = energy + (speed-energy)*volume
        flow = if (abs(bend) < .001f) 0f else bend
        energy = if (stretch < .001f) 0f else stretch
        return moving || flowing || remaining >= 1.0 || flow != 0f || energy != 0f
    }
}

private class SwitchMotion(checked: Boolean) {
    var position by mutableFloatStateOf(if (checked) 1f else 0f)
    var held by mutableStateOf(false)
    var release by mutableIntStateOf(0)
    var velocity = 0f
}

/** Add a content description in modifier when the switch has no visible label. */
@Composable
fun LiquidGlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dark: Boolean = false,
    reducedMotion: Boolean = false
) {
    SwitchContent(checked, onCheckedChange, modifier, enabled, dark, reducedMotion, null)
}

/** The whole row is one accessible switch. Pass a non-interactive label or column. */
@Composable
fun LiquidGlassSwitchRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dark: Boolean = false,
    reducedMotion: Boolean = false,
    label: @Composable () -> Unit
) {
    SwitchContent(checked, onCheckedChange, modifier.fillMaxWidth(), enabled, dark, reducedMotion, label)
}

@Composable
private fun SwitchContent(
    checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier,
    enabled: Boolean, dark: Boolean, reducedMotion: Boolean, label: (@Composable () -> Unit)?
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val reduce = reducedMotion || GlassLighting.current.reduced || !enabled
    val style = LocalGlassControls.current
    val solid = LocalSolid.current
    val optical = !solid
    val rate by rememberUpdatedState(style.speed)
    val bend = if (optical) LocalGlassBending.current else if (solid) 0f else 1f
    val refraction = if (optical) LocalRefraction.current else 1f
    val prism = if (optical && !reduce) LocalPrism.current * refraction else 0f
    val clarity = if (optical) LocalClarity.current else 1f
    val tint = if (optical && style.shared) GlassLighting.current.tint else .56f
    val motion = remember(rtl, enabled) { SwitchMotion(checked) }
    val active by rememberUpdatedState(checked)
    val change by rememberUpdatedState(onCheckedChange)
    val source = remember { MutableInteractionSource() }
    val pressed = source.collectIsPressedAsState()
    val focused = source.collectIsFocusedAsState()
    val morph = remember(motion, reduce) { SwitchMorph(motion.position) }
    val view = LocalView.current
    if (enabled && !reduce) LaunchedEffect(morph, view) {
        val clock = coroutineContext[MotionDurationScale]
        var previous = active
        fun contact() = motion.held || pressed.value
        fun scale() = navTimeScale(clock?.scaleFactor ?: 1f,rate)
        // Model changes, drag and long presses wake the same springs.
        // An idle switch or a stationary hold has no frame loop.
        snapshotFlow { Triple(active, motion.position, contact() && scale() > 0f) }.collect {
            var last = -1L
            do {
                val now = withFrameNanos { it }
                val dt = view.motionStepNs(last, now)
                last = now
                val current = active
                val moving = morph.advance(motion.position.coerceIn(0f, 1f),
                    contact(), previous != current, dt, scale())
                previous = current
            } while (moving)
        }
    }
    // Keep transient drag position separate from the committed value. The host
    // receives one change on release, never an intermediate state on each move.
    LaunchedEffect(motion, checked, reduce, motion.held, motion.release) {
        if (motion.held) return@LaunchedEffect
        val target = if (checked) 1f else 0f
        if (reduce) motion.position = target
        else if (motion.position != target || motion.velocity != 0f) {
            animate(motion.position, target, motion.velocity, spring(.80f, 780f*rate*rate, .002f)) { pos, speed ->
                if (!motion.held) {
                    motion.position = pos
                    motion.velocity = speed
                }
            }
        }
        motion.velocity = 0f
    }

    // Let the enclosing toggleable handle all taps and keyboard actions. Only
    // horizontal drags consume movement. Vertical drags stay with the list.
    val drag = if (!enabled) Modifier else Modifier.pointerInput(motion) {
        val rail = SwitchRail(1.dp.toPx(), rtl)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val start = motion.position.coerceIn(0f, 1f)
            motion.held = true
            motion.velocity = 0f
            try {
                val first = awaitTouchSlopOrCancellation(down.id) { event, over ->
                    if (abs(over.x) > abs(over.y)) event.consume()
                } ?: return@awaitEachGesture
                val velocity = VelocityTracker()
                velocity.addPosition(down.uptimeMillis,down.position)
                velocity.addPosition(first.uptimeMillis,first.position)
                motion.position = rail.drag(start, first.position.x - down.position.x)
                val released = horizontalDrag(first.id) { event ->
                    event.consume()
                    velocity.addPosition(event.uptimeMillis,event.position)
                    motion.position = rail.drag(start, event.position.x - down.position.x)
                }
                if (released) {
                    val next = rail.resolve(motion.position, active)
                    motion.velocity = switchReleaseVelocity(
                        velocity.calculateVelocity().x,rail.width-rail.height,rtl,motion.position,next)
                    if (next != active) change(next)
                }
            } finally {
                motion.held = false
                // A short, cancelled drag may start and end within one frame.
                motion.release++
            }
        }
    }
    val density = LocalDensity.current.density
    val glass = remember(density,rtl,dark,solid,style.heightScale,style.trackBlur,style.bubbleBlur,clarity) {
        SwitchLens(density,rtl,dark,solid,style.heightScale,style.trackBlur,style.bubbleBlur,clarity)
    }
    Row(
        modifier.heightIn(min = 48.dp).toggleable(
            value = checked, interactionSource = source, indication = null,
            enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (label != null) Box(Modifier.weight(1f)) { label() }
        Spacer(Modifier.size(62.dp, 48.dp).then(drag).alpha(if (enabled) 1f else .48f)
            .drawWithCache {
                onDrawBehind {
                    glass.draw(this,motion.position.coerceIn(0f,1f),morph,style,
                        bend,refraction,tint,prism,focused.value)
                }
            })
    }
}

/** Carry only the velocity toward the chosen stop. Never change the
 * committed value based on a fling or pass velocity across a cancelled drag.
 */
internal fun switchReleaseVelocity(
    pixelsPerSecond: Float, range: Float, rtl: Boolean, position: Float, next: Boolean
): Float {
    if (!pixelsPerSecond.isFinite() || range<=0f || !range.isFinite() || !position.isFinite()) return 0f
    val velocity = pixelsPerSecond / range * (if (rtl) -1f else 1f)
    val delta = (if (next) 1f else 0f) - position.coerceIn(0f,1f)
    if (delta*velocity <= 0f) return 0f
    val limit = minOf(7.5f,abs(delta)*22f)
    return velocity.coerceIn(-limit,limit)
}
