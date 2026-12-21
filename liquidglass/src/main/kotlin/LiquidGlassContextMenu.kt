package studio.mubilabs.glass.live

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.roundToInt

/** Icons are decorative. Each action supplies one accessible button. */
data class GlassMenuAction(
    val label: String,
    val onClick: () -> Unit,
    val icon: (@Composable (Color) -> Unit)? = null,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val dividerBefore: Boolean = false
)

/** Anchor and menu use the same local coordinate system. */
internal fun menuPosition(frame: IntSize, popup: IntSize, anchor: Rect, gap: Int, margin: Int): IntOffset {
    val maxX = (frame.width - margin - popup.width).coerceAtLeast(margin)
    val maxY = (frame.height - margin - popup.height).coerceAtLeast(margin)
    val x = (anchor.center.x - popup.width * .5f).roundToInt().coerceIn(margin, maxX)
    val below = anchor.bottom.roundToInt() + gap
    val above = anchor.top.roundToInt() - gap - popup.height
    val y = when {
        // Bias toward the roomier side when the trigger is below center.
        below <= maxY && above >= margin && anchor.center.y > frame.height*.5f -> above
        below <= maxY -> below
        above >= margin -> above
        anchor.center.y <= frame.height / 2f -> maxY
        else -> margin
    }
    return IntOffset(x, y.coerceIn(margin, maxY))
}

// Find the closest point on the rounded panel, including a trigger that
// projects onto a corner. Use physical coordinates for both layout directions.
internal fun menuPivot(size: IntSize, trigger: Offset, radius: Float): Offset {
    val r = minOf(radius, size.width * .5f, size.height * .5f).coerceAtLeast(0f)
    val core = Offset(trigger.x.coerceIn(r, size.width - r),
        trigger.y.coerceIn(r, size.height - r))
    val vector = trigger - core
    // On a straight edge, clamp exactly rather than normalize a single axis
    // and introduce rounding error just beyond the panel.
    if (vector.x == 0f || vector.y == 0f) {
        return Offset(trigger.x.coerceIn(0f, size.width.toFloat()),
            trigger.y.coerceIn(0f, size.height.toFloat()))
    }
    val distance = vector.getDistance()
    return if (distance <= r) trigger else core + vector * (r / distance)
}

// The shadow and surface have the same animated geometry. No scaling is
// applied to the captured scene, glyphs, corners or touch targets.
private fun Modifier.menuDepth(
    dark: Boolean, phase: State<Float>, opacity: State<Float>
) = drawWithCache {
    val penumbra = Array(5) { Stroke((it+1)*3.4.dp.toPx()) }
    val fall = 4.dp.toPx()
    val alpha = if (dark) .063f else .035f
    onDrawWithContent {
        val visible = opacity.value.coerceIn(0f,1f)
        if (visible == 0f) return@onDrawWithContent
        val corner = CornerRadius(minOf(menuBubbleRadius(phase.value).dp.toPx(),size.minDimension*.5f))
        for (i in penumbra.indices) {
            val depth = (i + 1f) / penumbra.size
            drawRoundRect(Color.Black, Offset(0f, fall*depth), size, corner,
                alpha = visible*alpha*(1.12f-depth), style = penumbra[i])
        }
        drawContent()
    }
}.graphicsLayer { alpha = opacity.value.coerceIn(0f,1f) }

