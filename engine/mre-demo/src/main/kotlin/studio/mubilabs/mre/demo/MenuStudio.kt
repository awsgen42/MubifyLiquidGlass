package studio.mubilabs.mre.demo

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import studio.mubilabs.mre.*

private enum class Panel { LIGHT, ACTIONS, VIEW }
private enum class Glyph { Dawn, Day, Dusk, Bookmark, Grid, Reset, More, Info, Arrow, Cycle }

@Composable
private fun GlyphIcon(glyph: Glyph, color: Color, filled: Boolean = false) {
    Canvas(Modifier.size(21.dp)) {
        scale(size.minDimension / 24f, pivot=Offset.Zero) {
            val pen = Stroke(1.9f, cap=StrokeCap.Round)
            fun line(x: Int,y: Int,a: Int,b: Int) =
                drawLine(color,Offset(x.toFloat(),y.toFloat()),Offset(a.toFloat(),b.toFloat()),1.9f,StrokeCap.Round)
            when (glyph) {
                Glyph.More -> for (x in 5..19 step 7) drawCircle(color,2f,Offset(x.toFloat(),12f))
                Glyph.Info -> {
                    drawCircle(color,9.7f,Offset(12f,12f),style=pen)
                    drawCircle(color,1.25f,Offset(12f,7.5f))
                    line(12,11,12,17)
                }
                Glyph.Grid -> { for (x in listOf(8,16)) { line(x,3,x,21); line(3,x,21,x) } }
                Glyph.Bookmark -> {
                    val p = Path().apply {
                        moveTo(5f,21f); lineTo(5f,5f); quadraticTo(5f,3f,7f,3f)
                        lineTo(17f,3f); quadraticTo(19f,3f,19f,5f); lineTo(19f,21f)
                        lineTo(12f,16.5f); close()
                    }
                    if (filled) drawPath(p,color) else drawPath(p,color,style=pen)
                }
                Glyph.Arrow -> { line(6,10,12,16); line(12,16,18,10) }
                Glyph.Cycle, Glyph.Reset -> {
                    drawArc(color, -127f, 287f, false,Offset(4f,4f),androidx.compose.ui.geometry.Size(16f,16f),style=pen)
                    line(8,2,6,7); line(6,7,11,7)
                    if (glyph==Glyph.Cycle) { line(6,19,4,15); line(4,15,9,15) }
                }
                Glyph.Day -> {
                    drawCircle(color,5f,Offset(12f,12f),style=pen)
                    line(12,2,12,4); line(12,20,12,22); line(2,12,4,12); line(20,12,22,12)
                    line(5,5,6,6); line(18,18,19,19); line(5,19,6,18); line(18,6,19,5)
                }
                Glyph.Dusk -> {
                    val p = Path().apply {
                        moveTo(10f,2.5f); cubicTo(5f,4f,1f,10f,4f,16f)
                        cubicTo(7f,23f,18f,23f,21.5f,14f)
                        cubicTo(14f,16f,8f,10f,10f,2.5f); close()
                    }
                    drawPath(p,color,style=pen)
                }
                Glyph.Dawn -> {
                    drawArc(color,180f,180f,false,Offset(6f,8f),androidx.compose.ui.geometry.Size(12f,12f),style=pen)
                    line(2,15,22,15); line(6,19,18,19); line(12,3,12,5); line(3,7,5,9); line(21,7,19,9)
                }
            }
        }
    }
}

private val times = listOf("Dawn","Day","Dusk")
private val symbols = listOf(Glyph.Dawn,Glyph.Day,Glyph.Dusk)
private val lightChoices = times.mapIndexed { i, name -> MreMenuItem(name) { GlyphIcon(symbols[i],it) } }

@Composable
private fun Trigger(label: String, glyph: Glyph, dark: Boolean, text: String? = null, open: () -> Unit) {
    val ink = if (dark) Color.White else Color(0xff0e2345)
    Row(Modifier.height(48.dp).widthIn(min=48.dp).clip(CircleShape)
        .background(if (dark) Color(0xc32a3854) else Color(0xdaf8fbff))
        .border(.9.dp, Color.White.copy(if (dark) .36f else .87f), CircleShape)
        .clickable(role=Role.Button,onClick=open).semantics { contentDescription=label }
        .padding(horizontal=if (text==null) 0.dp else 14.dp),
        horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically) {
        GlyphIcon(glyph,ink)
        if (text!=null) {
            Label(text,ink,15,FontWeight.SemiBold,Modifier.padding(horizontal=7.dp))
            GlyphIcon(Glyph.Arrow,ink)
        }
    }
}

