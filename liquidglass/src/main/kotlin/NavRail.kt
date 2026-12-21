package studio.mubilabs.glass.live

import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

internal val NavRailPadding = 5.dp

/**
 * Physical coordinates in the fixed track. The top and bottom move toward
 * the midline by the same amount. Value and first two derivatives vanish
 * at the ends of the affected interval. Optics.kt uses the same polynomial.
 */
internal data class NavWaist(val center: Float, val span: Float, val inset: Float) {
    companion object {
        val Flat = NavWaist(0f, 1f, 0f)

        fun follow(cx: Float, halfWidth: Float, height: Float, density: Float,
                   lift: Float, stretch: Float): NavWaist {
            if (height <= 0f || halfWidth <= 0f || density <= 0f ||
                !cx.isFinite() || !lift.isFinite() || !stretch.isFinite()) return Flat
            val power = lift.coerceIn(0f,1f) * navLiftScale(stretch)
            // A shallow local indentation preserves the long, straight outer
            // edge. Stretch above the default also extends the shoulders.
            val boost = ((stretch - DefaultStretch)/(1f-DefaultStretch)).coerceIn(0f,1f)
            val cap = minOf((2.6f+1.5f*boost)*density, height*(.04f+.024f*boost))
            val depth = cap * (power*.84f).coerceIn(0f,1f)
            if (depth < .01f) return Flat
            val reach = minOf((.54f + .59f*boost)*height,(36f + 38f*boost)*density)
            return NavWaist(cx,halfWidth + reach,depth)
        }
    }

    fun pull(x: Float): Float {
        val distance = (x-center)/span
        val t = (1f-distance*distance).coerceAtLeast(0f)
        return inset*t*t*t
    }
}

/** Sample the two original semicircles by angle, then stretch each vertical
 * chord inward without moving either end stop. Only the track is clipped.
 * The foreground, gesture targets and moving lens keep their original space.
 */
private class RailOutline(val width: Float, val height: Float, unit: Float) {
    val path = Path()
    private val r = minOf(width,height)*.5f
    private val mid = height*.5f
    private val straight = width-2f*r
    private val segments = ceil(straight/(3f*unit)).toInt().coerceIn(1,220)
    private val arc = 24
    private val end = 2*arc+segments
    private val xs = FloatArray(end+1)
    private val ys = FloatArray(end+1)
    private val chord = FloatArray(end+1)
    private val resting = RoundRect(0f,0f,width,height,CornerRadius(r))
    private var last: NavWaist? = null
    init {
        for (i in 0..arc) {
            val theta = .5*PI*i/arc
            val x = r*(1f-cos(theta).toFloat())
            val y = mid-r+r*sin(theta).toFloat()
            xs[i]=x
            xs[end-i]=width-x
            ys[i]=y
            ys[end-i]=y
        }
        for (i in 1 until segments) {
            xs[arc+i]=r+straight*i/segments
            ys[arc+i]=mid
        }
    }

    fun update(waist: NavWaist) {
        if (last==waist) return
        last=waist
        path.reset()
        if (waist.inset==0f || mid<=0f) {
            path.addRoundRect(resting)
            return
        }
        path.moveTo(0f,mid)
        for (i in 0..end) {
            val y = ys[i]*(1f-waist.pull(xs[i])/mid)
            chord[i] = y
            path.lineTo(xs[i],mid-y)
        }
        for (i in end downTo 0) {
            path.lineTo(xs[i],mid+chord[i])
        }
        path.close()
    }
}

internal fun Modifier.navRail(waist: State<NavWaist>, dark: Boolean, solid: Boolean,
                              rim: Brush, lighting: Lighting?) = drawWithCache {
    val rail = RailOutline(size.width,size.height,density)
    val outline = Stroke(2.dp.toPx())
    val edge = Stroke(1.32.dp.toPx())
    val glint = Stroke(1.7.dp.toPx())
    var lastSpot: Offset? = null
    var lightBrush: Brush? = null
    val shade = if (dark) Color.White.copy(.18f) else Color.Black.copy(.12f)
    val flatLine = if (dark) Color(0xFF424245) else Color(0xFFDBDCE0)
    onDrawWithContent {
        rail.update(waist.value)
        clipPath(rail.path) {
            this@onDrawWithContent.drawContent()
            if (solid) drawPath(rail.path,flatLine,style=edge)
            else {
                drawPath(rail.path,shade,style=outline)
                drawPath(rail.path,rim,style=edge)
                if (lighting != null) {
                    // Animate the brush origin without rebuilding the rail cache/path.
                    val angle = lightVector(lighting.tilt?.offset ?: Offset.Zero)
                    val spot = Offset(size.width*.5f+angle.x*size.width*.48f,
                        size.height*.5f+angle.y*size.height*.48f)
                    // A draw-only gradient keeps tilt out of the cache builder.
                    if (lastSpot != spot) {
                        lastSpot = spot
                        lightBrush = Brush.radialGradient(
                            listOf(Color.White,Color.White.copy(.34f),Color.Transparent),
                            center=spot,radius=(size.minDimension*1.2f).coerceAtLeast(1f))
                    }
                    lightBrush?.let { drawPath(rail.path,it,alpha=.72f,style=glint) }
                }
            }
        }
    }
}
