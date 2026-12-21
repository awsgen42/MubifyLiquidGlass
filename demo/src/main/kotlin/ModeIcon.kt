package studio.mubilabs.glasslab

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/** Optical marks for the three rendering modes. The tab supplies its accessible name. */
@Composable
internal fun ModeIcon(index: Int, color: Color, dark: Boolean = false) {
    Canvas(Modifier.size(24.dp)) {
        val unit = size.minDimension / 24f
        val rim = if (dark) 1.8f else 1.85f
        when (index) {
            0 -> {
                // A lens rim and two reflections on opposite sides of the glass.
                drawCircle(color, 9.25f * unit, style = Stroke(rim * unit))
                val glint = 5.55f * unit
                drawArc(
                    color, 192f, 65f, false,
                    topLeft = center - Offset(glint, glint),
                    size = Size(2f * glint, 2f * glint),
                    style = Stroke(1.95f * unit, cap = StrokeCap.Round)
                )
                drawCircle(color, 1.15f * unit, center + Offset(3.5f, 3.5f) * unit)
            }
            1 -> {
                // A radial halftone stays legible at small sizes without a blur pass.
                for (row in -2..2) for (col in -2..2) {
                    val radius = when (row * row + col * col) {
                        0 -> 1.95f
                        1 -> 1.70f
                        2 -> 1.48f
                        4 -> 1.15f
                        5 -> .95f
                        else -> continue
                    }
                    val dot = center + Offset(col.toFloat(), row.toFloat()) * (4.25f * unit)
                    drawCircle(color, radius * unit, dot)
                }
            }
            2 -> {
                val side = 17f * unit
                drawRoundRect(
                    color,
                    topLeft = center - Offset(side * .5f, side * .5f),
                    size = Size(side, side),
                    cornerRadius = CornerRadius(4.5f * unit)
                )
            }
        }
    }
}
