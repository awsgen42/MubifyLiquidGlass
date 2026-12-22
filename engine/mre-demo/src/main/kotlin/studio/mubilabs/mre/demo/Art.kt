package studio.mubilabs.mre.demo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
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
                        lineTo(20f,20f); quadraticTo(20f,22f,18f,22f)
                        lineTo(14.5f,22f); lineTo(14.5f,15f); lineTo(9.5f,15f)
                        lineTo(9.5f,22f); lineTo(6f,22f); quadraticTo(4f,22f,4f,20f); close()
                    }, color)
                }
                "Search" -> {
                    drawCircle(color, 7.7f, p(10,10), style = Stroke(2.25f))
                    drawLine(color,p(16,16),p(22,22),2.7f,StrokeCap.Round)
                }
                "Saved" -> {
                    drawPath(Path().apply {
                        moveTo(5f,21.5f)
                        lineTo(5f,5f)
                        quadraticTo(5f,2.5f,7.5f,2.5f)
                        lineTo(16.5f,2.5f)
                        quadraticTo(19f,2.5f,19f,5f)
                        lineTo(19f,21.5f)
                        lineTo(12f,16.5f)
                        close()
                    }, color, style=line)
                    drawLine(color, p(10,7), p(14,7), 2f, StrokeCap.Round)
                }
                "Inbox" -> {
                    drawPath(Path().apply {
                        moveTo(2f,12f)
                        lineTo(5f,5.5f)
                        quadraticTo(5.6f,4f,7f,4f)
                        lineTo(17f,4f)
                        quadraticTo(18.4f,4f,19f,5.5f)
                        lineTo(22f,12f)
                        lineTo(22f,17f)
                        quadraticTo(22f,20f,19f,20f)
                        lineTo(5f,20f)
                        quadraticTo(2f,20f,2f,17f)
                        close()
                    }, color, style=line)
                    drawPath(Path().apply {
                        moveTo(2f,12f)
                        lineTo(8f,12f)
                        cubicTo(9f,16f,15f,16f,16f,12f)
                        lineTo(22f,12f)
                    }, color, style=line)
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
                    quadraticTo(5f,4f,11f,3f); cubicTo(7f,11f,15f,17f,21f,14f)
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

