package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class SwitchLensTest {
    @Test fun zeroRefractionKeepsTheRailRegisteredAtAllSizes() {
        for (scale in listOf(.8f,1f,1.2f)) for (i in -30..30) for (sign in listOf(1f,-1f)) {
            val original = Offset(i*.9f,sign*16f)
            assertEquals(original,switchRay(original.x,original.y,18f*scale,15f*scale,0f,sign,.73f))
        }
        assertEquals(Offset(1f,0f),switchRay(1f,0f,0f,0f,1f,.4f,.5f))
    }

    @Test fun radiusIsMonotoneEvenAtMaximumRefraction() {
        for (scale in listOf(.8f,1f,1.2f)) for (strength in listOf(.1f,.5f,.9f,1f)) {
            val w = 15f*scale
            val h = 14f*scale
            var previous = -1f
            for (i in 0..300) {
                val x = w*i/100f
                val ray = switchRay(x,0f,w,h,strength,0f,0f)
                assertTrue(ray.x>previous)
                if (i==5) assertTrue(ray.x>x)
                if (i==100) assertTrue(ray.x<x)
                previous = ray.x
            }
        }
    }

    @Test fun flowMirrorsExactlyAndDoesNotDependOnDensity() {
        for (i in -30..30) for (d in listOf(1f,1.5f,2.625f,4f)) {
            val x=i*.9f
            val ray = switchRay(x,-12f,20f,16f,.86f,.7f,.3f)
            val flip = switchRay(-x*d,-12f*d,20f*d,16f*d,.86f,-.7f,.3f)
            assertEquals(-ray.x,flip.x/d,.0001f)
            assertEquals(ray.y,flip.y/d,.0001f)
        }
    }

    @Test fun rapidSwitchReversalKeepsItsShapeAndSettles() {
        for (hz in listOf(60,90,120)) {
            val dt=1_000_000_000L/hz
            val bead = SwitchMorph(0f)
            repeat(hz/4) { bead.advance(0f,true,false,dt,1f) }
            repeat(hz/10) { bead.advance((it+1)*10f/hz,true,false,dt,1f) }
            assertTrue(bead.flow>.5f)
            val before = bead.energy
            bead.advance(.75f,true,false,dt,1f)
            assertTrue(bead.energy>before*.6f)
            repeat(hz/14) { bead.advance(.75f-(it+1)*10f/hz,true,false,dt,1f) }
            assertTrue(bead.flow<-.4f)
            var active=true
            repeat(hz) { active = bead.advance(0f,false,false,dt,1f) }
            assertFalse(active)
            assertEquals(0f,bead.flow,0f)
            assertEquals(0f,bead.energy,0f)
        }
    }

    @Test fun holdingDoesNotRunForeverAndZeroScaleClearsFlow() {
        val bead = SwitchMorph(0f)
        repeat(80) { bead.advance(.7f,true,false,16_000_000,1f) }
        assertFalse(bead.advance(.7f,true,false,16_000_000,1f))
        assertEquals(1f,bead.lift,0f)
        bead.advance(.2f,true,false,16_000_000,1f)
        assertTrue(abs(bead.flow)>.1f && bead.energy>0f)
        assertFalse(bead.advance(.2f,true,true,16_000_000,0f))
        assertEquals(0f,bead.flow,0f)
        assertEquals(0f,bead.energy,0f)
    }

    @Test fun carriesOnlyVelocityTowardChosenStop() {
        for (rtl in listOf(false,true)) for (d in listOf(1f,2.625f,4f)) {
            val sign = if (rtl) -1f else 1f
            val v = 66f*d*sign
            assertEquals(3f,switchReleaseVelocity(v,22f*d,rtl,.8f,true),.001f)
            assertEquals(-3f,switchReleaseVelocity(-v,22f*d,rtl,.2f,false),.001f)
            assertEquals(0f,switchReleaseVelocity(-v,22f*d,rtl,.8f,true),0f)
            assertEquals(0f,switchReleaseVelocity(v,22f*d,rtl,1f,true),0f)
            assertEquals(7.5f,switchReleaseVelocity(1000f*d*sign,22f*d,rtl,.6f,true),.001f)
            assertEquals(.22f,switchReleaseVelocity(v,22f*d,rtl,.99f,true),.001f)
        }
        assertEquals(0f,switchReleaseVelocity(Float.NaN,22f,false,.8f,true),0f)
    }
}