private fun Modifier.menuSurface(dark: Boolean, phase: State<Float>) = drawWithCache {
    val wash = Brush.verticalGradient(if (dark) listOf(
        Color(0x2DFFFFFF), Color(0x0CFFFFFF), Color(0x13050505), Color(0x1F000000)
    ) else listOf(Color(0x45FFFFFF), Color(0x19FFFFFF), Color(0x20FFFFFF), Color(0x36FFFFFF)))
    val gleam = Brush.linearGradient(
        0f to Color.White.copy(alpha = .95f), .17f to Color.White.copy(alpha=.66f),
        .43f to Color.White.copy(alpha=.13f), .68f to Color.Black.copy(alpha=.10f),
        .88f to Color.White.copy(alpha=.62f),1f to Color.White.copy(alpha=.94f))
    val cut = Brush.linearGradient(0f to Color.White.copy(alpha=.10f),
        .47f to Color.Black.copy(alpha=if (dark) .26f else .13f),
        1f to Color.White.copy(alpha=.44f))
    val u = 1.dp.toPx()
    val offset = Offset(u,u)
    val innerOffset = Offset(2.6f*u,2.6f*u)
    val bounds = Size((size.width-2*u).coerceAtLeast(0f),(size.height-2*u).coerceAtLeast(0f))
    val interior = Size((size.width-5.2f*u).coerceAtLeast(0f),(size.height-5.2f*u).coerceAtLeast(0f))
    val line = Stroke(1.15f*u)
    val hairline = Stroke(.76f*u)
    val flash = Stroke(1.65f*u)
    val sweep = Brush.linearGradient(
        .06f to Color.Transparent, .36f to Color.White.copy(alpha=if (dark) .063f else .16f),
        .54f to Color.White.copy(alpha=.008f), .96f to Color.Transparent,
        start=Offset.Zero,end=Offset(size.width,size.height*.74f))
    onDrawBehind {
        val t = phase.value.coerceIn(0f,1f)
        val r = (menuBubbleRadius(t)*u-u).coerceIn(0f,bounds.minDimension*.5f)
        drawRect(wash)
        drawRect(sweep)
        drawRoundRect(gleam,offset,bounds,CornerRadius(r),style=line)
        drawRoundRect(cut,innerOffset,interior,CornerRadius((r-1.6f*u).coerceAtLeast(0f)),style=hairline)
        if (r > 0f) {
            val shine = .52f+.43f*(1f-t*t)
            drawArc(Color.White,193f+t*19f,57f,false,offset,
                Size(r*2f,r*2f),alpha=shine,style=flash)
            drawArc(Color.White,13f+t*15f,48f,false,
                Offset(size.width-2*r-u,size.height-2*r-u),Size(r*2f,r*2f),
                alpha=shine*.83f,style=line)
        }
    }
}
// Only this small subtree observes the animated radius in composition. The
// action list is measured once at its final width, then revealed through a mask.
@Composable
private fun BubblePlate(dark: Boolean, phase: State<Float>, opacity: State<Float>) {
    val host = GlassLighting.current
    val clarity = menuClarity(LocalClarity.current)
    val style = LocalGlassControls.current
    val solid = LocalSolid.current
    val intensity = if (style.shared && !solid && !host.reduced) LocalPrism.current else 0f
    val motion = rememberPrismMotion(phase, intensity, style.speed) {
        // Motion of the near corner reverses on dismissal or interruption.
        Offset(78f * phase.value * style.widthScale, 54f * phase.value * style.heightScale)
    }
    CompositionLocalProvider(GlassLighting provides host.copy(tint = host.tint * .56f)) {
        GlassClarity(clarity) {
            GlassPlate(Modifier.menuDepth(dark, phase, opacity), dark,
                menuBubbleRadius(phase.value).dp, .95f, .032f, {
                    if (!solid) Box(Modifier.matchParentSize().menuSurface(dark,phase))
                }, prism = if (intensity > 0f) motion else null, menu = true)
        }
    }
}

// Draw a limited, quickly narrowing liquid connection between the contact
// point and the near shoulder. Four tangent controls avoid a straight stalk.
private fun Modifier.menuBridge(
    origin: State<Offset>, anchor: Rect, panel: State<MenuBubble>,
    dark: Boolean, phase: State<Float>, opacity: State<Float>, strain: Float
) = drawWithCache {
    val path = Path()
    val edge = Stroke(.8.dp.toPx())
    val base = if (dark) Color(0xFF303030) else Color(0xFFFAFAFA)
    val reach = 62.dp.toPx()
    val radius = (minOf(anchor.width,anchor.height)*.5f).coerceIn(14.dp.toPx(),24.dp.toPx())
    onDrawBehind {
        val t = phase.value
        if (anchor.isEmpty || t <= .035f || t >= .83f) return@onDrawBehind
        val originPoint = anchor.center-origin.value
        val bubble = panel.value
        val delta = bubble.center - originPoint
        val length = delta.getDistance()
        if (length < radius*.8f) return@onDrawBehind
        val axis = delta/length
        val normal = Offset(-axis.y,axis.x)
        val growth = glassRamp(.035f,.30f,t)
        val neck = 1f - glassRamp(.37f,.83f,t)
        val strength = growth * neck * opacity.value.coerceIn(0f,1f) * strain.coerceIn(0f,1f)
        val tail = originPoint + axis*(radius*(.63f + .35f*(1f-neck)))
        val front = originPoint + axis*minOf(length,reach)
        val start = normal*(radius*.70f*neck)
        val end = normal*(radius*1.36f*neck)
        val arc = (front-tail)*.54f
        val p0=tail+start
        val p1=tail+arc
        val p2=front-arc+end*.44f
        val p3=front+end
        val p4=front-end
        val p5=front-arc-end*.44f
        val p6=tail-start
        path.reset()
        path.moveTo(p0.x,p0.y)
        path.cubicTo(p1.x,p1.y,p2.x,p2.y,p3.x,p3.y)
        path.lineTo(p4.x,p4.y)
        path.cubicTo(p5.x,p5.y,p1.x,p1.y,p6.x,p6.y)
        path.close()
        drawPath(path,base,alpha=.76f*strength)
        drawPath(path,Color.White,alpha=.45f*strength,style=edge)
    }
}

