package studio.mubilabs.glass.live

import androidx.compose.animation.core.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

enum class LensShape(internal val width: Float, internal val height: Float,
                     internal val corner: Float) {
    Orb(136f, 136f, 68f),
    Pill(222f, 94f, 47f),
    Tile(134f, 134f, 31f)
}

internal fun boundedPosition(p: Offset, dx: Float, dy: Float): Offset {
    val x = dx.coerceAtLeast(0f)
    val y = dy.coerceAtLeast(0f)
    return Offset(if (x == 0f) 0f else p.x.coerceIn(-x,x), if (y == 0f) 0f else p.y.coerceIn(-y,y))
}

internal fun strain(p: Offset, span: Float): Float =
    if (span <= 0f) 1f else 1f + .095f * ((abs(p.x) - abs(p.y)) / span).coerceIn(-1f,1f)

// Follow the finger 1:1 through the middle. In the last quarter, map the
// remaining distance through a reciprocal curve with a continuous derivative.
// Invert that curve only for outward steps, so a reversal responds immediately.
internal fun dragAxis(position: Float, delta: Float, limit: Float): Float {
    if (limit <= 0f) return 0f
    val p = position.coerceIn(-limit, limit)
    val next = p + delta
    val start = limit * .75f
    if (abs(next) <= start || (p * delta < 0f && next * p >= 0f)) return next
    val band = limit - start
    val distance = if (abs(p) > start && p * delta >= 0f) {
        val left = limit - abs(p)
        if (left <= 0f) return p
        (abs(p) - start) * band / left + abs(delta)
    } else abs(next) - start
    return sign(next) * (limit - band * band / (distance + band))
}

// Attenuate outward momentum near an edge. A release towards the centre
// retains its velocity, with an overall speed cap expressed in dp/s.
internal fun launchVelocity(speed: Offset, from: Offset, limit: Offset, density: Float): Offset {
    fun axis(v: Float, p: Float, travel: Float): Float {
        if (travel <= 0f || !v.isFinite()) return 0f
        val room = (travel - sign(v) * p).coerceAtLeast(0f)
        return sign(v) * minOf(abs(v), room * 10f)
    }
    val v = Offset(axis(speed.x, from.x, limit.x), axis(speed.y, from.y, limit.y))
    val cap = 420f * density
    return if (v.getDistanceSquared() > cap * cap) v * (cap / v.getDistance()) else v
}

internal data class LensEnvelope(val w: Float, val h: Float, val corner: Float, val lift: Float)
private val GeometryVector = TwoWayConverter<LensEnvelope, AnimationVector4D>(
    { AnimationVector4D(it.w, it.h, it.corner, it.lift) },
    { LensEnvelope(it.v1, it.v2, it.v3, it.v4) }
)

internal const val faceDamping = .73f
internal const val faceStiffness = 530f
internal const val edgeDamping = .77f
internal const val edgeStiffness = 205f
private val faceThreshold = LensEnvelope(.13f, .13f, .13f, .0015f)
private val shoulderThreshold = LensEnvelope(.28f, .28f, .22f, .003f)
// Only the optical body scales. The host constraints continue to own
// drag bounds, and both end radii always fit the available short axis.
internal fun lensTarget(
    shape: LensShape, widthScale: Float, heightScale: Float,
    held: Boolean, stretch: Float, gain: Float, bending: Float
): LensEnvelope {
    val lift = if (held) 1f + .048f * gain else 1f
    val strain = 1f + (stretch - 1f) * gain * bending
    val width = shape.width * widthScale * lift * strain
    val height = shape.height * heightScale * lift / strain
    val radius = shape.corner * minOf(widthScale,heightScale) * lift
    return LensEnvelope(width,height,minOf(width*.5f,height*.5f,radius),lift)
}

/**
 * Blend the fast center with a slower shoulder. The difference between the two
 * envelopes stores the transient strain, even if the direction changes halfway.
 * Squaring the gap keeps its derivative continuous through zero. When both
 * springs settle, the original shape and magnification return exactly.
 */
