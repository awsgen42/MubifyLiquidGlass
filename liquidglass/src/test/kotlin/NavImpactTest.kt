package studio.mubilabs.glass.live

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class NavImpactTest {
    @Test fun oneFrameTapExpandsThenSettlesAcrossRefreshRates() {
        val peaks = mutableListOf<Float>()
        for (hz in listOf(60, 90, 120)) {
            val pulse = NavImpact()
            val dt = 1_000_000_000L / hz
            var peak = 0f
            var active = false
            repeat(hz) { i ->
                active = pulse.advance(i == 0, false, dt, 1f)
                peak = maxOf(peak, pulse.value)
            }
            peaks.add(peak)
            assertTrue(navSpan(0f, peak) > .48f)
            assertTrue(navBulge(0f, peak) > 2f)
            assertFalse(active)
            assertEquals(0f, pulse.value, 0f)
        }
        assertTrue(peaks.max() - peaks.min() < .05f)
    }

    @Test fun holdSleepsUntilReleaseOrAnotherTap() {
        val pulse = NavImpact()
        val dt = 16_666_667L
        repeat(45) { pulse.advance(false, true, dt, 1f) }
        assertFalse(pulse.advance(false, true, dt, 1f))
        assertEquals(.72f, pulse.value, .0001f)
        pulse.advance(false, false, dt, 1f)
        val partial = pulse.value
        assertTrue(partial in .4f.. .71f)
        assertTrue(pulse.advance(true, false, dt, 1f))
        assertTrue(abs(pulse.value - partial) < .20f)
        repeat(4) { pulse.advance(false, false, dt, 1f) }
        assertTrue(pulse.value > .80f)
        repeat(50) { pulse.advance(false, false, dt, 1f) }
        assertEquals(0f, pulse.value, 0f)
    }

    @Test fun zeroAnimatorScaleCancelsWithoutAResidualPulse() {
        val pulse = NavImpact()
        val dt = 16_666_667L
        pulse.advance(true, false, dt, 1f)
        assertTrue(pulse.value > 0f)
        assertFalse(pulse.advance(true, true, dt, 0f))
        assertEquals(0f, pulse.value, 0f)
        assertFalse(pulse.advance(false, false, dt, 1f))
        assertEquals(0f, pulse.value, 0f)
    }

    @Test fun heldCentreTabStretchesBeyondBothEdgesWithOnlyAShallowInwardRail() {
        for (density in listOf(1f, 1.5f, 2f, 2.625f, 3f, 4f)) {
            val pad = (5f*density).roundToInt()
            val height = (56f*density).roundToInt()
            val rail = height + 2*pad
            val strip = NavGeometry((300f*density).roundToInt(), height, 3)
            for (speed in listOf(0f, .14f)) {
                val w = strip.bubbleWidth(navSpan(speed,.72f))
                val inset = strip.verticalInset(1f,
                    (navBulge(speed,.72f,rail/density)*density).roundToInt(),w,
                    (16f*density).roundToInt())
                val fullHeight = height + 2*inset
                assertTrue(w.toFloat()/strip.width in 1.24f..1.27f)
                assertTrue(fullHeight.toFloat()/rail in 1.09f..1.13f)
                assertEquals(fullHeight-rail,2*(inset-pad))
                val shape=NavWaist.follow(w*.5f,w*.5f,rail.toFloat(),density,.72f,DefaultStretch)
                assertTrue(shape.inset/density in 1.5f..1.65f)
                assertTrue(shape.pull(0f)/density < .5f)
            }
        }
    }

    @Test fun widthStaysInTrackWhileBothVerticalEdgesCanRise() {
        val strip = NavGeometry(711, 112, 3)
        for (speed in -2..11) for (impact in -2..11) {
            val travel = speed * .1f
            val press = impact * .1f
            val width = strip.bubbleWidth(navSpan(travel, press))
            assertTrue(width in strip.width..strip.bubbleWidth(1f))
            assertTrue(navBulge(travel, press) in -1.4f..12f)
            for (step in 0..20) {
                val l = strip.x(step * .1f, false, width)
                val r = strip.x(step * .1f, true, width)
                assertEquals(711, l + width + r)
            }
        }
        assertEquals(0f, navBulge(0f, 0f), 0f)
        assertEquals(9.62f, navBulge(1f, 0f), .001f)
        assertTrue(navBulge(0f, .72f) in 8.5f..8.7f)
        assertEquals(9.62f, navBulge(1f, 1f), .001f)
    }

    @Test fun bothEdgesClearTheFiveDpInsetThenReturnToZero() {
        for (hz in listOf(60,90,120)) {
            val pulse = NavImpact()
            val dt = 1_000_000_000L / hz
            var visible = 0
            repeat(hz) { i ->
                pulse.advance(i==0, false, dt, 1f)
                val rise = navBulge(0f, pulse.value)
                if (rise > 8f) visible++
                assertTrue(rise in -1.4f..12f)
            }
            assertTrue("Too brief at $hz Hz", visible >= hz/30)
            assertEquals(0f, navBulge(0f, pulse.value), 0f)
        }
    }

    @Test fun contactAndSpeedBlendWithoutStackingOrJumping() {
        for (p in 0..100) {
            val press = p/100f
            for (i in 0 until 100) {
                val current = navBulge(i/100f,press)
                val next = navBulge((i+1)/100f,press)
                assertTrue(next >= current-.00001f && next-current < .18f)
                assertTrue(next <= 9.621f)
            }
        }
    }
}
