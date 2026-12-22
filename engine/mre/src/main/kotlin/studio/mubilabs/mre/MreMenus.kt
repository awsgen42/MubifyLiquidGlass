package studio.mubilabs.mre

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties

/** Menu order is stable while open. Icons are decorative and receive the resolved ink color. */
data class MreMenuItem(
    val label: String,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val icon: (@Composable (Color) -> Unit)? = null
) {
    init { require(label.isNotBlank()) }
}

// Resolve the original image under the panel in window coordinates. A Popup's
// LayoutCoordinates live in a different tree, so localPositionOf cannot be used.
private fun ArtLayer.menuSource(panel: IntRect): Rect? {
    val node = anchor.coordinates ?: return null
    if (!node.isAttached || node.size.width <= 0 || node.size.height <= 0) return null
    val origin = node.positionInWindow()
    val w = bitmap.width * viewport.width / node.size.width
    val h = bitmap.height * viewport.height / node.size.height
    val left = bitmap.width * viewport.left + (panel.left - origin.x) * w
    val top = bitmap.height * viewport.top + (panel.top - origin.y) * h
    return Rect(left, top, left + panel.width * w, top + panel.height * h)
}

/**
 * Place next to the trigger in a Box sized to the trigger. This surface can host
 * arbitrary Compose content. The host owns expanded and handles onDismissRequest.
 */
@Composable
fun MrePopover(
    expanded: Boolean, onDismissRequest: () -> Unit, label: String,
    width: Dp = 264.dp, dark: Boolean = false, reducedMotion: Boolean = false,
    pointer: IntOffset? = null, preferAbove: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    require(label.isNotBlank() && width.value.isFinite() && width > 0.dp)
    var mounted by remember { mutableStateOf(false) }
    if (!expanded && (!mounted || reducedMotion)) {
        if (mounted) SideEffect { mounted = false }
        return
    }
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(expanded, reducedMotion) {
        if (expanded) {
            mounted = true
            if (reducedMotion) progress.snapTo(1f)
            else progress.animateTo(1f, spring(dampingRatio = .83f, stiffness = 550f))
        } else {
            progress.animateTo(0f, tween(115))
            mounted = false
        }
    }
    val density = LocalDensity.current
    val inset = with(density) { 8.dp.roundToPx() }
    val art = LocalArt.current
    val optics = LocalMreOptics.current
    val config = LocalConfiguration.current
    val panelWidth = minOf(width, (config.screenWidthDp - 32).coerceAtLeast(1).dp)
    val maxHeight = (config.screenHeightDp - 64).coerceAtLeast(48).dp
    var source by remember { mutableStateOf<Rect?>(null) }
    var origin by remember { mutableStateOf(TransformOrigin.Center) }
    val placement = remember(pointer, inset, art, preferAbove) {
        MreMenuPositionProvider(inset, 0, pointer, preferAbove) { anchor, bounds ->
            val panel = IntRect(bounds.left + inset, bounds.top + inset,
                bounds.right - inset, bounds.bottom - inset)
            if (panel.width > 0 && panel.height > 0) {
                val pivot = pointer?.let { anchor.topLeft + it } ?: anchor.center
                origin = TransformOrigin(
                    ((pivot.x - panel.left).toFloat()/panel.width).coerceIn(0f,1f),
                    ((pivot.y - panel.top).toFloat()/panel.height).coerceIn(0f,1f))
                source = art?.menuSource(panel)
            }
        }
    }
    val shape = RoundedCornerShape(24.dp)
    Popup(popupPositionProvider = placement,
        onDismissRequest = { if (expanded) onDismissRequest() },
        properties = PopupProperties(focusable = true, dismissOnBackPress = true,
            dismissOnClickOutside = true)) {
        val focus = LocalFocusManager.current
        // The outer padding reserves room for shadow and spring expansion.
        Box(Modifier.padding(8.dp).width(panelWidth).heightIn(max=maxHeight)
            .graphicsLayer {
                val t = progress.value
                transformOrigin = origin
                alpha = (t * 1.45f).coerceIn(0f,1f)
                scaleX = .87f + .13f*t
                scaleY = .78f + .22f*t
                this.shape = shape
                shadowElevation = 9.dp.toPx()
                clip = true
            }.menuGlass(dark, art, { source }, optics)
            .semantics { paneTitle = label }
            .onPreviewKeyEvent { e ->
                if (!expanded) true
                else if (e.key == Key.Escape) {
                    if (e.type == KeyEventType.KeyDown) onDismissRequest()
                    true
                } else if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown)
                    focus.moveFocus(FocusDirection.Next)
                else if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp)
                    focus.moveFocus(FocusDirection.Previous)
                else false
            }) {
            // Child controls have their own coordinate tree. Only the outer
            // glass material samples the parent window's shared art.
            CompositionLocalProvider(LocalArt provides null) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(8.dp),
                    content = content)
            }
        }
    }
}

