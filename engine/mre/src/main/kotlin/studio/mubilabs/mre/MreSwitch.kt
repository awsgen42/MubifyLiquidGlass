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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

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
        awaitEachGesture {
            val down = awaitFirstDown()
            scene.input(value, HOLD)
            var claimed = false
            var released = false
            try {
                while (true) {
                    val event = awaitPointerEvent()
                    val p = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (p.isConsumed || event.changes.any { it.id != down.id && it.pressed }) break
                    val delta = p.position - down.position
                    if (!claimed) {
                        val slop = viewConfiguration.touchSlop
                        if (abs(delta.y) > slop && abs(delta.y) > abs(delta.x)) break
                        if (abs(delta.x) > slop) claimed = true
                    }
                    val preview = (value + delta.x / travel).coerceIn(0f, 1f)
                    if (!p.pressed) {
                        val next = if (claimed) preview >= .5f else !checked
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
            if (leadingContent == null) contentDescription = label
            if (enabled) onClick { change(!checked); true } else disabled()
        }.onKeyEvent { event ->
            if (!enabled || event.type != KeyEventType.KeyUp) return@onKeyEvent false
            val next = when (event.key) {
                Key.Spacebar, Key.Enter, Key.DirectionCenter -> !checked
                Key.DirectionLeft -> rtl
                Key.DirectionRight -> !rtl
                else -> return@onKeyEvent false
            }
            if (next != checked) change(next)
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
