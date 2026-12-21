package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class SliderMorphTest {
    @Test fun refractionHasAnIdentityAndBothLipsStayRegistered() {
        for (u in listOf(1f,1.5f,2.625f,4f)) {
            val base = 2.8f*u
            val lift = 3f*u
            for (flow in listOf(-1f,-.3f,0f,.55f,1f)) {
                for (t in -100..100) {
                    val plain = railProjection(t*.01f,lift,base,0f,flow)
                    assertEquals(Offset(lift,base),plain)
                }
                for (p in 0..10) for (side in listOf(-1f,1f)) {
                    assertEquals(Offset(lift,base),railProjection(side,lift,base,p*.1f,flow))
                }
            }
        }
    }
    @Test fun magnificationGrowsContinuouslyAndTheImageMirrorsOnReversal() {
        var last = 0f
        for (i in 0..100) {
            val ref = i*.01f
            val radius = railProjection(0f,2f,2.8f,ref,.9f).y
            assertTrue(radius>last)
            last=radius
            for (step in -20..20) {
                val point=railProjection(step*.05f,2f,2.8f,ref,.9f)
                assertEquals(point,railProjection(-step*.05f,2f,2.8f,ref,-.9f))
                assertTrue(point.y in 2.5f..4.71f)
            }
        }
    }
    @Test fun reversalRetainsVolumeAsTheLeadingSideChanges() {
        val bead = SliderMorph(0f)
        repeat(12) { bead.advance((it+1)*7f,true,false,16_000_000,1f) }
        assertTrue(bead.direction>.75f)
        var changed=false
        repeat(9) {
            val before=bead.direction
            bead.advance(84f-(it+1)*7f,true,false,16_000_000,1f)
            if (before>0f && bead.direction<=0f) changed=true
            assertTrue(bead.travel>.76f)
        }
        assertTrue(changed && bead.direction<-.74f)
    }
    @Test fun directTapsWakeTheSpringAndSleepAfterRelease() {
        for (dt in listOf(8_333_333L,11_111_111L,16_666_667L)) {
            val bead=SliderMorph(72f)
            var maximum=0f
            var busy=true
            repeat(140) { i ->
                if (busy) busy=bead.advance(72f,false,i==0,dt,1f)
                maximum=maxOf(maximum,bead.lift)
            }
            assertTrue(maximum>.80f)
            assertFalse(busy)
            assertEquals(0f,bead.lift,0f)
            assertEquals(0f,bead.travel,0f)
        }
    }
    @Test fun speedSettingChangesPlaybackTimeWithoutChangingTheShape() {
        val fast=SliderMorph(30f)
        val slow=SliderMorph(30f)
        repeat(90) { i ->
            val x = 30f+minOf(i,20)*4f
            slow.advance(x,i<20,i==0,16_000_000,2f)
            fast.advance(x,i<20,i==0,4_000_000,.5f)
            assertEquals(fast.direction,slow.direction,.001f)
            assertEquals(fast.travel,slow.travel,.001f)
            assertEquals(fast.lift,slow.lift,.001f)
        }
    }
    @Test fun reducedMotionClearsAnyStoredVelocityOrPressure() {
        val bead=SliderMorph(0f)
        bead.advance(40f,true,true,16_000_000,1f)
        assertTrue(bead.travel>0f && bead.lift>0f)
        assertFalse(bead.advance(60f,true,true,16_000_000,0f))
        assertEquals(0f,bead.direction,0f)
        assertEquals(0f,bead.travel,0f)
        assertEquals(0f,bead.lift,0f)
        assertFalse(bead.advance(60f,false,false,16_000_000,1f))
    }
}