internal fun morphLens(face: LensEnvelope, edge: LensEnvelope, gain: Float = 1f, bending: Float = 1f): LensEnvelope {
    if (face == edge) return face
    val x = (face.w - edge.w) / 40f
    val y = (face.h - edge.h) / 30f
    val curve = (face.corner - edge.corner) / 16f
    val energy = x*x + y*y + curve*curve
    val bloom = gain * energy / (.7f + energy)
    val w = face.w * (1f + .056f * bloom)
    val h = (face.h + .28f * bending * (edge.h - face.h)) * (1f + .068f * bloom)
    val corner = (face.corner + .62f * bending * (edge.corner - face.corner)) * (1f + .10f * bloom)
    return LensEnvelope(w, h, minOf(corner, .5f*w, .5f*h), face.lift + .060f*bloom)
}

private class LensMotion(private val scope: CoroutineScope, val reduced: Boolean) {
    var position by mutableStateOf(Offset.Zero)
        private set
    var held by mutableStateOf(false)
        private set
    var stretch by mutableFloatStateOf(1f)
        private set
    private var flight: Job? = null

    fun grab(limit: Offset) {
        // Catch a moving lens at pointer down, before waiting for touch slop.
        flight?.cancel()
        position = boundedPosition(position, limit.x, limit.y)
        held = true
        stretch = 1f
    }

    fun engage(direction: Offset) {
        // Pick deformation once. Continuous drag updates placement only.
        if (!reduced) stretch = 1f + .34f * (strain(direction, direction.getDistance()) - 1f)
    }

    fun move(delta: Offset, limit: Offset) {
        val p = position
        position = if (reduced) boundedPosition(p + delta, limit.x, limit.y)
        else Offset(dragAxis(p.x, delta.x, limit.x), dragAxis(p.y, delta.y, limit.y))
    }

    fun release(speed: Offset, limit: Offset, density: Float, rate: Float) {
        if (!held) return
        held = false
        stretch = 1f
        val from = boundedPosition(position, limit.x, limit.y)
        if (reduced || from.getDistanceSquared() < .25f) {
            position = Offset.Zero
            return
        }
        val velocity = launchVelocity(speed, from, limit, density)
        flight = scope.launch {
            val springMotion = Animatable(from, Offset.VectorConverter)
            springMotion.animateTo(Offset.Zero, spring(.735f, 365f * rate * rate, Offset(.25f, .25f)),
                initialVelocity = velocity) { position = value }
            position = Offset.Zero
        }
    }

    fun dispose() {
        held = false
        flight?.cancel()
    }
}

/**
 * Place inside a bounded region of LiveGlassScene.controls. Drag moves the
 * sample location. The caller owns the selected shape and click action.
 */
@Composable
fun MorphingGlassLens(
    shape: LensShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    strength: Float = 1f,
    content: @Composable BoxScope.() -> Unit = {}
) {
    LensBody(shape, onClick, null, modifier, dark, strength, content)
}

