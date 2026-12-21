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
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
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

/** A vertical scroll cancels the tentative hold before the gesture is claimed. */
@Composable
private fun Modifier.track(scene: Scene, kind: Int, current: Float, enabled: Boolean, change: (Float) -> Unit): Modifier {
    if (!enabled) return this
    val value by rememberUpdatedState(current)
    val update by rememberUpdatedState(change)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return pointerInput(scene, rtl) {
        val nav = kind == NAV
        val padding = (if (nav) 5.dp else 36.dp).toPx()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val travel = (size.width - 2f * padding).coerceAtLeast(1f)
            val initial = value
            fun relative(x: Float) = ((if (rtl) size.width - x else x) - padding) / travel
            fun at(x: Float): Float {
                val frac = relative(x).coerceIn(0f, 1f)
                return if (nav) (frac * 3f - .5f).coerceIn(0f, 2f) else frac
            }
            // Keep a grab off the center from making the control jump.
            val grabbed = if (nav) at(down.position.x).roundToInt() == initial.toInt()
                else abs(relative(down.position.x) - initial) * travel <= 27.dp.toPx()
            val bias = if (grabbed) initial - at(down.position.x) else 0f
            fun position(x: Float) = if (nav) (relative(x) * 3f - .5f + bias).coerceIn(0f, 2f)
                else (relative(x) + bias).coerceIn(0f, 1f)
            scene.input(initial, HOLD)
            var dragging = false
            var committed = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val p = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (p.isConsumed || event.changes.count { it.pressed } > 1) break
                    val delta = p.position - down.position
                    if (!dragging) {
                        if (abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) > abs(delta.x)) break
                        if (abs(delta.x) > viewConfiguration.touchSlop) dragging = true
                    }
                    if (!p.pressed) {
                        val target = if (dragging) position(p.position.x) else at(p.position.x)
                        val end = if (nav) target.roundToInt().toFloat() else target
                        p.consume()
                        scene.input(end, if (dragging) RELEASE else TAP)
                        update(end)
                        committed = true
                        break
                    }
                    if (dragging) {
                        p.consume()
                        val target = position(p.position.x)
                        scene.input(target, HOLD)
                        if (!nav) update(target)
                    }
                }
            } finally {
                if (!committed) {
                    scene.input(initial, CANCEL)
                    if (dragging && !nav) update(initial)
                }
            }
        }
    }
}

/** Three fixed touch targets stay still while native geometry drives the glass. */
@Composable
fun MreNavigation(
    labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, dark: Boolean = false, reducedMotion: Boolean = false,
    preferVulkan: Boolean = true, onRenderer: (MreRenderer) -> Unit = {}, enabled: Boolean = true,
    onFrame: ((MreRenderer) -> Unit)? = null,
    icon: @Composable (index: Int, ink: Color) -> Unit
) {
    require(labels.size == 3 && selectedIndex in labels.indices)
    val scene = rememberScene(NAV, selectedIndex.toFloat(), reducedMotion, onFrame)
    fun select(index: Int) {
        if (!enabled) return
        scene.input(index.toFloat(), TAP)
        onSelect(index)
    }
    Box(modifier.fillMaxWidth().height(106.dp), contentAlignment = Alignment.Center) {
        GlassSurface(scene,NAV,dark,preferVulkan,onRenderer,Modifier.matchParentSize())
        Row(Modifier.fillMaxWidth().height(68.dp).selectableGroup()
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
    require(value in 0f..1f)
    val scene = rememberScene(SLIDER, value, reducedMotion, onFrame)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun change(next: Float): Boolean {
        if (!enabled || !next.isFinite()) return false
        val v = next.coerceIn(0f, 1f)
        if (v == value) return false
        scene.input(v, TAP)
        onValueChange(v)
        return true
    }
    Box(modifier.fillMaxWidth().height(72.dp).track(scene, SLIDER, value, enabled, onValueChange)
        .semantics {
            contentDescription = label
            progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
            if (enabled) setProgress { change(it) } else disabled()
        }.onKeyEvent {
            val step = if (rtl) -.05f else .05f
            if (it.type != KeyEventType.KeyDown) false else when (it.key) {
                Key.DirectionLeft -> change(value - step)
                Key.DirectionRight -> change(value + step)
                else -> false
            }
        }.focusable(enabled)) {
        GlassSurface(scene,SLIDER,dark,preferVulkan,onRenderer,Modifier.matchParentSize())
    }
}
