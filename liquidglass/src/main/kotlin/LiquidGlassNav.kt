package studio.mubilabs.glass.live

import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collect
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.exp

/**
 * A floating glass tab strip. Only the curved ends bend foreground ink.
 * The interactive row keeps its original layout, focus order and tap targets.
 * Reserve 16 dp above and below the strip for maximum size and stretch.
 * Set drawTrack to false when the host supplies the surrounding material.
 */
@Composable
fun LiquidGlassNav(
    labels: List<String>, selected: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, dark: Boolean = false,
    reducedMotion: Boolean = false, drawTrack: Boolean = true,
    icon: @Composable (Int, Color) -> Unit
) {
    val reduced = reducedMotion || GlassLighting.current.reduced
    // Only the track clips to its rounded outline. Keep both the moving lens
    // and the fixed hit targets outside that clip, with no extra backdrop pass.
    val waist = remember(reduced,drawTrack) { if (drawTrack) mutableStateOf(NavWaist.Flat) else null }
    Box(modifier) {
        if (drawTrack) GlassPlate(Modifier.matchParentSize(), dark, 1000.dp,
            .78f, 0f, {}, navigationTrack = true, trackWaist = waist)
        SelectorStrip(labels, selected, onSelect, Modifier, dark, reduced, icon, trackWaist = waist)
    }
}

internal fun Modifier.navFocus(dark: Boolean): Modifier =
    border(2.dp, if (dark) Color.White else Color(0xFF262626), CircleShape)

/** Round the cell width once. Rounding two moving endpoints independently
 * would add or lose one pixel while crossing a fractional cell boundary.
 */
internal class NavGeometry(private val trackWidth: Int, val height: Int, val count: Int) {
    private val cell = trackWidth.toFloat() / count
    val width = cell.roundToInt().coerceIn(0, trackWidth)

    fun restingWidth(scale: Float): Int =
        (width * scale.coerceIn(.8f, 1.2f)).roundToInt().coerceIn(0,trackWidth)

    fun bubbleWidth(amount: Float, stretch: Float = DefaultStretch, scale: Float = 1f): Int {
        val base = restingWidth(scale)
        val extra = .50f * stretch.coerceIn(0f,1f) * base * amount.coerceIn(0f, 1f)
        return (base + extra.roundToInt()).coerceAtMost(trackWidth)
    }

    // A symmetric integral inset keeps the optical axis fixed to the row.
    // Reserve room above and below the rail at the largest font scale.
    fun verticalInset(scale: Float, risePx: Int, capsuleWidth: Int, clearancePx: Int): Int {
        val rest = (.5f * height * (scale.coerceIn(.8f,1.2f) - 1f)).roundToInt()
        val lift = risePx.coerceIn(-height/2, minOf(height/3, capsuleWidth/4))
        return (rest + lift).coerceIn(-height/3,clearancePx.coerceAtLeast(0))
    }

    fun x(position: Float, rtl: Boolean, capsuleWidth: Int = width, wake: Float = 0f,
          restWidth: Int = width): Int {
        val logical = position.coerceIn(0f, count - 1f)
        val travel = trackWidth - capsuleWidth
        // Keep the optical centre under the finger. Even at peak velocity the
        // extra width is divided 58:42 between trailing and leading shoulders.
        // Clamping after the offset keeps both end stops inside the track.
        val drag = .08f * (capsuleWidth - restWidth).coerceAtLeast(0) * wake.coerceIn(-1f, 1f)
        val start = ((logical + .5f) * cell - capsuleWidth * .5f - drag).roundToInt().coerceIn(0, travel)
        return if (rtl) travel - start else start
    }
}

/** A held drag retains a small lift, while a tap's travel can expand the
 * glass without a touch impulse.
 */
internal fun navBubbleTarget(motion: Float, dragging: Boolean, scale: Float): Float {
    if (scale <= 0f || !scale.isFinite() || !motion.isFinite()) return 0f
    val grip = if (dragging) .14f else 0f
    return grip + (1f - grip) * abs(motion).coerceAtMost(1f)
}

