package studio.mubilabs.glass.live

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collect
import kotlin.math.roundToInt

// Null preserves the normal button policy outside the top row. An explicit
// zero inside it gives the title and its adjacent buttons a clear center.
internal val LocalHeaderBlur = compositionLocalOf<Float?> { null }

/** Scope the title, gallery and theme controls to one independent radius.
 * Applies to the scene behind the header. Labels and icons stay sharp.
 */
@Composable
fun GlassHeaderBlur(radius: Dp, content: @Composable () -> Unit) {
    require(radius.value in 0f..MaxNavBlurDp)
    CompositionLocalProvider(LocalHeaderBlur provides radius.value, content = content)
}

// Neutral reading veil for positive radii. Smoothly disappear as the user
// returns to zero. Never add color to the clear center or change the radius.
internal fun headerVeil(radius: Float, tint: Float, clarity: Float, dark: Boolean): Float {
    if (radius <= 0f || !radius.isFinite()) return 0f
    val x = (radius / 4f).coerceIn(0f,1f)
    val fade = x*x*(3f-2f*x)
    val clarityGain = 1f - .44f*clarity.coerceIn(0f,1f)
    return fade * tint.coerceIn(0f,1f) * clarityGain * (if (dark) .76f else .68f)
}

// The demo has an 8 dp gap before the next button. Constrain the material,
// including the pressure impulse, so it never covers the neighboring control.
internal fun headerExpansion(style: GlassControlStyle, press: Float, rebound: Float,
                             bending: Float): Offset {
    val strain = style.gain * (.65f+.35f*bending)
    val x = (style.widthScale-1f)*20f + strain*(.92f*press + 1.08f*rebound)
    val y = (style.heightScale-1f)*22f + strain*(2.45f*rebound - 1.55f*press)
    return Offset(x.coerceIn(-5f,6f),y.coerceIn(-7f,8f))
}

@Composable
internal fun HeaderPlate(
    modifier: Modifier, dark: Boolean, radius: Dp, content: @Composable BoxScope.() -> Unit
) {
    val style = LocalGlassControls.current
    val rate by rememberUpdatedState(style.speed)
    val still = GlassLighting.current.reduced || LocalSolid.current
    val bending = LocalGlassBending.current
    val prism = LocalPrism.current * LocalRefraction.current
    val pulse = remember(still) { ButtonBubble() }
    var contact by remember(pulse) { mutableStateOf(false) }
    var taps by remember(pulse) { mutableIntStateOf(0) }
    var direction by remember(pulse) { mutableFloatStateOf(0f) }
    val view = LocalView.current
    if (!still) LaunchedEffect(pulse,view) {
        val clock = coroutineContext[MotionDurationScale]
        var seen = 0
        snapshotFlow { contact to taps }.collect {
            if (!contact && seen == taps && pulse.wave == 1f &&
                pulse.squeeze == 0f && pulse.swell == 0f) return@collect
            var last = -1L
            do {
                val now = withFrameNanos { it }
                if (seen != taps) {
                    seen = taps
                    pulse.fire()
                }
                val moving = pulse.advance(contact,view.motionStepNs(last,now),
                    navTimeScale(clock?.scaleFactor ?: 1f,rate))
                last = now
            } while (moving)
        }
    }
    // Observe the initial pass without stealing child clicks or vertical drags.
    val observe = if (still) Modifier else Modifier.pointerInput(pulse) {
        awaitEachGesture {
            val down = awaitFirstDown(false,PointerEventPass.Initial)
            direction = if (down.position.x < size.width*.5f) -1f else 1f
            contact = true
            try {
                if (waitForUpOrCancellation(PointerEventPass.Initial) != null) taps++
            } finally { contact = false }
        }
    }
    val glint = remember(pulse,prism,still) {
        if (still || prism==0f) null else derivedStateOf {
            togglePrism(pulse.wave,pulse.squeeze,direction)*prism
        }
    }
    Box(modifier.then(observe)) {
        val face = Modifier.matchParentSize().layout { child, bounds ->
            val w = bounds.maxWidth
            val h = bounds.maxHeight
            val extra = headerExpansion(style,pulse.squeeze,pulse.swell,bending)
            val dx = (extra.x*density).roundToInt().coerceAtLeast(-w/2)
            val dy = (extra.y*density).roundToInt().coerceAtLeast(-h/2)
            val shift = (direction * bending * pulse.squeeze * density).roundToInt()
            val glass = child.measure(Constraints.fixed(w+dx*2,h+dy*2))
            layout(w,h) { glass.place(shift-dx,-dy) }
        }
        GlassPlate(face,dark,radius,1f,0f,{},prism=glint,header=true)
        content()
    }
}
