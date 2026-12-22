package studio.mubilabs.mre.demo

import androidx.compose.foundation.*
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studio.mubilabs.mre.*

private data class HarborScene(
    val dusk: Boolean = false, val title: Boolean = true, val saved: Boolean = false,
    val zoom: Boolean = false, val grid: Boolean = false, val shortcut: Boolean = false
)
private val harborSaver = listSaver<HarborScene, Boolean>(
    save = { listOf(it.dusk, it.title, it.saved, it.zoom, it.grid, it.shortcut) },
    restore = { HarborScene(it[0], it[1], it[2], it[3], it[4], it[5]) }
)
private data class Feedback(val text: String, val previous: HarborScene?, val error: Boolean = false)
private enum class Modal { Options, Reset }
private enum class HarborIcon { Tune, Star, Moon, Sun, Reset, Grid }

@Composable
private fun HarborGlyph(icon: HarborIcon, ink: Color, filled: Boolean = false) {
    Canvas(Modifier.size(24.dp)) {
        scale(size.minDimension/24f, pivot=Offset.Zero) {
            val stroke = Stroke(1.9f,cap=StrokeCap.Round,join=StrokeJoin.Round)
            fun line(a: Int,b: Int,c: Int,d: Int) = drawLine(ink,Offset(a.toFloat(),b.toFloat()),
                Offset(c.toFloat(),d.toFloat()),1.9f,StrokeCap.Round)
            when (icon) {
                HarborIcon.Tune -> {
                    line(2,7,5,7); line(11,7,22,7)
                    line(2,17,13,17); line(19,17,22,17)
                    drawCircle(ink,2.9f,Offset(8f,7f),style=stroke)
                    drawCircle(ink,2.9f,Offset(16f,17f),style=stroke)
                }
                HarborIcon.Grid -> for (i in listOf(8,16)) {
                    line(3,i,21,i); line(i,3,i,21)
                }
                HarborIcon.Star -> {
                    val path = Path().apply {
                        moveTo(12f,2f); lineTo(15.1f,8.3f); lineTo(22f,9.3f)
                        lineTo(17f,14.2f); lineTo(18.2f,21f); lineTo(12f,17.8f)
                        lineTo(5.8f,21f); lineTo(7f,14.2f); lineTo(2f,9.3f)
                        lineTo(8.9f,8.3f); close()
                    }
                    if (filled) drawPath(path,ink) else drawPath(path,ink,style=stroke)
                }
                HarborIcon.Moon -> drawPath(Path().apply {
                    moveTo(10f,2.5f)
                    cubicTo(3f,4f,0f,13f,6f,19f)
                    cubicTo(11f,24f,19f,21f,21.5f,14.5f)
                    cubicTo(14.5f,17.5f,7f,10f,10f,2.5f)
                    close()
                },ink,style=stroke)
                HarborIcon.Sun -> {
                    drawCircle(ink,4.6f,Offset(12f,12f),style=stroke)
                    line(2,12,4,12); line(20,12,22,12); line(12,2,12,4); line(12,20,12,22)
                    line(5,5,6,6); line(18,18,19,19); line(5,19,6,18); line(18,6,19,5)
                }
                HarborIcon.Reset -> {
                    drawArc(ink,-136f,295f,false,Offset(3.3f,3.3f),Size(17.4f,17.4f),style=stroke)
                    line(4,2,4,8); line(4,8,10,8)
                }
            }
        }
    }
}

