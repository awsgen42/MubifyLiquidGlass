package studio.mubilabs.mre

import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * A controlled single-choice group. Drag to preview, release to request a change.
 * Provide short labels and at least 48 dp per option plus 10 dp for rail insets.
 */
@Composable
fun MreSegmentedControl(
    labels: List<String>, selectedIndex: Int, onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier, dark: Boolean = false, reducedMotion: Boolean = false,
    preferVulkan: Boolean = true, enabled: Boolean = true
) {
    require(labels.size in 2..5 && labels.none { it.isBlank() }) { "Expected 2 to 5 nonblank labels" }
    require(selectedIndex in labels.indices) { "Selected index is outside the segment list" }
    val scene = rememberScene(NAV, selectedIndex.toFloat(), reducedMotion, null, tabCount = labels.size)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val requests = remember(scene) { List(labels.size) { FocusRequester() } }
    var pending by remember(scene) { mutableIntStateOf(-1) }
    fun choose(index: Int, touch: Boolean = false) {
        if (!enabled) return
        if (!touch) scene.input(index.toFloat(), TAP)
        if (index != selectedIndex) {
            pending = index
            onSelect(index)
        }
    }
    // Roll back a rejected edit even if the owner did not recompose.
    if (pending >= 0) SideEffect {
        if (pending != selectedIndex && !scene.held) scene.input(selectedIndex.toFloat(), CANCEL)
        pending = -1
    }

    val accent = if (dark) Color(0xFF9CCEFF) else Color(0xFF004FBC)
    val ink = if (dark) Color(0xFFF0F5FF) else Color(0xFF162438)
    val density = LocalDensity.current
    val compact = remember(density) { Density(density.density * .68f, density.fontScale) }
    Box(modifier.fillMaxWidth().height(72.dp).alpha(if (enabled) 1f else .52f),
        contentAlignment = Alignment.Center) {
        // Only the optical surface uses the compact scale. The 1.6 dp inset
        // plus the scaled 3.4 dp margin aligns both backends to track's 5 dp.
        Box(Modifier.matchParentSize().padding(horizontal = 1.6.dp)) {
            CompositionLocalProvider(LocalDensity provides compact) {
                GlassSurface(scene, NAV, dark, preferVulkan, {}, Modifier.fillMaxSize())
            }
        }
        Row(Modifier.fillMaxWidth().height(48.dp).selectableGroup()
            .semantics { collectionInfo = CollectionInfo(1, labels.size) }
            .track(scene, NAV, selectedIndex.toFloat(), enabled) { choose(it.roundToInt(), true) }
            .padding(horizontal = 5.dp)) {
            labels.forEachIndexed { index, label ->
                val active = index == selectedIndex
                var focused by remember { mutableStateOf(false) }
                Box(Modifier.weight(1f).fillMaxHeight()
                    .semantics(mergeDescendants = true) {
                        role = Role.RadioButton
                        selected = active
                        collectionItemInfo = CollectionItemInfo(0, 1, index, 1)
                        if (enabled) onClick { choose(index); true } else disabled()
                    }
                    .focusRequester(requests[index])
                    .onFocusChanged { focused = it.isFocused }
                    .onKeyEvent { event ->
                        if (!enabled) return@onKeyEvent false
                        when (event.key) {
                            Key.Enter, Key.Spacebar, Key.DirectionCenter -> {
                                if (event.type == KeyEventType.KeyUp) choose(index)
                                true
                            }
                            Key.DirectionLeft, Key.DirectionRight -> {
                                val next = index + if ((event.key == Key.DirectionLeft) == rtl) 1 else -1
                                if (next !in labels.indices) return@onKeyEvent false
                                if (event.type == KeyEventType.KeyDown) {
                                    requests[next].requestFocus()
                                    choose(next)
                                }
                                true
                            }
                            else -> false
                        }
                    }
                    .focusable(enabled)
                    .then(if (focused) Modifier.border(1.5.dp, accent, CircleShape) else Modifier),
                    contentAlignment = Alignment.Center) {
                    BasicText(label, Modifier.padding(horizontal = 4.dp),
                        style = TextStyle(color = if (active) accent else ink, fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
