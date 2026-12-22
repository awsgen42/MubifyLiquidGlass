package studio.mubilabs.mre.demo

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private data class ChatStats(val fps: String, val p95: String, val missed: String, val detail: String)

// Limit UI invalidations to actual changes in the displayed numbers. The
// sampler sleeps between reads and stops with the owning window.
@Composable
internal fun ChatMeter(dark: Boolean, modifier: Modifier = Modifier) {
    val hz = rememberDisplayHz()
    val meter = rememberMeter(hz)
    var stats by remember(meter) { mutableStateOf<ChatStats?>(null) }
    LaunchedEffect(meter) {
        if (meter == null) return@LaunchedEffect
        val since = System.nanoTime()
        while (true) {
            delay(350)
            val now = System.nanoTime()
            stats = meter.read(maxOf(now - SECOND, since), now, live=true)?.let {
                val prefix = if (it.lostReports > 0) "~" else ""
                ChatStats(prefix + it.fps.roundToInt(), it.p95Label,
                    it.missedIntervals?.toString() ?: "—",
                    "${it.slowFrames ?: "—"} slow  ·  ${it.lostReports} lost reports")
            }
        }
    }

    val surface = if (dark) Color(0xFF151F30) else Color(0xFFFBFCFF)
    val edge = if (dark) Color(0xFF344259) else Color(0xFFD7E1F1)
    val ink = if (dark) Color(0xFFF5F8FF) else Color(0xFF0D1B33)
    val muted = if (dark) Color(0xFFB4C4D9) else Color(0xFF51647F)
    val blue = if (dark) Color(0xFF86C1FF) else Color(0xFF075FCC)
    val shape = RoundedCornerShape(22.dp)
    val current = stats
    Column(modifier.fillMaxWidth().background(surface, shape).border(1.dp, edge, shape)
        .padding(horizontal=16.dp, vertical=12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
            MeterText(if (hz > 0f) "${hz.roundToInt()} Hz" else "Window", blue, 12, true)
            Spacer(Modifier.weight(1f))
            MeterText(current?.detail ?: if (meter == null) "Metrics unavailable" else "Idle",
                muted, 12, false)
        }
        Spacer(Modifier.height(9.dp))
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(.73f)) {
                MeterText(current?.fps ?: "—", ink, 17, true)
                MeterText("FPS", muted, 11, false)
            }
            Column(Modifier.weight(1.14f)) {
                MeterText(current?.p95 ?: "—", ink, 17, true)
                MeterText("P95 gap", muted, 11, false)
            }
            Column(Modifier.weight(1f)) {
                MeterText(current?.missed ?: "—", ink, 17, true)
                MeterText("Est. missed", muted, 11, false)
            }
        }
    }
}

@Composable
private fun MeterText(text: String, color: Color, size: Int, bold: Boolean) {
    BasicText(text, style=TextStyle(color=color, fontSize=size.sp, lineHeight=(size*1.28f).sp,
        fontWeight=if (bold) FontWeight.SemiBold else FontWeight.Normal,
        fontFeatureSettings="tnum"), maxLines=1, overflow=TextOverflow.Ellipsis)
}
