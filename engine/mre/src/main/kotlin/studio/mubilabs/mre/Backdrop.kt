package studio.mubilabs.mre

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced

/** Shared pixel source. Supply a new bitmap for an image change. Panning
 * and zooming only change the viewport and never require a new image upload.
 * Use an opaque software ARGB_8888 image. Do not mutate or recycle it while
 * a renderer may be presenting it. Children are excluded from the source.
 */
@Composable
fun MreBackdrop(
    bitmap: Bitmap,
    modifier: Modifier = Modifier,
    viewport: Rect = Rect(0f, 0f, 1f, 1f),
    content: @Composable BoxScope.() -> Unit
) {
    require(!bitmap.isRecycled && bitmap.config == Bitmap.Config.ARGB_8888)
    require(viewport.left >= 0f && viewport.top >= 0f && viewport.right <= 1f &&
        viewport.bottom <= 1f && viewport.width > 0f && viewport.height > 0f)
    val anchor = remember { Anchor() }
    val layer = remember(bitmap, viewport) { ArtLayer(bitmap, viewport, anchor) }
    CompositionLocalProvider(LocalArt provides layer) {
        Box(modifier.onPlaced { anchor.coordinates = it }.drawWithCache {
            val w = size.width / viewport.width
            val h = size.height / viewport.height
            val dst = RectF(-viewport.left*w, -viewport.top*h,
                (1f-viewport.left)*w, (1f-viewport.top)*h)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            onDrawBehind {
                val canvas = drawContext.canvas.nativeCanvas
                val save = canvas.save()
                canvas.clipRect(0f, 0f, size.width, size.height)
                canvas.drawBitmap(bitmap, null, dst, paint)
                canvas.restoreToCount(save)
            }
        }, content = content)
    }
}

internal class Anchor { var coordinates: LayoutCoordinates? = null }
internal val LocalArt = compositionLocalOf<ArtLayer?> { null }
internal data class ArtLayer(val bitmap: Bitmap, val viewport: Rect, val anchor: Anchor)
internal data class BackdropFrame(val bitmap: Bitmap, val left: Float, val top: Float,
                                  val width: Float, val height: Float)

// The relative placement is stable across a scroll of the entire stage.
internal fun Anchor.relative(child: LayoutCoordinates): Rect? {
    val parent = coordinates ?: return null
    if (!parent.isAttached || !child.isAttached) return null
    val w = parent.size.width.toFloat()
    val h = parent.size.height.toFloat()
    if (w <= 0f || h <= 0f || child.size.width == 0 || child.size.height == 0) return null
    val offset = parent.localPositionOf(child, Offset.Zero)
    return Rect(offset.x/w, offset.y/h,
        (offset.x + child.size.width)/w, (offset.y + child.size.height)/h)
}

internal fun ArtLayer.frame(bounds: Rect, rtl: Boolean): BackdropFrame {
    val x = if (rtl) bounds.right else bounds.left
    return BackdropFrame(bitmap,
        bitmap.width * (viewport.left + x * viewport.width),
        bitmap.height * (viewport.top + bounds.top * viewport.height),
        bitmap.width * bounds.width * viewport.width * (if (rtl) -1f else 1f),
        bitmap.height * bounds.height * viewport.height)
}
