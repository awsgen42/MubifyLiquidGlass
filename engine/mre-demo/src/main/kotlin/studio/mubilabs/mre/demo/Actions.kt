package studio.mubilabs.mre.demo

import androidx.compose.foundation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studio.mubilabs.mre.*

@Composable
private fun Heart(filled: Boolean, ink: Color) {
    Canvas(Modifier.size(23.dp)) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(.50f*w,.88f*h)
            cubicTo(.43f*w,.82f*h,.065f*w,.59f*h,.065f*w,.34f*h)
            cubicTo(.065f*w,.075f*h,.36f*w,.04f*h,.50f*w,.25f*h)
            cubicTo(.64f*w,.04f*h,.935f*w,.075f*h,.935f*w,.34f*h)
            cubicTo(.935f*w,.59f*h,.57f*w,.82f*h,.50f*w,.88f*h)
            close()
        }
        if (filled) drawPath(path,Color(0xFFFF375F))
        else drawPath(path,ink,style=Stroke(2.dp.toPx()))
    }
}

@Composable
private fun Arrow(ink: Color) {
    Canvas(Modifier.size(18.dp)) {
        val w=size.width
        val tip = Offset(.88f*w,.5f*w)
        for (point in listOf(Offset(.1f*w,.5f*w),Offset(.54f*w,.16f*w),Offset(.54f*w,.84f*w))) {
            drawLine(ink,point,tip,2.dp.toPx(),StrokeCap.Round)
        }
    }
}

// Drive the same interaction stream on each pass. This won't invoke the
// user's click callbacks, so neither the current scene nor favorites change.
@Composable
private fun TrialPress(source: MutableInteractionSource, pressed: Boolean, x: Int) {
    val point=with(LocalDensity.current) { Offset(x.dp.toPx(),30.dp.toPx()) }
    DisposableEffect(source,pressed,point) {
        val press=if (pressed) PressInteraction.Press(point) else null
        if (press!=null) source.tryEmit(press)
        onDispose { if (press!=null) source.tryEmit(PressInteraction.Release(press)) }
    }
}

@Composable
internal fun Actions(
    index: Int, favorites: Int, next: () -> Unit, favorite: () -> Unit,
    previous: () -> Unit, theme: () -> Unit, menuOpen: Boolean, changeMenu: (Boolean) -> Unit,
    positioned: (LayoutCoordinates) -> Unit,
    dark: Boolean, reduced: Boolean, vulkan: Boolean, trial: Trial?,
    counters: ControlCounters, buttonMode: (MreRenderer) -> Unit, iconMode: (MreRenderer) -> Unit,
    menuMode: (MreRenderer) -> Unit
) {
    val images = remember { Array(titles.size) { panorama(it) } }
    val saved = (favorites and (1 shl index)) != 0
    val expanded = trial?.checked ?: menuOpen
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val titleOpacity by animateFloatAsState(if (expanded) 0f else 1f,
        tween(if (reduced) 0 else 120), label="Scene title")
    val pill = remember { MutableInteractionSource() }
    val heart = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(28.dp)
    val mute = if (dark) Color(0xFFB0C1D7) else Color(0xFF526580)
    val accent = if (dark) Color(0xFF92C9FF) else Color(0xFF095DD2)
    val guard = if (trial==null) Modifier else Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
    MreScrollingBackdrop(images[index], Modifier.fillMaxWidth().heightIn(min=264.dp,max=355.dp)
        .aspectRatio(1.20f).clip(shape).onGloballyPositioned(positioned).testTag("postcard").then(guard),zoom=1.06f,
        sweep=trial?.value) {
        Column(Modifier.align(Alignment.TopStart).graphicsLayer { alpha = titleOpacity }.padding(start=24.dp, top=22.dp)) {
            Label("0${index+1}   /   03",Color.White.copy(.95f),11,FontWeight.Bold,spacing=1.25f)
            Label(titles[index],Color.White,29,FontWeight.Bold,spacing=-.8f)
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(horizontal=10.dp,vertical=20.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(1.dp)) {
            MreButton("Next scene", { if (trial==null) next() }, Modifier.weight(1f,fill=false),
                dark=dark,reducedMotion=reduced,preferVulkan=vulkan,interactionSource=pill,
                onFrame=counters.navbarFrame,onRenderer=buttonMode) { Arrow(it) }
            MreIconButton(if (saved) "Remove favorite" else "Add favorite",
                { if (trial==null) favorite() },dark=dark,reducedMotion=reduced,
                preferVulkan=vulkan, interactionSource=heart,onFrame=counters.sliderFrame,
                onRenderer=iconMode) { Heart(saved,it) }
        }
        MreContextMenu(
            expanded, changeMenu, listOf(
                MreMenuItem(if (saved) "Unsave scene" else "Save scene",
                    icon={ Heart(saved,it) }, onClick=favorite),
                MreMenuItem("Previous scene", icon={ color ->
                    Box(Modifier.graphicsLayer { scaleX = if (rtl) 1f else -1f }) { Arrow(color) }
                }, onClick=previous),
                MreMenuItem(if (dark) "Light theme" else "Dark theme",
                    icon={ Symbol(if (dark) "day" else "night",it,Modifier.size(20.dp)) }, onClick=theme)
            ), modifier=Modifier.padding(8.dp), enabled=trial==null, dark=dark, reducedMotion=reduced,
            preferVulkan=vulkan, onFrame=counters.switchFrame, onRenderer=menuMode
        )
    }
    TrialPress(pill,trial?.checked==true,54)
    TrialPress(heart,trial?.checked==false,30)
    if (trial==null) {
        Row(Modifier.fillMaxWidth().padding(horizontal=5.dp).heightIn(min=54.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Label("Hold ••• and slide to choose.",mute,13,modifier=Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            Label("${favorites.countOneBits()} saved",accent,13,FontWeight.SemiBold)
        }
    }
}
