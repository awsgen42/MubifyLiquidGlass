package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import kotlin.math.min
import kotlin.math.roundToInt

/** The surface is sampled at the current bounds. Rows keep their final layout. */
internal data class MenuBubble(val left: Int, val top: Int, val width: Int, val height: Int) {
    val center get() = Offset(left + width/2f, top + height/2f)
}

internal fun glassRamp(from: Float, to: Float, progress: Float): Float {
    val u = ((progress - from) / (to - from)).coerceIn(0f, 1f)
    return u * u * (3f - 2f * u)
}

// When the sheet is narrow it is a capsule. After it spreads, the shoulders
// follow the wider edge into a rounded menu. Matching end derivatives avoid a kink.
internal fun menuBubbleRadius(phase: Float): Float =
    25f + 57f * (1f - glassRamp(.33f, 1f, phase))

internal fun menuClarity(host: Float): Float = .52f + .37f * host.coerceIn(0f,1f)

internal fun menuBubble(
    frame: IntSize, panel: IntSize, anchor: Rect, phase: Float, density: Float,
    margin: Int, gap: Int, widthScale: Float = 1f, heightScale: Float = 1f, strain: Float = 1f
): MenuBubble {
    val destination = menuPosition(frame, panel, anchor, gap, margin)
    val end = Offset(destination.x.toFloat(), destination.y.toFloat())
    val extent = min(panel.width, panel.height)
    val pivot = menuPivot(panel, anchor.center - end, 25f * density) + end
    val point = if (anchor.isEmpty) pivot else anchor.center
    val d = min(anchor.width, anchor.height).coerceIn(34f * density, 50f * density)
        .coerceAtMost(extent.toFloat())
    val t = phase.coerceIn(0f, 1f)
    // Size the seed without scaling the final labels. Bound the delayed
    // axis so its first derivative stays positive at maximum stretch.
    val x0 = min(panel.width.toFloat(), d * widthScale)
    val y0 = min(panel.height.toFloat(), d * heightScale)
    val pulse = (phase - 1f).coerceIn(0f,.05f) * strain
    val lead = t * (1f-t) * (1f-t) * strain.coerceIn(0f,1.55f)
    val width = (x0 + (panel.width - x0) * (t + .78f*lead + .74f*pulse))
        .roundToInt().coerceIn(0, frame.width)
    val height = (y0 + (panel.height - y0) * (t - .60f*lead + .88f*pulse))
        .roundToInt().coerceIn(0, frame.height)
    val target = end + Offset(panel.width * .5f, panel.height * .5f)
    val at = point + (target - point) * t + (pivot - point) * (lead * .48f)
    val x = (at.x - width/2f).roundToInt().coerceIn(0,frame.width-width)
    val y = (at.y - height/2f).roundToInt().coerceIn(0,frame.height-height)
    return MenuBubble(x,y,width,height)
}
