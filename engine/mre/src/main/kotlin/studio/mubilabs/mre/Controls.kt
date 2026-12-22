package studio.mubilabs.mre

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

// Predict at most a fraction of one slot. A flick can tip a near-boundary
// release, but cannot jump past a tab that the finger never crossed.
private fun landing(position: Float, velocity: Float, last: Float): Float {
    val lead = if (abs(velocity) < 1.5f) 0f else (velocity * .055f).coerceIn(-.36f, .36f)
    return (position + lead).coerceIn(0f, last).roundToInt().toFloat()
}

/** A vertical scroll cancels the tentative hold before the gesture is claimed. */
@Composable
internal fun Modifier.track(scene: Scene, kind: Int, current: Float, enabled: Boolean, steps: Int = 0, onStop: ((Float) -> Unit)? = null, change: (Float) -> Unit): Modifier {
    if (!enabled) return this
    val value by rememberUpdatedState(current)
    val update by rememberUpdatedState(change)
    val stop by rememberUpdatedState(onStop)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return pointerInput(scene, rtl, steps) {
        val nav = kind == NAV
        val slots = scene.tabCount.toFloat()
        val last = slots - 1f
        val tracker = if (nav) VelocityTracker() else null
        val padding = (if (nav) 5.dp else 36.dp).toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = nav)
            tracker?.resetTracking()
            tracker?.addPosition(down.uptimeMillis, down.position)
            var lastMotion = down.uptimeMillis
            val travel = (size.width - 2f * padding).coerceAtLeast(1f)
            val initial = value
            var emitted = initial
            fun relative(x: Float) = ((if (rtl) size.width - x else x) - padding) / travel
            val start = relative(down.position.x)
            val pressed = if (nav) (start * slots - .5f).coerceIn(0f, last).roundToInt().toFloat() else initial
            // Keep the grab offset even on the outer halves of the end tabs.
            // The native spring resists excess travel beyond either end.
            val bias = when {
                nav -> pressed - (start * slots - .5f)
                abs(start - initial) * travel <= 27.dp.toPx() -> initial - start.coerceIn(0f, 1f)
                else -> 0f
            }
            fun position(x: Float) = if (nav) (relative(x) * slots - .5f + bias).coerceIn(-1f, slots)
                else snapSlider(relative(x) + bias, steps)
            scene.input(pressed, HOLD)
            var dragging = false
            var committed = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val p = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (p.isConsumed || event.changes.count { it.pressed } > 1) break
                    if (nav && value != initial) break
                    if (p.position.x != p.previousPosition.x) lastMotion = p.uptimeMillis
                    tracker?.addPosition(p.uptimeMillis, p.position)
                    val delta = p.position - down.position
                    if (!dragging) {
                        if (abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) > abs(delta.x)) break
                        if (abs(delta.x) > viewConfiguration.touchSlop) dragging = true
                    }
                    if (!p.pressed) {
                        val velocity = if (tracker != null && dragging && p.uptimeMillis - lastMotion < 64L) {
                            val speed = tracker.calculateVelocity().x * slots / travel
                            if (speed.isFinite()) (if (rtl) -speed else speed).coerceIn(-12f, 12f) else 0f
                        } else 0f
                        val end = when {
                            nav && dragging -> landing(position(p.position.x), velocity, last)
                            nav -> pressed
                            dragging -> position(p.position.x)
                            else -> snapSlider(relative(p.position.x), steps)
                        }
                        p.consume()
                        scene.input(end, if (dragging) RELEASE else TAP, velocity)
                        if (nav || emitted != end) update(end)
                        stop?.invoke(end)
                        committed = true
                        break
                    }
                    if (dragging) {
                        p.consume()
                        val target = position(p.position.x)
                        scene.input(target, HOLD)
                        if (!nav && target != emitted) {
                            emitted = target
                            update(target)
                        }
                    } else if (nav) {
                        // An ancestor may have claimed this move in the main pass.
                        val finalPass = awaitPointerEvent(PointerEventPass.Final)
                        if (finalPass.changes.any { it.isConsumed }) break
                    }
                }
            } finally {
                if (!committed) {
                    scene.input(if (nav) value else initial, CANCEL)
                    if (!nav && emitted != initial) update(initial)
                }
            }
        }
    }
}

