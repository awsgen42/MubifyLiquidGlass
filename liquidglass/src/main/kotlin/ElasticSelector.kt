package studio.mubilabs.glass.live

import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** Cell centers are integers. Preserve grab offsets even at the ends of the strip. */
private fun logicalCell(x: Float, width: Int, count: Int, rtl: Boolean): Float {
    val fraction = x / width
    return (if (rtl) 1f - fraction else fraction) * count - .5f
}

internal fun selectorPosition(x: Float, width: Int, count: Int, rtl: Boolean): Float {
    require(count > 0)
    if (width <= 0) return 0f
    return logicalCell(x, width, count, rtl).coerceIn(0f, count - 1f)
}

/** A drag that interrupts a spring grabs the current visual position. When
 * starting outside the pill, blend the gap away over the first half cell. */
internal fun selectorDrag(x: Float, down: Float, grabbed: Float, width: Int, count: Int, rtl: Boolean): Float {
    if (width <= 0) return grabbed
    val origin = logicalCell(down, width, count, rtl)
    val here = logicalCell(x, width, count, rtl)
    val grip = grabbed - origin
    val retain = if (abs(grip) <= .5f) 1f else (1f - 2f * abs(here - origin)).coerceIn(0f, 1f)
    return (here + grip * retain).coerceIn(0f, count - 1f)
}

/** One screen pixel of travel moves the capsule one pixel. Preserve the
 * original grab point, including when interrupting a spring between cells.
 */
internal fun navDragPosition(x: Float, down: Float, grabbed: Float, width: Int,
                             count: Int, rtl: Boolean): Float {
    if (width <= 0 || count <= 1) return 0f
    val delta = (x - down) * count / width
    return (grabbed + if (rtl) -delta else delta).coerceIn(0f, count - 1f)
}

@JvmInline
internal value class PillEdges(private val bits: Long) {
    val left get() = Float.fromBits((bits shr 32).toInt())
    val right get() = Float.fromBits(bits.toInt())
}

/** Physical cell units with capped deformation even on a multi-tab jump. */
internal fun pillEdges(front: Float, back: Float, count: Int, rtl: Boolean): PillEdges {
    val a = front.coerceIn(0f, count - 1f)
    val lag = (back.coerceIn(0f, count - 1f) - a).coerceIn(-.32f, .32f)
    val start = a + minOf(0f, lag)
    val end = a + 1f + maxOf(0f, lag)
    val l = if (rtl) count - end else start
    val r = if (rtl) count - start else end
    return PillEdges((l.toRawBits().toLong() shl 32) or (r.toRawBits().toLong() and 0xffffffffL))
}

internal class Thumb(initial: Int) {
    val anchor = initial.toFloat()
    var front by mutableFloatStateOf(initial.toFloat())
    var back by mutableFloatStateOf(initial.toFloat())
    var pressing by mutableStateOf(false)
    var navContact by mutableIntStateOf(-1)
    var navRepeat by mutableIntStateOf(0)
    var dragging by mutableStateOf(false)
    var release by mutableIntStateOf(0)
    var speed = 0f
}

private val leadSpring = spring<Float>(.82f, 700f, .0015f)
private val glassSpring = spring<Float>(.91f, 610f, .0015f)
private val navSpring = spring<Float>(.89f, 720f, .0015f)

/** Carry the part of the finger velocity directed toward the selected cell.
 * Keep nearest-cell selection predictable and avoid changing a short swipe
 * into an extra tab. Return zero at either end stop or on cancellation.
 */
internal fun navReleaseSpeed(
    velocityPx: Float, width: Int, count: Int, rtl: Boolean, position: Float, target: Int
): Float {
    if (width <= 0 || count <= 1 || !velocityPx.isFinite()) return 0f
    val velocity = velocityPx / width * count * (if (rtl) -1f else 1f)
    val delta = target - position
    if (velocity * delta <= 0f) return 0f
    val limit = minOf(6.5f, 16f * abs(delta))
    return velocity.coerceIn(-limit, limit)
}

/** One continuously retargetable spring. Compose integrates in milliseconds,
 * so keep the fractional remainder across 90 Hz, 120 Hz and slow-motion frames. */
