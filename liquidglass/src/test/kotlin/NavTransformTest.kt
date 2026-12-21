package studio.mubilabs.glass.live

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class NavTransformTest {
    @Test fun restingCapsuleSurvivesFractionalCellsAndReversals() {
        for (w in listOf(299, 300, 301, 713)) for (n in 2..6) {
            val slot = NavGeometry(w, 112, n)
            val expected = (w.toFloat() / n).roundToInt()
            for (i in -10..(n * 100)) {
                val position = i / 100f
                val a = slot.x(position, false)
                val b = slot.x(position, true)
                assertEquals(expected, slot.width)
                assertEquals(expected, slot.bubbleWidth(0f))
                assertEquals(112, slot.height)
                assertTrue(a in 0..(w - expected))
                assertEquals(w - expected - a, b)
            }
            assertEquals(0, slot.x(0f, false))
            assertEquals(w - expected, slot.x(n - 1f, false))
        }
    }

    @Test fun centerTracksPixelsBothWaysWithoutGrabJump() {
        for (rtl in listOf(false, true)) for (w in listOf(300, 301, 667)) {
            val slot = NavGeometry(w, 56, 3)
            val down = w * .46f
            val grabbed = .93f
            val start = slot.x(grabbed, rtl)
            val expanded = slot.bubbleWidth(.88f)
            val expandedStart = slot.x(grabbed, rtl, expanded)
            for (dx in (-65..65) + (65 downTo -65)) {
                val position = navDragPosition(down + dx, down, grabbed, w, 3, rtl)
                assertEquals(start + dx, slot.x(position, rtl))
                assertEquals(expandedStart + dx, slot.x(position, rtl, expanded))
                assertEquals((w / 3f).roundToInt(), slot.width)
                assertEquals(56, slot.height)
            }
        }
    }

    @Test fun extremeSwipesStayInsideTrackAndMirrorInRtl() {
        for (dx in listOf(-2000f, 2000f)) {
            val left = navDragPosition(140f + dx, 140f, .8f, 300, 3, false)
            val right = navDragPosition(160f - dx, 160f, .8f, 300, 3, true)
            assertEquals(if (dx < 0f) 0f else 2f, left, 0f)
            assertEquals(left, right, 0f)
        }
        val single = NavGeometry(300, 112, 1)
        assertEquals(300, single.width)
        assertEquals(300, single.bubbleWidth(1f))
        assertEquals(0, single.x(1f, true))
    }

    @Test fun bubbleExpandsFromCenterAndRollsInwardAtEdges() {
        for (w in listOf(299, 300, 301, 713)) for (n in 2..6) {
            val slot = NavGeometry(w, 112, n)
            val max = slot.width + (.30f * slot.width).roundToInt()
            assertEquals(max, slot.bubbleWidth(2f))
            assertEquals(slot.width, slot.bubbleWidth(-1f))
            for (s in 0..10) {
                val size = slot.bubbleWidth(s / 10f)
                assertTrue(size in slot.width..max)
                for (step in -10..n*10) {
                    val p = step / 10f
                    val left = slot.x(p, false, size)
                    val right = slot.x(p, true, size)
                    assertEquals(w - size, left + right)
                    assertTrue(left >= 0 && left + size <= w)
                    if (left > 0 && left + size < w)
                        assertTrue(abs(left + size * .5f - (p + .5f) * w / n) < .501f)
                }
            }
        }
    }

    @Test fun swipeSpeedDrivesWidthIndependentlyOfDirectionAndGrip() {
        val slot = NavGeometry(300, 56, 3)
        fun width(speed: Float, held: Boolean) =
            slot.bubbleWidth(navBubbleTarget(speed, held, 1f))
        assertEquals(100, width(0f, false))
        assertTrue(width(0f, true) in 103..106)
        assertTrue(width(.25f, true) < width(.8f, true))
        assertTrue(width(.9f, false) >= 125)
        assertEquals(130, width(1f, true))
        for (step in 0..10) {
            assertEquals(width(step / 10f, true), width(-step / 10f, true))
        }
        assertEquals(0f, navBubbleTarget(1f, true, 0f), 0f)
    }

    @Test fun releaseRetargetsSmoothlyAtDifferentFrameRates() {
        for (hz in listOf(60, 90, 120)) {
            val bubble = navBubbleSpring()
            val dt = 1_000_000_000L / hz
            repeat(hz / 10) { bubble.advance(navBubbleTarget(.94f, true, 1f), dt, 1f) }
            val high = bubble.position
            assertTrue(high in .90f..1.05f)
            bubble.advance(navBubbleTarget(-.94f, true, 1f), dt, 1f)
            assertTrue(abs(high - bubble.position) < .03f)
            bubble.advance(0f, dt, 1f)
            assertTrue(bubble.position > .5f && bubble.position < high)
            repeat(hz / 2) { bubble.advance(0f, dt, 1f) }
            assertFalse(bubble.advance(0f, dt, 1f))
            assertEquals(0f, bubble.position, 0f)
            bubble.advance(1f, dt, 1f)
            assertFalse(bubble.advance(navBubbleTarget(1f, true, 0f), dt, 0f))
            assertEquals(0f, bubble.position, 0f)
        }
    }
}