internal fun navBubbleSpring() = SelectorTail(0f, FloatSpringSpec(.77f, 2850f, .0015f))

/** A lagging mass tracks the actual finger/spring position in logical tab
 * units. The signed gap passes through zero on a reversal, keeping both edges
 * continuous. The bounded response protects long jumps across several tabs.
 */
internal class NavWake(initial: Float) {
    private val tail = SelectorTail(initial, FloatSpringSpec(.72f, 1050f, .0015f))
    private val envelope = navBubbleSpring()
    var wake by mutableFloatStateOf(0f)
        private set
    var speed by mutableFloatStateOf(0f)
        private set

    fun settled(front: Float, lift: Float) = front == tail.position && lift == envelope.position

    fun advance(front: Float, lift: Float, elapsed: Long, scale: Float): Boolean {
        val following = tail.advance(front, elapsed, scale)
        val spreading = envelope.advance(lift, elapsed, scale)
        val lag = front - tail.position
        val flow = lag / sqrt(lag*lag + .205f*.205f)
        // A short time-based response rounds the handover between the
        // two ends on a reversal. Drop residual drift when both springs sleep.
        val blend = if (scale > 0f && (following || spreading))
            1f - exp(-elapsed.coerceAtLeast(0L) / (8_000_000f * scale)) else 1f
        wake = if (blend == 1f) flow else wake + (flow - wake) * blend
        // Refilling the shoulders takes a little longer than catching the
        // leading edge. A reversal keeps volume while the wake crosses over.
        val body = envelope.position.coerceIn(0f, 1f)
        speed = body + (1f - body) * wake*wake
        return following || spreading
    }
}

@Composable
private fun rememberBubble(thumb: Thumb, motion: State<Offset>, reduced: Boolean): NavWake {
    val bubble = remember(thumb, reduced, motion) { NavWake(thumb.front) }
    val view = LocalView.current
    val rate by rememberUpdatedState(LocalNavSpeed.current)
    if (!reduced) LaunchedEffect(bubble, view) {
        val clock = coroutineContext[MotionDurationScale]
        fun scale() = navTimeScale(clock?.scaleFactor ?: 1f, rate)
        fun target() = navBubbleTarget(motion.value.x, thumb.dragging, scale())
        // A stationary press, quiet strip or settled spring needs no clock.
        snapshotFlow { Offset(thumb.front, target()) }.collect { initial ->
            if (bubble.settled(initial.x,initial.y)) return@collect
            var previous = -1L
            do {
                val now = withFrameNanos { it }
                val dt = view.motionStepNs(previous, now)
                previous = now
                val moving = bubble.advance(thumb.front, target(), dt, scale())
            } while (moving)
        }
    }
    return bubble
}

/** A strike lasts for a short interval in animation time, independent of
 * the number of pointer events and the display frequency. Retarget the same
 * spring when the user taps again, preserving displacement and velocity.
 */
internal class NavImpact {
    private val response = SelectorTail(0f, FloatSpringSpec(.66f, 1320f, .0015f))
    private var remaining = 0.0
    val value get() = response.position

    fun advance(strike: Boolean, held: Boolean, elapsedNs: Long, scale: Float): Boolean {
        if (scale <= 0f || !scale.isFinite()) {
            remaining = 0.0
            return response.advance(0f, 0L, 0f)
        }
        if (strike) remaining = 72_000_000.0 * scale
        val dt = elapsedNs.coerceAtLeast(0L)
        val rise = remaining.toLong().coerceAtMost(dt)
        remaining -= rise
        if (rise > 0L) response.advance(1f, rise, scale)
        val moving = response.advance(if (remaining >= 1.0) 1f else if (held) .72f else 0f,
            dt - rise, scale)
        return moving || remaining >= 1.0
    }
}

/** Combine a tap, drag and release into a single bounded, reversible envelope.
 * A held contact is .72; velocity fills only the remaining room to 1. */
private fun navLoad(speed: Float, impact: Float): Float {
    val travel = speed.coerceIn(0f, 1f)
    return travel + (1f - travel) * impact.coerceIn(0f, 1f)
}

