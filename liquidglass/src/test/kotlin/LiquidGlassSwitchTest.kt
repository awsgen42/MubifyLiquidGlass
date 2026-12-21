package studio.mubilabs.glass.live

import org.junit.Assert.*
import org.junit.Test

class LiquidGlassSwitchTest {
    @Test fun dragIsDensityIndependentAndMirrored() {
        for (u in listOf(1f, 1.5f, 2.625f, 3f, 4f)) {
            val ltr = SwitchRail(u, false)
            val rtl = SwitchRail(u, true)
            assertEquals(.75f, ltr.drag(.25f, 11f*u), .0001f)
            assertEquals(.75f, rtl.drag(.25f, -11f*u), .0001f)
            assertEquals(1f, rtl.drag(.75f, -99f*u), 0f)
            assertEquals(0f, ltr.drag(.75f, -99f*u), 0f)
            assertEquals(.4f, ltr.drag(.4f, Float.NaN), 0f)
        }
    }

    @Test fun contactAndMotionMirrorInsideTouchArea() {
        val normal = SwitchRail(2.625f, false)
        val mirror = SwitchRail(2.625f, true)
        for (i in -5..105) for (p in listOf(0f, .5f, 1f, 1.2f)) {
            val t = i/100f
            val w = normal.widthAt(t, p)
            val a = normal.left(t, w)
            val b = mirror.left(t, w)
            assertEquals(normal.width, a + w + b, .0001f)
            // The glass passes the rail, but its shadow stays in the hit box.
            assertTrue(a + 4f*2.625f > 1f*2.625f && b + 4f*2.625f > 1f*2.625f)
            assertTrue(w >= normal.heightAt(p) - .001f)
            assertTrue(w >= normal.diameter)
        }
        assertTrue(normal.widthAt(0f,1f) > normal.diameter)
        assertTrue(normal.widthAt(.5f,1f) > normal.widthAt(0f,1f))
    }

    @Test fun releaseNearCenterDoesNotFlipByAccident() {
        val rail = SwitchRail(1f, false)
        assertFalse(rail.resolve(.52f, false))
        assertTrue(rail.resolve(.48f, true))
        assertFalse(rail.resolve(.35f, true))
        assertTrue(rail.resolve(.65f, false))
        assertTrue(rail.resolve(rail.drag(.9f, -6f), false))
        assertFalse(rail.resolve(rail.drag(.9f, -15f), false))
    }

    @Test fun glassExtendsPastBothLipsWhileTheShadowStaysInsideTheHitBox() {
        for (u in listOf(1f, 1.5f, 2.625f, 3f, 4f)) {
            val rail = SwitchRail(u, false)
            assertEquals(rail.diameter, rail.heightAt(0f), .001f)
            assertEquals(rail.diameter, rail.widthAt(.5f, 0f), .001f)
            assertEquals(3.75f*u, (rail.heightAt(1f) - rail.height)*.5f, .001f)
            assertEquals(49f*u, rail.widthAt(.5f, 1f), .001f)
            for (i in -10..110) {
                val lift = i/100f
                val radius = rail.heightAt(lift)*.5f
                assertTrue(radius + (1.75f+.85f)*u < 24f*u)
                val w = rail.widthAt(.5f, lift)
                assertTrue(w >= 2*radius - .001f && w <= 49f*u + .001f)
            }
        }
    }

    @Test fun instantActivationPulsesAndRestsAtEverySimulatedRefreshRate() {
        for (hz in listOf(60, 90, 120)) {
            val bubble = SwitchMorph(0f)
            var peak = 0f
            var moving = false
            repeat(hz) { frame ->
                moving = bubble.advance(1f, false, frame == 0, 1_000_000_000L/hz, 1f)
                peak = maxOf(peak, bubble.lift)
            }
            assertTrue(peak > .94f)
            assertFalse(moving)
            assertEquals(0f, bubble.lift, 0f)
            assertEquals(0f, bubble.wake, 0f)
        }
    }

    @Test fun heldThumbSleepsAndReversesItsTrailingEdge() {
        val bubble = SwitchMorph(0f)
        val dt = 16_666_667L
        repeat(36) { bubble.advance(0f, true, false, dt, 1f) }
        assertFalse(bubble.advance(0f, true, false, dt, 1f))
        assertEquals(1f, bubble.lift, 0f)
        bubble.advance(1f, true, false, dt, 1f)
        assertTrue(bubble.wake > .8f)
        repeat(4) { bubble.advance(1f, true, false, dt, 1f) }
        bubble.advance(0f, true, false, dt, 1f)
        assertTrue(bubble.wake < -.8f)
        assertEquals(1f, bubble.lift, 0f)
        repeat(36) { bubble.advance(0f, false, false, dt, 1f) }
        assertFalse(bubble.advance(0f, false, false, dt, 1f))
        assertEquals(0f, bubble.lift, 0f)
    }

    @Test fun scaleZeroOrInvalidClearsActivationAndLagImmediately() {
        for (scale in listOf(0f, -1f, Float.NaN, Float.POSITIVE_INFINITY)) {
            val bubble = SwitchMorph(0f)
            bubble.advance(.4f, true, true, 33_333_333L, 1f)
            assertTrue(bubble.lift > 0f && bubble.wake > 0f)
            assertFalse(bubble.advance(1f, true, true, 0L, scale))
            assertEquals(0f, bubble.lift, 0f)
            assertEquals(0f, bubble.wake, 0f)
            assertFalse(bubble.advance(1f, false, false, 16_666_667L, 1f))
        }
    }
}
