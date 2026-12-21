package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class SurfaceTuningTest {
    @Test fun buttonAxesAreIndependentAndReboundFitsEvenAtFullStretch() {
        for (box in listOf(Size(64f,64f), Size(108f,48f), Size(48f,70f))) {
            val idle = buttonScale(box,0f,0f)
            val normal = capDimensions(box,idle,1f,1f)
            val wide = capDimensions(box,idle,1.2f,1f)
            val short = capDimensions(box,idle,1f,.8f)
            assertTrue(wide.x > normal.x && wide.y == normal.y)
            assertTrue(short.y < normal.y && short.x == normal.x)
            for (scale in listOf(.8f,1f,1.2f)) for (p in 0..30) {
                val ratio = toggleScale(box,p/18f,(30-p)/18f)
                val face = capDimensions(box,ratio,scale,scale)
                assertTrue(face.x in (box.width*.7f)..box.width)
                assertTrue(face.y in (box.height*.7f)..box.height)
            }
        }
    }

    @Test fun prismTravelsFromPressToReleaseThenDisappears() {
        assertEquals(0f,capPrism(1f,0f,1f).getDistance(),0f)
        assertEquals(0f,capPrism(1f,1f,1f).getDistance(),0f)
        assertTrue(capPrism(.1f,.5f,1f).x > 0f)
        assertTrue(capPrism(.6f,0f,1f).x < 0f)
        for (i in 0..100) {
            val t = i / 100f
            val pulse = capPrism(t,1f-t,1f)
            assertTrue(pulse.getDistance() <= 1f)
            assertEquals(-pulse.x,capPrism(t,1f-t,-1f).x,0f)
        }
    }

    @Test fun lensTargetRespectsSizeAndRestoresExactRestGeometry() {
        for (shape in LensShape.entries) for (x in listOf(.8f,1f,1.2f)) for (y in listOf(.8f,1f,1.2f)) {
            val rest = lensTarget(shape,x,y,false,1f,1f,1f)
            assertEquals(shape.width*x,rest.w,.001f)
            assertEquals(shape.height*y,rest.h,.001f)
            assertEquals(rest,lensTarget(shape,x,y,true,1.035f,0f,1f))
            val held = lensTarget(shape,x,y,true,1.035f,1.6667f,1f)
            assertTrue(held.w > rest.w && held.corner <= minOf(held.w,held.h)*.5f)
            assertEquals(rest,morphLens(rest,rest,1.6667f,.4f))
        }
    }

    @Test fun menuSeedCanVaryWhileTheFinalPanelKeepsItsMeasuredBounds() {
        val size = IntSize(360,740)
        val panel = IntSize(270,222)
        val touch = Rect(276f,302f,316f,342f)
        fun bubble(phase: Float,x: Float,y: Float,gain: Float) =
            menuBubble(size,panel,touch,phase,1f,12,9,x,y,gain)
        val start = bubble(0f,1.2f,.8f,1f)
        assertEquals(48,start.width)
        assertEquals(32,start.height)
        assertEquals(bubble(1f,1f,1f,1f),bubble(1f,.8f,1.2f,1.6667f))
        val natural = bubble(.28f,1f,1f,0f)
        val stretched = bubble(.28f,1f,1f,1.6667f)
        assertTrue(stretched.width > natural.width && stretched.height < natural.height)
    }

    @Test fun buttonClockMaintainsEquivalentPressureAcrossPlaybackRates() {
        val slow = ButtonBubble()
        val fast = ButtonBubble()
        slow.fire()
        fast.fire()
        repeat(125) {
            slow.advance(false,16_000_000L,navTimeScale(1f,.5f))
            fast.advance(false,4_000_000L,navTimeScale(1f,2f))
            assertEquals(slow.squeeze,fast.squeeze,.0001f)
            assertEquals(slow.swell,fast.swell,.0001f)
            assertEquals(slow.wave,fast.wave,.0001f)
        }
        assertEquals(1f,slow.wave,0f)
        assertEquals(0f,fast.swell,0f)
    }
}
