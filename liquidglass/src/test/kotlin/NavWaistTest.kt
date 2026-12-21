package studio.mubilabs.glass.live

import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class NavWaistTest {
    private fun waist(cx: Float = 156f, lift: Float = 1f, stretch: Float = .6f) =
        NavWaist.follow(cx, 52f, 66f, 1f, lift, stretch)

    @Test fun lossOfContactAndZeroStretchRestoreAFlatRail() {
        for (level in listOf(-1f, 0f, Float.NaN)) {
            assertSame(NavWaist.Flat, waist(lift=level))
            assertSame(NavWaist.Flat, waist(stretch=level))
        }
        assertSame(NavWaist.Flat, NavWaist.follow(20f,0f,66f,1f,1f,1f))
        assertEquals(0f,NavWaist.Flat.pull(0f),0f)
    }

    @Test fun bothEdgesOnlyPullInwardAndTheRestOfTheTrackStaysFixed() {
        for (density in listOf(1f,2f,2.625f,3f,4f)) {
            val mid=33f*density
            val wave=NavWaist.follow(155f*density,57f*density,2f*mid,density,1f,1f)
            assertTrue(wave.pull(wave.center) in 10f*density..10.5f*density)
            for (i in 0..310) {
                val x=i*density
                val top=wave.pull(x)
                val bottom=2f*mid-top
                assertTrue(top>=0f && bottom<=2f*mid)
                assertTrue(bottom-top >= 44f*density)
                if (abs(x-wave.center)>=wave.span) assertEquals(0f,top,0f)
            }
        }
    }

    @Test fun mirroredPlacementKeepsCapAndTrackAlignedAcrossReversals() {
        val strip=NavGeometry(893,168,3)
        for (i in 0..200) {
            val t=i*.01f
            val width=strip.bubbleWidth(.8f,1f)
            fun sample(rtl: Boolean): NavWaist {
                val x=strip.x(t,rtl,width,.65f)+width*.5f+15f
                return NavWaist.follow(x,width*.5f,198f,3f,.88f,.95f)
            }
            val left=sample(false)
            val right=sample(true)
            for (x in 0..923 step 7) assertEquals(left.pull(x.toFloat()),right.pull(923f-x),.0001f)
        }
    }

    @Test fun shouldersRelaxContinuouslyAndRespectStretch() {
        var last = 0f
        for (step in 0..100) {
            val wave = waist(stretch=step*.01f)
            assertTrue(wave.inset >= last)
            last = wave.inset
            val shoulder=wave.center+wave.span
            assertEquals(0f,wave.pull(shoulder),.0001f)
            assertTrue(wave.pull(shoulder-.25f)<.0001f)
            assertEquals(wave.pull(wave.center-32f),wave.pull(wave.center+32f),1e-5f)
        }
    }
}