/** The first 5 dp cover the resting inset. The rest stays proportional to
 * the full rail height. A held contact clears a 66 dp rail by ~3.6 dp per side. */
internal fun navBulge(speed: Float, impact: Float, railHeightDp: Float = 66f): Float {
    val t = navLoad(speed, impact)
    val peak = NavRailPadding.value + .07f * railHeightDp
    return peak * t * (1.85f - .85f * t)
}

internal fun navSpan(speed: Float, impact: Float): Float {
    val t = navLoad(speed, impact)
    return t * (1.52f - .52f * t)
}

@Composable
private fun rememberImpact(thumb: Thumb, selected: Int, reduced: Boolean): FloatState {
    val pressure = remember(thumb, reduced) { mutableFloatStateOf(0f) }
    val tab by rememberUpdatedState(selected)
    val view = LocalView.current
    val rate by rememberUpdatedState(LocalNavSpeed.current)
    if (!reduced) LaunchedEffect(thumb, view) {
        val clock = coroutineContext[MotionDurationScale]
        val pulse = NavImpact()
        var lastTab = tab
        var serial = thumb.navRepeat
        fun held() = thumb.navContact >= 0 || thumb.dragging
        fun scale() = navTimeScale(clock?.scaleFactor ?: 1f, rate)
        // Stay asleep on a stationary hold. Release, cancellation and a new
        // tap can wake the same spring without introducing concurrent jobs.
        snapshotFlow { Triple(tab, thumb.navRepeat, held() && scale() > 0f) }.collect {
            if (lastTab == tab && serial == thumb.navRepeat &&
                !held() && pulse.value == 0f) return@collect
            var previous = -1L
            do {
                val now = withFrameNanos { it }
                val dt = view.motionStepNs(previous, now)
                previous = now
                val strike = lastTab != tab || serial != thumb.navRepeat
                lastTab = tab
                serial = thumb.navRepeat
                val active = pulse.advance(strike, held(), dt, scale())
                pressure.floatValue = pulse.value
            } while (active)
        }
    }
    return pressure
}

// Preserve the footprint and bend the silhouette itself. The leading lobe
// stays round while the trailing lobe narrows and the neck draws inward.
// The tangents on both sides of the neck are horizontal, including reversal.
internal fun navPinch(velocity: Float, width: Float, height: Float): Float {
    if (width <= height || height <= 0f) return 0f
    // Ease the bend at both extremes. The shape and its derivative match
    // through a reversal and at full travel, even with a large resting width.
    val flow = abs(velocity).coerceIn(0f, 1f)
    val space = ((width / height - 1f) * 1.15f).coerceIn(0f, 1f)
    // Leave most of the neck in the backing rail. The lens itself stays
    // broadly convex in flight, with a slight directional bend on reversal.
    return .22f * flow * flow * (3f - 2f * flow) * space
}

