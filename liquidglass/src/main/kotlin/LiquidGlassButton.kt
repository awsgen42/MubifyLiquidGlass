package studio.mubilabs.glass.live

import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collect

/** Labels receive the foreground color. Mount in LiveGlassScene.controls for live sampling. */
@Composable
fun LiquidGlassButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    dark: Boolean = false, reducedMotion: Boolean = false,
    content: @Composable (Color) -> Unit
) {
    ButtonSurface(onClick, modifier, enabled, dark, reducedMotion, null, false, content)
}

/** A square control with a circular optical boundary and a single accessible name. */
@Composable
fun LiquidGlassIconButton(
    description: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, dark: Boolean = false, reducedMotion: Boolean = false,
    icon: @Composable (Color) -> Unit
) {
    ButtonSurface(onClick, modifier.semantics { contentDescription = description },
        enabled, dark, reducedMotion, null, true, icon)
}

/** A latched button. Use compact for an icon-only control with a content description. */
@Composable
fun LiquidGlassToggleButton(
    checked: Boolean, onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier, enabled: Boolean = true, dark: Boolean = false,
    reducedMotion: Boolean = false, compact: Boolean = false,
    content: @Composable (Color) -> Unit
) {
    ButtonSurface({ onCheckedChange(!checked) }, modifier, enabled, dark,
        reducedMotion, checked, compact, content)
}

/** The contact and rebound retain velocity when a second tap interrupts the first. */
internal class ButtonBubble {
    private val contact = SelectorTail(0f, FloatSpringSpec(.77f, 2700f, .001f))
    private val lift = SelectorTail(0f, FloatSpringSpec(.63f, 1850f, .001f))
    private var age = 1f
    var squeeze by mutableFloatStateOf(0f)
        private set
    var swell by mutableFloatStateOf(0f)
        private set
    var wave by mutableFloatStateOf(1f)
        private set

    // An activation is independent of the pointer state. A complete tap can
    // arrive between two frames, or through a keyboard/accessibility action.
    fun fire() { age = 0f }

    fun advance(held: Boolean, nanos: Long, scale: Float): Boolean {
        val moving = scale.isFinite() && scale > 0f
        val dt = if (moving) nanos.coerceAtLeast(0L) / (1e9f * scale) else 1f
        val contactTarget = when {
            !moving -> 0f
            held || age < .038f -> 1f
            else -> 0f
        }
        val liftTarget = when {
            !moving -> 0f
            held -> .56f
            age >= .038f && age <= .132f -> 1f
            else -> 0f
        }
        val pressing = contact.advance(contactTarget, nanos, if (moving) scale else 0f)
        val releasing = lift.advance(liftTarget, nanos, if (moving) scale else 0f)
        squeeze = contact.position.coerceIn(0f, 1.04f)
        swell = lift.position.coerceIn(-.12f, 1.10f)
        age = (age + dt).coerceAtMost(1f)
        wave = (age / .32f).coerceAtMost(1f)
        return pressing || releasing || wave < 1f
    }
}

// The resting cap reserves an inset. The glass uses that space to bulge
// without touching a neighbouring control, even in a zero-gap row.
internal fun buttonScale(size: Size, squeeze: Float, swell: Float): Offset {
    if (size.minDimension <= 0f) return Offset(1f, 1f)
    val x = (.088f - .055f*squeeze - .082f*swell).coerceIn(0f, .11f)
    val y = (.088f + .108f*squeeze - .098f*swell).coerceIn(0f, .20f)
    return Offset(1f - x * size.minDimension/size.width, 1f - y * size.minDimension/size.height)
}

// Latched buttons exchange width for height as the cap rebounds. Reuse
// the existing contact spring. The glyph and the hit box stay stationary.
internal fun toggleScale(size: Size, squeeze: Float, swell: Float): Offset {
    val base = buttonScale(size, squeeze, swell)
    if (size.minDimension <= 0f) return base
    val rebound = swell.coerceIn(0f, 1f) * (1f - squeeze.coerceIn(0f, 1f))
    return Offset(base.x - .132f * rebound * size.minDimension / size.width,
        (base.y + .04f * rebound * size.minDimension / size.height).coerceAtMost(1f))
}

