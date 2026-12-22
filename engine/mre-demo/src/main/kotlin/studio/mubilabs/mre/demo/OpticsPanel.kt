package studio.mubilabs.mre.demo

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import studio.mubilabs.mre.MreOptics
import kotlin.math.abs
import kotlin.math.roundToInt

internal val opticalState = listSaver<MreOptics, Float>(
    save = { listOf(it.refraction, it.magnification, it.prism, it.stretch) },
    restore = { MreOptics(it[0],it[1],it[2],it[3]) }
)
private val names = listOf("Refraction","Magnification","Prism RGB","Stretch")
private val tips = listOf("Bends the background at the edges.",
    "Enlarges the view inside the glass.",
    "Swipe to separate colours at the rim.",
    "Hold or swipe to stretch the glass.")
private val presets = listOf(
    "Clear" to MreOptics(.35f,.25f,0f,.65f),
    "Natural" to MreOptics(),
    "Vivid" to MreOptics(1.34f,1.3f,1.5f,1.24f)
)

@Composable
internal fun OpticsPanel(settings: MreOptics, dark: Boolean, reduced: Boolean, change: (MreOptics) -> Unit) {
    var index by rememberSaveable { mutableIntStateOf(0) }
    val value = when (index) {
        0 -> settings.refraction
        1 -> settings.magnification
        2 -> settings.prism
        else -> settings.stretch
    }
    val accent = if (dark) Color(0xFF91CAFF) else Color(0xFF095DD2)
    val ink = if (dark) Color(0xFFF4F7FF) else Color(0xFF101A30)
    val muted = if (dark) Color(0xFFB3C6DB) else Color(0xFF4E6179)
    val plate = if (dark) Color(0xFF171F30) else Color.White
    val line = if (dark) Color(0xFF344056) else Color(0xFFE0E8F2)
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().background(plate,shape).border(1.dp,line,shape)
        .padding(horizontal=16.dp,vertical=10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            Label("Optics",ink,17,FontWeight.Bold,Modifier.weight(1f))
            presets.forEach { (name, preset) ->
                val active = settings == preset
                Box(Modifier.clip(CircleShape)
                    .selectable(active,role=Role.RadioButton) { change(preset) }
                    .heightIn(min=44.dp), contentAlignment=Alignment.Center) {
                    Label(name, if(active) accent else muted, 12, FontWeight.SemiBold,
                        Modifier.background(if(active) accent.copy(.11f) else Color.Transparent, CircleShape)
                            .padding(horizontal=9.dp,vertical=6.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().selectableGroup(),verticalAlignment=Alignment.CenterVertically) {
            listOf("Bend","Lens","RGB","Stretch").forEachIndexed { i, name ->
                val active = i == index
                Box(Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(12.dp))
                    .selectable(active, role=Role.Tab) { index=i },contentAlignment=Alignment.Center) {
                    Label(name,if(active)accent else muted,13,FontWeight.SemiBold)
                    Box(Modifier.fillMaxWidth().height(if(active) 2.dp else 1.dp)
                        .align(Alignment.BottomCenter).background(if(active)accent else line))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top=12.dp),verticalAlignment=Alignment.CenterVertically) {
            Label(names[index], ink, 14, FontWeight.SemiBold, Modifier.weight(1f))
            Label("${(value*100).roundToInt()}%",accent,14,FontWeight.Bold)
        }
        GainSlider(names[index],value,accent,line) { v ->
            change(when(index) {
                0 -> settings.copy(refraction=v)
                1 -> settings.copy(magnification=v)
                2 -> settings.copy(prism=v)
                else -> settings.copy(stretch=v)
            })
        }
        Label(if(reduced && index>=2) "Turn off Reduce motion to see this effect." else tips[index],
            muted,12,modifier=Modifier.padding(bottom=4.dp))
    }
}

@Composable
private fun GainSlider(name: String, amount: Float, accent: Color, track: Color, onChange: (Float) -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val emit by rememberUpdatedState(onChange)
    fun update(n: Float): Boolean {
        if (!n.isFinite()) return false
        val next = (n.coerceIn(0f,1.5f)*100f).roundToInt()/100f
        if (next == amount) return false
        emit(next)
        return true
    }
    Canvas(Modifier.fillMaxWidth().height(48.dp)
        .semantics {
            contentDescription = "$name strength"
            progressBarRangeInfo = ProgressBarRangeInfo(amount,0f..1.5f,149)
            stateDescription = "${(amount*100).roundToInt()} percent"
            setProgress { update(it) }
        }
        .onKeyEvent { event ->
            val step = if (rtl) -.05f else .05f
            if(event.type != KeyEventType.KeyDown) false else when(event.key) {
                Key.DirectionRight -> update(amount+step)
                Key.DirectionLeft -> update(amount-step)
                else -> false
            }
        }.focusable().pointerInput(name,rtl) {
            val pad = 12.dp.toPx()
            fun seek(x: Float) {
                val u = ((if(rtl) size.width - x else x) - pad)/(size.width - 2*pad).coerceAtLeast(1f)
                emit((u.coerceIn(0f,1f)*150).roundToInt()/100f)
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                var dragging = false
                while (true) {
                    val touch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (touch.isConsumed) break
                    val delta = touch.position - down.position
                    if (!dragging && abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) > abs(delta.x)) break
                    if (abs(delta.x) > viewConfiguration.touchSlop) dragging = true
                    if (dragging || !touch.pressed) {
                        touch.consume()
                        seek(touch.position.x)
                    }
                    if (!touch.pressed) break
                }
            }
        }) {
        val pad = 12.dp.toPx()
        fun point(v: Float) = Offset(pad + (size.width-2*pad)*(if(rtl) 1f-v else v),center.y)
        val knob=point(amount/1.5f)
        drawLine(track,point(0f),point(1f),6.dp.toPx(),StrokeCap.Round)
        drawLine(accent,point(0f),knob,6.dp.toPx(),StrokeCap.Round)
        drawCircle(Color.White.copy(.8f), 1.6.dp.toPx(),point(2f/3))
        drawCircle(Color.Black.copy(.10f),12.dp.toPx(),knob+Offset(0f,1.dp.toPx()))
        drawCircle(accent,11.dp.toPx(),knob)
        drawCircle(Color.White,8.dp.toPx(),knob)
    }
}

// Popup panels use magnification and edge refraction. Hide the thumb-only controls.
@Composable
internal fun MenuOptics(settings: MreOptics, dark: Boolean, change: (MreOptics) -> Unit) {
    val accent = if (dark) Color(0xFF91CAFF) else Color(0xFF095DD2)
    val ink = if (dark) Color(0xFFF4F7FF) else Color(0xFF101A30)
    val line = if (dark) Color(0xFF344056) else Color(0xFFE0E8F2)
    val plate = if (dark) Color(0xFF171F30) else Color.White
    val shape = RoundedCornerShape(24.dp)
    Row(Modifier.fillMaxWidth().background(plate,shape).border(1.dp,line,shape)
        .padding(horizontal=14.dp,vertical=8.dp).selectableGroup(),verticalAlignment=Alignment.CenterVertically) {
        Label("Optics",ink,16,FontWeight.SemiBold,Modifier.weight(1f))
        presets.forEach { (title,preset) ->
            val active = settings == preset
            Box(Modifier.height(48.dp).clip(CircleShape)
                .selectable(active,role=Role.RadioButton) { change(preset) },
                contentAlignment=Alignment.Center) {
                Label(title, if(active) accent else ink,12,FontWeight.SemiBold,
                    Modifier.background(if(active) accent.copy(.11f) else Color.Transparent,CircleShape)
                        .padding(horizontal=9.dp,vertical=7.dp))
            }
        }
    }
}
