package studio.mubilabs.mre.demo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp

@Composable
internal fun Symbol(name: String, color: Color, modifier: Modifier = Modifier.size(24.dp)) {
    Canvas(modifier) {
        val u = size.minDimension / 24f
        scale(u, u, Offset.Zero) {
            val line = Stroke(2f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun p(x: Int, y: Int) = Offset(x.toFloat(), y.toFloat())
            when (name) {
                "Home" -> {
                    drawPath(Path().apply {
                        moveTo(2f,10.5f); lineTo(12f,2f); lineTo(22f,10.5f)
                    }, color, style = line)
                    drawPath(Path().apply {
                        moveTo(4f,11.5f); lineTo(12f,5f); lineTo(20f,11.5f)
                        lineTo(20f,20f); quadraticBezierTo(20f,22f,18f,22f)
                        lineTo(14.5f,22f); lineTo(14.5f,15f); lineTo(9.5f,15f)
                        lineTo(9.5f,22f); lineTo(6f,22f); quadraticBezierTo(4f,22f,4f,20f); close()
                    }, color)
                }
                "Search" -> {
                    drawCircle(color, 7.7f, p(10,10), style = Stroke(2.25f))
                    drawLine(color,p(16,16),p(22,22),2.7f,StrokeCap.Round)
                }
                "Profile" -> {
                    drawCircle(color,9.75f,p(12,12),style=Stroke(2.1f))
                    drawCircle(color,3.6f,p(12,9))
                    drawPath(Path().apply {
                        moveTo(4.7f,18.8f); cubicTo(6f,12.4f,18f,12.4f,19.3f,18.8f)
                        cubicTo(15.5f,23f,8.5f,23f,4.7f,18.8f)
                    },color)
                }
                "night" -> drawPath(Path().apply {
                    moveTo(21f,14f); cubicTo(16f,24f,1f,20f,3.5f,9.5f)
                    quadraticBezierTo(5f,4f,11f,3f); cubicTo(7f,11f,15f,17f,21f,14f)
                }, color)
                "day" -> {
                    drawCircle(color,4.4f,p(12,12),style=line)
                    repeat(8) { rotate(it*45f, p(12,12)) {
                        drawLine(color,p(12,2),p(12,4),1.7f,StrokeCap.Round)
                    } }
                }
                "reset" -> {
                    drawArc(color,-126f,294f,false,Offset(4f,4f),Size(16f,16f),style=line)
                    drawPath(Path().apply {moveTo(4f,3f);lineTo(4f,9f);lineTo(10f,9f)},color,style=line)
                }
                "motion" -> {
                    drawPath(Path().apply {
                        moveTo(1.8f,12f);lineTo(6f,12f);lineTo(9.4f,4f)
                        lineTo(14f,20f);lineTo(17.5f,12f);lineTo(22.2f,12f)
                    },color,style=line)
                }
            }
        }
    }
}

// The artwork is local and deterministic. Changing the intensity adjusts the
// amplitude and color of both waves. There is no continuously ticking background.
internal fun Modifier.ocean(palette: Int, level: Float, night: Boolean): Modifier = drawWithCache {
    val colors = when (palette) {
        0 -> listOf(Color(0xFFB5F8EB), Color(0xFF13C6CA), Color(0xFF0061AD))
        1 -> listOf(Color(0xFFD1F3FF), Color(0xFF52A6FF), Color(0xFF243CC3))
        else -> listOf(Color(0xFFFFE2C4), Color(0xFFFF829F), Color(0xFF7D44DE))
    }
    val w = size.width
    val h = size.height
    val ink = if (night) Color(0xFF101C36) else Color(0xFFEFF9FF)
    val canvas = Brush.linearGradient(listOf(lerp(ink,colors[0], if(night).12f else .65f),ink,
        lerp(ink, colors[1], (.15f+.38f*level))))
    val a = Brush.linearGradient(listOf(colors[0],colors[1],colors[2]),Offset(0f,h*.5f), Offset(w,h))
    val b = Brush.linearGradient(listOf(colors[1],colors[2]),Offset.Zero, Offset(w*.9f,h*.64f))
    val white = Color.White.copy(alpha=if(night).18f else .44f)
    val grid = if (night) Color(0x1FFFFFFF) else Color(0x155B7F9B)
    val line = .75.dp.toPx()
    val step = 35.dp.toPx()
    val curve = Path()
    val amp = level*.26f
    onDrawBehind {
        drawRect(canvas)
        var x = w*.5f
        while (x < w + step) {
            drawLine(grid,Offset(x,0f),Offset(x,h),line)
            if (x > w*.5f) drawLine(grid,Offset(w-x,0f),Offset(w-x,h),line)
            x += step
        }
        var y = h*.5f
        while (y < h + step) {
            drawLine(grid,Offset(0f,y),Offset(w,y),line)
            if (y > h*.5f) drawLine(grid,Offset(0f,h-y),Offset(w,h-y),line)
            y += step
        }
        fun wave(i: Float) {
            curve.reset()
            curve.moveTo(0f,h*(.69f-amp*.45f+i*.28f))
            curve.cubicTo(w*.35f,h*(.38f-amp+i*.68f),w*.62f,h*(1.22f+amp-i*.2f),
                w,h*(.46f-amp+i*.47f))
        }
        wave(0f)
        curve.lineTo(w,h);curve.lineTo(0f,h);curve.close()
        drawPath(curve,a,alpha=(.32f+.55f*level))
        wave(.62f)
        curve.lineTo(w,h);curve.lineTo(0f,h);curve.close()
        drawPath(curve,b,alpha=.64f+.36f*level)
        repeat(22) {
            wave(it/21f)
            drawPath(curve,white,style=Stroke(if (it==0) line*2 else line*.85f))
        }
    }
}
