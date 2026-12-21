package studio.mubilabs.glasslab

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import studio.mubilabs.glass.live.LiquidGlassIconButton
import studio.mubilabs.glass.live.glassAccent
import kotlin.math.roundToInt

internal enum class LabTarget(val title: String, val aliases: String, val item: Int = 0) {
    LENS("Glass lens", "backdrop waves magnifier"),
    SHAPE("Lens shape", "orb pill tile"),
    OPTIONS("Glass settings", "reset menu options"),
    PRISM("Prism RGB", "rainbow dispersion"),
    HEADER_BLUR("Header blur", "title top bar toolbar clarity frost"),
    NAV_BLUR("Nav blur", "navigation bar dock background frost"),
    BUBBLE_BLUR("Bubble blur", "glass bubble selection indicator pill lens"),
    BENDING("Glass bending", "bend distortion curve icons text swipe shape"),
    REFRACTION("Refraction", "refract edge glass light background refrection"),
    CLARITY("Clarity", "sharpness diffusion"),
    TINT("Glass tint", "opacity transparency"),
    TILT("Tilt reflections", "sensor gyroscope"),
    WIDTH("Bubble width", "size horizontal controls nav width"),
    HEIGHT("Bubble height", "size vertical controls nav height"),
    STRETCH("Bubble stretch", "nav bubble width expansion elasticity swell"),
    SPEED("Animation speed", "controls duration tempo rebound transition"),
    REDUCE("Reduce motion", "animation"),
    FRAMES("Frame check", "fps performance speed"),
    MESSAGES("Message preview", "palette chat", 1),
    GRID("Grid test", "lines", 2)
}

// The settings live together in a single lazy item. Resolve their actual positions at
// selection time so line wrapping, font scale and sensor status do not change the result.
internal class FinderAnchors {
    private val points = mutableMapOf<LabTarget, LayoutCoordinates>()
    fun mark(target: LabTarget) = Modifier.onPlaced { points[target] = it }

    suspend fun show(target: LabTarget, list: LazyListState, header: Int, reduce: Boolean) {
        val offset = when {
            target.item != 0 -> -header
            target == LabTarget.LENS -> 0
            else -> {
                if (points[target]?.isAttached != true || points[LabTarget.LENS]?.isAttached != true) {
                    list.scrollToItem(0)
                    withFrameNanos { }
                }
                val start = points[LabTarget.LENS]?.takeIf { it.isAttached } ?: return
                val row = points[target]?.takeIf { it.isAttached } ?: return
                start.localPositionOf(row, Offset.Zero).y.roundToInt() - header
            }
        }
        if (reduce) list.scrollToItem(target.item, offset)
        else list.animateScrollToItem(target.item, offset)
    }
}

@Composable
internal fun FinderButton(list: LazyListState, anchors: FinderAnchors, dark: Boolean, reduce: Boolean) {
    var open by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val header = with(LocalDensity.current) { 96.dp.roundToPx() }
    // The resting glass is inset within its touch target by the shared bubble animation.
    LiquidGlassIconButton("Search controls", { open = true }, Modifier.size(69.dp), dark = dark, reducedMotion = reduce) {
        Canvas(Modifier.size(30.dp)) {
            val u = size.width / 30
            val ink = if (dark) Color.White else Color.Black
            val cut = if (dark) Color.Black else Color.White
            fun p(x: Float, y: Float) = Offset(x*u, y*u)
            drawLine(ink,p(10.5f, 3f),p(19.5f, 3f),1.6f*u,StrokeCap.Round)
            drawLine(ink,p(8f, 6.2f),p(22f, 6.2f),1.7f*u,StrokeCap.Round)
            drawRoundRect(ink,p(4.8f, 8.6f),Size(20.4f*u,20.4f*u),CornerRadius(4.4f*u))
            drawCircle(cut,4.35f*u,p(13.8f,17.5f),style = Stroke(1.8f*u))
            drawLine(cut,p(17f,20.7f),p(20.5f,24.2f),2f*u,StrokeCap.Round)
        }
    }
    if (open) ControlFinder(dark, close = { open = false }) { target ->
        open = false
        scope.launch { anchors.show(target, list, header, reduce) }
    }
}