/** Long-press menu. [pointer] is a local physical pixel offset within the parent Box. */
@Composable
fun MreContextMenu(
    expanded: Boolean, onDismissRequest: () -> Unit, items: List<MreMenuItem>,
    onSelect: (Int) -> Unit, pointer: IntOffset? = null, dark: Boolean = false,
    reducedMotion: Boolean = false, label: String = "Actions"
) {
    MenuChoices(expanded, onDismissRequest, items, onSelect, null, pointer, dark, reducedMotion, label)
}

/** Single-choice menu. The owner supplies the checked row and updates it on selection. */
@Composable
fun MreDropdownMenu(
    expanded: Boolean, onDismissRequest: () -> Unit, items: List<MreMenuItem>,
    selectedIndex: Int, onSelect: (Int) -> Unit, dark: Boolean = false,
    reducedMotion: Boolean = false, label: String = "Options"
) {
    require(selectedIndex in items.indices)
    MenuChoices(expanded, onDismissRequest, items, onSelect, selectedIndex, null, dark, reducedMotion, label)
}

@Composable
private fun MenuChoices(
    expanded: Boolean, dismiss: () -> Unit, items: List<MreMenuItem>, select: (Int) -> Unit,
    selection: Int?, pointer: IntOffset?, dark: Boolean, reduced: Boolean, title: String
) {
    require(items.isNotEmpty())
    val accent = if (dark) Color(0xFF9BD2FF) else Color(0xFF0356CB)
    val ink = if (dark) Color(0xFFF6F9FF) else Color(0xFF101D32)
    val danger = if (dark) Color(0xFFFFA59E) else Color(0xFFB0232B)
    MrePopover(expanded, dismiss, title, if (selection == null) 234.dp else 200.dp,
        dark, reduced, pointer) {
        items.forEachIndexed { i, item ->
            val active = i == selection
            val color = when {
                item.destructive -> danger
                active -> accent
                else -> ink
            }
            if (i > 0 && item.destructive && !items[i-1].destructive)
                Spacer(Modifier.fillMaxWidth().padding(horizontal=10.dp,vertical=4.dp)
                    .height(1.dp).background(ink.copy(.15f)))
            val interaction = remember { MutableInteractionSource() }
            val pressed by interaction.collectIsPressedAsState()
            val focused by interaction.collectIsFocusedAsState()
            val wash = when {
                pressed || focused -> accent.copy(.19f)
                active -> accent.copy(.11f)
                else -> Color.Transparent
            }
            Row(Modifier.fillMaxWidth().heightIn(min=50.dp).clip(RoundedCornerShape(16.dp))
                .background(wash).alpha(if (item.enabled) 1f else .44f)
                .semantics { if (selection != null) selected = active }
                .clickable(interactionSource = interaction, indication = null,
                    enabled = expanded && item.enabled,
                    role = if (selection != null) Role.RadioButton else Role.Button) {
                    dismiss()
                    select(i)
                }.padding(horizontal=12.dp,vertical=8.dp), verticalAlignment=Alignment.CenterVertically) {
                item.icon?.let { icon ->
                    Box(Modifier.size(21.dp).clearAndSetSemantics {}, contentAlignment=Alignment.Center) {
                        icon(color)
                    }
                    Spacer(Modifier.width(12.dp))
                }
                BasicText(item.label, Modifier.weight(1f), maxLines=2, overflow=TextOverflow.Ellipsis,
                    style=TextStyle(fontSize=15.sp,color=color,
                        fontWeight=if (active) FontWeight.SemiBold else FontWeight.Medium))
                if (active) Canvas(Modifier.size(18.dp)) {
                    val join = Offset(size.width*.39f, size.height*.74f)
                    drawLine(color, Offset(size.width*.13f,size.height*.50f), join,2.2.dp.toPx(), StrokeCap.Round)
                    drawLine(color, join, Offset(size.width*.90f,size.height*.24f),2.2.dp.toPx(), StrokeCap.Round)
                }
            }
        }
    }
}
