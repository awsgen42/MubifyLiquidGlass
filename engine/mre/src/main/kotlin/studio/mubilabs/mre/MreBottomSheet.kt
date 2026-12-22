package studio.mubilabs.mre

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Sheet anchors and release projection, independent of display density. */
class MreSheetMotion(availableDp: Float) {
    init { require(availableDp.isFinite() && availableDp > 0f) }

    enum class Stop { Dismissed, Collapsed, Expanded }

    val expandedDp = minOf(440f, availableDp)
    val peekDp = minOf(270f, expandedDp * .72f)

    /** Positive velocity is a downward swipe, measured in dp/second. */
    fun landing(visibleDp: Float, velocityY: Float): Stop {
        val current = if (visibleDp.isFinite()) visibleDp.coerceIn(0f, expandedDp) else peekDp
        // A brief flick may reach the adjacent stop. Limit the lead so a
        // downward flick from full height cannot jump through both stops.
        val reach = minOf(peekDp * .64f, expandedDp - peekDp * .65f)
        val lead = if (velocityY.isFinite() && abs(velocityY) >= 180f)
            (velocityY * .145f).coerceIn(-reach, reach) else 0f
        val projected = current - lead
        return when {
            projected < peekDp * .55f -> Stop.Dismissed
            projected > (peekDp + expandedDp) * .5f -> Stop.Expanded
            else -> Stop.Collapsed
        }
    }
}

private class SheetTravel(val limits: MreSheetMotion, private val scope: CoroutineScope) {
    var height by mutableFloatStateOf(limits.peekDp)
    var expanded by mutableStateOf(false)
    var moving by mutableStateOf(false)
    private var settle: Job? = null

    fun drag(deltaDp: Float) {
        settle?.cancel()
        moving = true
        height = (height - deltaDp).coerceIn(0f, limits.expandedDp)
    }

    fun snap(open: Boolean, reduced: Boolean, velocityY: Float = 0f) {
        settle?.cancel()
        expanded = open
        val target = if (open) limits.expandedDp else limits.peekDp
        if (reduced || height == target) {
            height = target
            moving = false
            return
        }
        moving = true
        settle = scope.launch {
            animate(
                initialValue = height, targetValue = target,
                initialVelocity = -velocityY.coerceIn(-2200f, 2200f),
                animationSpec = spring(dampingRatio = .9f, stiffness = 420f)
            ) { value, _ -> height = value.coerceIn(0f, limits.expandedDp) }
            height = target
            moving = false
        }
    }
}

/**
 * The handle owns the drag. The body scrolls independently, including at
 * the lower stop. Supply ordinary column children and their inner padding.
 * The caller closes the sheet in response to [onDismissRequest].
 */
@Composable
fun MreBottomSheet(
    visible: Boolean, onDismissRequest: () -> Unit, label: String,
    dark: Boolean = false, reducedMotion: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    MreModalHost(visible, onDismissRequest, label, reducedMotion) { progress ->
        BoxWithConstraints(
            Modifier.align(Alignment.BottomCenter).padding(12.dp).widthIn(max = 520.dp).fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter
        ) {
            if (maxHeight <= 0.dp) return@BoxWithConstraints
            val scope = rememberCoroutineScope()
            val travel = remember(maxHeight, scope) { SheetTravel(MreSheetMotion(maxHeight.value), scope) }
            val limits = travel.limits
            val moving = travel.moving
            val glassHeight = if (moving || travel.expanded) limits.expandedDp else limits.peekDp
            val radius = 28.dp
            Box(Modifier.fillMaxWidth()
                .offset {
                    val shown = travel.height * progress.coerceIn(0f, 1f)
                    val panel = maxOf(limits.peekDp, travel.height)
                    IntOffset(0, ((panel - shown + 12f * (1f - progress)) * density).roundToInt())
                }
                .layout { measurable, constraints ->
                    val height = (maxOf(limits.peekDp, travel.height) * density).roundToInt()
                        .coerceIn(constraints.minHeight, constraints.maxHeight)
                    val child = measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
                    layout(child.width, child.height) { child.place(0, 0) }
                }
                .then(if (moving) Modifier.clip(RoundedCornerShape(radius)) else Modifier)
            ) {
                // Hold the mesh size steady through the gesture. Only the visible
                // aperture and scroller change size until a stop is reached.
                Box(Modifier.matchParentSize().wrapContentHeight(Alignment.Top, unbounded = true)
                    .height(glassHeight.dp).overlayGlass(dark, radius))
                Column(Modifier.fillMaxSize().clip(RoundedCornerShape(radius))) {
                    SheetHandle(travel, visible, dark, reducedMotion, onDismissRequest)
                    // Child switches render in the popup's own coordinate tree.
                    CompositionLocalProvider(LocalArt provides null) {
                        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                            content = content)
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetHandle(
    travel: SheetTravel, enabled: Boolean, dark: Boolean, reduced: Boolean, onDismiss: () -> Unit
) {
    val close by rememberUpdatedState(onDismiss)
    val quick by rememberUpdatedState(reduced)
    val drag = if (!enabled) Modifier else Modifier.pointerInput(travel) {
        val tracker = VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var displacement = Offset.Zero
            var claimed = false
            var released = false
            var lastMove = down.uptimeMillis
            tracker.resetTracking()
            tracker.addPosition(lastMove, displacement)
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val p = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (p.isConsumed || event.changes.any { it.id != down.id && it.pressed }) break
                    // Integrate deltas in a stationary frame as the handle itself moves.
                    val delta = p.position - p.previousPosition
                    displacement += delta
                    if (delta.y != 0f) lastMove = p.uptimeMillis
                    tracker.addPosition(p.uptimeMillis, displacement)
                    if (!claimed) {
                        val slop = viewConfiguration.touchSlop
                        if (abs(displacement.x) > slop && abs(displacement.x) > abs(displacement.y)) break
                        if (abs(displacement.y) > slop) {
                            claimed = true
                            travel.drag((displacement.y - displacement.y.coerceIn(-slop, slop)) / density)
                        }
                    } else travel.drag(delta.y / density)
                    if (claimed) p.consume()
                    if (!p.pressed) {
                        if (claimed) {
                            val velocity = if (p.uptimeMillis - lastMove < 70L)
                                tracker.calculateVelocity().y / density else 0f
                            released = true
                            when (travel.limits.landing(travel.height, velocity)) {
                                MreSheetMotion.Stop.Dismissed -> close()
                                MreSheetMotion.Stop.Collapsed -> travel.snap(false, quick, velocity)
                                MreSheetMotion.Stop.Expanded -> travel.snap(true, quick, velocity)
                            }
                        }
                        break
                    }
                }
            } finally {
                if (claimed && !released) travel.snap(travel.expanded, quick)
            }
        }
    }
    val expanded = travel.expanded
    Box(Modifier.fillMaxWidth().height(44.dp)
        .semantics {
            contentDescription = "Sheet handle"
            stateDescription = if (expanded) "Expanded" else "Collapsed"
            if (enabled) {
                if (expanded) collapse { travel.snap(false, reduced); true }
                else expand { travel.snap(true, reduced); true }
                dismiss { close(); true }
            }
        }
        .clickable(enabled = enabled, role = Role.Button,
            onClickLabel = if (expanded) "Collapse sheet" else "Expand sheet") {
            travel.snap(!travel.expanded, reduced)
        }.then(drag), contentAlignment = Alignment.Center) {
        Spacer(Modifier.size(40.dp, 5.dp)
            .background(if (dark) Color(0x80FFFFFF) else Color(0x61223854), CircleShape))
    }
}