/** Two to five stable touch targets. The glass previews a drag until release. */
@Composable
fun MreNavigation(
    labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, dark: Boolean = false, reducedMotion: Boolean = false,
    preferVulkan: Boolean = true, onRenderer: (MreRenderer) -> Unit = {}, enabled: Boolean = true,
    onFrame: ((MreRenderer) -> Unit)? = null,
    icon: @Composable (index: Int, ink: Color) -> Unit
) {
    require(labels.size in 2..5) { "MreNavigation requires 2 to 5 tabs" }
    require(selectedIndex in labels.indices) { "selectedIndex is outside the tab list" }
    val scene = rememberScene(NAV, selectedIndex.toFloat(), reducedMotion, onFrame, tabCount = labels.size)
    fun select(index: Int) {
        if (!enabled) return
        scene.input(index.toFloat(), TAP)
        onSelect(index)
    }
    Box(modifier.fillMaxWidth().height(106.dp), contentAlignment = Alignment.Center) {
        GlassSurface(scene,NAV,dark,preferVulkan,onRenderer,Modifier.matchParentSize())
        Row(Modifier.fillMaxWidth().height(68.dp).selectableGroup()
            .semantics { collectionInfo = CollectionInfo(1, labels.size) }
            .track(scene, NAV, selectedIndex.toFloat(), enabled) { onSelect(it.roundToInt()) }
            .padding(horizontal = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            labels.forEachIndexed { index, label ->
                val active = selectedIndex == index
                val ink = when {
                    active && dark -> Color(0xFF75BAFF)
                    active -> Color(0xFF0069EF)
                    dark -> Color(0xFFF9FBFF)
                    else -> Color(0xFF0B1019)
                }
                Column(Modifier.weight(1f).fillMaxHeight()
                    .semantics(mergeDescendants = true) {
                        selected = active
                        role = Role.Tab
                        collectionItemInfo = CollectionItemInfo(0, 1, index, 1)
                        if (enabled) onClick { select(index); true } else disabled()
                    }
                    .onKeyEvent { e ->
                        if (e.type == KeyEventType.KeyUp && (e.key == Key.Enter || e.key == Key.Spacebar || e.key == Key.DirectionCenter)) {
                            select(index)
                            true
                        } else false
                    }.focusable(enabled),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(25.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                        icon(index, ink)
                    }
                    Spacer(Modifier.height(3.dp))
                    BasicText(label, style = TextStyle(color = ink, fontSize = 12.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
fun MreSlider(
    value: Float, onValueChange: (Float) -> Unit, label: String,
    modifier: Modifier = Modifier, dark: Boolean = false, reducedMotion: Boolean = false,
    preferVulkan: Boolean = true, onRenderer: (MreRenderer) -> Unit = {}, enabled: Boolean = true,
    onFrame: ((MreRenderer) -> Unit)? = null
) {
    MreSlider(value, onValueChange, label, 0, modifier, dark, reducedMotion, preferVulkan,
        onRenderer, enabled, onFrame)
}

private fun snapSlider(value: Float, steps: Int): Float {
    val clamped = value.coerceIn(0f, 1f)
    if (steps == 0) return clamped
    val intervals = steps + 1
    return (clamped * intervals).roundToInt().toFloat() / intervals
}

/** [steps] counts interior stops. Zero keeps continuous input. The endpoints are always 0 and 1. */
@Composable
fun MreSlider(
    value: Float, onValueChange: (Float) -> Unit, label: String, steps: Int,
    modifier: Modifier = Modifier, dark: Boolean = false, reducedMotion: Boolean = false,
    preferVulkan: Boolean = true, onRenderer: (MreRenderer) -> Unit = {}, enabled: Boolean = true,
    onFrame: ((MreRenderer) -> Unit)? = null
) {
    require(value in 0f..1f && steps in 0..10000)
    val current = snapSlider(value, steps)
    val scene = rememberScene(SLIDER, current, reducedMotion, onFrame)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // Keep the owner's value authoritative after a declined tap or drag.
    var requested by remember(scene) { mutableStateOf<Float?>(null) }
    if (requested != null) SideEffect {
        if (!scene.held && requested != current) scene.input(current, CANCEL)
        requested = null
    }
    fun change(next: Float): Boolean {
        if (!enabled || !next.isFinite()) return false
        val v = snapSlider(next, steps)
        if (v == current) return false
        scene.input(v, TAP)
        requested = v
        onValueChange(v)
        return true
    }
    Box(modifier.fillMaxWidth().height(72.dp).alpha(if (enabled) 1f else .52f)
        .track(scene, SLIDER, current, enabled, steps, { requested = it }, onValueChange)
        .semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo(current, 0f..1f, steps)
            if (enabled) setProgress { change(it) } else disabled()
        }.onKeyEvent {
            val step = if (steps == 0) .05f else 1f / (steps + 1)
            val dx = if (rtl) -step else step
            if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                Key.DirectionLeft -> change(current - dx)
                Key.DirectionRight -> change(current + dx)
                Key.DirectionUp -> change(current + step)
                Key.DirectionDown -> change(current - step)
                Key.MoveHome -> change(0f)
                Key.MoveEnd -> change(1f)
                else -> false
            }
        }.focusable(enabled)) {
        GlassSurface(scene,SLIDER,dark,preferVulkan,onRenderer,Modifier.matchParentSize())
    }
}