/**
 * Mount as the final child in LiveGlassScene.controls, outside scrolling content.
 * Pass anchor bounds from boundsInRoot(). The overlay stays in the same scene
 * so the panel can sample the live backdrop. Keep it mounted through dismissal.
 */
@Composable
fun LiquidGlassContextMenu(
    expanded: Boolean,
    anchor: Rect,
    items: List<GlassMenuAction>,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = false,
    reducedMotion: Boolean = false,
    title: String = "Options"
) {
    val still = reducedMotion || GlassLighting.current.reduced
    val style = LocalGlassControls.current
    val rate = style.speed
    val bend = if (style.shared) LocalGlassBending.current else 1f
    val strain = style.gain * (.45f + .55f * bend)
    val open = expanded && items.isNotEmpty()
    val transition = updateTransition(open, label = "Glass menu")
    val phase = transition.animateFloat(transitionSpec = {
        when {
            still -> snap()
            targetState -> spring(.715f, 410f * rate * rate, .001f)
            else -> tween((190f / rate).roundToInt(), easing = FastOutSlowInEasing)
        }
    }, label = "Reveal") { if (it) 1f else 0f }
    val opacity = transition.animateFloat(transitionSpec = {
        when {
            still -> snap()
            targetState -> tween((90f / rate).roundToInt(), easing = LinearOutSlowInEasing)
            else -> tween((182f / rate).roundToInt(), easing = FastOutLinearInEasing)
        }
    }, label = "Menu opacity") { if (it) 1f else 0f }
    if (!transition.currentState && !transition.targetState && !transition.isRunning) return
    val dismiss by rememberUpdatedState(onDismissRequest)
    var handled by remember(open) { mutableStateOf(false) }
    fun close(action: (() -> Unit)? = null) {
        if (!open || handled) return
        handled = true
        dismiss()
        action?.invoke()
    }
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(enabled = open) { close() }
    }
    val origin = remember { mutableStateOf(Offset.Zero) }
    val panel = remember { mutableStateOf(MenuBubble(0,0,0,0)) }
    val settled = remember { mutableStateOf(IntOffset.Zero) }
    val sizeChange = remember { mutableStateOf(Offset.Zero) }
    val sign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val first = remember { FocusRequester() }
    val activeIndex = items.indexOfFirst { it.enabled }
    val keyboard = LocalInputModeManager.current.inputMode == InputMode.Keyboard
    // Do not let an invisible action steal the second tap of a double-tap.
    val revealed by remember(phase) { derivedStateOf { phase.value >= .62f } }
    LaunchedEffect(open, activeIndex, revealed) {
        if (open && revealed && activeIndex >= 0) first.requestFocus()
    }
    Box(modifier.fillMaxSize().onGloballyPositioned { origin.value = it.positionInRoot() }
        .onPreviewKeyEvent {
            if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                close()
                true
            } else false
        }) {
        Box(Modifier.matchParentSize().drawWithContent {
            drawRect(Color.Black, alpha = opacity.value.coerceIn(0f,1f) * if (dark) .34f else .21f)
        }.semantics { contentDescription = "Dismiss menu" }
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { close() })
        Layout(modifier = Modifier.matchParentSize()
            .menuBridge(origin,anchor,panel,dark,phase,opacity,strain), content = {
            BubblePlate(dark,phase,opacity)
            Column(Modifier.fillMaxWidth().semantics {
                paneTitle = title
                isTraversalGroup = true
                dismiss { close(); true }
            }.focusGroup().drawWithCache {
                val mask = Path()
                onDrawWithContent {
                    val t = phase.value
                    if (t <= .58f) return@onDrawWithContent
                    val body = panel.value
                    val position = settled.value
                    val x = (body.left-position.x).toFloat()
                    val y = (body.top-position.y).toFloat()
                    val radius = CornerRadius(minOf(menuBubbleRadius(t).dp.toPx(),body.width*.5f,body.height*.5f))
                    mask.reset()
                    mask.addRoundRect(RoundRect(x,y,x+body.width,y+body.height,radius))
                    clipPath(mask) { this@onDrawWithContent.drawContent() }
                }
            }.graphicsLayer {
                val amount = glassRamp(.58f,.955f,phase.value)
                alpha = amount * opacity.value.coerceIn(0f,1f)
                val offset = panel.value.center - Offset(settled.value.x + size.width*.5f,
                    settled.value.y + size.height*.5f)
                // Move the foreground as a unit. Only the gaps between items
                // compress. Glyph paths and strokes keep their original size.
                translationX = offset.x
                translationY = offset.y
            }.verticalScroll(rememberScrollState()).padding(6.dp)) {
                items.forEachIndexed { index, item ->
                    if (index != 0 && item.dividerBefore) {
                        Box(Modifier.fillMaxWidth().graphicsLayer {
                            alpha = glassRamp(.90f,1f,phase.value)
                            translationY = sizeChange.value.y*(index.toFloat()/items.size-.5f)
                        }.padding(horizontal = 11.dp, vertical = 4.dp)
                            .height(1.dp).background(if (dark) Color(0x31FFFFFF) else Color(0x26000000)))
                    }
                    val focus = if (index == activeIndex) Modifier.focusRequester(first) else Modifier
                    MenuRow(item, dark, keyboard, still, open && revealed,
                        focus.graphicsLayer {
                            val delta = sizeChange.value
                            translationY = delta.y * ((index + .5f)/items.size - .5f)
                        }, sizeChange, sign
                    ) { close(item.onClick) }
                }
            }
        }) { children, constraints ->
            val frame = IntSize(constraints.maxWidth, constraints.maxHeight)
            val margin = minOf(12.dp.roundToPx(),frame.width / 8,frame.height / 8)
            val width = minOf((270f * style.widthScale).dp.roundToPx(), frame.width - 2*margin)
            val child = children[1].measure(
                Constraints(minWidth = width, maxWidth = width, maxHeight = frame.height - 2*margin))
            val target = IntSize(child.width, child.height)
            val local = anchor.translate(-origin.value)
            val gap = 9.dp.roundToPx()
            val position = menuPosition(frame,target,local,gap,margin)
            val bubble = menuBubble(frame,target,local,phase.value,density,margin,gap,
                style.widthScale,style.heightScale,strain)
            val surface = children[0].measure(Constraints.fixed(bubble.width,bubble.height))
            layout(frame.width,frame.height) {
                panel.value = bubble
                settled.value = position
                sizeChange.value = Offset((bubble.width-child.width).coerceAtMost(0).toFloat(),
                    (bubble.height-child.height).coerceAtMost(0).toFloat())
                surface.place(bubble.left,bubble.top)
                child.place(position.x,position.y)
            }
        }
    }
}

