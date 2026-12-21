package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassTiltTest {
    // Right edge raised, about 30 degrees around device Y.
    private val raised = floatArrayOf(.8660254f,0f,-.5f, 0f,1f,0f, .5f,0f,.8660254f)
    private val level = floatArrayOf(1f,0f,0f, 0f,1f,0f, 0f,0f,1f)

    @Test fun neutralRelativeToFirstReadingAndAfterRotation() {
        val f = TiltFilter()
        assertEquals(Offset.Zero, f.rotation(raised, 0, 0))
        assertEquals(0f, f.rotation(raised, 0, 20_000_000).x, .001f)
        assertTrue(f.rotation(level, 0, 40_000_000).x < 0f)
        assertEquals(Offset.Zero, f.rotation(level, 1, 60_000_000))
    }

    @Test fun allFourDisplayAxesAndBounds() {
        val direction = listOf(Offset(1f,0f), Offset(0f,-1f), Offset(-1f,0f), Offset(0f,1f))
        for (display in direction.indices) {
            val f = TiltFilter()
            f.rotation(level, display, 0)
            var sample = Offset.Zero
            repeat(30) { sample = f.rotation(raised, display, (it + 1) * 20_000_000L) }
            assertEquals(direction[display].x, sample.x, .001f)
            assertEquals(direction[display].y, sample.y, .001f)
        }
    }

    @Test fun accelerometerRejectsNoiseFreeFallAndSpikes() {
        val f = TiltFilter()
        f.gravity(floatArrayOf(0f, 0f, 9.8f), 0, 0, true)
        for (x in listOf(.15f, -.21f, 35f, Float.NaN)) {
            assertEquals(0f, f.gravity(floatArrayOf(x, 0f, 9.8f), 0, 20_000_000, true).x, .001f)
        }
        val first = f.gravity(floatArrayOf(4.9f, 0f, 8.5f), 0, 40_000_000, true)
        assertTrue(first.x in .10f.. .18f)
        assertEquals(first, f.gravity(FloatArray(3), 0, 60_000_000, true))
        assertEquals(first, f.gravity(floatArrayOf(-4.9f, 0f, 8.5f), 0, 1, true))
    }

    @Test fun uprightGravityPitchAndReturnToCenter() {
        val f = TiltFilter()
        val upright = floatArrayOf(0f, 9.8f, 0f)
        f.gravity(upright, 0, 0, false)
        assertTrue(f.gravity(floatArrayOf(0f, 8.5f, 4.9f), 0, 20_000_000, false).y > .1f)
        var last = Offset.Zero
        repeat(30) { last = f.gravity(upright, 0, (it + 2) * 20_000_000L, false) }
        assertEquals(0f, last.y, .001f)
    }
}