// Reserve room for rebound even on the largest setting. Normalize size
// adjustment to the short side so a long label retains its horizontal padding.
internal fun capDimensions(
    box: Size, ratio: Offset, widthScale: Float, heightScale: Float
): Offset {
    fun face(side: Float, scale: Float, ratio: Float): Float {
        val edge = box.minDimension
        val change = scale - 1f
        val rest = side - edge * .088f
        val adjusted = rest + edge * change * if (change < 0f) .65f else .33f
        val response = ratio * side - rest
        val available = if (response > 0f) (side - adjusted) / (.088f * edge)
            else 1f
        return (adjusted + response * available).coerceIn(side - .30f*edge,side)
    }
    if (box.minDimension <= 0f) return Offset.Zero
    return Offset(face(box.width,widthScale,ratio.x),face(box.height,heightScale,ratio.y))
}

// The first pulse tracks contact. A signed second pulse travels around
// the rim on rebound. There is no spectral wash on a stationary hold.
internal fun capPrism(wave: Float, squeeze: Float, direction: Float): Offset {
    val t = wave.coerceIn(0f,1f)
    val down = squeeze.coerceIn(0f,1f)
    val release = 4f * t * (1f - t)
    val contact = 4f * down * (1f - down)
    val progress = glassRamp(.12f, .48f,t)
    return Offset(direction * (.72f * release * (1f - 2f * progress) + .24f * contact),
        .48f * release - .26f * contact)
}