@Composable
private fun ControlFinder(dark: Boolean, close: () -> Unit, choose: (LabTarget) -> Unit) {
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var query by rememberSaveable { mutableStateOf("") }
        val term = query.trim()
        // Prefer an actual setting name to a related keyword. For example,
        // the keyboard Search action for "width" should open Bubble width.
        val results = remember(term) {
            LabTarget.entries.filter {
                it.title.contains(term, ignoreCase = true) || it.aliases.contains(term, ignoreCase = true)
            }.sortedByDescending { it.title.contains(term, ignoreCase = true) }
        }
        val input = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        fun open(target: LabTarget) {
            keyboard?.hide()
            choose(target)
        }
        val ink = if (dark) Color.White else Color(0xff121317)
        val secondary = if (dark) Color(0xffbec0c8) else Color(0xff64666e)
        val accent = glassAccent(dark)
        val surface = if (dark) Color(0xff202126) else Color(0xfffefefe)
        val shape = RoundedCornerShape(30.dp)
        val body = TextStyle(color = ink, fontSize = 16.sp, lineHeight = 21.sp)
        Column(Modifier.widthIn(max = 448.dp).fillMaxWidth(.91f).heightIn(max = 410.dp)
            .onPreviewKeyEvent {
                if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                    close()
                    true
                } else false
            }
            .shadow(18.dp,shape).background(surface, shape).padding(10.dp)) {
            Row(Modifier.fillMaxWidth().background(ink.copy(.065f), RoundedCornerShape(22.dp)),
                verticalAlignment = Alignment.CenterVertically) {
                Canvas(Modifier.padding(start = 15.dp).size(19.dp)) {
                    val u = size.width / 19
                    drawCircle(secondary, 6.6f*u, Offset(7.7f*u,7.7f*u),style=Stroke(1.9f*u))
                    drawLine(secondary, Offset(12.8f*u,12.8f*u), Offset(18f*u,18f*u),2f*u,StrokeCap.Round)
                }
                BasicTextField(query, { query = it }, singleLine = true,
                    modifier = Modifier.weight(1f).padding(horizontal=10.dp, vertical=10.dp)
                        .focusRequester(input).semantics { contentDescription = "Find a control" },
                    textStyle = body, cursorBrush = SolidColor(accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { results.firstOrNull()?.let { open(it) } }),
                    decorationBox = { field ->
                        Box {
                            if (query.isEmpty()) BasicText("Search controls", style = body.copy(color=secondary), maxLines=1)
                            field()
                        }
                    })
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(24.dp))
                    .clickable(role = Role.Button) { close() }
                    .semantics { contentDescription = "Close search" }, contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(22.dp)) {
                        drawCircle(secondary.copy(.20f))
                        val d = Offset(size.width*.17f,size.height*.17f)
                        val e = Offset(d.x,-d.y)
                        for (v in listOf(d,e)) drawLine(ink,center-v,center+v,1.6.dp.toPx(),StrokeCap.Round)
                    }
                }
            }
            key(term) {
                Column(Modifier.fillMaxWidth().padding(top = 6.dp).verticalScroll(rememberScrollState())) {
                    if (results.isEmpty()) BasicText("No matching controls", Modifier.padding(18.dp), style=body.copy(color=secondary))
                    for (result in results) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp)
                            .clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { open(result) }
                            .semantics { contentDescription = "Jump to ${result.title}" }
                            .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            BasicText(result.title, Modifier.weight(1f).clearAndSetSemantics { },
                                style = body.copy(fontWeight = FontWeight.Medium))
                            BasicText("↗", Modifier.clearAndSetSemantics { }, style = body.copy(color = accent))
                        }
                    }
                }
            }
        }
        LaunchedEffect(input) { input.requestFocus() }
    }
}
