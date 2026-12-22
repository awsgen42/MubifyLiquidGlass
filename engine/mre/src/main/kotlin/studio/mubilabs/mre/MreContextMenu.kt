package studio.mubilabs.mre

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class MreMenuItem(
    val label: String,
    val enabled: Boolean = true,
    val icon: (@Composable (Color) -> Unit)? = null,
    val onClick: () -> Unit
) {
    init { require(label.isNotBlank()) }
}

/**
 * Place last in a bounded Box or MRE backdrop. Allow 244 dp of width and
 * 32 + 48 dp per row in height (plus any outer padding). The dismissal
 * target covers the host. The owner handles system Back and taps beyond it.
 */
@Composable
fun BoxScope.MreContextMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    items: List<MreMenuItem>,
    modifier: Modifier = Modifier,
    label: String = "More actions",
    dark: Boolean = false,
    reducedMotion: Boolean = false,
    preferVulkan: Boolean = true,
    enabled: Boolean = true,
    onRenderer: (MreRenderer) -> Unit = {},
    onFrame: ((MreRenderer) -> Unit)? = null
) {
    require(items.size in 1..6 && label.isNotBlank())
    val scene = rememberScene(MENU, if (expanded) 1f else 0f, reducedMotion, onFrame)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ink = if (dark) Color.White else Color(0xFF0B1A32)
    val focusRing = if (dark) Color(0xFF92C9FF) else Color(0xFF095DD2)
    val change by rememberUpdatedState(onExpandedChange)
    val open by rememberUpdatedState(expanded)
    val currentItems by rememberUpdatedState(items)
    var hover by remember { mutableIntStateOf(-1) }
    var panelWidth by remember { mutableIntStateOf(0) }
    val focus = remember { MutableInteractionSource() }
    val focused by focus.collectIsFocusedAsState()
    fun choose(index: Int) {
        val item = currentItems.getOrNull(index) ?: return
        if (open && enabled && item.enabled) {
            change(false)
            item.onClick()
        }
    }
    // Keep the trigger and native surface mounted throughout the gesture.
    // Overlay hit targets receive only new touches after the panel opens.
    Box(Modifier.matchParentSize()) {
        if (expanded && enabled) {
            Box(Modifier.matchParentSize().clickable(
                interactionSource=remember { MutableInteractionSource() }, indication=null,
                onClickLabel="Dismiss menu") { change(false) }
                .semantics { contentDescription = "Dismiss menu" })
        }
        Box(modifier.align(Alignment.TopEnd).width(244.dp).height((32 + 48 * items.size).dp)
            .onSizeChanged { panelWidth = it.width }
            .onPreviewKeyEvent {
                if (expanded && enabled && it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                    change(false)
                    true
                } else false
            }) {
            GlassSurface(scene,MENU,dark,preferVulkan,onRenderer,Modifier.matchParentSize())
            val trigger = if (expanded) Modifier.clearAndSetSemantics { } else Modifier
                .semantics {
                    contentDescription = label
                    role = Role.Button
                    if (!enabled) disabled()
                    onClick { if (enabled) change(true); enabled }
                    onLongClick { if (enabled) change(true); enabled }
                }.onKeyEvent {
                    if (enabled && it.key in listOf(Key.Enter, Key.Spacebar, Key.DirectionCenter)) {
                        if (it.type == KeyEventType.KeyUp) change(true)
                        true
                    } else false
                }.focusable(enabled,focus)
            Canvas(Modifier.align(Alignment.TopEnd).size(60.dp)
                .pointerInput(enabled, rtl, items.size) {
                    if (!enabled) return@pointerInput
                    val margin = 16.dp.toPx()
                    val step = 48.dp.roundToPx()
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        if (open) return@awaitEachGesture
                        down.consume()
                        val tap = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                            var released = false
                            while (true) {
                                val c = awaitPointerEvent().changes.singleOrNull() ?: break
                                if (c.id != down.id || c.isConsumed ||
                                    (c.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                                if (!c.pressed) {
                                    released = c.changedToUp()
                                    c.consume()
                                    break
                                }
                            }
                            released
                        }
                        if (tap == false) return@awaitEachGesture
                        change(true)
                        if (tap == true) return@awaitEachGesture
                        var moved = false
                        var released = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val c = event.changes.singleOrNull() ?: break
                                if (c.id != down.id || c.isConsumed) break
                                val p = c.position
                                if ((p-down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                                val fromEnd = if (rtl) p.x else size.width - p.x
                                val index = ((p.y - margin) / step).toInt()
                                hover = if (moved && fromEnd >= margin && fromEnd < panelWidth-margin &&
                                    p.y >= margin && currentItems.getOrNull(index)?.enabled == true) index else -1
                                released = c.changedToUp()
                                c.consume()
                                if (!c.pressed) break
                            }
                            if (released && hover >= 0) choose(hover)
                        } finally {
                            if (!released || (moved && hover < 0)) change(false)
                            hover = -1
                        }
                    }
                }.then(trigger)
                .graphicsLayer { alpha = (1f - 3f * scene.read()[0]).coerceIn(0f,1f) }
                .padding(5.dp).then(if (focused) Modifier.border(2.dp,focusRing,CircleShape) else Modifier)) {
                for (i in -1..1) drawCircle(ink,2.2.dp.toPx(),center+Offset(i*7.dp.toPx(),0f))
            }
            val visible by remember(scene) { derivedStateOf { scene.read()[0] > 0f } }
            if (expanded || visible) {
                val active = expanded && enabled
                Column(Modifier.fillMaxSize().graphicsLayer {
                    val p = scene.read()[0].coerceIn(0f,1f)
                    transformOrigin = TransformOrigin(if (rtl) 0f else 1f,0f)
                    scaleX = .2f + .8f*p
                    scaleY = .2f + .8f*p
                    alpha = ((p-.48f)/.52f).coerceIn(0f,1f)
                }.then(if (!active) Modifier.clearAndSetSemantics { } else Modifier)
                    .padding(16.dp)) {
                    items.forEachIndexed { i, item ->
                        MenuRow(item,ink,active,hover == i) { choose(i) }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(item: MreMenuItem, ink: Color, active: Boolean, hovered: Boolean, action: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val focused by source.collectIsFocusedAsState()
    val color = if (item.enabled) ink else ink.copy(alpha=.43f)
    Row(Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(16.dp))
        .background(if (hovered || pressed || focused) ink.copy(alpha=.115f) else Color.Transparent)
        .clickable(interactionSource=source, indication=null, enabled=active && item.enabled,
            role=Role.Button, onClick=action).padding(horizontal=12.dp),
        verticalAlignment=Alignment.CenterVertically) {
        BasicText(item.label,Modifier.weight(1f),
            style=TextStyle(color=color, fontSize=15.sp, fontWeight=FontWeight.Medium),
            maxLines=1,overflow=TextOverflow.Ellipsis)
        if (item.icon != null) {
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(22.dp).clearAndSetSemantics { },contentAlignment=Alignment.Center) {
                item.icon.invoke(color)
            }
        }
    }
}
