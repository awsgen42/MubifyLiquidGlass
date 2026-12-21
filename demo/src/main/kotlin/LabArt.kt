package studio.mubilabs.glasslab

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun BackdropIcon(ink: Color, modifier: Modifier) {
    Canvas(modifier) {
        val unit = size.width / 24f
        val stroke = Stroke(unit * 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(ink, Offset(unit*2,unit*3), Size(unit*20, unit*18),
            CornerRadius(unit*5), style = stroke)
        drawCircle(ink, unit * 1.85f, Offset(unit*8,unit*9))
        val hills = Path().apply {
            moveTo(unit*3,unit*17)
            lineTo(unit*8,unit*13)
            lineTo(unit*11,unit*15.5f)
            lineTo(unit*16,unit*10.5f)
            lineTo(unit*22,unit*16)
        }
        drawPath(hills, ink, style = stroke)
    }
}

// The artwork is a retained, static backdrop. Geometry and brushes are only
// calculated on size, density or pattern changes, never on individual drags.
@Composable
internal fun LabArt(index: Int, modifier: Modifier) {
    Box(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        val base = when (index) {
            1 -> Brush.linearGradient(listOf(Color(0xFF24184C),Color(0xFF713DAD),Color(0xFFE17470)))
            2 -> Brush.linearGradient(listOf(Color(0xFF00383D),Color(0xFF087A77),Color(0xFF165078)))
            else -> Brush.linearGradient(listOf(Color(0xFF72EEFE),Color(0xFF1C76EF),
                Color(0xFF4540D9),Color(0xFF873EE4)))
        }
        val glow = Brush.radialGradient(listOf(Color(0xFFB9FFFA),Color(0x0045E7FF)),
            center = Offset(.23f*w,.51f*h),radius = .59f*w)
        val field = Brush.linearGradient(listOf(Color(0xFF3269F4),Color(0xFF06268C),Color(0xFF8B51FF)),
            start = Offset(0f,.8f*h),end = Offset(w,.33f*h))
        val crest = Brush.linearGradient(listOf(Color(0xFFE9FFFF),Color(0xFF65EBFF),
            Color(0xFF8A92FD),Color(0xFFF69FB8)))
        val slope = Brush.linearGradient(listOf(Color(0xFF153996),Color(0xFF175CF2),
            Color(0xFF7B76FE),Color(0xFFFFA7D5)))
        fun arc(t: Float, filled: Boolean = false): Path = Path().apply {
            moveTo(-.01f*w,(.44f+t)*h)
            cubicTo(.31f*w, (1.06f+t*.35f)*h, .59f*w, (-.01f+t*.75f)*h,
                1.01f*w, (.39f+t)*h)
            if (filled) {
                lineTo(w,h)
                lineTo(0f,h)
                close()
            }
        }
        val crestPath = arc(-.09f,true)
        val body = arc(0f,true)
        val lower = arc(.16f,true)
        val lines = Path()
        val fine = Path()
        val offGrid = Path()
        if (index == 0) {
            for (i in -19..21) {
                if (i in -3..0) continue
                lines.addPath(arc(i*.033f))
                if (i in 0..4) fine.addPath(arc(i*.033f+.016f))
            }
        } else if (index == 2) {
            val step = 17.dp.toPx()
            for (i in 0..(w/step).toInt()) {
                val grid = if (i % 4 == 0) lines else offGrid
                grid.moveTo(i*step,0f)
                grid.lineTo(i*step,h)
            }
            for (i in 0..(h/step).toInt()) {
                val grid = if (i % 4 == 0) lines else offGrid
                grid.moveTo(0f,i*step)
                grid.lineTo(w,i*step)
            }
        }
        val glassFloor = Brush.verticalGradient(0f to Color(0x12052865),
            .42f to Color.Transparent,.73f to Color(0x00102162),1f to Color(0xF0081537))
        val line = Stroke(.85.dp.toPx())
        val thin = Stroke(.50.dp.toPx())
        val hairline = Stroke(.74.dp.toPx())
        onDrawBehind {
            drawRect(base)
            when (index) {
                0 -> {
                    drawRect(glow)
                    drawPath(crestPath,crest)
                    drawPath(body,field)
                    drawPath(lower,slope)
                    drawPath(lines, Color(0x75FFFFFF), style = line)
                    drawPath(fine, Color(0x8290EAFE), style = thin)
                }
                2 -> {
                    drawPath(lines, Color(0xEDFFFFFF), style = line)
                    drawPath(offGrid, Color(0x73C6FFEA), style = hairline)
                }
            }
            drawRect(glassFloor)
        }
    }) {
        if (index == 1) {
            val samples = listOf("0123456789","Mubify","Aa  Bb  Cc  Dd", "Sphinx  08", "36  48  72  96")
            Column(Modifier.fillMaxWidth().align(Alignment.Center).padding(top = 42.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                samples.forEachIndexed { i, name ->
                    BasicText(name, maxLines = 1, style = TextStyle(color = Color.White,
                        fontWeight = if (i == 2) FontWeight.Medium else FontWeight.SemiBold,
                        fontSize = listOf(15,24,31,21,14)[i].sp, letterSpacing = 1.2.sp))
                }
            }
        }
    }
}
