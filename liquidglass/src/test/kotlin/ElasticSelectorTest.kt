package studio.mubilabs.glass.live

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ElasticSelectorTest {
    @Test fun dragFollowsFingerIncludingMirroredLayout() {
        for (i in 0..2) {
            val center = i * 100f + 50f
            assertEquals(i.toFloat(), selectorPosition(center, 300, 3, false), .001f)
            assertEquals(2f - i, selectorPosition(center, 300, 3, true), .001f)
        }
        assertEquals(.5f, selectorPosition(100f, 300, 3, false), .001f)
        assertEquals(1.5f, selectorPosition(100f, 300, 3, true), .001f)
    }

    @Test fun dragBeyondTrackAndSingleTabStayInBounds() {
        assertEquals(0f, selectorPosition(-50f, 300, 3, false), 0f)
        assertEquals(2f, selectorPosition(400f, 300, 3, false), 0f)
        assertEquals(0f, selectorPosition(400f, 300, 3, true), 0f)
        assertEquals(0f, selectorPosition(400f, 300, 1, false), 0f)
        assertEquals(0f, selectorPosition(1f, 0, 2, true), 0f)
    }

    @Test fun springStretchIsBoundedAndRestoresOneCell() {
        for (i in -5..25) for (j in -5..25) {
            val a = pillEdges(i / 10f, j / 10f, 3, false)
            val b = pillEdges(i / 10f, j / 10f, 3, true)
            assertTrue(a.left >= 0f && a.right <= 3f)
            assertTrue(a.right - a.left in .999f..1.321f)
            assertEquals(3f - a.right, b.left, .001f)
            assertEquals(3f - a.left, b.right, .001f)
            if (i == j) assertEquals(1f, a.right - a.left, .001f)
        }
        assertTrue(pillEdges(1f, 0f, 3, false).left < 1f)
        assertTrue(pillEdges(1f, 2f, 3, false).right > 2f)
    }

    @Test fun interruptedSpringKeepsItsGrabOffset() {
        // Grabbing the moving thumb off-center must not snap to an integer.
        val grabbed = .72f
        assertEquals(grabbed, selectorDrag(145f, 145f, grabbed, 300, 3, false), .0001f)
        assertEquals(grabbed + .2f, selectorDrag(165f, 145f, grabbed, 300, 3, false), .0001f)
        assertEquals(grabbed, selectorDrag(145f, 145f, grabbed, 300, 3, false), .0001f)
        assertEquals(.72f, selectorDrag(155f, 155f, grabbed, 300, 3, true), .0001f)
        assertEquals(.92f, selectorDrag(135f, 155f, grabbed, 300, 3, true), .0001f)
    }

    @Test fun offThumbSwipeCatchesFingerWithoutJump() {
        assertEquals(0f, selectorDrag(150f, 150f, 0f, 300, 3, false), .001f)
        assertTrue(selectorDrag(151f, 150f, 0f, 300, 3, false) < .04f)
        assertEquals(1.5f, selectorDrag(200f, 150f, 0f, 300, 3, false), .001f)
        assertEquals(2f, selectorDrag(250f, 150f, 0f, 300, 3, false), .001f)
    }

    @Test fun dragStaysInBoundsAtTrackEndsAndMirrorsInRtl() {
        for (x in -200..500 step 4) {
            val a = selectorDrag(x.toFloat(), 25f, 0f, 300, 3, false)
            val b = selectorDrag(300f - x, 275f, 0f, 300, 3, true)
            assertTrue(a in 0f..2f)
            assertEquals(a, b, .0001f)
        }
        assertEquals(0f, selectorDrag(120f, 120f, 0f, 200, 1, true), .001f)
        assertEquals(.35f, selectorDrag(120f, 120f, .35f, 0, 3, true), .001f)
    }

    @Test fun liveTailRetargetsAndStopsRequestingFrames() {
        val tail = SelectorTail(0f)
        repeat(12) { tail.advance((it + 1) / 6f, 8_333_333L, 1f) }
        assertTrue(tail.position > .05f && tail.position < 2f)
        val before = tail.position
        tail.advance(0f, 0L, 1f)
        assertEquals(before, tail.position, .0001f)
        var frames = 0
        while (tail.advance(0f, 8_333_333L, 1f) && frames < 120) frames++
        assertTrue(frames in 1..119)
        assertEquals(0f, tail.position, 0f)
        assertTrue(!tail.advance(0f, 16_666_667L, 1f))
    }

    @Test fun tailHonorsRefreshRateAndSystemAnimatorScale() {
        fun sample(n: Int, dt: Long, scale: Float): Float {
            val tail = SelectorTail(0f)
            repeat(n) { tail.advance(1f, dt, scale) }
            return tail.position
        }
        val normal = sample(6, 16_666_667L, 1f)
        assertEquals(normal, sample(12, 8_333_333L, 1f), .02f)
        assertEquals(normal, sample(12, 16_666_667L, 2f), .02f)
        assertTrue(sample(6, 16_666_667L, 2f) < normal)
        assertEquals(1f, sample(1, 0L, 0f), 0f)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlintPixelsTest {
    @Test fun directionSwapsWarmAndCoolEdgesWithoutTintingTheLabel() {
        val bitmap = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(android.graphics.Canvas(bitmap))
        val scope = CanvasDrawScope()
        val cache = PrismGlints(2f)
        fun render(x: Float): Pair<Int, Int> {
            bitmap.eraseColor(Color.BLACK)
            scope.draw(Density(2f), LayoutDirection.Ltr, canvas, Size(200f, 100f)) {
                drawPrismGlints(cache, Offset(x, 0f), 50f)
            }
            assertEquals(Color.BLACK, bitmap.getPixel(100, 50))
            var left = 0
            var right = 0
            for (y in 12..87) for (i in 0..17) {
                val a = bitmap.getPixel(i, y)
                val b = bitmap.getPixel(199 - i, y)
                left += Color.red(a) - Color.green(a)
                right += Color.red(b) - Color.green(b)
            }
            return left to right
        }
        try {
            assertEquals(0 to 0, render(0f))
            val forward = render(1f)
            val reverse = render(-1f)
            assertTrue(forward.first > 1000 && forward.second < -1000)
            assertTrue(reverse.first < -1000 && reverse.second > 1000)
        } finally {
            bitmap.recycle()
        }
    }
}
