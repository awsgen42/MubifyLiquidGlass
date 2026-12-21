package studio.mubilabs.glass.live

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** The contact and the returning shoulder travel in opposite directions.
 * Nothing accumulates on a long press, even with Prism at full intensity.
 */
internal fun togglePrism(wave: Float, squeeze: Float, direction: Float): Offset {
    val press = squeeze.coerceIn(0f, 1f)
    val t = wave.coerceIn(0f, 1f)
    val recoil = 4f*t*(1f-t)
    val touch = 4f*press*(1f-press)
    val shift = glassRamp(.16f,.62f,t)
    val x = direction.coerceIn(-1f,1f) * (.86f*recoil*(1f-2f*shift) + .4f*touch)
    return Offset(x.coerceIn(-1f,1f), .56f*recoil - .31f*touch)
}

// Move only the measured glass. Its glyph, focus semantics and touch box
// remain in place. The remainder always covers the gap to both neighbours.
internal fun toggleShift(available: Float, shortSide: Float, press: Float, rebound: Float, side: Float): Float {
    val edge = available.coerceAtLeast(0f)*.5f
    val impulse = side.coerceIn(-1f,1f) * (.62f*press - rebound)
    return (shortSide*.042f*impulse).coerceIn(-edge,edge)
}

/** Bright and dark reflections are strokes in the outer few dp. The screen
 * behind the toggle determines the color of the center in both themes.
 */
private class ToggleRim(val u: Float, val dark: Boolean) {
    private val pearl = Color.White
    private val hairline = Stroke(.73f*u)
    private val highlight = Stroke(1.14f*u,cap=StrokeCap.Round)
    private val reflection = Stroke(2.7f*u)
    private val ring = Stroke(.94f*u)
    private val focusedStroke = Stroke(1.4f*u)
    private val bevel = Brush.verticalGradient(
        0f to pearl.copy(.90f), .34f to pearl.copy(.09f),
        .58f to pearl.copy(.01f), .86f to pearl.copy(.14f), 1f to pearl.copy(.77f)
    )

    fun draw(scope: DrawScope, selected: Boolean, accent: Color, focused: Boolean,
             refraction: Float, travel: Float, press: Float, lift: Float) = with(scope) {
        val side = size.minDimension
        if (side < 10f*u) return@with
        val inset = u*(1.18f + refraction*(.33f + .42f*press))
        val pad = Offset(inset,inset)
        val bounds = Size(size.width - 2f*inset, size.height - 2f*inset)
        val curve = CornerRadius(bounds.minDimension*.5f)
        drawRoundRect(bevel,pad,bounds,curve,alpha=.42f+.29f*refraction,style=reflection)
        if (selected) {
            drawRoundRect(accent,pad,bounds,curve,alpha=.68f+.13f*press,style=ring)
        } else {
            drawRoundRect(if (dark) pearl else Color.Black,pad,bounds,curve,
                alpha=(if (dark) .22f else .105f)+.06f*press,style=hairline)
        }
        // Bend the inner reflection away from the outside rim. The opposite
        // shoulder catches the returning light on release.
        val depth = inset + u*(.53f+refraction*(.71f+.85f*abs(travel)))
        val diameter = side-2f*depth
        val arc = Size(diameter,diameter)
        val offset = refraction*travel*29f
        val end = Offset(size.width-diameter-depth,size.height-diameter-depth)
        val start = Offset(depth,depth)
        val sweep = 46f + 19f*lift + 7f*press
        if (!dark) drawArc(Color.Black,204f+offset,sweep,false,
            start+Offset(0f,.53f*u),arc,.084f,style=highlight)
        drawArc(pearl,204f+offset,sweep,false,start,arc,.73f+.25f*press,style=highlight)
        drawArc(pearl,24f+offset,sweep*.9f,false,end,arc,.65f+.29f*lift,style=hairline)
        if (focused) {
            val p = 3.6f*u
            drawRoundRect(if (dark) pearl else Color.Black,Offset(p,p),
                Size(size.width-2f*p,size.height-2f*p),curve,style=focusedStroke)
        }
    }
}

@Composable
internal fun ToggleLens(
    cap: Modifier, dark: Boolean, selected: Boolean, accent: Color, focused: Boolean,
    bubble: ButtonBubble, light: State<Offset>?, direction: Float, bend: Float, refraction: Float
) {
    val density = LocalDensity.current.density
    val rim = remember(density,dark) { ToggleRim(density,dark) }
    val style = LocalGlassControls.current
    // Activate the button shader for a standalone toggle placed directly in
    // a scene. Limit this override to the plate, away from the user's glyph.
    val local = remember(style) { if (style.shared) style else style.copy(shared=true) }
    CompositionLocalProvider(LocalGlassControls provides local) {
        GlassPlate(cap,dark,1000.dp,.97f,0f,{
            Box(Modifier.matchParentSize().drawBehind {
                val press = bubble.squeeze.coerceIn(0f,1f)
                val lift = bubble.swell.coerceIn(0f,1f)
                val sway = direction * bend * (press-.93f*lift)
                rim.draw(this,selected,accent,focused,refraction,sway,press,lift)
            })
        },prism=light,button=true)
    }
}
