package studio.mubilabs.glass.live

import org.junit.Assert.*
import org.junit.Test

class MotionStepTest {
    @Test fun firstIntervalMatchesTheDisplayInsteadOfAlwaysAssuming60Hz() {
        for (hz in listOf(24f, 59.94f, 60f, 90f, 120f, 144f, 165f, 240f)) {
            val step = initialIntervalNs(hz)
            assertEquals(1_000_000_000.0,step * hz.toDouble(), hz / 2.0)
        }
        for (hz in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY, 5000f)) {
            assertEquals(16_666_667L,initialIntervalNs(hz))
        }
    }

    @Test fun tapReachesTheSamePointAfterOneThirtiethOfASecond() {
        val heights = listOf(60,90,120).map { hz ->
            val pulse = NavImpact()
            repeat(hz / 30) { i -> pulse.advance(i == 0,false,initialIntervalNs(hz.toFloat()),1f) }
            navBulge(0f,pulse.value)
        }
        assertTrue(heights.min() > 1f)
        assertTrue(heights.max() - heights.min() < .02f)
    }
}
