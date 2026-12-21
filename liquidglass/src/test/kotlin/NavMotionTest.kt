package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class NavMotionTest {
    @Test fun endpointsRespectTheRailAndRestingSizeAtEverySetting() {
        for (w in listOf(77, 217, 239, 687, 723, 941)) for (n in 2..6) {
            val slot = NavGeometry(w,112,n)
            var previous = 0
            for (step in 0..100) {
                val stretch = step * .01f
                val width = slot.bubbleWidth(1f,stretch)
                assertEquals(slot.width,slot.bubbleWidth(0f,stretch))
                assertTrue(width >= previous && width <= slot.width * 1.5f + .5f)
                previous = width
                for (position in listOf(-1f, .25f, 1.25f, n-1f, n+.5f))
                    for (speed in listOf(-1f,0f,1f)) {
                        val x = slot.x(position,false,width,speed)
                        assertTrue(x >= 0 && x + width <= w)
                        assertEquals(w - width - x,slot.x(position,true,width,speed))
                    }
            }
        }
    }

    @Test fun stretchControlsBoundsWithoutChangingFingerMapping() {
        val slot = NavGeometry(300,56,3)
        assertEquals(100,slot.bubbleWidth(1f,0f))
        assertEquals(130,slot.bubbleWidth(1f))
        assertEquals(150,slot.bubbleWidth(1f,1f))
        assertEquals(0f,navLiftScale(0f),0f)
        assertEquals(1f,navLiftScale(.60f),.00001f)
        for (i in 0..100) {
            val rise = navLiftScale(i/100f)
            assertTrue(rise >= 0f && rise * 12f < 15f)
            assertEquals(.5f,navDragPosition(80f,30f,0f,300,3,false),.0001f)
        }
    }

    @Test fun tapPulseHasTheSameProgressAtEquivalentAnimationTimes() {
        // Each playback rate receives the same number of logical 8 ms steps.
        val normal = NavImpact()
        val slow = NavImpact()
        val fast = NavImpact()
        for (i in 0..100) {
            val strike = i == 0 || i == 21
            normal.advance(strike,false,8_000_000L,navTimeScale(1f,1f))
            slow.advance(strike,false,16_000_000L,navTimeScale(1f,.5f))
            fast.advance(strike,false,4_000_000L,navTimeScale(1f,2f))
            assertEquals(normal.value,slow.value,.0001f)
            assertEquals(normal.value,fast.value,.0001f)
        }
        assertEquals(0f,normal.value,0f)
    }

    @Test fun accessibilityScaleWinsAndRateNeverCreatesInvalidTime() {
        for (rate in listOf(.5f, .85f, 1f, 2f)) {
            assertEquals(0f,navTimeScale(0f,rate),0f)
            assertEquals(2f/rate,navTimeScale(2f,rate),0f)
            val pulse = NavImpact()
            assertFalse(pulse.advance(true,true,16_000_000L,navTimeScale(0f,rate)))
            assertEquals(0f,pulse.value,0f)
        }
        for (bad in listOf(Float.NaN, Float.NEGATIVE_INFINITY,Float.POSITIVE_INFINITY, -5f)) {
            assertEquals(0f,navTimeScale(bad,1f),0f)
            assertEquals(0f,navTimeScale(1f,bad),0f)
        }
    }

    @Test fun directionChangesKeepTheShapeAndRefractionTogether() {
        val lens = Lens.Frame(340f,136f,1500f,30f,2f,.75f,false,0f,0f,0f,
            navigation=true,indicator=true)
        val field = NavField()
        for (i in -100..100) {
            val dir = i/100f
            field.place(5,-8,340,136,dir,1f,true,.75f)
            val shape = checkNotNull(field.shape)
            val frame = lens.withMotion(Offset.Zero,dir,false,field.contour.value)
            val tailRadius = 68f * (1f - .105f * frame.contour.y)
            assertEquals(minOf(shape.leftRadius,shape.rightRadius),tailRadius,.01f)
            assertEquals(68f,maxOf(shape.leftRadius,shape.rightRadius),.001f)
            assertEquals(0f,frame.prismX,0f)
            assertEquals(0f,frame.effectiveBlur,0f)
            if (abs(dir) > .5f) assertEquals(dir,frame.contour.x,.0001f)
            assertSame(lens,lens.withMotion(Offset.Zero,dir,true,field.contour.value))
        }
        field.place(5,-8,340,136,1f,1f,true,1f,0f)
        assertEquals(Offset.Zero,field.contour.value)
        field.place(5,-8,340,136,1f,1f,true)
        field.place(5,-8,340,136,1f,1f,false)
        assertNull(field.shape)
        assertEquals(Offset.Zero,field.contour.value)
    }

    @Test fun fastReversalDampsTheEdgeAndLeavesNoResidualOffset() {
        val wake = NavWake(0f)
        wake.advance(1f,1f,8_333_333L,1f)
        val first = wake.wake
        assertTrue(first in .45f.. .8f)
        wake.advance(0f,1f,8_333_333L,1f)
        assertTrue(abs(wake.wake - first) < 1.15f)
        repeat(240) { wake.advance(0f,0f,8_333_333L,1f) }
        assertTrue(wake.settled(0f,0f))
        assertEquals(0f,wake.wake,0f)
        assertEquals(0f,wake.speed,0f)
    }
}
