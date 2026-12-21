package studio.mubilabs.glass.live

import org.junit.Assert.*
import org.junit.Test

class SharedThumbTest {
    @Test fun convexCapObeysSnellAndJoinsSliderWithNoKink() {
        assertEquals(1f,thumbCosineRatio(0f),0f)
        var last=1f
        for (i in 1..200) {
            val q=i*.02f
            val ratio=thumbCosineRatio(q)
            assertTrue(ratio in 0f..last)
            val incidentCos2=1f/(1f+q)
            val transmittedCos2=incidentCos2/(ratio*ratio)
            assertEquals(1f-incidentCos2,2.25f*(1f-transmittedCos2),.00001f)
            last=ratio
        }
        for (side in listOf(-1f,1f)) for (flow in listOf(-1f,0f,1f)) {
            val near=railProjection(side*.999f,2f,2.8f,1f,flow)
            assertEquals(2f,near.x,.00004f)
            assertEquals(2.8f,near.y,.00001f)
        }
    }

    @Test fun sliderSizeHonorsAxesButTravelAndGripStayIndependent() {
        val track = SliderTrack(326f,22f,false)
        for (width in listOf(.8f,1f,1.2f)) for (height in listOf(.8f,1f,1.2f)) {
            val idle = sliderFace(0f,0f,width,height,1f,22f)
            assertEquals(18f*width,idle.width,.001f)
            assertEquals(12f*height,idle.height,.001f)
            for (i in 0..100) {
                val t = i/100f
                val x = track.x(t)
                val room = minOf(x,326f-x)
                val face = sliderFace(1f,1f,width,height,1f/.6f,room)
                assertTrue(face.width <= room && face.height <= 18f)
                assertEquals(idle,sliderFace(1f,-1f,width,height,0f,room))
                assertEquals(t,track.fraction(x),.0001f)
            }
        }
    }

    @Test fun switchFaceRemainsInsideHitBoxWithoutChangingRtlStops() {
        for (unit in listOf(1f,2.625f,4f)) {
            val ltr = SwitchRail(unit,false)
            val rtl = SwitchRail(unit,true)
            for (width in listOf(.8f,1f,1.2f)) for (height in listOf(.8f,1f,1.2f)) {
                val idle = ltr.face(.5f,0f,1f,width,height)
                assertEquals(ltr.diameter*width,idle.width,.001f)
                assertEquals(ltr.diameter*height,idle.height,.001f)
                assertEquals(idle,ltr.face(.5f,1f,0f,width,height))
                for (i in 0..100) {
                    val t=i/100f
                    val f=ltr.face(t,1f,1f/.6f,width,height)
                    val x=ltr.left(t,f.width)
                    assertEquals(ltr.width, x+rtl.left(t,f.width)+f.width,.001f)
                    assertTrue(f.width<=ltr.width && f.height < 43f*unit)
                    assertTrue(x >= -1.5f*unit && x+f.width <= ltr.width+1.51f*unit)
                }
            }
        }
    }

    @Test fun diffusionIsLocalAndIncreasesWithBothBlurAndLossOfClarity() {
        for (u in listOf(1f,2.625f,4f)) {
            assertEquals(0f,localDiffusion(0f,1f,u),0f)
            for (i in 0 until 120) {
                val blur=i/10f
                assertTrue(localDiffusion(blur,.6f,u)>localDiffusion(blur,1f,u))
                assertTrue(localDiffusion(blur+.1f,.6f,u)>localDiffusion(blur,.6f,u))
                assertTrue(localDiffusion(blur,0f,u)<4f*u)
            }
        }
    }

    @Test fun switchImpulseKeepsItsPhaseAcrossPlaybackRates() {
        val slow=SwitchMorph(0f)
        val fast=SwitchMorph(0f)
        repeat(112) { i ->
            val f=if(i<17) 1f else 0f
            val tap=i==0 || i==17
            slow.advance(f,false,tap,16_000_000,navTimeScale(1f,.5f))
            fast.advance(f,false,tap,4_000_000,navTimeScale(1f,2f))
            assertEquals(slow.lift,fast.lift,.001f)
            assertEquals(slow.wake,fast.wake,.001f)
        }
        assertEquals(0f,slow.lift,0f)
        assertEquals(0f,fast.wake,0f)
    }
}
