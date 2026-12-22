package studio.mubilabs.mre

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.PopupPositionProvider

/**
 * Anchors a panel to the logical start of its parent or a press inside it.
 * [pointer] is measured in physical pixels from the parent's top left, even in RTL.
 * [onPlaced] receives both rectangles in window coordinates.
 *
 * A tight window shrinks the margins symmetrically. Constrain large menus to
 * the available size and make their contents scrollable in the calling layout.
 */
class MreMenuPositionProvider(
    val marginPx: Int,
    val gapPx: Int,
    val pointer: IntOffset? = null,
    val preferAbove: Boolean = false,
    val onPlaced: (IntRect, IntRect) -> Unit = { _, _ -> }
) : PopupPositionProvider {
    init {
        require(marginPx >= 0 && gapPx >= 0) { "Margins and gaps must be nonnegative" }
    }

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val width = popupContentSize.width
        val height = popupContentSize.height
        val freeX = (windowSize.width - width).coerceAtLeast(0)
        val freeY = (windowSize.height - height).coerceAtLeast(0)
        val insetX = minOf(marginPx, freeX / 2)
        val insetY = minOf(marginPx, freeY / 2)

        // Use wide intermediates for anchors displaced far outside a scrolling window.
        val rtl = layoutDirection == LayoutDirection.Rtl
        val start = when {
            pointer != null -> anchorBounds.left.toLong() + pointer.x
            rtl -> anchorBounds.right.toLong()
            else -> anchorBounds.left.toLong()
        }
        val x = (if (rtl) start - width else start)
            .coerceIn(insetX.toLong(), (freeX - insetX).toLong()).toInt()

        val pressY = pointer?.let { anchorBounds.top.toLong() + it.y }
        val below = (pressY ?: anchorBounds.bottom.toLong()) + gapPx
        val above = (pressY ?: anchorBounds.top.toLong()) - gapPx - height
        val low = insetY.toLong()
        val high = (freeY - insetY).toLong()
        // Honor the preferred side when it fits. Otherwise minimize overlap.
        val target = when {
            preferAbove && above >= low -> above
            below <= high -> below
            above >= low -> above
            below - high <= low - above -> below
            else -> above
        }
        val y = target.coerceIn(low, high).toInt()
        onPlaced(anchorBounds, IntRect(x, y, x + width, y + height))
        return IntOffset(x, y)
    }
}