internal class SelectorTail(
    initial: Float,
    private val spring: FloatSpringSpec = FloatSpringSpec(.88f, 430f, .0015f)
) {
    private var speed = 0f
    private var remainder = 0.0
    var position = initial
        private set

    /** True requests another frame. Zero animator scale snaps immediately. */
    fun advance(target: Float, elapsedNs: Long, scale: Float): Boolean {
        if (scale > 0f) {
            val ms = remainder + elapsedNs.coerceAtLeast(0L) / (1_000_000.0 * scale)
            val dt = ms.toLong() * 1_000_000L
            remainder = ms - ms.toLong()
            if (dt > 0L) {
                val start = position
                position = spring.getValueFromNanos(dt, start, target, speed)
                speed = spring.getVelocityFromNanos(dt, start, target, speed)
            }
            if (abs(position - target) > .0015f || abs(speed) > .03f) return true
        }
        position = target
        speed = 0f
        remainder = 0.0
        return false
    }
}

/** Fixed local-space gradients. Motion shifts the canvas, never the shaders. */
internal class PrismGlints(density: Float) {
    val span = 17.5f * density
    val leading = Brush.verticalGradient(
        0f to Color(0x006C70FF), .13f to Color(0xFF8E7AFF),
        .31f to Color(0xFF36D5FF), .46f to Color(0xFF4BFFFF),
        .58f to Color(0xFF9BFFDE), .74f to Color(0xFF42FF87),
        1f to Color(0x001AFF9A), startY = -span, endY = span
    )
    val trailing = Brush.verticalGradient(
        0f to Color(0x00FFAE28), .22f to Color(0xFFFFD861),
        .41f to Color(0xFFFF7833), .56f to Color(0xFFFF4055),
        .73f to Color(0xFFFF55DE), 1f to Color(0x00BD6FFF),
        startY = -span, endY = span
    )
    val shine = Brush.verticalGradient(
        0f to Color(0x00FFFFFF), .48f to Color.White, 1f to Color(0x00FFFFFF),
        startY = -span * .6f, endY = span * .6f
    )
    // These strokes straddle the exterior clip, so only half their width is visible.
    val bloom = Stroke(15f * density)
    val halo = Stroke(8.5f * density)
    val line = Stroke(4.6f * density)
    val sparkle = Stroke(1.6f * density)
}

/** Call inside the pane's existing clip and below the foreground label. */
internal fun DrawScope.drawPrismGlints(
    cache: PrismGlints, motion: Offset, radiusPx: Float,
    left: Float = 0f, top: Float = 0f,
    right: Float = size.width, bottom: Float = size.height
) {
    if (motion == Offset.Zero || !motion.x.isFinite() || !motion.y.isFinite()) return
    val w = (right - left) * .5f
    val h = (bottom - top) * .5f
    if (minOf(w, h) <= 0f) return
    val corner = CornerRadius(radiusPx.coerceIn(0f, minOf(w, h)))
    translate(left + w, top + h) {
        if (abs(motion.x) > .001f) {
            prismAxis(cache, w, h, corner, motion.x, motion.y)
        }
        if (abs(motion.y) > .001f) rotate(90f, Offset.Zero) {
            prismAxis(cache, h, w, corner, motion.y, -motion.x)
        }
    }
}

private fun DrawScope.prismAxis(
    cache: PrismGlints, halfW: Float, halfH: Float, radius: CornerRadius,
    speed: Float, cross: Float
) {
    val level = abs(speed).coerceAtMost(1f)
    val power = level * (1.6f - .6f * level)
    // Leave space for the inward half of the widest halo, including when
    // the thumb compresses. No straight colored segments through the label.
    val room = (halfH - cache.span - cache.bloom.width * .5f).coerceAtLeast(0f)
    val sizePx = Size(2f * halfW, 2f * halfH)
    for (side in -1..1 step 2) {
        val lead = side * speed > 0f
        val band = if (lead) cache.leading else cache.trailing
        val shift = room * ((if (lead) 1f else -1f) *
            (.34f - .92f * level + .8f * cross)).coerceIn(-1f, 1f)
        val origin = Offset(-halfW, -halfH - shift)
        val x = minOf(0f, side * halfW)
        // Restrict each band to its own rounded end. The moving gradient is
        // transparent before it reaches the straight top and bottom edges.
        clipRect(x, -halfH, x + halfW, halfH) {
            translate(top = shift) {
                drawRoundRect(band, origin, sizePx, radius, .15f * power, cache.bloom)
                drawRoundRect(band, origin, sizePx, radius, .32f * power, cache.halo)
                drawRoundRect(band, origin, sizePx, radius, .99f * power, cache.line)
                drawRoundRect(cache.shine, origin, sizePx, radius, .84f * power, cache.sparkle)
            }
        }
    }
}

/**
 * A controlled, equal-width tab strip. Drag previews a continuous position.
 * Release commits once. Cancelling returns to the caller's selection.
 */