private fun Modifier.liquidContour(bubble: NavWake, rtl: Boolean, dark: Boolean, bending: Float) = drawWithCache {
    val contour = Path()
    val rim = Brush.verticalGradient(0f to Color.White.copy(.95f),
        .40f to Color.White.copy(if(dark) .30f else .13f),
        .85f to Color.Black.copy(.19f), 1f to Color.White.copy(.58f))
    val line = Stroke(1.18.dp.toPx())
    val contact = Stroke(1.95.dp.toPx())
    val spread = Stroke(3.25.dp.toPx())
    val lower = Offset(0f, .75.dp.toPx())
    val shade = if (dark) .21f else .092f
    val w = size.width
    val h = size.height
    val r = h*.5f
    val k = .55228475f
    onDrawWithContent {
        val dir = bubble.wake * if (rtl) -1f else 1f
        val t = navPinch(dir,w,h) * bending
        val corner = CornerRadius(minOf(w, h) * .5f)
        if (t < .001f) {
            // Two fine outer strokes give the clear face a boundary on white.
            drawRoundRect(Color.Black, lower, size, corner, alpha = shade*.36f, style = spread)
            drawRoundRect(Color.Black, lower, size, corner, alpha = shade, style = contact)
            drawContent()
            return@onDrawWithContent
        }
        val a = r * (1f - .105f*t*if(dir>0f) 1f else 0f)
        val b = r * (1f - .105f*t*if(dir<0f) 1f else 0f)
        val waist = a + (w-b-a)*(.50f-.095f*dir)
        val narrow = r*.165f*t
        val dx = (waist-a) / 3f
        val dy = (w-b-waist) / 3f
        contour.reset()
        contour.moveTo(0f,r)
        contour.cubicTo(0f,r-k*a, a-k*a,r-a, a,r-a)
        contour.cubicTo(a+dx,r-a,waist-dx,narrow,waist,narrow)
        contour.cubicTo(waist+dy,narrow,w-b-dy,r-b,w-b,r-b)
        contour.cubicTo(w-b+k*b,r-b,w,r-k*b,w,r)
        contour.cubicTo(w,r+k*b,w-b+k*b,r+b,w-b,r+b)
        contour.cubicTo(w-b-dy,r+b,waist+dy,h-narrow,waist,h-narrow)
        contour.cubicTo(waist-dx,h-narrow,a+dx,r+a,a,r+a)
        contour.cubicTo(a-k*a,r+a,0f,r+k*a,0f,r)
        contour.close()
        translate(top = lower.y) {
            drawPath(contour, Color.Black, alpha=shade*.36f, style=spread)
            drawPath(contour, Color.Black, alpha=shade, style=contact)
        }
        clipPath(contour) { this@onDrawWithContent.drawContent() }
        drawPath(contour,rim,style=line,alpha=t)
    }
}