@Composable
internal fun MenuStudio(dark: Boolean, reduced: Boolean, revision: Int) {
    var time by rememberSaveable(revision) { mutableIntStateOf(0) }
    var saved by rememberSaveable(revision) { mutableStateOf(false) }
    var grid by rememberSaveable(revision) { mutableStateOf(false) }
    var zoom by rememberSaveable(revision) { mutableStateOf(false) }
    var title by rememberSaveable(revision) { mutableStateOf(true) }
    var panel by remember(revision) { mutableStateOf<Panel?>(null) }
    var point by remember { mutableStateOf(IntOffset.Zero) }
    val image = remember(time) { menuArt(time) }
    val viewport = if (zoom) Rect(.13f,.13f,.87f,.87f) else Rect(0f,0f,1f,1f)
    val ink = if (dark) Color(0xFFF3F7FF) else Color(0xFF12233D)
    val muted = if (dark) Color(0xffb2c2da) else Color(0xff4e627d)
    val blue = if (dark) Color(0xff99caff) else Color(0xff0058c3)
    val shape = RoundedCornerShape(28.dp)
    var width by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val close = { panel = null }
    fun actions(at: IntOffset) { point = at; panel = Panel.ACTIONS }
    fun fromButton() = with(density) {
        val margin = 16.dp.roundToPx()
        actions(IntOffset(if (rtl) margin else width - margin, 64.dp.roundToPx()))
    }
    val items = remember(saved,grid) {
        listOf(
            MreMenuItem(if (saved) "Remove favorite" else "Add favorite") { GlyphIcon(Glyph.Bookmark,it,saved) },
            MreMenuItem(if (grid) "Hide grid" else "Show grid") { GlyphIcon(Glyph.Grid,it) },
            MreMenuItem("Next light") { GlyphIcon(Glyph.Cycle,it) },
            MreMenuItem("Reset scene", destructive=true) { GlyphIcon(Glyph.Reset,it) }
        )
    }
    MreBackdrop(image,Modifier.fillMaxWidth().aspectRatio(.91f).clip(shape)
        .onSizeChanged { width = it.width },viewport) {
        Box(Modifier.matchParentSize().testTag("alpine-scene")
            .pointerInput(Unit) { detectTapGestures(onLongPress = { actions(it.round()) }) }
            .semantics {
                contentDescription = "Alpine lake"
                onLongClick("Scene actions") { fromButton(); true }
            })
        if (grid) Canvas(Modifier.matchParentSize()) {
            for (i in 1..2) {
                val x = size.width*i/3
                val y = size.height*i/3
                drawLine(Color.White.copy(.72f),Offset(x,0f),Offset(x,size.height),1.dp.toPx())
                drawLine(Color.White.copy(.72f),Offset(0f,y),Offset(size.width,y),1.dp.toPx())
            }
        }
        Box(Modifier.align(Alignment.TopStart).padding(16.dp)) {
            Trigger("Choose light",symbols[time],dark,times[time]) { panel=Panel.LIGHT }
            MreDropdownMenu(panel==Panel.LIGHT,close,lightChoices,time,{time=it},
                dark=dark,reducedMotion=reduced,label="Light")
        }
        Box(Modifier.align(Alignment.TopEnd).padding(16.dp)) {
            Trigger("Scene actions",Glyph.More,dark) { fromButton() }
        }
        if (title) Column(Modifier.align(Alignment.BottomStart).padding(start=22.dp,end=78.dp,bottom=22.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                if (saved) GlyphIcon(Glyph.Bookmark,Color.White,true)
                Label(if(saved) "FAVORITE" else "LANDSCAPE",Color.White,11,FontWeight.Bold,spacing=1.5f)
            }
            Label("Alpine Lake", Color.White,27,FontWeight.SemiBold,spacing=-.9f)
        }
        Box(Modifier.align(Alignment.BottomEnd).padding(end=16.dp,bottom=19.dp)) {
            Trigger("View options",Glyph.Info,dark) { panel=Panel.VIEW }
            MrePopover(panel==Panel.VIEW,close,"View options", dark=dark,
                reducedMotion=reduced, preferAbove=true) {
                Label("View options",ink,18,FontWeight.SemiBold,Modifier.padding(start=12.dp,top=10.dp,bottom=4.dp))
                MreSwitch(title,{title=it},"Show title",Modifier.fillMaxWidth().padding(start=12.dp),
                    dark=dark,reducedMotion=reduced,preferVulkan=false) { Label(it,ink,15,FontWeight.Medium) }
                MreSwitch(zoom,{zoom=it},"Zoom in",Modifier.fillMaxWidth().padding(start=12.dp),
                    dark=dark,reducedMotion=reduced,preferVulkan=false) { Label(it,ink,15,FontWeight.Medium) }
                Box(Modifier.fillMaxWidth().height(48.dp).clip(CircleShape).background(blue.copy(.12f))
                    .clickable(enabled=panel==Panel.VIEW,role=Role.Button,onClick=close), contentAlignment=Alignment.Center) {
                    Label("Done",blue,15,FontWeight.Bold)
                }
            }
        }
        MreContextMenu(panel==Panel.ACTIONS,close,items,{ i ->
            when (i) {
                0 -> saved=!saved
                1 -> grid=!grid
                2 -> time=(time+1)%3
                3 -> { time=0; saved=false; grid=false; title=true; zoom=false }
            }
        },point,dark,reduced,label="Scene actions")
    }
    Label("Hold the image for actions. Tap the light or info button to change the view.",
        muted,13,modifier=Modifier.padding(horizontal=5.dp,vertical=12.dp))
}
