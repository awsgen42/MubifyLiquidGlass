package studio.mubilabs.glass.live

import org.junit.Assert.*
import org.junit.Test

class HeaderOpticsTest {
    @Test fun zeroRadiusBypassesAllTintAndClarityChanges() {
        for (dark in listOf(false,true)) for (i in 0..100) {
            val level = i/100f
            assertEquals(0f,headerVeil(0f,1f,level,dark),0f)
            assertEquals(0f,headerVeil(0f,level,0f,dark),0f)
            assertEquals(0f,headerVeil(12f,0f,level,dark),0f)
            assertEquals(0f,headerVeil(Float.NaN,level,0f,dark),0f)
        }
    }

    @Test fun tintAndClarityHaveIndependentContinuousEffects() {
        for (dark in listOf(false,true)) {
            var previous = 0f
            for (i in 1..120) {
                val r = i/10f
                val haze = headerVeil(r,1f,0f,dark)
                assertTrue(haze >= previous && haze-previous < .04f)
                assertTrue(haze > headerVeil(r,1f,1f,dark))
                assertEquals(haze*.5f,headerVeil(r,.5f,0f,dark),.00001f)
                previous = haze
            }
        }
    }

    @Test fun topRowAcceptsAllRadiiInTheButtonShader() {
        for (d in listOf(1f,2f,2.625f,3f,4f)) for (step in 0..120) {
            val sigma = d*(step/10f)
            val frame = Lens.Frame(244*d,56*d,36*d,2*d,d,1f,true,sigma,0f,0f,
                navigation=true,button=true,shared=true,navBlurPx=sigma)
            assertEquals(sigma,frame.effectiveBlur,.0001f)
            assertEquals(sigma,frame.withMotion(androidx.compose.ui.geometry.Offset(.75f,.5f),
                0f,false,interactive=true).effectiveBlur,.0001f)
            assertEquals(0f,frame.copy(shared=false).effectiveBlur,0f)
        }
    }

    @Test fun headerSizeAndReboundStayWithinTheEightDpGap() {
        for (i in 0..40) {
            val shape = GlassControlStyle(true,.8f+i*.01f,1.2f-i*.01f,stretch=1f)
            val rest = headerExpansion(shape,0f,0f,1f)
            assertEquals((i-20)*.2f,rest.x,.0001f)
            assertEquals((20-i)*.22f,rest.y,.0001f)
            for (press in listOf(0f,1f,1.04f)) for (swell in listOf(-.12f,.0f,1.1f)) {
                val size = headerExpansion(shape,press,swell,1f)
                assertTrue(size.x in -5f..6f && size.y in -7f..8f)
                assertEquals(rest,headerExpansion(shape.copy(stretch=0f),press,swell,1f))
            }
        }
    }
}