/** A contextual variant. Long presses do not cycle the lens or commit a drag. */
@Composable
fun MorphingGlassLens(
    shape: LensShape,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    strength: Float = 1f,
    content: @Composable BoxScope.() -> Unit = {}
) {
    LensBody(shape, onClick, onLongClick, modifier, dark, strength, content)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LensBody(
    shape: LensShape, onClick: () -> Unit, onLongClick: (() -> Unit)?,
    modifier: Modifier, dark: Boolean, strength: Float, content: @Composable BoxScope.() -> Unit
) {
    require(strength in 0f..1f)
    val reduced = GlassLighting.current.reduced
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        require(constraints.hasBoundedWidth && constraints.hasBoundedHeight)
        val density = LocalDensity.current.density
        val spanX = constraints.maxWidth.toFloat()
        val spanY = constraints.maxHeight.toFloat()
        val scale = minOf(1f, spanX / (246f * density), spanY / (156f * density))
        val scope = rememberCoroutineScope()
        val motion = remember(reduced, spanX, spanY, density) { LensMotion(scope, reduced) }
        DisposableEffect(motion) { onDispose { motion.dispose() } }

        val style = LocalGlassControls.current
        val rate by rememberUpdatedState(style.speed)
        val bending = if (style.shared) LocalGlassBending.current else 1f
        val goal = lensTarget(shape, style.widthScale, style.heightScale,
            !reduced && motion.held, motion.stretch, style.gain, bending)
        // Keep both springs mounted through shape changes to preserve velocity.
        // Pure dragging only changes placement and needs no geometry update.
        val body = if (reduced) goal else {
            val faceSpring = remember(rate,motion.held) {
                if (motion.held) spring(.8f, 950f * rate * rate, faceThreshold)
                else spring(faceDamping, faceStiffness * rate * rate, faceThreshold)
            }
            val shoulderSpring = remember(rate,motion.held) {
                if (motion.held) spring(.82f, 540f * rate * rate, shoulderThreshold)
                else spring(edgeDamping, edgeStiffness * rate * rate, shoulderThreshold)
            }
            val face = animateValueAsState(goal, GeometryVector, faceSpring,
                visibilityThreshold = faceThreshold, label = "Lens face")
            val edge = animateValueAsState(goal, GeometryVector, shoulderSpring,
                visibilityThreshold = shoulderThreshold, label = "Lens shoulder")
            morphLens(face.value, edge.value, style.gain, bending)
        }
        val w = (body.w * scale).coerceIn(0f, maxWidth.value)
        val h = (body.h * scale).coerceIn(0f, maxHeight.value)
        val corner = (body.corner * scale).coerceIn(0f, minOf(w,h) / 2f)
        val dx = ((spanX - w*density) * .5f - 3f*density).coerceAtLeast(0f)
        val dy = ((spanY - h*density) * .5f - 3f*density).coerceAtLeast(0f)
        val limit by rememberUpdatedState(Offset(dx, dy))
        val gain = if (reduced || LocalSolid.current) 0f else LocalPrism.current
        // A tap moves the shoulder even when the lens center is still.
        // Sample that displacement with the same velocity filter as a drag.
        val prism = rememberPrismMotion(motion, gain, rate) {
            val bounds = limit
            val center = boundedPosition(motion.position, bounds.x, bounds.y) / density
            if (style.shared) center + Offset(.5f * w, .5f * h - .35f * corner)
            else center
        }
        val controller = Modifier.absoluteOffset {
            val displayed = boundedPosition(motion.position, dx, dy)
            IntOffset(displayed.x.roundToInt(), displayed.y.roundToInt())
        }.size(w.dp, h.dp).pointerInput(motion) {
            val tracker = VelocityTracker()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                tracker.resetTracking()
                motion.grab(limit)
                tracker.addPosition(down.uptimeMillis, motion.position)
                var accumulated = Offset.Zero
                var dragging = false
                var lastMotion = down.uptimeMillis
                var speed = Offset.Zero
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.isConsumed) break
                        if (!change.pressed) {
                            if (dragging) {
                                change.consume()
                                if (change.uptimeMillis - lastMotion < 70L) {
                                    val v = tracker.calculateVelocity()
                                    speed = Offset(v.x, v.y)
                                }
                            }
                            break
                        }
                        var step = change.positionChange()
                        if (step == Offset.Zero) continue
                        if (!dragging) {
                            accumulated += step
                            val distance = accumulated.getDistance()
                            if (distance <= viewConfiguration.touchSlop) continue
                            dragging = true
                            motion.engage(accumulated)
                            step = accumulated * (1f - viewConfiguration.touchSlop / distance)
                        }
                        change.consume()
                        motion.move(step, limit)
                        lastMotion = change.uptimeMillis
                        tracker.addPosition(lastMotion, motion.position)
                    }
                } finally {
                    motion.release(speed, limit, density, rate)
                }
            }
        }.then(if (onLongClick == null) Modifier.clickable(role = Role.Button, onClick = onClick)
            else Modifier.combinedClickable(role = Role.Button, onLongClickLabel = "Glass options",
                onLongClick = onLongClick, onClick = onClick))
        GlassPlate(controller, dark, corner.dp, strength,
            .12f + .15f * strength + (body.lift - 1f) * .7f, content, if (gain > 0f) prism else null)
    }
}