@Composable
fun ElasticSelector(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    reducedMotion: Boolean = false,
) {
    SelectorStrip(labels, selected, onSelect, modifier, dark, reducedMotion, null)
}

/** Text tabs with a fixed-size graphite capsule and a stationary label row. */
@Composable
fun NeutralSelector(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    reducedMotion: Boolean = false,
) {
    SelectorStrip(labels, selected, onSelect, modifier, dark,
        reducedMotion || GlassLighting.current.reduced, null, neutral = true)
}

@Composable
internal fun SelectorStrip(
    labels: List<String>, selected: Int, onSelect: (Int) -> Unit,
    modifier: Modifier, dark: Boolean, reducedMotion: Boolean,
    navIcon: (@Composable (Int, Color) -> Unit)?, neutral: Boolean = false,
    trackWaist: MutableState<NavWaist>? = null
) {
    require(selected in labels.indices)
    val isNav = navIcon != null
    val directDrag = isNav || neutral
    val style = LocalGlassControls.current
    val navRate by rememberUpdatedState(if (isNav) LocalNavSpeed.current else style.speed)
    val solid = LocalSolid.current
    val bending = if (solid || reducedMotion) 0f else LocalGlassBending.current
    val edgePower = if (solid) 0f else LocalRefraction.current
    val count = labels.size
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    val focus = remember(count) { List(count) { FocusRequester() } }
    var focused by remember(count) { mutableIntStateOf(-1) }
    val thumb = remember(count, rtl, isNav, neutral) { Thumb(selected) }
    val prism = if (reducedMotion || (neutral && !style.shared) || solid) 0f else LocalPrism.current
    val density = LocalDensity.current.density
    val width = remember(thumb) { mutableIntStateOf(0) }
    // The lower strip needs the full velocity envelope even if Prism is off.
    // Keep movement independent of the color strength.
    val motion = rememberPrismMotion(thumb, if ((isNav || style.shared) && !reducedMotion) 1f else prism, navRate) {
        // Measure the travel in physical dp. Subtract the selected index
        // so the first layout never appears as a sweep through the tabs.
        val step = width.intValue.toFloat() / (density * count)
        Offset((thumb.front - thumb.anchor) * step * (if (rtl) -1f else 1f), 0f)
    }
    val currentSelection by rememberUpdatedState(selected)
    val commit by rememberUpdatedState(onSelect)
    val pressure = if (directDrag) null else animateFloatAsState(if (thumb.pressing) 1f else 0f,
        if (reducedMotion) snap() else spring(.82f, (if (thumb.pressing) 1250f else 520f) * navRate * navRate),
        visibilityThreshold = .005f, label = "Contact")
    // The finger owns the logical position throughout a drag. Retargeted
    // springs inherit position and velocity. Only the glass changes shape.
    LaunchedEffect(thumb, selected, reducedMotion, thumb.dragging, thumb.release) {
        if (!thumb.dragging) {
            val end = selected.toFloat()
            if (reducedMotion) {
                thumb.front = end
                thumb.back = end
            } else if (thumb.front != end || thumb.speed != 0f) {
                val settle = if (isNav) navSpring else if (neutral) glassSpring else leadSpring
                suspend fun travel() {
                    animate(thumb.front, end, thumb.speed, settle) { value, velocity ->
                        if (!thumb.dragging) {
                            thumb.front = value
                            thumb.speed = velocity
                        }
                    }
                }
                if (isNav || style.shared) {
                    // Change time once for the position spring. Retargeting
                    // carries its velocity in the same simulation units.
                    val systemClock = coroutineContext[MotionDurationScale]
                    val clock = object : MotionDurationScale {
                        override val scaleFactor get() =
                            navTimeScale(systemClock?.scaleFactor ?: 1f, navRate)
                    }
                    withContext(clock) { travel() }
                } else travel()
            }
            thumb.speed = 0f
        }
    }
    if (!directDrag) LaunchedEffect(thumb, reducedMotion) {
        if (reducedMotion) return@LaunchedEffect
        val clockScale = coroutineContext[MotionDurationScale]
        val tail = SelectorTail(thumb.back)
        fun target() = if (thumb.dragging) thumb.front else currentSelection.toFloat()
        // Suspend while idle. During movement, sample the latest finger position
        // once per display frame, without cancelling jobs on every touch event.
        snapshotFlow { target() }.collect {
            if (tail.position == target()) return@collect
            var last = -1L
            do {
                val now = withFrameNanos { it }
                val dt = if (last < 0L) 0L else now - last
                last = now
                val moving = tail.advance(target(), dt, navTimeScale(clockScale?.scaleFactor ?: 1f,navRate))
                thumb.back = tail.position
            } while (moving)
        }
    }
    val gesture = Modifier.pointerInput(thumb) {
        val velocity = if (isNav) VelocityTracker() else null
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (isNav) thumb.navContact =
                selectorPosition(down.position.x, size.width, count, rtl).roundToInt()
            else if (!directDrag) thumb.pressing = true
            try {
                val first = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                    change.consume()
                } ?: return@awaitEachGesture
                velocity?.resetTracking()
                velocity?.addPosition(down.uptimeMillis, down.position)
                velocity?.addPosition(first.uptimeMillis, first.position)
                val grabbed = thumb.front.coerceIn(0f, count - 1f)
                thumb.dragging = true
                thumb.speed = 0f
                fun position(x: Float) =
                    if (directDrag) navDragPosition(x, down.position.x, grabbed, size.width, count, rtl)
                    else selectorDrag(x, down.position.x, grabbed, size.width, count, rtl)
                thumb.front = position(first.position.x)
                val released = horizontalDrag(first.id) { change ->
                    change.consume()
                    velocity?.addPosition(change.uptimeMillis, change.position)
                    thumb.front = position(change.position.x)
                }
                if (released) {
                    val index = thumb.front.roundToInt()
                    if (velocity != null) {
                        val up = currentEvent.changes.firstOrNull { !it.pressed }
                        if (up != null) velocity.addPosition(up.uptimeMillis, up.position)
                        thumb.speed = navReleaseSpeed(velocity.calculateVelocity().x, size.width,
                            count, rtl, thumb.front, index) / navRate
                    }
                    if (index != currentSelection) commit(index)
                }
            } finally {
                if (isNav) thumb.navContact = -1
                else if (!directDrag) thumb.pressing = false
                if (thumb.dragging) {
                    thumb.dragging = false
                    // Also settle cancelled or short drags completed within one frame.
                    thumb.release++
                }
            }
        }
    }

    Box(modifier.fillMaxWidth().padding(if (isNav) NavRailPadding else 7.dp)
        .onSizeChanged { width.intValue = it.width }.selectableGroup().then(gesture)) {
        val warp = if (isNav) remember(thumb, reducedMotion) { NavField() } else null
        if (warp != null) NavIndicator(thumb, selected, count, rtl, reducedMotion, motion,
            prism, dark, warp, Modifier.matchParentSize(), trackWaist)
        val ink = if (warp == null) Modifier else Modifier.bendTabInk(
            warp, motion, prism, dark, reducedMotion)
        Row(Modifier.fillMaxWidth().then(ink)) {
            labels.forEachIndexed { i, text ->
                val choose: () -> Unit = {
                    if (i != selected) onSelect(i)
                    // A second tap has no selection change for the spring to
                    // observe. Keep a serial so a down/up in one frame survives.
                    else if (isNav && !reducedMotion) thumb.navRepeat++
                }
                val tab = if (directDrag) Modifier.selectable(
                    selected = i == selected, role = Role.Tab,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null, onClick = choose
                ) else Modifier.selectable(i == selected, role = Role.Tab, onClick = choose)
                Box(Modifier.weight(1f).heightIn(min = if (isNav) 56.dp else 50.dp).clip(CircleShape)
                    .focusRequester(focus[i]).onFocusChanged {
                        if (it.isFocused) focused = i else if (focused == i) focused = -1
                    }.onPreviewKeyEvent { e ->
                        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        val step = if (rtl) -1 else 1
                        val next = when (e.key) {
                            Key.DirectionLeft -> i - step
                            Key.DirectionRight -> i + step
                            Key.MoveHome -> 0
                            Key.MoveEnd -> count - 1
                            else -> return@onPreviewKeyEvent false
                        }.coerceIn(labels.indices)
                        focus[next].requestFocus()
                        if (next != selected) onSelect(next)
                        true
                    }.then(tab)
                    .then(if (isNav && keyboard && focused == i) Modifier.navFocus(dark) else Modifier)
                    .padding(vertical = if (isNav) 3.dp else 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (navIcon == null) SelectorText(text, if (dark) Color.White
                        else if (neutral) Color(0xFF191919) else Color(0xFF0C192F))
                    else NavGlyph(i, text, navIcon, dark, i == selected)
                }
            }
        }
        // Clip the white ink to the moving pill. Only the lower row owns actions
        // and accessibility text, so a half-covered label stays legible mid-drag.
        if (!isNav) Row(Modifier.matchParentSize().clearAndSetSemantics {}.drawWithCache {
            val path = Path()
            val glints = if (prism > 0f) PrismGlints(density) else null
            val cell = size.width / count
            val slot = if (neutral) NavGeometry(size.width.roundToInt(), size.height.roundToInt(), count) else null
            val localGlass = style.shared && !solid
            val faceHeight = if (style.shared) (size.height * style.heightScale).coerceAtMost(size.height+10.dp.toPx()) else size.height
            val inset = (size.height - faceHeight) * .5f
            val radius = CornerRadius(faceHeight / 2f)
            val material = if (neutral) Brush.verticalGradient(
                0f to Color(0xFF606060), .44f to Color(0xFF484848), 1f to Color(0xFF393939)
            ) else Brush.verticalGradient(0f to Color(0xFF2369E7),
                .44f to Color(0xFF175EE0), 1f to Color(0xFF114FC6))
            val rim = Brush.verticalGradient(0f to Color(0x88FFFFFF),
                .45f to Color(0x15FFFFFF), 1f to if (neutral) Color(0x30000000) else Color(0x28022066))
            val stroke = Stroke((if (localGlass) .8f + .4f * edgePower else 1f).dp.toPx())
            val edgeStroke = Stroke((1f + .12f * style.bubbleBlur).dp.toPx())
            val thread = Path()
            val focusOuter = Stroke(3.dp.toPx())
            val depth = 1.6.dp.toPx()
            val shadow = (if (neutral) Color.Black else Color(0xFF082B7F))
                .copy(alpha = if (dark) .34f else .19f)
            onDrawWithContent {
                val front = if (reducedMotion && !thumb.dragging) selected.toFloat() else thumb.front
                val press = if (reducedMotion || pressure == null) 0f else pressure.value.coerceIn(0f, 1f)
                val flow = if (style.shared && !reducedMotion) motion.value.x else 0f
                val lift = (press + abs(flow) * .8f) * depth * style.gain
                val x1: Float
                val x2: Float
                if (slot != null) {
                    val resting = slot.restingWidth(style.widthScale)
                    val width = slot.bubbleWidth(abs(flow)*.56f,style.stretch,style.widthScale)
                    x1 = slot.x(front, rtl, width, (if (rtl) -flow else flow) * bending, resting).toFloat()
                    x2 = x1 + width
                } else {
                    val edges = pillEdges(front, if (reducedMotion) front else thumb.back, count, rtl)
                    val center = cell * (edges.left + edges.right) * .5f
                    val half = cell * .5f * (style.widthScale + (edges.right - edges.left - 1f)*style.gain)
                    x1 = center - half - lift
                    x2 = center + half + lift
                }
                path.reset()
                val top = inset - lift
                val bottom = size.height - inset + lift
                path.addRoundRect(RoundRect(x1, top, x2, bottom, radius))
                translate(top = depth + lift * .3f) { drawPath(path, shadow) }
                drawPath(path, material)
                drawPath(path, rim, style = stroke)
                if (!neutral && thumb.pressing) drawPath(path, Color(0x0BFFFFFF))
                clipPath(path) {
                    if (localGlass && abs(flow) > .001f) {
                        // Move a narrow reflection around the cap before drawing text.
                        thread.reset()
                        val bevel = (1f + 1.3f * edgePower).dp.toPx()
                        thread.addRoundRect(RoundRect(x1+bevel,top+bevel,x2-bevel,bottom-bevel,radius))
                        drawPath(thread, Color.White, alpha=abs(flow)*edgePower*.32f, style=edgeStroke)
                    }
                    if (glints != null) drawPrismGlints(glints,
                        if (style.shared) motion.value * prism else motion.value, radius.x,
                        x1, top, x2, bottom)
                    this@onDrawWithContent.drawContent()
                }
                if (keyboard && focused >= 0) {
                    val x = (if (rtl) count - 1 - focused else focused) * cell
                    val inset = 2.dp.toPx()
                    path.reset()
                    path.addRoundRect(RoundRect(x + inset, inset, x + cell - inset,
                        size.height - inset, radius))
                    drawPath(path, Color.White, style = focusOuter)
                    drawPath(path, if (neutral) Color(0xFF191919) else Color(0xFF0C192F), style = stroke)
                }
            }
        }) {
            labels.forEach { text ->
                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    SelectorText(text, Color.White)
                }
            }
        }
    }
}

@Composable
private fun SelectorText(text: String, color: Color) {
    BasicText(text, style = TextStyle(color = color, fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold, lineHeight = 20.sp),
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}
