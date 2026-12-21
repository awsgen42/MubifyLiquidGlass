package studio.mubilabs.mre

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import kotlin.math.abs

/** A single cover crop shared by the image and its glass children. Offsets
 * are fractions of the available pan distance, not of the bitmap size. */
internal class Crop(source: Bitmap, size: IntSize, zoom: Float) {
    private val w = size.width.coerceAtLeast(1)
    private val h = size.height.coerceAtLeast(1)
    private val cover = maxOf(w.toFloat()/source.width, h.toFloat()/source.height) * zoom
    val spanX = (source.width * cover - w).coerceAtLeast(0f)
    val spanY = (source.height * cover - h).coerceAtLeast(0f)
    private val rx = w / (spanX + w)
    private val ry = h / (spanY + h)
    fun rect(x: Float, y: Float): Rect {
        val left = (1f - rx) * x.coerceIn(0f,1f)
        val top = (1f - ry) * y.coerceIn(0f,1f)
        return Rect(left, top, (left+rx).coerceAtMost(1f), (top+ry).coerceAtMost(1f))
    }
}

/**
 * Pan a bitmap behind stationary [MreNavigation], [MreSlider] and [MreSwitch] controls.
 * The gesture is nested in the host scroll and releases unconsumed deltas
 * at both boundaries. Supply a 0..1 sweep to drive repeatable measurements.
 */
@Composable
fun MreScrollingBackdrop(
    bitmap: Bitmap,
    modifier: Modifier = Modifier,
    zoom: Float = 1f,
    initialPanY: Float = 0f,
    autoPan: Boolean = false,
    sweep: Float? = null,
    onManualPan: () -> Unit = {},
    content: @Composable BoxScope.() -> Unit
) {
    require(zoom.isFinite() && zoom in 1f..4f && initialPanY in 0f..1f)
    require(sweep == null || sweep in 0f..1f)
    var size by remember { mutableStateOf(IntSize.Zero) }
    var x by remember(bitmap) { mutableFloatStateOf(.5f) }
    var y by remember(bitmap) { mutableFloatStateOf(initialPanY) }
    val crop = remember(size, bitmap, zoom) { Crop(bitmap, size, zoom) }
    val activeCrop by rememberUpdatedState(crop)
    val stop by rememberUpdatedState(onManualPan)
    val horizontal = rememberScrollableState { delta ->
        if (crop.spanX < 1f) return@rememberScrollableState 0f
        val old = x
        x = (x - delta / crop.spanX).coerceIn(0f, 1f)
        if (old != x) stop()
        (old - x) * crop.spanX
    }
    val vertical = rememberScrollableState { delta ->
        if (crop.spanY < 1f) return@rememberScrollableState 0f
        val old = y
        y = (y - delta / crop.spanY).coerceIn(0f, 1f)
        if (old != y) stop()
        (old - y) * crop.spanY
    }
    val rate = with(LocalDensity.current) { 52.dp.toPx() }
    LaunchedEffect(bitmap, autoPan, sweep == null, rate) {
        if (!autoPan || sweep != null) return@LaunchedEffect
        val motion = coroutineContext[MotionDurationScale]
        var sign = 1f
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val scale = motion?.scaleFactor ?: 1f
            if (scale <= 0f) break
            val spans = activeCrop
            val alongX = spans.spanX > spans.spanY
            val span = if (alongX) spans.spanX else spans.spanY
            val dt = ((now-last) / 1e9f).coerceIn(0f,.05f)
            last = now
            if (span < 1f) continue
            val target = (if (alongX) x else y) + sign * rate * dt / (span*scale)
            if (target >= 1f || target <= 0f) sign = -sign
            if (alongX) x = target.coerceIn(0f,1f) else y = target.coerceIn(0f,1f)
        }
    }
    val manual = sweep == null
    val viewport = if (sweep != null) {
        if (crop.spanX > crop.spanY) crop.rect(sweep,.5f) else crop.rect(.5f,sweep)
    } else crop.rect(x,y)
    MreBackdrop(bitmap, modifier.onSizeChanged { size = it }
        .scrollable(vertical, Orientation.Vertical, enabled=manual && crop.spanY >= 1f)
        .scrollable(horizontal, Orientation.Horizontal, enabled=manual && crop.spanX >= 1f)
        .semantics {
            if (manual) scrollBy { dx, dy ->
                val consumedX = horizontal.dispatchRawDelta(-dx)
                val consumedY = vertical.dispatchRawDelta(-dy)
                abs(consumedX)+abs(consumedY) > 0f
            }
        }, viewport, content)
}
