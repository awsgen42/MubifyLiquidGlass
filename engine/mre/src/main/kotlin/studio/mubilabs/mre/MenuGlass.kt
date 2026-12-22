package studio.mubilabs.mre

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import kotlin.math.ceil
import kotlin.math.sqrt

/** Sample only the shared artwork. Popup text, icons and other windows stay out of the lens. */
internal fun Modifier.menuGlass(
    dark: Boolean,
    art: ArtLayer?,
    source: () -> Rect?,
    optics: MreOptics,
    radiusDp: Dp = 24.dp,
    overlay: Boolean = false
): Modifier = composed {
    val currentSource by rememberUpdatedState(source)
    remember(dark, art, optics, radiusDp, overlay) {
        val bitmap = art?.bitmap
        Modifier.drawWithCache {
            val radius = minOf(radiusDp.toPx(), size.minDimension * .5f)
            val panel = Path().apply {
                addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(radius)))
            }
            val tint = if (dark) Color(0xFF101827) else Color(0xFFF8FAFF)
            val veil = if (overlay) Brush.verticalGradient(
                0f to tint.copy(alpha = if (dark) .58f else .61f),
                .56f to tint.copy(alpha = if (dark) .75f else .78f),
                1f to tint.copy(alpha = if (dark) .66f else .68f)
            ) else Brush.verticalGradient(
                0f to tint.copy(alpha = if (dark) .72f else .77f),
                .48f to tint.copy(alpha = if (dark) .82f else .84f),
                1f to tint.copy(alpha = if (dark) .77f else .72f)
            )
            val glint = Brush.linearGradient(
                0f to Color.White.copy(alpha = if (dark) .72f else 1f),
                .32f to Color.White.copy(alpha = if (dark) .17f else .52f),
                .62f to Color.White.copy(alpha = if (dark) .07f else .23f),
                1f to Color.White.copy(alpha = if (dark) .47f else .94f),
                start = Offset.Zero, end = Offset(size.width, size.height)
            )
            val shine = Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (dark) .12f else .44f),
                1f to Color.Transparent, startY = 0f, endY = 12.dp.toPx()
            )
            val rim = Brush.linearGradient(
                0f to Color.White.copy(alpha = .19f),
                .35f to Color.Transparent, .68f to Color.Transparent,
                1f to Color(0xffA1DCFF).copy(alpha = .23f),
                start = Offset(size.width, 0f), end = Offset(0f, size.height)
            )
            val rimWidth = 3.dp.toPx()
            val pen = Stroke(.95.dp.toPx())
            val inset = pen.width * .5f
            val bounds = Size(size.width - pen.width, size.height - pen.width)
            val lens = if (art != null && bitmap != null && !bitmap.isRecycled && radius > 0f)
                MenuLens(bitmap, art.viewport, size.width, size.height, radius, density, optics) else null
            onDrawBehind {
                if (radius <= inset) return@onDrawBehind
                clipPath(panel) {
                    // Opaque artwork replaces this undercoat inside the shared stage.
                    // Elsewhere, block sharp labels and switches behind the panel.
                    drawRect(tint.copy(alpha = .94f))
                    val rect = currentSource()
                    if (lens != null && rect != null && rect.width > 0f && rect.height > 0f &&
                        rect.width.isFinite() && rect.height.isFinite()) {
                        lens.draw(drawContext.canvas.nativeCanvas, rect)
                    }
                    drawRect(veil)
                    drawRect(shine)
                    if (overlay) drawRoundRect(rim, cornerRadius=CornerRadius(radius),style=Stroke(rimWidth))
                    drawRoundRect(glint, Offset(inset, inset), bounds,
                        CornerRadius(radius - inset), style = pen)
                }
            }
        }
    }
}

// A small panel-local diffusion buffer remains valid through scaling and opacity animations.
// Only a changed sampling rectangle needs to resample the shared software ARGB_8888 bitmap.
private class MenuLens(
    private val art: Bitmap, viewport: Rect, private val w: Float, private val h: Float,
    radius: Float, density: Float, optics: MreOptics
) {
    private val stage = Rect(art.width * viewport.left, art.height * viewport.top,
        art.width * viewport.right, art.height * viewport.bottom)
    private val margin = 18f * density
    private val width = w + 2f * margin
    private val height = h + 2f * margin
    private val cols = ceil(width / (3f * density)).toInt().coerceIn(8, 144)
    private val rows = ceil(height / (3f * density)).toInt().coerceIn(8, 180)
    private val vertices = FloatArray((cols + 1) * (rows + 1) * 2)
    private val frost = Bitmap.createBitmap(cols, rows, Bitmap.Config.ARGB_8888)
    private val buffer = Canvas(frost)
    private val matrix = Matrix()
    private val sampler = BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    private val sample = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = sampler }
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var previous: Rect? = null

    init {
        // Compress the source mesh toward the inside of the rounded bevel. Its
        // radial derivative stays positive even at maximum refraction (1.5).
        val band = minOf(radius, 10f * density)
        val zoom = 1f + .052f * optics.magnification
        var at = 0
        for (j in 0..rows) {
            val y = (j * height / rows - margin - h * .5f) * zoom + h * .5f
            val dy = y - y.coerceIn(radius, h - radius)
            for (i in 0..cols) {
                val x = (i * width / cols - margin - w * .5f) * zoom + w * .5f
                val dx = x - x.coerceIn(radius, w - radius)
                val length = sqrt(dx * dx + dy * dy)
                val t = ((length - radius + band) / (2f * band)).coerceIn(0f, 1f)
                val bend = .8f * band * optics.refraction * t * t * (3f - 2f * t) /
                    length.coerceAtLeast(.001f)
                vertices[at++] = x - dx * bend
                vertices[at++] = y - dy * bend
            }
        }
    }

    fun draw(canvas: Canvas, rect: Rect) {
        if (art.isRecycled || !stage.overlaps(rect)) return
        val sx = w / rect.width
        val sy = h / rect.height
        if (rect != previous) {
            val fx = cols / width
            val fy = rows / height
            matrix.setScale(sx * fx, sy * fy)
            matrix.postTranslate((margin - rect.left * sx) * fx, (margin - rect.top * sy) * fy)
            // A separable [1, 2, 1] kernel in one nine-tap pass. Bilinear
            // filtering softens high-contrast detail under fine text.
            var weight = 0
            for (j in -1..1) for (i in -1..1) {
                val tap = (if (i == 0) 2 else 1) * (if (j == 0) 2 else 1)
                matrix.postTranslate(i * 1.35f, j * 1.35f)
                sampler.setLocalMatrix(matrix)
                weight += tap
                sample.alpha = (255 * tap + weight/2) / weight
                buffer.drawPaint(sample)
                matrix.postTranslate(-i * 1.35f, -j * 1.35f)
            }
            previous = rect
        }
        val saved = canvas.save()
        try {
            // Never stretch a border pixel across a popup outside the stage.
            canvas.clipRect((stage.left - rect.left) * sx, (stage.top - rect.top) * sy,
                (stage.right - rect.left) * sx, (stage.bottom - rect.top) * sy)
            canvas.drawBitmapMesh(frost, cols, rows, vertices, 0, null, 0, paint)
        } finally {
            canvas.restoreToCount(saved)
        }
    }
}
