package studio.mubilabs.mre.demo

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import studio.mubilabs.mre.*
import kotlin.math.roundToInt

@Composable
internal fun Modes(current: Int, dark: Boolean, onSelect: (Int) -> Unit) {
    val rail = if (dark) Color(0xFF18243A) else Color(0xFFE4EBF6)
    val button = if (dark) Color(0xFF30425E) else Color.White
    val ink = if (dark) Color(0xFFE0EDFE) else Color(0xFF30415D)
    val accent = if (dark) Color(0xFF92C9FF) else Color(0xFF095DD2)
    Row(Modifier.fillMaxWidth().selectableGroup().background(rail,CircleShape).padding(4.dp)) {
        listOf("Buttons","Journal","Photo","Patterns").forEachIndexed { slot, label ->
            val index = (slot+3) % 4
            val selected = current == index
            Box(Modifier.weight(1f).height(40.dp).clip(CircleShape)
                .background(if (selected) button else Color.Transparent)
                .selectable(selected,role=Role.Tab) { onSelect(index) },
                contentAlignment=Alignment.Center) {
                Label(label, if (selected) accent else ink,13,
                    if (selected) FontWeight.Bold else FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun LiveStage(image: Bitmap, photo: Boolean, dark: Boolean,
                      reduced: Boolean, auto: Boolean, play: (Boolean) -> Unit,
                      selected: Int, intensity: Float, vulkan: Boolean, running: Boolean,
                      counters: ControlCounters, tab: (Int) -> Unit, slide: (Float) -> Unit,
                      navMode: (MreRenderer) -> Unit, sliderMode: (MreRenderer) -> Unit,
                      switchMode: (MreRenderer) -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    val surface = if (dark) Color(0xFF171F30) else Color.White
    val muted = if (dark) Color(0xFFBCD1E9) else Color(0xFF465E79)
    val accent = if (dark) Color(0xFF92C9FF) else Color(0xFF095DD2)
    val zoom = 1f + (if (photo) .85f else .2f) * intensity
    val tabs = remember { listOf("Home","Search","Profile") }
    key(image) {
        MreScrollingBackdrop(image, Modifier.fillMaxWidth().heightIn(min=260.dp,max=360.dp)
            .aspectRatio(1.17f).clip(shape).border(1.dp, muted.copy(.15f),shape)
            .testTag("moving-stage"), zoom = zoom, initialPanY=if (photo) .5f else 0f,
            autoPan = auto && !running && !reduced, sweep = if (running) intensity else null,
            onManualPan = { play(false) }) {
            StageSwitch(
                auto, play, if (running) "Switch" else "Auto pan", dark, reduced, vulkan,
                enabled = !reduced && !running, counters = counters, report = switchMode,
                modifier = Modifier.align(Alignment.TopEnd).padding(top=4.dp, end=4.dp)
            )
            Column(Modifier.align(Alignment.BottomCenter).padding(bottom=3.dp)) {
                Box(Modifier.fillMaxWidth().height(65.dp),contentAlignment=Alignment.Center) {
                    Box(Modifier.padding(horizontal=24.dp).fillMaxWidth().height(34.dp)
                        .background(surface.copy(.64f), CircleShape))
                    MreSlider(intensity,slide,"Intensity", Modifier.fillMaxWidth(),
                        dark=dark,reducedMotion=reduced,preferVulkan=vulkan, enabled=!running,
                        onFrame=counters.sliderFrame, onRenderer=sliderMode)
                }
                MreNavigation(tabs,selected,tab, Modifier.padding(horizontal=12.dp),
                    dark=dark, reducedMotion=reduced, preferVulkan=vulkan, enabled=!running,
                    onFrame=counters.navbarFrame, onRenderer=navMode) { i,color ->
                    Symbol(tabs[i],color,Modifier.size(25.dp))
                }
            }
        }
    }
    if (!running) {
        Row(Modifier.fillMaxWidth().heightIn(min=58.dp).padding(start=3.dp),
            verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Label("Zoom ${(zoom*100).roundToInt()}%",accent,14,FontWeight.SemiBold)
                Label(if(photo) "Drag to pan your photo." else "Swipe the artwork to scroll.",muted,12)
            }
            Label(if (reduced) "Motion off" else if (auto) "Playing" else "Paused",
                if (auto) accent else muted, 12, FontWeight.SemiBold,
                Modifier.background(surface, CircleShape).padding(horizontal=12.dp, vertical=6.dp))
        }
    }
}

@Composable
internal fun StageSwitch(
    checked: Boolean, set: (Boolean) -> Unit, name: String, dark: Boolean,
    reduced: Boolean, vulkan: Boolean, enabled: Boolean, counters: ControlCounters,
    report: (MreRenderer) -> Unit, modifier: Modifier = Modifier
) {
    val paper = if (dark) Color(0xFF101A30) else Color.White
    val ink = if (dark) Color.White else Color(0xFF142847)
    MreSwitch(checked, set, name, modifier, dark=dark, reducedMotion=reduced,
        preferVulkan=vulkan, enabled=enabled, onFrame=counters.switchFrame, onRenderer=report) {
        Label(it, ink, 12, FontWeight.SemiBold,
            Modifier.background(paper.copy(.88f), CircleShape)
                .padding(horizontal=10.dp, vertical=6.dp))
    }
}
