package studio.mubilabs.glass.live

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class NavWakeTest {
    @Test fun trailingGlassFollowsTheFingerWithoutPullingTheLensOffCentre() {
        val slot = NavGeometry(500, 56, 5)
        val drift = NavWake(1f)
        val dt = 16_666_667L
        drift.advance(2f, 1f, dt, 1f)
        val width = slot.bubbleWidth(drift.speed)
        val x = slot.x(2f, false, width, drift.wake)
        assertTrue(drift.wake > .8f)
        assertTrue(width in 121..130)
        val lag = 250f - (x + width*.5f)
        assertTrue("The centre should trail by less than 3% of a tab", lag in .5f..3f)
        assertTrue("Both sides stretch around the tab", x<200 && x+width>300)
        assertEquals(500 - width - x, slot.x(2f, true, width, drift.wake))
        repeat(90) { drift.advance(2f, 0f, dt, 1f) }
        assertTrue(drift.settled(2f,0f))
        assertEquals(0f, drift.wake, 0f)
        assertEquals(200, slot.x(2f,false,slot.bubbleWidth(drift.speed),drift.wake))
    }

    @Test fun reversalFlipsTheWakeWhileTheShouldersRetainVolume() {
        for (hz in listOf(60,90,120)) {
            val dt = 1_000_000_000L / hz
            val drift = NavWake(0f)
            val steps = hz / 5
            repeat(steps) { drift.advance((it+1f)/steps,1f,dt,1f) }
            val first = drift.wake
            assertTrue(first > .40f)
            repeat(steps) {
                drift.advance(1f - (it+1f)/steps,1f,dt,1f)
                assertTrue(drift.speed in .90f..1f)
            }
            assertTrue(drift.wake < -.40f)
            assertTrue(abs(drift.wake + first) < .03f)
        }
    }

    @Test fun longTravelNeverLeavesTheStripAndSnapsWithAnimationsOff() {
        val slot = NavGeometry(713, 112, 6)
        val drift = NavWake(0f)
        for (p in listOf(4f, 5f, 7f, 1.25f, -1f, 0f, 2f)) {
            drift.advance(p,1f,16_666_667L,1f)
            val w = slot.bubbleWidth(drift.speed)
            assertTrue(w in slot.width..slot.bubbleWidth(1f))
            val x = slot.x(p,false,w,drift.wake)
            assertTrue(x >= 0 && x + w <= 713)
            assertEquals(713 - w - x, slot.x(p,true,w,drift.wake))
        }
        assertFalse(drift.advance(2f,0f,16_666_667L,0f))
        assertTrue(drift.settled(2f,0f))
        assertEquals(0f,drift.wake,0f)
        assertEquals(0f,drift.speed,0f)
    }

    @Test fun releaseCarriesOnlyMomentumTowardTheNearestCell() {
        assertEquals(3f,navReleaseSpeed(300f,300,3,false,.7f,1),.001f)
        assertEquals(3f,navReleaseSpeed(-300f,300,3,true,.7f,1),.001f)
        assertEquals(0f,navReleaseSpeed(-300f,300,3,false,.7f,1),0f)
        assertEquals(0f,navReleaseSpeed(100f,300,3,false,1f,1),0f)
        assertEquals(0f,navReleaseSpeed(Float.NaN,300,3,false,.7f,1),0f)
        assertEquals(.8f,navReleaseSpeed(5000f,300,3,false,.95f,1),.001f)
        assertEquals(-6.5f,navReleaseSpeed(-5000f,300,3,false,.45f,0),.001f)
    }

    @Test fun curvedWaistGrowsGraduallyWithoutAReversalJump() {
        val levels=(0..100).map { navPinch(it/100f,148f,48f) }
        assertTrue(levels.zipWithNext().all { (a,b)-> a<=b && b-a < .021f })
        for (i in 0..100) {
            val m=i*.01f
            assertTrue(navPinch(m,148f,48f)==navPinch(-m,148f,48f))
            assertTrue(navPinch(m,48f,48f)==0f)
        }
    }
}
