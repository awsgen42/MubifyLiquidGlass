package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class LensGeometryTest {
    @Test fun travelIsClampedEvenWhileResizing() {
        assertEquals(Offset(45f,-11f), boundedPosition(Offset(92f,-48f),45f,11f))
        assertEquals(Offset.Zero, boundedPosition(Offset(8f,-8f),-7f,0f))
    }
    @Test fun dragStretchIsBoundedAndReversible() {
        assertEquals(1f, strain(Offset.Zero, 90f), 0f)
        assertEquals(1.095f, strain(Offset(320f,0f),90f), .0001f)
        assertEquals(.905f, strain(Offset(0f,-320f),90f), .0001f)
        assertEquals(1f, strain(Offset(30f,40f),0f), 0f)
    }
    @Test fun directionsAreFiniteAndNormalized() {
        for (x in -10..10) for (y in -10..10) {
            val light = lightVector(Offset(x * .1f, y * .1f))
            assertEquals(1f, light.getDistance(), .00001f)
        }
        assertTrue(lightVector(Offset(1f,0f)).x > 0f)
        assertTrue(lightVector(Offset(-1f,0f)).x < 0f)
    }

    @Test fun softEdgeIsSymmetricMonotonicAndReversesImmediately() {
        assertEquals(63f, dragAxis(0f, 63f, 100f), .0001f)
        var pos = 0f
        repeat(140) {
            val next = dragAxis(pos, 1f, 100f)
            assertTrue(next >= pos && next <= 100f)
            assertEquals(-next, dragAxis(-pos, -1f, 100f), .0001f)
            pos = next
        }
        assertEquals(dragAxis(0f, 140f, 100f), pos, .001f)
        assertEquals(pos - 2f, dragAxis(pos, -2f, 100f), .0001f)
        assertEquals(0f, dragAxis(pos, -2f, 0f), 0f)
        assertEquals(99f, dragAxis(100f, -1f, 100f), 0f)
    }

    @Test fun releaseVelocityDampsAtEdgesAndRejectsInvalidReadings() {
        val bounds = Offset(100f, 50f)
        val out = launchVelocity(Offset(1800f, -900f), Offset(99f, -50f), bounds, 1f)
        assertEquals(10f, out.x, .0001f)
        assertEquals(0f, out.y, .0001f)
        val inward = launchVelocity(Offset(-4000f, 3000f), bounds, bounds, 2f)
        assertEquals(840f, inward.getDistance(), .001f)
        assertTrue(inward.x < 0f)
        val invalid = launchVelocity(Offset(Float.NaN, Float.POSITIVE_INFINITY), Offset.Zero, bounds, 1f)
        assertEquals(Offset.Zero, invalid)
    }
}