@Composable
internal fun OverlayStudio(dark: Boolean, reduced: Boolean, revision: Int) {
    var state by rememberSaveable(revision,stateSaver=harborSaver) { mutableStateOf(HarborScene()) }
    var modal by remember(revision) { mutableStateOf<Modal?>(null) }
    var feedback by remember(revision) { mutableStateOf<Feedback?>(null) }
    var eventId by remember { mutableLongStateOf(0L) }
    fun notifyChange(value: Feedback) {
        eventId++
        feedback = value
    }
    fun open(which: Modal) {
        feedback = null
        modal = which
    }
    fun edit(next: HarborScene, message: String) {
        notifyChange(Feedback(message,state))
        state = next
    }
    val close = { modal = null }
    val base = remember { lazy(LazyThreadSafetyMode.NONE) { harborArt(false) } }
    val twilight = remember { lazy(LazyThreadSafetyMode.NONE) { harborArt(true) } }
    val image = if (state.dusk) twilight.value else base.value
    val crop = if (state.zoom) Rect(.14f,.14f,.86f,.86f) else Rect(0f,0f,1f,1f)
    val ink = if (dark) Color.White else Color(0xFF0D1E38)
    val accent = if (dark) Color(0xFFACE0FF) else Color(0xFF004EBC)
    val muted = if (dark) Color(0xFFB0C1DA) else Color(0xFF505F76)
    val tools = buildList {
        add(MreToolbarAction("Scene settings",active=modal==Modal.Options,onClick={ open(Modal.Options) }) {
            HarborGlyph(HarborIcon.Tune,it)
        })
        add(MreToolbarAction("Dusk mode",active=state.dusk,onClick={
            edit(state.copy(dusk=!state.dusk), if (state.dusk) "Golden hour" else "Dusk applied")
        }) { HarborGlyph(if (state.dusk) HarborIcon.Sun else HarborIcon.Moon,it) })
        add(MreToolbarAction("Favorite",active=state.saved,onClick={
            edit(state.copy(saved=!state.saved), if (state.saved) "Favorite removed" else "Added to favorites")
        }) { HarborGlyph(HarborIcon.Star,it,state.saved) })
        if (state.shortcut) add(MreToolbarAction("Grid",active=state.grid,onClick={
            edit(state.copy(grid=!state.grid), if (state.grid) "Grid hidden" else "Grid shown")
        }) { HarborGlyph(HarborIcon.Grid,it) })
        add(MreToolbarAction("Reset scene",onClick={ open(Modal.Reset) }) { HarborGlyph(HarborIcon.Reset,it) })
    }
    MreBackdrop(image,Modifier.fillMaxWidth().aspectRatio(816f/1080f)
        .clip(RoundedCornerShape(30.dp)).testTag("harbor"),crop) {
        if (state.grid) Canvas(Modifier.matchParentSize()) {
            for (i in 1..2) {
                val x = size.width*i/3f
                val y = size.height*i/3f
                drawLine(Color.White.copy(.56f),Offset(x,0f),Offset(x,size.height),1.dp.toPx())
                drawLine(Color.White.copy(.56f),Offset(0f,y),Offset(size.width,y),1.dp.toPx())
            }
        }
        if (state.title) Column(Modifier.align(Alignment.TopStart).padding(23.dp)) {
            Label(if (state.dusk) "BLUE HOUR" else "GOLDEN HOUR",Color.White.copy(.91f),11,
                FontWeight.Bold,spacing=1.45f)
            Label("Porto Luna", Color.White,29,FontWeight.SemiBold,Modifier.padding(top=3.dp),-.95f)
        }
        MreFloatingToolbar(tools, Modifier.align(Alignment.BottomCenter)
            .padding(start=12.dp,end=12.dp,bottom=22.dp), dark, reduced)
        val undo = feedback?.previous
        MreToast(feedback?.text, { feedback=null }, Modifier.align(Alignment.BottomCenter)
            .padding(start=14.dp,end=14.dp,bottom=98.dp),
            actionLabel=if (undo!=null) "Undo" else null, onAction=if (undo!=null) ({
                state = undo
                notifyChange(Feedback("Changes undone",null))
            }) else null, error=feedback?.error==true, dark=dark,reducedMotion=reduced,eventId=eventId)

        MreBottomSheet(modal==Modal.Options,close,"Scene settings",dark,reduced) {
            Column(Modifier.padding(start=22.dp,end=10.dp,bottom=14.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Label("Scene settings",ink,21,FontWeight.Bold,Modifier.weight(1f),-.5f)
                    Box(Modifier.clip(CircleShape).height(48.dp).clickable(role=Role.Button, onClick=close)
                        .padding(horizontal=15.dp),contentAlignment=Alignment.Center) {
                        Label("Done",accent,16,FontWeight.Bold)
                    }
                }
                @Composable fun option(title: String, value: Boolean, change: (Boolean)->Unit) {
                    MreSwitch(value,change,title,Modifier.fillMaxWidth(),dark,reduced,preferVulkan=false) {
                        Label(it,ink,15,FontWeight.Medium)
                    }
                }
                option("Dusk lighting",state.dusk) { state=state.copy(dusk=it) }
                option("Show title",state.title) { state=state.copy(title=it) }
                option("Zoom in",state.zoom) { state=state.copy(zoom=it) }
                option("Guide grid",state.grid) { state=state.copy(grid=it) }
                Box(Modifier.fillMaxWidth().padding(end=12.dp,top=5.dp,bottom=5.dp)
                    .height(1.dp).background(ink.copy(.14f)))
                option("Grid shortcut",state.shortcut) { state=state.copy(shortcut=it) }
            }
        }
        MreDialog(modal==Modal.Reset,close,"Reset scene?",
            "Restore the original lighting, framing and toolbar. Your favorite will stay saved.",
            confirmLabel="Reset", onConfirm={
                close()
                val original = HarborScene(saved=state.saved)
                if (state == original) notifyChange(Feedback("No edits to reset",null,true))
                else edit(original,"Scene reset")
            }, destructive=true, dark=dark, reducedMotion=reduced) {
            HarborGlyph(HarborIcon.Reset,it)
        }
    }
    Label("Tap the sliders for settings. Drag the sheet by its handle.",
        muted,13,modifier=Modifier.padding(horizontal=5.dp,vertical=12.dp))
}

@Composable
internal fun ThemePicker(theme: Int, change: (Int) -> Unit) {
    val dark = theme != 0
    val ink = if (dark) Color(0xFFBAD0ED) else Color(0xFF394F70)
    val active = if (dark) Color(0xFF91CAFF) else Color(0xFF095DD2)
    val rail = when (theme) {
        2 -> Color(0xFF111111)
        1 -> Color(0xFF18243A)
        else -> Color(0xFFE4EBF6)
    }
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(rail).padding(4.dp).selectableGroup()) {
        listOf("Light","Dark","AMOLED").forEachIndexed { index, name ->
            val selected = theme==index
            val fill = if (!selected) Color.Transparent else if(dark) Color(0xFF263A58) else Color.White
            Box(Modifier.weight(1f).heightIn(min=44.dp).clip(CircleShape).background(fill)
                .selectable(selected,role=Role.RadioButton) { change(index) }
                .padding(vertical=8.dp),contentAlignment=Alignment.Center) {
                Label(name, if (selected) active else ink,13,FontWeight.SemiBold)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
}
