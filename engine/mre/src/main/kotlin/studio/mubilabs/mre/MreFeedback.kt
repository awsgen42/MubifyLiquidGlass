package studio.mubilabs.mre

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** [label] is the accessible name. The icon receives the resolved foreground color. */
data class MreToolbarAction(
    val label: String,
    val active: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
    val icon: @Composable (Color) -> Unit
) {
    init { require(label.isNotBlank()) }
}

/** A centered glass rail. Narrow windows scroll the row instead of shrinking touch targets. */
@Composable
fun MreFloatingToolbar(
    actions: List<MreToolbarAction>, modifier: Modifier = Modifier,
    dark: Boolean = false, reducedMotion: Boolean = false
) {
    require(actions.size in 3..5) { "Expected three to five actions" }
    val target = 10.dp + 54.dp * actions.size
    val width by animateDpAsState(target,
        animationSpec = if (reducedMotion) snap() else spring(dampingRatio = .88f, stiffness = 520f),
        label = "Toolbar width")
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(Modifier.width(if (reducedMotion) target else width)
            .overlayGlass(dark, 32.dp).padding(5.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.Center) {
            actions.forEachIndexed { index, item ->
                key(index, item.label) { ToolbarButton(item, dark, reducedMotion) }
            }
        }
    }
}

@Composable
private fun ToolbarButton(item: MreToolbarAction, dark: Boolean, reduced: Boolean) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val focused by interactions.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (pressed && !reduced) .91f else 1f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = .69f, stiffness = 700f),
        label = "Tool press")
    val ink = if (dark) Color.White else Color(0xFF0E203B)
    val accent = if (dark) Color(0xFF9BCDFF) else Color(0xFF005AC6)
    val fill = when {
        item.active -> if (pressed) Color(0xFF074CB7) else Color(0xFF1068EA)
        pressed -> accent.copy(.19f)
        else -> Color.Transparent
    }
    // Keep the hit area fixed when the visual part compresses.
    Box(Modifier.size(54.dp).semantics {
        contentDescription = item.label
        selected = item.active
    }.clickable(interactionSource = interactions, indication = null, enabled = item.enabled,
        role = Role.Button, onClick = item.onClick)
        .then(if (focused) Modifier.border(2.dp, accent, CircleShape) else Modifier),
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(46.dp).graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = if (item.enabled) 1f else .4f
        }.background(fill, CircleShape), contentAlignment = Alignment.Center) {
            Box(Modifier.size(23.dp).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                item.icon(if (item.active) Color.White else ink)
            }
        }
    }
}

private data class Notice(val text: String, val action: String?, val error: Boolean, val id: Long)

/**
 * In-app feedback. Retain this composable and set [message] to null to animate out.
 * Increment [eventId] to replace a notice with another that has the same text.
 * The owner clears its notice in [onDismissRequest]. An action dismisses the old
 * notice before calling [onAction], which may display a new one.
 */
@Composable
fun MreToast(
    message: String?, onDismissRequest: () -> Unit, modifier: Modifier = Modifier,
    actionLabel: String? = null, onAction: (() -> Unit)? = null, error: Boolean = false,
    dark: Boolean = false, reducedMotion: Boolean = false,
    durationMillis: Long = 4500L, eventId: Long = 0L
) {
    require(durationMillis > 0L)
    val current = message?.let {
        require(it.isNotBlank())
        require((actionLabel == null) == (onAction == null) && actionLabel?.isBlank() != true)
        Notice(it, actionLabel, error, eventId)
    }
    var retained by remember { mutableStateOf<Notice?>(null) }
    val notice = current ?: retained ?: return
    val progress = remember { Animatable(if (reducedMotion) 1f else 0f) }
    LaunchedEffect(current, reducedMotion) {
        if (current != null) {
            retained = current
            if (reducedMotion) progress.snapTo(1f)
            else {
                progress.snapTo(minOf(progress.value, .66f))
                progress.animateTo(1f, spring(dampingRatio = .8f, stiffness = 490f))
            }
        } else {
            if (!reducedMotion) progress.animateTo(0f, tween(140))
            retained = null
        }
    }
    val timeout = LocalAccessibilityManager.current?.calculateRecommendedTimeoutMillis(
        durationMillis, containsIcons = true, containsText = true, containsControls = notice.action != null
    ) ?: durationMillis
    val latestDismiss by rememberUpdatedState(onDismissRequest)
    var handled by remember(current) { mutableStateOf(false) }
    fun finish(action: (() -> Unit)? = null): Boolean {
        if (current == null || handled) return false
        handled = true
        latestDismiss()
        action?.invoke()
        return true
    }
    LaunchedEffect(current, timeout) {
        if (current != null) {
            delay(timeout)
            finish()
        }
    }
    val enabled = current != null && !handled
    val status = if (enabled) Modifier.semantics {
        liveRegion = LiveRegionMode.Polite
        dismiss { finish() }
    } else Modifier.clearAndSetSemantics {}
    Box(modifier, contentAlignment = Alignment.Center) {
        Row(Modifier.widthIn(max = 360.dp).graphicsLayer {
            val t = progress.value
            alpha = t.coerceIn(0f, 1f)
            translationY = (1f - t) * 18.dp.toPx()
        }.overlayGlass(dark, 28.dp).then(status).heightIn(min = 56.dp)
            .padding(start = 16.dp, end = if (notice.action == null) 18.dp else 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            NoticeMark(notice.error)
            Spacer(Modifier.width(10.dp))
            BasicText(notice.text, Modifier.weight(1f, fill = false), maxLines = 3,
                overflow = TextOverflow.Ellipsis, style = TextStyle(
                    color = if (dark) Color.White else Color(0xFF0E203B),
                    fontSize = 15.sp, fontWeight = FontWeight.Medium))
            if (notice.action != null) {
                val accent = if (dark) Color(0xFF9BCDFF) else Color(0xFF005AC6)
                val interactions = remember(notice) { MutableInteractionSource() }
                val focused by interactions.collectIsFocusedAsState()
                val pressed by interactions.collectIsPressedAsState()
                Spacer(Modifier.width(6.dp))
                Box(Modifier.widthIn(min = 48.dp, max = 110.dp).heightIn(min = 48.dp)
                    .background(if (pressed || focused) accent.copy(.17f) else Color.Transparent, CircleShape)
                    .clickable(interactionSource = interactions, indication = null, enabled = enabled,
                        role = Role.Button) { finish(onAction) }
                    .padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    BasicText(notice.action, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = accent, fontSize = 15.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

@Composable
private fun NoticeMark(error: Boolean) {
    Canvas(Modifier.size(22.dp)) {
        val d = size.minDimension
        drawCircle(if (error) Color(0xFFCA3341) else Color(0xFF087C59))
        fun line(a: Float, b: Float, x: Float, y: Float) =
            drawLine(Color.White, Offset(d * a, d * b), Offset(d * x, d * y), d * .095f, StrokeCap.Round)
        if (error) {
            line(.5f, .26f, .5f, .55f)
            drawCircle(Color.White, d * .06f, Offset(d * .5f, d * .73f))
        } else {
            line(.26f, .51f, .43f, .68f)
            line(.43f, .68f, .75f, .34f)
        }
    }
}