@Composable
private fun MenuRow(
    item: GlassMenuAction, dark: Boolean, keyboard: Boolean, still: Boolean, open: Boolean,
    modifier: Modifier, sizeChange: State<Offset>, sign: Float, action: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var focused by remember { mutableStateOf(false) }
    val ink = when {
        item.destructive -> if (dark) Color(0xFFFF8989) else Color(0xFFB12630)
        dark -> Color(0xFFFAFAFA)
        else -> Color(0xFF141414)
    }.copy(alpha = if (item.enabled) 1f else .40f)
    val style = LocalGlassControls.current
    val rate = style.speed
    val selected = open && item.enabled && (pressed || (focused && keyboard))
    val lift = animateFloatAsState(if (selected) 1f else 0f,
        when {
            still -> snap()
            selected -> tween((72f / rate).roundToInt(), easing = LinearOutSlowInEasing)
            else -> spring(.88f, 730f * rate * rate)
        }, label = "Option highlight")
    Row(modifier.fillMaxWidth().heightIn(min = (49f * style.heightScale).coerceAtLeast(48f).dp).clip(RoundedCornerShape(18.dp))
        .drawWithCache {
            val keyFocus = focused && keyboard
            val stroke = Stroke(if (keyFocus) 3.dp.toPx() else 1.6.dp.toPx())
            val base = if (dark) Color.White else Color.Black
            val corner = CornerRadius(18.dp.toPx())
            onDrawWithContent {
                val p = lift.value.coerceIn(0f, 1f)
                if (p > 0f) {
                    drawRect(base, alpha = p * if (dark) .15f else .095f)
                    drawRoundRect(if (keyFocus) base else Color.White, cornerRadius = corner,
                        alpha = p * if (keyFocus) .82f else .47f, style = stroke)
                }
                drawContent()
            }
        }.onFocusChanged { focused = it.isFocused }
        .clickable(interaction, null, enabled = open && item.enabled, role = Role.Button, onClick = action)
        .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicText(item.label, modifier = Modifier.weight(1f).graphicsLayer {
            translationX = -.5f * sign * sizeChange.value.x
        }, style = TextStyle(
            fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Medium, color = ink),
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        item.icon?.let { icon ->
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(22.dp).clearAndSetSemantics {}.graphicsLayer {
                translationX = .5f * sign * sizeChange.value.x
                val scale = if (still || keyboard) 1f else 1f - lift.value * .067f * style.gain
                scaleX = scale
                scaleY = scale
            }, contentAlignment = Alignment.Center) {
                icon(ink)
            }
        }
    }
}
