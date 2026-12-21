package studio.mubilabs.glass.live

import org.junit.Assert.*
import org.junit.Test

class GlassDimensionTest {
    @Test fun everyPercentageIsMonotonicAndLeavesTheVerticalAxisFixed() {
        for (track in listOf(199, 280, 667, 883)) {
            val g = NavGeometry(track, 117, 3)
            var previousWidth = 0
            var previousHeight = 0
            for (percent in 80..120) {
                val scale = percent / 100f
                val w = g.restingWidth(scale)
                val h = g.height + 2 * g.verticalInset(scale, 0, w, 32)
                assertTrue(w >= previousWidth && h >= previousHeight)
                assertEquals(g.width * scale, w.toFloat(), .51f)
                assertEquals(g.height * scale, h.toFloat(), 1.01f)
                assertEquals(g.height % 2, h % 2)
                assertEquals(w, g.bubbleWidth(0f,1f,scale))
                previousWidth = w
                previousHeight = h
            }
        }
    }

    @Test fun movingBoundsMirrorExactlyAcrossReversalsAndBothEndStops() {
        for (track in listOf(173, 252, 825)) for (count in 2..5) {
            val g = NavGeometry(track, 60, count)
            for (scale in listOf(.8f,1f,1.2f)) for (i in -3..43) {
                val p = i / 40f * (count-1)
                val width = g.bubbleWidth(.91f, 1f, scale)
                for (wake in listOf(-1f,-.02f,0f,.24f,1f)) {
                    val x = g.x(p, false, width, wake, g.restingWidth(scale))
                    val rtl = g.x(p, true, width, wake, g.restingWidth(scale))
                    assertTrue(x >= 0 && x + width <= track)
                    assertEquals(track, x + rtl + width)
                }
            }
        }
    }

    @Test fun restingSizeIsIndependentOfStretchAndVerticalClearance() {
        val g = NavGeometry(600, 120, 3)
        for (i in 80..120) {
            val scale = i / 100f
            val base = g.restingWidth(scale)
            assertEquals(base, g.bubbleWidth(1f,0f,scale))
            assertEquals(base * 1.5f, g.bubbleWidth(1f,1f,scale).toFloat(), .51f)
            assertEquals(16, g.verticalInset(scale, 99, base, 16))
            assertEquals(0, g.verticalInset(scale, 99, base, 0))
            assertTrue(g.height + 2 * g.verticalInset(scale, -100, base, 16) > 0)
        }
    }

    @Test fun addedBlurIsScopedByLayerAndPreservesOptOut() {
        val shared = GlassControlStyle(shared = true, trackBlur = 4f, bubbleBlur = 0f)
        assertEquals(5f, shared.surfaceBlur(3f, false), .001f)
        assertEquals(3f, shared.surfaceBlur(3f, true), 0f)
        assertEquals(3f, shared.copy(shared = false).surfaceBlur(3f, false), 0f)
        assertEquals(20f, shared.copy(bubbleBlur = 16f).surfaceBlur(16f, true), .001f)
    }
}
