package studio.mubilabs.glasslab

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import studio.mubilabs.glass.live.GlassMode
import studio.mubilabs.glass.live.LiquidGlassNav
import studio.mubilabs.glass.live.LiveGlassScene

private val previewTabs = listOf("Home", "Search", "Profile")

/** An isolated backdrop keeps the specimen independent of the bottom mode picker.
 * The same GlassControls, optical settings and animation preferences apply to both. */
@Composable
internal fun StretchPreview(dark: Boolean, reduced: Boolean, mode: GlassMode) {
    var tab by rememberSaveable { mutableIntStateOf(1) }
    val wash = remember(dark) {
        Brush.linearGradient(if (dark) listOf(Color(0xFF233753), Color(0xFF111925))
            else listOf(Color(0xFFF1F8FC), Color(0xFFC9DEE9)))
    }
    val paddingX = 12.dp
    val paddingY = 17.dp
    LiveGlassScene(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)),
        mode = mode,
        background = if (dark) Color(0xFF172338) else Color(0xFFE2EEF5),
        scene = {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(wash)
                val line = if (dark) Color(0x19C7DBFA) else Color(0x1847647A)
                val step = 35.dp.toPx()
                var x = step * .52f
                while (x < size.width) {
                    drawLine(line, Offset(x, 0f), Offset(x, size.height), .7.dp.toPx())
                    x += step
                }
                var y = step * .34f
                while (y < size.height) {
                    drawLine(line, Offset(0f, y), Offset(size.width, y), .7.dp.toPx())
                    y += step
                }
                // A pale patch in the test pattern makes displacement at the
                // upper and lower lips visible even on a uniform wallpaper.
                val dx = paddingX.toPx()
                val dy = paddingY.toPx()
                val height = (size.height - 2 * dy).coerceAtLeast(0f)
                drawRoundRect(if (dark) Color(0x9E141B2A) else Color(0xB8FFFFFF),
                    Offset(dx, dy), Size((size.width - 2 * dx).coerceAtLeast(0f), height),
                    CornerRadius(height * .5f))
            }
        },
        controls = {
            Box(Modifier.align(Alignment.Center).fillMaxWidth()
                .padding(horizontal = paddingX, vertical = paddingY)) {
                LiquidGlassNav(previewTabs, tab, { tab = it }, Modifier.fillMaxWidth(),
                    dark = dark, reducedMotion = reduced) { index, color ->
                    StretchIcon(index, color)
                }
            }
        }
    )
}

@Composable
private fun StretchIcon(index: Int, color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val u = size.minDimension / 24f
        fun p(x: Float, y: Float) = Offset(x*u, y*u)
        when (index) {
            0 -> {
                val home = Path().apply {
                    moveTo(3.6f*u, 11.6f*u)
                    lineTo(12f*u, 4.6f*u)
                    lineTo(20.4f*u, 11.6f*u)
                    lineTo(20.4f*u, 19.4f*u)
                    quadraticBezierTo(20.4f*u, 21.4f*u, 18.4f*u, 21.4f*u)
                    lineTo(14.8f*u, 21.4f*u)
                    lineTo(14.8f*u, 14f*u)
                    lineTo(9.2f*u, 14f*u)
                    lineTo(9.2f*u, 21.4f*u)
                    lineTo(5.6f*u, 21.4f*u)
                    quadraticBezierTo(3.6f*u, 21.4f*u, 3.6f*u, 19.4f*u)
                    close()
                }
                drawPath(home, color)
                drawLine(color,p(1.3f,11f),p(12f,2.2f),1.8f*u,StrokeCap.Round)
                drawLine(color,p(12f,2.2f),p(22.7f,11f),1.8f*u,StrokeCap.Round)
            }
            1 -> {
                drawCircle(color,7.1f*u,p(9.9f,9.9f),style=Stroke(2.25f*u))
                drawLine(color,p(15f,15f),p(21.2f,21.2f),2.6f*u,StrokeCap.Round)
            }
            else -> {
                drawCircle(color,9.55f*u,style=Stroke(1.9f*u))
                drawCircle(color,3.3f*u,p(12f,9.15f))
                val shoulders = Path().apply {
                    moveTo(4.8f*u,18f*u)
                    cubicTo(7f*u,12.1f*u,17f*u,12.1f*u,19.2f*u,18f*u)
                    cubicTo(16.2f*u,22.8f*u,7.8f*u,22.8f*u,4.8f*u,18f*u)
                    close()
                }
                drawPath(shoulders, color)
            }
        }
    }
}