@Composable
private fun ButtonSurface(
    press: () -> Unit, modifier: Modifier, enabled: Boolean, dark: Boolean,
    reduce: Boolean, checked: Boolean?, compact: Boolean,
    content: @Composable (Color) -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val held = interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val still = reduce || GlassLighting.current.reduced
    val style = LocalGlassControls.current
    val rate by rememberUpdatedState(style.speed)
    val toggle = checked != null
    val bend = if (style.shared || toggle) LocalGlassBending.current else 1f
    val refraction = if (toggle) LocalRefraction.current else 1f
    val strain = style.gain * (.65f + .35f * bend)
    val bubble = remember(enabled, still) { ButtonBubble() }
    var direction by remember(bubble) { mutableFloatStateOf(1f) }
    var finger by remember(bubble) { mutableStateOf(false) }
    var taps by remember(bubble) { mutableIntStateOf(0) }
    val view = LocalView.current
    if (enabled && !still) LaunchedEffect(bubble, view) {
        val clock = coroutineContext[MotionDurationScale]
        var lastTap = 0
        snapshotFlow { taps to (finger || held.value) }.collect {
            if (!finger && !held.value && taps == lastTap &&
                bubble.wave == 1f && bubble.squeeze == 0f && bubble.swell == 0f) return@collect
            var last = -1L
            do {
                val now = withFrameNanos { it }
                if (lastTap != taps) {
                    lastTap = taps
                    bubble.fire()
                }
                val dt = view.motionStepNs(last, now)
                last = now
                val moving = bubble.advance(finger || held.value, dt, navTimeScale(clock?.scaleFactor ?: 1f, rate))
            } while (moving)
        }
    }
    // Observe the initial pass without consuming input. This avoids the
    // scrollable parent's delayed press indication without stealing a drag.
    val watch = if (still || !enabled) Modifier else Modifier.pointerInput(bubble) {
        awaitEachGesture {
            val down = awaitFirstDown(false, PointerEventPass.Initial)
            direction = if (down.position.x < size.width * .5f) -1f else 1f
            finger = true
            try { waitForUpOrCancellation(PointerEventPass.Initial) }
            finally { finger = false }
        }
    }
    val activate: () -> Unit = {
        if (enabled) {
            if (!still) taps++
            press()
        }
    }
    val action = if (checked == null) Modifier.clickable(
        interaction, null, enabled, role = Role.Button, onClick = activate)
    else Modifier.toggleable(checked, interaction, null, enabled = enabled, role = Role.Button) { activate() }

    val foreground = if (dark) Color(0xFFFDFDFE) else Color(0xFF16181D)
    val solid = LocalSolid.current
    val intensity = if ((style.shared || toggle) && !solid && !still && enabled)
        LocalPrism.current * refraction else 0f
    val light = remember(bubble, intensity, toggle) {
        if (intensity > 0f) derivedStateOf {
            val signal = if (toggle) togglePrism(bubble.wave,bubble.squeeze,direction)
                else capPrism(bubble.wave,bubble.squeeze,direction)
            signal * intensity
        } else null
    }
    val latched = checked == true
    val accent = glassAccent(dark)
    // Keep glyphs and hit bounds stationary. Measure only the glass at its
    // instantaneous dimensions so a press never scales the sampled scene.
    val sized = if (compact) modifier.size(48.dp) else modifier
    val target = sized.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        .graphicsLayer { alpha = if (enabled) 1f else .48f }.then(watch).then(action)
    Box(target, contentAlignment = Alignment.Center) {
        val cap = Modifier.matchParentSize().layout { measurable, constraints ->
            val w = constraints.maxWidth
            val h = constraints.maxHeight
            val area = Size(w.toFloat(), h.toFloat())
            val press = bubble.squeeze * strain
            val rebound = bubble.swell * strain
            val ratio = if (checked == null) buttonScale(area,press,rebound)
                else toggleScale(area,press,rebound)
            val face = capDimensions(area,ratio,style.widthScale,style.heightScale)
            val surface = measurable.measure(Constraints.fixed(
                face.x.roundToInt(),face.y.roundToInt()))
            val room = (w-surface.width).coerceAtLeast(0)
            val shift = if (toggle && !solid) toggleShift(room.toFloat(),area.minDimension,
                press,rebound,direction*bend) else 0f
            val left = if (toggle && !solid) (room*.5f + shift).roundToInt().coerceIn(0,room)
                else room / 2
            layout(w, h) { surface.place(left, (h - surface.height) / 2) }
        }
        if (toggle && !solid) {
            ToggleLens(cap,dark,latched,accent,focused && keyboard,bubble,light,direction,bend,refraction)
        } else GlassPlate(cap, dark, 1000.dp, .90f, 0f, {
            Box(Modifier.matchParentSize().drawWithCache {
                val radius = CornerRadius(size.minDimension / 2f)
                val one = 1.dp.toPx()
                val thread = Stroke(one * .7f)
                val ring = Stroke(1.25f * one)
                val pad = Offset(1.2f * one, 1.2f * one)
                val innerSize = Size((size.width-2*pad.x).coerceAtLeast(0f),
                    (size.height-2*pad.y).coerceAtLeast(0f))
                val focusPad = Offset(3*one,3*one)
                val focusSize = Size((size.width-6*one).coerceAtLeast(0f),
                    (size.height-6*one).coerceAtLeast(0f))
                val edge = if (dark) Color.White else Color(0xFF49515C)
                onDrawBehind {
                    val t = if (still) (if (held.value) 1f else 0f) else bubble.squeeze.coerceIn(0f,1f)
                    // No center paint, including on press. The accent stays on
                    // the perimeter, independent of the glyph and the backdrop.
                    if (latched) drawRoundRect(accent, pad, innerSize, radius, style = ring)
                    else if (!solid) drawRoundRect(edge, pad, innerSize, radius, style = thread,
                        alpha = (if (dark) .21f else .115f) + .10f*t)
                    val progress = bubble.wave
                    val pulse = if (still) 0f else 4f*progress*(1f-progress)
                    val angle = (if (checked == false) -1f else 1f) * 34f * pulse
                    val inset = one*(2.2f + .6f*t)
                    val d = (size.minDimension - 2*inset).coerceAtLeast(0f)
                    if (!solid) drawArc(Color.White, 207f+angle, 53f, false, Offset(inset,inset), Size(d,d),
                        style = ring, alpha = .68f + .30f*pulse)
                    if (!solid) drawArc(Color.White, 24f+angle, 44f, false,
                        Offset(size.width-d-inset, size.height-d-inset), Size(d,d),
                        style = thread, alpha = .52f + .44f*t)
                    if (focused && keyboard) {
                        drawRoundRect(foreground, focusPad, focusSize, radius, style = ring)
                    }
                }
            })
        }, prism = light, button = true)
        Box(Modifier.align(Alignment.Center)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .padding(horizontal = if (compact) 0.dp else 16.dp,
                vertical = if (compact) 0.dp else 8.dp), contentAlignment = Alignment.Center) {
            content(foreground)
        }
    }
}
