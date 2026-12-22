package studio.mubilabs.mre

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.collect

/** Refracts the nearest MRE backdrop. The label stays on a separate, sharp layer. */
@Composable
fun MreButton(
    label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    dark: Boolean = false, reducedMotion: Boolean = false, preferVulkan: Boolean = true,
    enabled: Boolean = true, onRenderer: (MreRenderer) -> Unit = {},
    onFrame: ((MreRenderer) -> Unit)? = null, interactionSource: MutableInteractionSource? = null,
    trailingIcon: (@Composable (Color) -> Unit)? = null
) {
    require(label.isNotBlank())
    ActionLens(onClick, modifier.widthIn(min=68.dp), dark, reducedMotion, preferVulkan,
        enabled, onRenderer, onFrame, interactionSource) { ink ->
        Row(Modifier.padding(horizontal=25.dp), verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.Center) {
            BasicText(label, Modifier.weight(1f,fill=false),
                style=TextStyle(color=ink, fontSize=15.sp, fontWeight=FontWeight.SemiBold),
                maxLines=1, overflow=TextOverflow.Ellipsis)
            if (trailingIcon != null) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(20.dp).clearAndSetSemantics {},contentAlignment=Alignment.Center) {
                    trailingIcon(ink)
                }
            }
        }
    }
}

/** The glass circle is 44 dp at rest. Its fixed 60 dp target includes press travel. */
@Composable
fun MreIconButton(
    contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    dark: Boolean = false, reducedMotion: Boolean = false, preferVulkan: Boolean = true,
    enabled: Boolean = true, onRenderer: (MreRenderer) -> Unit = {},
    onFrame: ((MreRenderer) -> Unit)? = null, interactionSource: MutableInteractionSource? = null,
    icon: @Composable (Color) -> Unit
) {
    require(contentDescription.isNotBlank())
    ActionLens(onClick, modifier.size(60.dp).semantics { this.contentDescription = contentDescription },
        dark, reducedMotion, preferVulkan, enabled, onRenderer, onFrame, interactionSource) { ink ->
        Box(Modifier.size(23.dp).clearAndSetSemantics {}, contentAlignment=Alignment.Center) { icon(ink) }
    }
}

@Composable
private fun ActionLens(
    click: () -> Unit, modifier: Modifier, dark: Boolean, reducedMotion: Boolean,
    preferVulkan: Boolean, enabled: Boolean, onRenderer: (MreRenderer) -> Unit,
    onFrame: ((MreRenderer) -> Unit)?, interactionSource: MutableInteractionSource?,
    content: @Composable (Color) -> Unit
) {
    val scene = rememberScene(BUTTON,.5f,reducedMotion,onFrame)
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var width by remember { mutableIntStateOf(1) }
    // Use Compose's own click arbitration. It cancels a pending press on
    // scroll and routes keyboard and accessibility actions to the same owner.
    LaunchedEffect(scene,source,enabled,rtl) {
        if (!enabled) return@LaunchedEffect
        var active: PressInteraction.Press? = null
        try {
            source.interactions.collect { event ->
                when (event) {
                    is PressInteraction.Press -> {
                        active = event
                        val x = if (event.pressPosition.isSpecified) event.pressPosition.x else width*.5f
                        val pos = if (x.isFinite()) (x / width).coerceIn(0f,1f) else .5f
                        scene.input(if (rtl) 1f-pos else pos,HOLD)
                    }
                    is PressInteraction.Release -> if (event.press === active) {
                        active = null
                        // Even a press and release in one display interval gets a pulse.
                        scene.input(.5f, if (scene.read()[1] < .20f) TAP else RELEASE)
                    }
                    is PressInteraction.Cancel -> if (event.press === active) {
                        active = null
                        scene.input(.5f,CANCEL)
                    }
                }
            }
        } finally {
            if (active != null) scene.input(.5f,CANCEL)
        }
    }
    Box(modifier.height(60.dp).onSizeChanged { width = it.width.coerceAtLeast(1) }
        .alpha(if (enabled) 1f else .52f)
        .clickable(interactionSource=source, indication=null, enabled=enabled, role=Role.Button, onClick=click),
        contentAlignment=Alignment.Center) {
        GlassSurface(scene,BUTTON,dark,preferVulkan,onRenderer,Modifier.matchParentSize())
        if (focused) Box(Modifier.matchParentSize().padding(4.dp)
            .border(2.dp, if (dark) Color(0xFF90C9FF) else Color(0xFF1269EF),CircleShape))
        content(if (dark) Color.White else Color(0xFF0B1A32))
    }
}
