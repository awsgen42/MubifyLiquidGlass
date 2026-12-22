package studio.mubilabs.mre.demo

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.mubilabs.mre.MreMenuPositionProvider

class MenuPositionTest {
    private val menu = MreMenuPositionProvider(marginPx = 12, gapPx = 8)
    private val phone = IntSize(390, 844)
    private val panel = IntSize(204, 176)

    @Test fun startEdgeFollowsLayoutDirection() {
        val anchor = IntRect(136, 96, 248, 144)
        assertEquals(IntOffset(136, 152), menu.calculatePosition(anchor, phone, LayoutDirection.Ltr, panel))
        assertEquals(IntOffset(44, 152), menu.calculatePosition(anchor, phone, LayoutDirection.Rtl, panel))
    }

    @Test fun preferredAboveKeepsThePanelOverTheSceneAndFallsBackNearTheTop() {
        val provider = MreMenuPositionProvider(12, 8, preferAbove = true)
        val info = IntRect(306, 540, 354, 588)
        val high = IntRect(306, 42, 354, 90)
        assertEquals(IntOffset(174, 356), provider.calculatePosition(info, phone, LayoutDirection.Ltr, panel))
        assertEquals(IntOffset(174, 98), provider.calculatePosition(high, phone, LayoutDirection.Ltr, panel))
    }

    @Test fun flipsAboveAndReportsClampedWindowBounds() {
        val button = IntRect(335, 744, 383, 792)
        var calls = 0
        val provider = MreMenuPositionProvider(12, 8) { anchor, bounds ->
            calls++
            assertEquals(button, anchor)
            assertEquals(IntRect(174, 560, 378, 736), bounds)
        }
        assertEquals(IntOffset(174, 560), provider.calculatePosition(button, phone, LayoutDirection.Ltr, panel))
        assertEquals(1, calls)
    }

    @Test fun pointerRemainsPhysicalInRtlAndIgnoresParentHeight() {
        val card = IntRect(20, 110, 370, 780)
        val provider = MreMenuPositionProvider(12, 8, IntOffset(235, 220))
        assertEquals(IntOffset(51, 338), provider.calculatePosition(card, phone, LayoutDirection.Rtl, panel))
        val bottom = MreMenuPositionProvider(12, 8, IntOffset(12, 630))
        assertEquals(IntOffset(12, 556), bottom.calculatePosition(card, phone, LayoutDirection.Rtl, panel))
    }

    @Test fun tightWindowsPreserveVisibilityBeforeMargins() {
        val anchor = IntRect(100, 159, 170, 207)
        val window = IntSize(360, 300)
        // Neither side has 176 pixels. The larger free area is above.
        assertEquals(IntOffset(100, 12), menu.calculatePosition(anchor, window, LayoutDirection.Ltr, panel))
        assertEquals(IntOffset(3, 4), menu.calculatePosition(anchor, IntSize(210,184), LayoutDirection.Ltr, panel))
        assertEquals(IntOffset(0, 0), menu.calculatePosition(anchor, IntSize(160,100), LayoutDirection.Rtl, panel))
    }

    @Test fun everyCornerRespectsInsetsAcrossPhoneWidths() {
        for (width in listOf(320, 360, 390, 412, 430)) {
            val window = IntSize(width, 740)
            for (dir in LayoutDirection.values()) {
                for (x in listOf(-40, 0, width - 40, width)) {
                    for (y in listOf(-80, 0, 700, 780)) {
                        val anchor = IntRect(x, y, x + 40, y + 40)
                        val result = menu.calculatePosition(anchor, window, dir, panel)
                        assertTrue(result.x >= 12 && result.x + panel.width <= width - 12)
                        assertTrue(result.y >= 12 && result.y + panel.height <= 728)
                    }
                }
            }
        }
    }
}
