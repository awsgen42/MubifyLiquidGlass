package studio.mubilabs.glass.live

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

private val thumbInset = 22.dp
private val thumbRadius = 18.dp
// These small controls have their own rail behind the lens. Filtering the
// projected line here leaves the focus indicator and surrounding row sharp.
internal fun DrawScope.softRail(ink: Color, a: Offset, b: Offset,
    width: Float, alpha: Float, diffusion: Float) {
    // Fade the two outer strokes in from zero to avoid an opacity jump as
    // the user drags the blur slider away from the clear stop.
    val feather = diffusion / (diffusion + width * .20f)
    if (feather > 0f) {
        drawLine(ink, a, b, width + 2f*diffusion, StrokeCap.Round, alpha = alpha*.18f*feather)
        drawLine(ink, a, b, width + diffusion, StrokeCap.Round, alpha = alpha*.38f*feather)
    }
    drawLine(ink, a, b, width, StrokeCap.Round, alpha = alpha * (1f - .56f*feather))
}

// Cached gradient strips follow the two ends of the actual outline, even
// when the waist of a switch bends. No color is added to the center.
internal class ThumbCaustics(unit: Float, halfHeight: Float) {
    private val u = unit
    private val band = Stroke(1.55f * unit)
    private val light = Stroke(.57f * unit)
    private val color = PrismGlints(halfHeight / 23f)

    fun paint(scope: DrawScope, path: Path, w: Float, h: Float, signal: Float) = with(scope) {
        if (abs(signal) <= .001f) return@with
        val alpha = abs(signal).coerceAtMost(1f)
        // Place the gradient origin at the center of the control. The
        // color ends before either flat part of the pill.
        path.translate(Offset(0f,-h*.5f))
        translate(top = h*.5f) {
            for (side in -1..1 step 2) {
                val brush = if (side * signal > 0f) color.leading else color.trailing
                val x = if (side < 0) -u else w*.5f
                clipRect(x,-h*.5f-u,x+w*.5f+u,h*.5f+u) {
                    drawPath(path, brush, alpha*.84f, band)
                    drawPath(path, color.shine, alpha*.65f, light)
                }
            }
        }
        path.translate(Offset(0f,h*.5f))
    }
}

// Scale only the visual capsule. Keep the rail and hit coordinates unchanged
// even while this slider is editing its own width or height.
internal fun sliderFace(press: Float, travel: Float, widthScale: Float, heightScale: Float,
                        gain: Float, room: Float): Size {
    val shoulder = 1.55f*press.coerceIn(0f,1f) + 1.9f*abs(travel).coerceIn(0f,1f)
    val w = (18f + gain*(sliderHalfWidth(press, travel)-18f + shoulder))*widthScale
    val h = (12f + gain*(sliderHalfHeight(press, travel)-12f + 1.5f*press.coerceIn(0f,1f)))*heightScale
    return Size(minOf(w, room.coerceAtLeast(5f)), h.coerceAtMost(18f))
}

internal fun localDiffusion(blurDp: Float, clarity: Float, unit: Float): Float =
    (blurDp * .22f + (1f - clarity)*1.25f) * unit

/** Press lifts the lens. Travel pulls the sides out slightly while thinning it.
 * Contain the extremes so a fling never clips the face at the ends of the rail.
 */
internal fun sliderHalfWidth(press: Float, travel: Float): Float =
    thumbRadius.value + 2.1f * press.coerceIn(0f, 1f) + 1.65f * abs(travel).coerceIn(0f, 1f)

internal fun sliderHalfHeight(press: Float, travel: Float): Float =
    12f + 1.8f * press.coerceIn(0f, 1f) - .65f * abs(travel).coerceIn(0f, 1f)


/** Keep painting and hit testing on exactly the same physical track. */
internal class SliderTrack(width: Float, inset: Float, rtl: Boolean) {
    private val edge = minOf(inset, width * .25f)
    val start = if (rtl) width - edge else edge
    val end = width - start
    // Grab the visible thumb even when a drag catches an unfinished tap.
    fun grab(px: Float, visible: Float, radius: Float): Float {
        val grip = px - x(visible)
        return if (abs(grip) <= radius) grip else 0f
    }

    fun x(value: Float) = start + (end - start) * value.coerceIn(0f, 1f)
    fun fraction(px: Float): Float {
        if (start == end || !px.isFinite()) return 0f
        return ((px - start) / (end - start)).coerceIn(0f, 1f)
    }
}

/**
 * Continuous controlled slider in 0..1. Supply a label via modifier semantics.
 * The translucent lens redraws its own magnified track and needs no scene host.
 */
