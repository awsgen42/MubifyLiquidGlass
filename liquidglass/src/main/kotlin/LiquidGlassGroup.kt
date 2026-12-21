package studio.mubilabs.glass.live

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** An independently actionable item within a shared glass toolbar. */
class GlassGroupAction(
    val label: String,
    val onClick: () -> Unit,
    val enabled: Boolean = true,
    val icon: @Composable (Color) -> Unit
)

/** A single optical tray behind independent actions, not a segmented selector.
 * Each action retains its own hit target, semantics and press bubble.
 */
@Composable
fun LiquidGlassActionGroup(
    actions: List<GlassGroupAction>,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    reducedMotion: Boolean = false
) {
    require(actions.isNotEmpty())
    GlassPlate(modifier, dark, 1000.dp, .82f, 0f, {
        Row(Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            actions.forEach { action ->
                GroupActionCell(action, dark, reducedMotion)
            }
        }
    }, navigationTrack = true)
}

@Composable
private fun GroupActionCell(action: GlassGroupAction, dark: Boolean, reducedMotion: Boolean) {
    val interaction = remember { MutableInteractionSource() }
    val held by interaction.collectIsPressedAsState()
    val still = reducedMotion || GlassLighting.current.reduced
    val settings = LocalGlassControls.current
    val rate = settings.speed
    val contact by animateFloatAsState(
        if (held && action.enabled) 1f else 0f,
        if (still) snap() else spring(dampingRatio = .82f, stiffness = 780f * rate * rate),
        label = "group contact"
    )
    val ink = if (dark) Color.White else Color(0xFF171C24)
    Box(Modifier.size(48.dp).semantics { contentDescription = action.label }.clickable(interaction, null, action.enabled, role = Role.Button, onClick = action.onClick),
        contentAlignment = Alignment.Center) {
        if (contact > .001f) {
            val motion = rememberUpdatedState(Offset(contact * (1f-contact) * LocalPrism.current * 1.8f, 0f))
            GlassPlate(Modifier.size((39f + 7f*contact*settings.gain).dp,
                (39f - 4f*contact*settings.gain).dp), dark, 1000.dp, .72f, 0f, {},
                prism = motion, button = true)
        }
        Box(Modifier.graphicsLayer {
            alpha = if (action.enabled) 1f else .36f
        }) { action.icon(ink) }
    }
}

/** Accessible page dots with a spring-driven active bead over one optical tray.
 * State is owned by the caller; taps select individual pages.
 */
@Composable
fun LiquidGlassPageIndicator(
    pageCount: Int, selectedPage: Int, onPageSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, dark: Boolean = false, reducedMotion: Boolean = false
) {
    require(pageCount in 1..12 && selectedPage in 0 until pageCount)
    val still = reducedMotion || GlassLighting.current.reduced
    val style = LocalGlassControls.current
    val at by animateFloatAsState(selectedPage.toFloat(),
        if (still) snap() else spring(dampingRatio = .86f, stiffness = 490f*style.speed*style.speed),
        label = "page bead")
    val ink = if (dark) Color.White else Color(0xFF16232E)
    val accent = glassAccent(dark)
    GlassPlate(modifier, dark, 1000.dp, .84f, 0f, {
        Row(Modifier.padding(horizontal = 8.dp).selectableGroup(),
            verticalAlignment = Alignment.CenterVertically) {
            repeat(pageCount) { i ->
                Box(Modifier.size(width = 26.dp, height = 48.dp)
                    .selectable(selectedPage == i, onClick = { onPageSelect(i) }, role = Role.Tab)
                    .semantics { contentDescription = "Page ${i+1} of $pageCount" },
                    contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(10.dp)) {
                        val closeness = (1f-kotlin.math.abs(at-i)).coerceIn(0f,1f)
                        drawCircle(ink, radius = size.minDimension*.36f, alpha = .26f*(1f-closeness))
                        drawCircle(accent, radius = size.minDimension*(.36f+.14f*closeness), alpha = closeness)
                    }
                }
            }
        }
    }, navigationTrack = true)
}

internal fun steppedValue(value: Int, range: IntRange, step: Int, increase: Boolean): Int {
    require(!range.isEmpty() && value in range && step > 0)
    return (value.toLong() + if (increase) step.toLong() else -step.toLong())
        .coerceIn(range.first.toLong(), range.last.toLong()).toInt()
}

/** A bounded integer stepper. Endpoints disable the respective action. */
@Composable
fun LiquidGlassStepper(
    value: Int, onValueChange: (Int) -> Unit,
    range: IntRange = 0..10, step: Int = 1, modifier: Modifier = Modifier,
    dark: Boolean = false, reducedMotion: Boolean = false
) {
    require(!range.isEmpty() && value in range && step > 0)
    val ink = if (dark) Color.White else Color(0xFF171C24)
    GlassPlate(modifier, dark, 1000.dp, .84f, 0f, {
        Row(Modifier.padding(horizontal = 3.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            GroupActionCell(GlassGroupAction("Decrease", {
                onValueChange(steppedValue(value,range,step,false))
            }, value > range.first) { color ->
                BasicText("−", style = TextStyle(color, fontSize = 25.sp, fontWeight = FontWeight.Medium))
            }, dark, reducedMotion)
            BasicText(value.toString(), Modifier.widthIn(min=34.dp).padding(horizontal=6.dp)
                .semantics { stateDescription = "Value $value" },
                style = TextStyle(ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center))
            GroupActionCell(GlassGroupAction("Increase", {
                onValueChange(steppedValue(value,range,step,true))
            }, value < range.last) { color ->
                BasicText("+", style = TextStyle(color, fontSize = 25.sp, fontWeight = FontWeight.Medium))
            }, dark, reducedMotion)
        }
    }, navigationTrack = true)
}