@Composable
internal fun NavIndicator(
    thumb: Thumb, selected: Int, count: Int, rtl: Boolean, reduced: Boolean,
    motion: State<Offset>, prism: Float, dark: Boolean, field: NavField, modifier: Modifier,
    trackWaist: MutableState<NavWaist>?
) {
    val solid = LocalSolid.current
    val style = LocalGlassControls.current
    val bending = if (solid || reduced) 0f else LocalGlassBending.current
    val stretch = if (reduced) 0f else LocalNavStretch.current
    val riseScale = navLiftScale(stretch)
    val shapeScale = riseScale.coerceAtMost(1f)
    val bubble = rememberBubble(thumb, motion, reduced)
    val impact = rememberImpact(thumb, selected, reduced)
    val glint = remember(motion, prism) {
        if (prism > 0f) derivedStateOf { motion.value * prism } else null
    }
    // Keep the face free of overlays. Both lips and the surrounding rim
    // remain inside the moving bevel, never across the sampled center.
    val rim = remember(dark) {
        Brush.verticalGradient(
            0f to Color.White.copy(if (dark) .67f else .98f),
            .42f to Color.White.copy(if (dark) .31f else .61f),
            .81f to Color.Black.copy(if (dark) .20f else .10f),
            1f to Color.White.copy(.81f)
        )
    }
    Layout(content = {
        val cap = Modifier.fillMaxSize()
        GlassPlate(if (solid) cap else cap.liquidContour(bubble, rtl, dark, bending * shapeScale), dark, 1000.dp, .75f, 0f, {
            if (!solid) Box(Modifier.matchParentSize().drawWithCache {
                val corner = CornerRadius(size.minDimension * .5f)
                val stroke = Stroke(1.7.dp.toPx())
                val highlight = Stroke(1.75.dp.toPx())
                val inset = 1.7.dp.toPx()
                val diameter = (size.minDimension - 2f * inset).coerceAtLeast(0f)
                val arc = Size(diameter, diameter)
                val sheen = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    .21f to Color.White.copy(.70f),
                    .77f to Color.White.copy(.73f),
                    1f to Color.Transparent
                )
                val chisel = Brush.horizontalGradient(
                    0f to Color.Transparent, .27f to Color.Black.copy(.047f),
                    .73f to Color.Black.copy(.047f), 1f to Color.Transparent
                )
                val span = minOf(.61f*size.width, maxOf(size.width-size.height + .14f*size.width, .32f*size.width))
                val lip = Size(span,3.2.dp.toPx())
                val shine = Size(span,1.05.dp.toPx())
                val start = (size.width - span)*.5f
                val lipCorner = CornerRadius(lip.height)
                val top = 1.4.dp.toPx()
                onDrawBehind {
                    drawRoundRect(rim, cornerRadius = corner, style = stroke)
                    // Opposing specular arcs slide on the round shoulders only.
                    val lift = impact.floatValue.coerceIn(0f, 1f)
                    val travel = bubble.speed.coerceIn(0f, 1f)
                    val direction = bubble.wake * (if (rtl) -1f else 1f)
                    val surface = (.42f + .56f * maxOf(lift,travel)).coerceIn(0f,1f)
                    for (i in 0..1) {
                        val y = if (i==0) top else size.height-lip.height-top
                        drawRoundRect(chisel, Offset(start,y),lip,lipCorner,alpha=surface)
                        drawRoundRect(sheen, Offset(start,y+lip.height-shine.height),shine,lipCorner,alpha=surface)
                    }
                    val flash = (.82f * lift + .42f * travel).coerceAtMost(.9f)
                    if (flash > .001f) {
                        val leftLight = flash * (.78f - .22f * direction)
                        val rightLight = flash * (.78f + .22f * direction)
                        drawArc(Color.White, 188f + lift*16f + 11f*direction, 28f + 39f*leftLight, false,
                            Offset(inset, inset), arc, alpha = leftLight, style = highlight)
                        drawArc(Color.White, 8f + lift*16f - 11f*direction, 28f + 39f*rightLight, false,
                            Offset(size.width - inset - diameter, size.height - inset - diameter),
                            arc, alpha = rightLight, style = highlight)
                    }
                }
            })
        }, prism = glint, navigation = true, navMotion = motion, navContour = field.contour)
    }, modifier = modifier) { children, constraints ->
        val slot = NavGeometry(constraints.maxWidth, constraints.maxHeight, count)
        // Measure the actual optical region. A graphicsLayer scale would
        // distort the backdrop and stretch the corners with the glass.
        val speed = bubble.speed
        val pressure = impact.floatValue
        val restWidth = slot.restingWidth(style.widthScale)
        val width = slot.bubbleWidth(navSpan(speed, pressure), stretch, style.widthScale)
        // The face rises beyond both edges. The outer layout and every tab
        // keep their original size. Narrow tracks limit the rise proportionally.
        val railHeightDp = (slot.height + 2 * NavRailPadding.roundToPx()) / density
        val bulge = slot.verticalInset(style.heightScale,
            (navBulge(speed, pressure, railHeightDp) * riseScale).dp.roundToPx(), width, 16.dp.roundToPx())
        val capsule = children.single().measure(Constraints.fixed(width, slot.height + 2 * bulge))
        layout(constraints.maxWidth, slot.height) {
            val position = if (reduced && !thumb.dragging) selected.toFloat() else thumb.front
            val left = slot.x(position, rtl, width, bubble.wake, restWidth)
            field.place(left, -bulge, width, capsule.height,
                if (rtl) -bubble.wake else bubble.wake, maxOf(pressure,speed), !reduced && !solid, bending, shapeScale)
            if (trackWaist != null) {
                // Use the same rounded inset that separates the row from
                // the full-width track. The physical left already includes RTL.
                val pad = NavRailPadding.roundToPx()
                trackWaist.value = NavWaist.follow(
                    left + pad + width*.5f, width*.5f, slot.height+2f*pad, density,
                    maxOf(pressure,speed)*bending, stretch)
            }
            capsule.place(left, -bulge)
        }
    }
}

@Composable
internal fun NavGlyph(
    index: Int, text: String, icon: @Composable (Int, Color) -> Unit, dark: Boolean, active: Boolean
) {
    val ink = when {
        active -> glassAccent(dark)
        dark -> Color(0xFFFAFAFA)
        else -> Color(0xFF101010)
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(24.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
            icon(index, ink)
        }
        Spacer(Modifier.height(2.dp))
        // One text pass keeps counters and small stems clear at every density.
        BasicText(text, style = TextStyle(color = ink, fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold, lineHeight = 15.sp),
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
