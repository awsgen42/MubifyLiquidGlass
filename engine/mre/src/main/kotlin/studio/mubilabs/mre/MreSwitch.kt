package studio.mubilabs.mre

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

// Only a recent flick near the midpoint can change the landing side.
// Velocity is in logical track lengths per second, including RTL mirroring.
private fun switchLanding(preview: Float, speed: Float, checked: Boolean): Boolean {
    val lead = if (speed.isFinite() && abs(speed) >= 3.5f)
        (speed * .035f).coerceIn(-.17f, .17f) else 0f
    val projected = preview + lead
    return if (projected == .5f) checked else projected > .5f
}

/**
 * A controlled glass switch. A drag previews the position locally. Only a
 * completed change requests a new value from the owner. A tap toggles once.
 * The optional [leadingContent] receives [label] and shares the hit target
 * and accessibility node. Supply non-interactive label content in that slot.
 */
@Composable
fun MreSwitch(
    checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String,
    modifier: Modifier = Modifier, dark: Boolean = false, reducedMotion: Boolean = false,
    preferVulkan: Boolean = true, onRenderer: (MreRenderer) -> Unit = {}, enabled: Boolean = true,
    onFrame: ((MreRenderer) -> Unit)? = null,
    leadingContent: (@Composable (String) -> Unit)? = null
) {
    val value = if (checked) 1f else 0f
    val scene = rememberScene(SWITCH, value, reducedMotion, onFrame)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val change by rememberUpdatedState(onCheckedChange)
    val owner by rememberUpdatedState(value)
    // Commit the release target on the input frame. Waiting for recomposition
    // would briefly pull the thumb back to the original end of the track.
    // Reconcile once even if the owner declined the change.
    var requested by remember { mutableStateOf<Boolean?>(null) }
    if (requested != null) SideEffect {
        if (requested != checked && !scene.held) scene.input(value, CANCEL)
        requested = null
    }
    val drag = if (!enabled) Modifier else Modifier.pointerInput(scene, checked, rtl) {
        val travel = 28.dp.toPx() * (if (rtl) -1f else 1f)
        val tracker = VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown()
            tracker.resetTracking()
            tracker.addPosition(down.uptimeMillis, down.position)
            var lastMotion = down.uptimeMillis
            scene.input(value, HOLD)
            var claimed = false
            var released = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val p = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (owner != value || p.isConsumed || event.changes.any { it.id != down.id && it.pressed }) break
                    if (p.position.x != p.previousPosition.x) lastMotion = p.uptimeMillis
                    tracker.addPosition(p.uptimeMillis, p.position)
                    val delta = p.position - down.position
                    if (!claimed) {
                        val slop = viewConfiguration.touchSlop
                        if (abs(delta.y) > slop && abs(delta.y) > abs(delta.x)) break
                        if (abs(delta.x) > slop) claimed = true
                    }
                    val preview = (value + delta.x / travel).coerceIn(0f, 1f)
                    if (!p.pressed) {
                        val speed = if (claimed && p.uptimeMillis - lastMotion < 64L)
                            tracker.calculateVelocity().x / travel else 0f
                        val next = if (claimed) switchLanding(preview, speed, checked) else !checked
                        p.consume()
                        released = true
                        scene.input(if (next) 1f else 0f, if (claimed) RELEASE else TAP)
                        if (next != checked) {
                            requested = next
                            change(next)
                        }
                        break
                    }
                    if (claimed) {
                        p.consume()
                        scene.input(preview, HOLD)
                    } else {
                        // The scroll parent may take this event after our Main pass.
                        if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) break
                    }
                }
            } finally {
                if (!released) scene.input(owner, CANCEL)
            }
        }
    }
    Row(
        modifier.heightIn(min = 56.dp).then(drag).semantics(mergeDescendants = true) {
            role = Role.Switch
            toggleableState = ToggleableState(checked)
            contentDescription = label
            if (enabled) onClick { change(!checked); true } else disabled()
        }.onKeyEvent { event ->
            if (!enabled) return@onKeyEvent false
            val next = when (event.key) {
                Key.Spacebar, Key.Enter, Key.DirectionCenter -> !checked
                Key.DirectionLeft -> rtl
                Key.DirectionRight -> !rtl
                else -> return@onKeyEvent false
            }
            // Claim the down event before focus traversal. Commit only once on release.
            if (event.type == KeyEventType.KeyUp && next != checked) change(next)
            true
        }.focusable(enabled).alpha(if (enabled) 1f else .58f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (leadingContent != null) {
            Box(Modifier.weight(1f, fill = false)) { leadingContent(label) }
        }
        GlassSurface(scene, SWITCH, dark, preferVulkan, onRenderer, Modifier.size(84.dp, 56.dp))
    }
}