@Composable
fun LiquidGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    dark: Boolean = false,
    reducedMotion: Boolean = false,
    onValueChangeFinished: (() -> Unit)? = null,
) {
    val reduce = reducedMotion || GlassLighting.current.reduced
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val style = LocalGlassControls.current
    val solid = LocalSolid.current
    val optical = !solid
    val rate = style.speed
    val bend = if (optical) LocalGlassBending.current else 1f
    val refraction = if (optical) LocalRefraction.current else 1f
    val prism = if (optical && enabled && !reduce) LocalPrism.current * refraction else 0f
    val clarity = if (optical) LocalClarity.current else 1f
    val tint = if (optical && style.shared) GlassLighting.current.tint else .56f
    val grabScale by rememberUpdatedState(style.widthScale)
    val current by rememberUpdatedState(if (value.isFinite()) value.coerceIn(0f, 1f) else 0f)
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onValueChangeFinished)
    var down by remember(enabled, rtl) { mutableStateOf(false) }
    var focused by remember(enabled) { mutableStateOf(false) }
    var taps by remember(enabled,rtl) { mutableIntStateOf(0) }

    // A touch seek, key press or reset animates only the displayed position.
    // During drag, paint the actual controlled value, including the release
    // frame. Never write spring samples back into the host setting.
    var lastDrag by remember(enabled, rtl) { mutableFloatStateOf(Float.NaN) }
    val direct by rememberUpdatedState(reduce || !enabled || current == lastDrag)
    val seek = animateFloatAsState(current, if (direct) snap() else spring(.86f, 680f*rate*rate, .0006f),
        visibilityThreshold = .0006f, label = "Slider seek")
    fun painted() = if (direct) current else seek.value.coerceIn(0f, 1f)

    var widthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current.density
    val motionTrack = remember(widthPx, density, rtl) {
        SliderTrack(widthPx / density, thumbInset.value, rtl)
    }
    val morph = rememberSliderMorph(motionTrack,enabled && !reduce,rate,down,taps) { painted() }

    fun commit(next: Float): Boolean {
        if (!enabled || !next.isFinite()) return false
        val target = next.coerceIn(0f, 1f)
        if (target == current) return false
        lastDrag = Float.NaN
        taps++
        change(target)
        finish?.invoke()
        return true
    }

    val interaction = if (!enabled) Modifier else Modifier
        .pointerInput(rtl) {
            awaitEachGesture {
                val first = awaitFirstDown()
                val track = SliderTrack(size.width.toFloat(), thumbInset.toPx(), rtl)
                val offset = track.grab(first.position.x, painted(), thumbRadius.toPx() * grabScale)
                fun dragTo(x: Float) {
                    val next = track.fraction(x - offset)
                    lastDrag = next
                    change(next)
                }
                down = true
                try {
                    // Leave vertical slop unconsumed for the enclosing scrolling list.
                    val start = awaitTouchSlopOrCancellation(first.id) { c, over ->
                        if (abs(over.x) > abs(over.y)) c.consume()
                    }
                    if (start == null) {
                        val up = currentEvent.changes.firstOrNull { it.id == first.id && it.changedToUp() }
                        if (up != null) {
                            up.consume()
                            taps++
                            lastDrag = Float.NaN
                            change(track.fraction(up.position.x))
                            finish?.invoke()
                        }
                    } else {
                        dragTo(start.position.x)
                        val released = horizontalDrag(start.id) { c ->
                            c.consume()
                            dragTo(c.position.x)
                        }
                        if (released) finish?.invoke()
                    }
                } finally {
                    down = false
                }
            }
        }
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val step = if (rtl) -.05f else .05f
            val next = when (event.key) {
                Key.DirectionLeft -> current - step
                Key.DirectionRight -> current + step
                Key.DirectionUp -> current + .05f
                Key.DirectionDown -> current - .05f
                Key.MoveHome -> 0f
                Key.MoveEnd -> 1f
                else -> return@onPreviewKeyEvent false
            }
            commit(next)
            true
        }
        .onFocusChanged { focused = it.isFocused }
        .focusable()

    // Changing the accent, optics, stretch or playback speed should not
    // recreate the paths and gradient shaders for every visible slider.
    val lens = remember(density,dark,enabled,solid,style.heightScale,style.bubbleBlur,clarity) {
        SliderGlass(density,dark,enabled,solid,style.heightScale,style.bubbleBlur,clarity)
    }
    // Box honors the minimum height even under a loose vertical constraint.
    // Keep the drawing bounds and actual pointer input at least 48 dp tall.
    Box(modifier.fillMaxWidth().heightIn(min = 48.dp).onSizeChanged { widthPx = it.width }.semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(current, 0f..1f)
        if (enabled) setProgress { commit(it) } else disabled()
    }.then(interaction).drawWithCache {
        val track = SliderTrack(size.width, thumbInset.toPx(), rtl)
        onDrawBehind { lens.paint(this,track,painted(),morph,focused,style,bend,refraction,prism,tint) }
    })
}
