package studio.mubilabs.mre

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

// An overlay popup has its own layout tree. Its origin is pinned to the
// activity window so inline controls and modal panels share one projection.
private object WindowOrigin : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ) = IntOffset.Zero
}

internal fun Modifier.overlayGlass(dark: Boolean, radius: Dp = 28.dp): Modifier = composed {
    val art = LocalArt.current
    val optics = LocalMreOptics.current
    var area by remember { mutableStateOf<Rect?>(null) }
    val mapped = remember(art) {
        {
            val anchor = art?.anchor?.coordinates
            val region = area
            if (art == null || region == null || anchor == null || !anchor.isAttached ||
                anchor.size.width <= 0 || anchor.size.height <= 0) null
            else {
                val offset = region.topLeft - anchor.positionInWindow()
                val sx = art.viewport.width * art.bitmap.width / anchor.size.width
                val sy = art.viewport.height * art.bitmap.height / anchor.size.height
                val x = art.viewport.left * art.bitmap.width + offset.x*sx
                val y = art.viewport.top * art.bitmap.height + offset.y*sy
                Rect(x,y,x+region.width*sx,y+region.height*sy)
            }
        }
    }
    Modifier.onGloballyPositioned { area = Rect(it.positionInWindow(), it.size.toSize()) }
        .shadow(8.dp, RoundedCornerShape(radius), clip=true)
        .menuGlass(dark, art, mapped, optics, radius, overlay=true)
        // Empty padding must be a hit target too. Keep it off the scrim
        // while leaving child gesture consumption to the controls.
        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
}

@Composable
internal fun MreModalHost(
    visible: Boolean, onDismissRequest: () -> Unit, label: String, reducedMotion: Boolean,
    content: @Composable BoxScope.(progress: Float) -> Unit
) {
    require(label.isNotBlank())
    var mounted by remember { mutableStateOf(false) }
    if (!visible && (!mounted || reducedMotion)) {
        if (mounted) SideEffect { mounted = false }
        return
    }
    val transition = remember { Animatable(if (reducedMotion) 1f else 0f) }
    val currentDismiss by rememberUpdatedState(onDismissRequest)
    LaunchedEffect(visible,reducedMotion) {
        if (visible) {
            mounted = true
            if (reducedMotion) transition.snapTo(1f)
            else transition.animateTo(1f, spring(dampingRatio=.86f, stiffness=460f))
        } else {
            transition.animateTo(0f, tween(155))
            mounted = false
        }
    }
    val safe = WindowInsets.safeDrawing.asPaddingValues()
    Popup(popupPositionProvider=WindowOrigin, onDismissRequest={ if (visible) currentDismiss() },
        properties=PopupProperties(focusable=true, dismissOnBackPress=true, dismissOnClickOutside=true)) {
        val t = transition.value.coerceIn(0f,1f)
        Box(Modifier.fillMaxSize().semantics { paneTitle=label }
            .onPreviewKeyEvent {
                if (it.key == Key.Escape) {
                    if (visible && it.type == KeyEventType.KeyDown) currentDismiss()
                    true
                } else !visible
            }) {
            Box(Modifier.matchParentSize().background(Color(0xFF051326).copy(alpha=.36f*t))
                .pointerInput(visible) { detectTapGestures { if (visible) currentDismiss() } })
            Box(Modifier.fillMaxSize().padding(safe)) { content(t) }
            if (!visible) Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent() }
            })
        }
    }
}

/** Confirmation is explicit. Only the owner mutates data and controls [visible]. */
@Composable
fun MreDialog(
    visible: Boolean, onDismissRequest: () -> Unit, title: String, text: String,
    confirmLabel: String, onConfirm: () -> Unit, cancelLabel: String = "Cancel",
    destructive: Boolean = false, dark: Boolean = false, reducedMotion: Boolean = false,
    icon: (@Composable (Color) -> Unit)? = null
) {
    require(text.isNotBlank() && confirmLabel.isNotBlank() && cancelLabel.isNotBlank())
    val ink = if (dark) Color(0xFFF6F9FF) else Color(0xFF101C33)
    val accent = if (destructive) Color(0xFFBE2435) else Color(0xFF075CD8)
    MreModalHost(visible,onDismissRequest,title,reducedMotion) { t ->
        Column(Modifier.align(Alignment.Center).padding(20.dp).widthIn(max=336.dp)
            .fillMaxWidth().graphicsLayer {
                alpha = t
                scaleX = .90f + .10f*t
                scaleY = scaleX
                translationY = (1f-t)*16.dp.toPx()
            }.overlayGlass(dark,30.dp).verticalScroll(rememberScrollState())
            .padding(horizontal=18.dp,vertical=20.dp),
            horizontalAlignment=Alignment.CenterHorizontally) {
            icon?.let {
                Box(Modifier.size(46.dp).background(ink.copy(alpha=.09f), CircleShape),
                    contentAlignment=Alignment.Center) { it(ink) }
                Spacer(Modifier.height(12.dp))
            }
            BasicText(title, style=TextStyle(color=ink, fontSize=21.sp,
                fontWeight=FontWeight.Bold,letterSpacing=(-.5).sp, textAlign=TextAlign.Center))
            BasicText(text,Modifier.padding(horizontal=6.dp,vertical=12.dp),
                style=TextStyle(color=ink.copy(.90f),fontSize=15.sp,lineHeight=21.sp,textAlign=TextAlign.Center))
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                for (primary in listOf(false,true)) {
                    Box(Modifier.weight(1f).heightIn(min=50.dp).clip(CircleShape)
                        .background(if (primary) accent else ink.copy(.10f))
                        .clickable(enabled=visible, role=Role.Button,
                            onClick=if (primary) onConfirm else onDismissRequest)
                        .padding(horizontal=8.dp,vertical=10.dp), contentAlignment=Alignment.Center) {
                        BasicText(if (primary) confirmLabel else cancelLabel,
                            style=TextStyle(color=if(primary) Color.White else ink,
                                fontWeight=FontWeight.SemiBold, fontSize=15.sp, textAlign=TextAlign.Center))
                    }
                }
            }
        }
    }
}
