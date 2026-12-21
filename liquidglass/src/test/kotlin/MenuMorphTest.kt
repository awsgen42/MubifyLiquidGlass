package studio.mubilabs.glass.live

import androidx.compose.animation.core.FloatSpringSpec
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class MenuMorphTest {
    private val screen = IntSize(390, 820)
    private val panel = IntSize(270, 217)
    private val trigger = Rect(326f,410f,374f,458f)
    private fun sample(p: Float) = menuBubble(screen,panel,trigger,p,1f,12,9)

    @Test fun startsAtSourceAndExpandsAcrossTwoAxes() {
        val start = sample(0f)
        assertEquals(MenuBubble(326,410,48,48),start)
        val middle = sample(.4f)
        assertTrue(middle.width in 140..174 && middle.height in 90..119)
        assertTrue(menuBubbleRadius(.4f) >= middle.height*.5f)
        assertEquals(MenuBubble(108,184,270,217),sample(1f))
        assertEquals(25f,menuBubbleRadius(1f),.0001f)
        assertTrue(sample(1.035f).width>panel.width)
    }

    @Test fun remainsBoundedAcrossTopBottomAndNarrowFrames() {
        for (frame in listOf(screen,IntSize(218,170),IntSize(750,348))) {
            val card = IntSize(minOf(panel.width,frame.width-24),minOf(panel.height,frame.height-24))
            for (x in listOf(0,frame.width/2,frame.width)) for (y in listOf(0,frame.height/2,frame.height)) {
                val anchor=Rect(x-24f,y-24f,x+24f,y+24f)
                for (i in 0..108) {
                    val b=menuBubble(frame,card,anchor,i/100f,1f,12,9)
                    assertTrue(b.width>0 && b.height>0 && b.left>=0 && b.top>=0)
                    assertTrue(b.left+b.width<=frame.width && b.top+b.height<=frame.height)
                }
            }
        }
    }

    @Test fun openingSettlesWithOneSmallOvershoot() {
        val spring=FloatSpringSpec(.715f,410f,.001f)
        for (hz in listOf(60,90,120)) {
            val points=(0..hz).map { sample(spring.getValueFromNanos(it*1_000_000_000L/hz,0f,1f,0f)) }
            assertEquals(sample(0f),points.first())
            assertEquals(sample(1f),points.last())
            assertTrue(points.maxOf { it.width } in 272..279)
            assertTrue(points.zipWithNext().all { (a,b) -> kotlin.math.abs(a.width-b.width)<=44 })
        }
    }

    @Test fun clarityRespondsToSliderWithoutObscuringMenuLabels() {
        val steps = (0..100).map { menuClarity(it/100f) }
        assertTrue(steps.zipWithNext().all { (a,b)-> b>a })
        val new=diffusionDp(GlassMode.Lens,false,menuClarity(.90f))
        val old=diffusionDp(GlassMode.Lens,false,.32f)
        assertTrue(new in 1.2f..1.8f && new < .34f*old)
        assertTrue(diffusionDp(GlassMode.Lens,false,menuClarity(1f)) >= 1f)
    }
}
