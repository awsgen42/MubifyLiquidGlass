package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class NavBlurRoutingTest {
    private val dock=Lens.Frame(600f,120f,2000f,40f,2.625f,.78f,false,
        blur=14f,magnification=0f,tint=0f,navigation=true)

    @Test fun fullRangeIsIndependentOfClarityAndHonorsSolid() {
        for (i in 0..120) for (level in listOf(0f,.5f,.9f,1f)) {
            val dp=i/10f
            for (mode in GlassMode.entries) {
                val radius=plateDiffusionDp(mode,false,level,true,false,dp)
                assertEquals(if (mode==GlassMode.Solid) 0f else dp,radius,0f)
                assertEquals(diffusionDp(mode,false,level),
                    plateDiffusionDp(mode,false,level,false,false,dp),0f)
            }
        }
    }

    @Test fun trackAndBubbleUseTheSameRadiusOnceAcrossDensities() {
        for (density in listOf(1f,2f,2.625f,3f,4f)) {
            for (radius in listOf(0f,.1f,.5f,1f,3f,9f,12f,0f)) {
                val px=radius*density
                val tray=dock.copy(density=density,navBlurPx=px)
                val tab=tray.copy(indicator=true)
                assertEquals(px, tray.effectiveBlur,0f)
                for (speed in listOf(-1f,0f,1f)) for (reduced in listOf(false,true)) {
                    val frame=tab.withMotion(Offset(speed,0f),speed,reduced)
                    assertEquals(px,frame.effectiveBlur,0f)
                    assertEquals(0f,frame.tint,0f)
                    if (reduced) assertEquals(0f,frame.prismX,0f)
                }
            }
        }
    }

    @Test fun searchAndOtherButtonsAreAlwaysClear() {
        for (radius in listOf(0f,1f,9f,12f)) {
            val frame=dock.copy(navBlurPx=radius*dock.density)
            assertEquals(0f,frame.copy(button=true).effectiveBlur,0f)
            assertEquals(frame.blur,frame.copy(menu=true).effectiveBlur,0f)
            assertEquals(frame.blur,frame.copy(navigation=false).effectiveBlur,0f)
        }
    }

    @Test fun renderCacheKeysIncludeChosenBlurAndProtectAgainstInvalidInput() {
        val changed=dock.copy(navBlurPx=8f)
        assertNotEquals(dock,changed)
        assertEquals(dock,changed.copy(navBlurPx=0f))
        for (r in listOf(-1f,Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY)) {
            assertEquals(0f,dock.copy(navBlurPx=r).effectiveBlur,0f)
            assertEquals(0f,plateDiffusionDp(GlassMode.Lens,false,.9f,true,false,r),0f)
        }
        assertEquals(12f*dock.density,dock.copy(navBlurPx=999f).effectiveBlur,0f)
    }

    @Test fun zeroBubbleRestoresSourceOnTopOfAnyPositiveTrackBlur() {
        for (mode in GlassMode.entries) for (track in listOf(0f, .1f, 3f, 12f)) {
            for (tab in listOf(0f, .1f, 6f, 12f)) {
                val expected = mode != GlassMode.Solid && track > 0f && tab == 0f
                assertEquals(expected,restoreNavSource(mode,true,tab,track > 0f))
                assertFalse(restoreNavSource(mode,false,tab,track > 0f))
            }
        }
    }

    @Test fun independentBlurPairsSurviveMotionAndReversal() {
        for (a in listOf(0f,.1f,3f,9f,12f)) for (b in listOf(0f,.1f,6f,12f)) {
            val bar=dock.copy(navBlurPx=a*dock.density)
            val tab=bar.copy(indicator=true,navBlurPx=b*dock.density)
            for (vx in listOf(1f,-1f,.5f,0f)) {
                val speed = Offset(vx,0f)
                assertEquals(a,bar.withMotion(speed,vx,false).effectiveBlur/bar.density,.0001f)
                assertEquals(b,tab.withMotion(speed,vx,false).effectiveBlur/tab.density,.0001f)
                assertEquals(0f,tab.copy(button=true).effectiveBlur,0f)
            }
        }
    }

    @Test fun refractionChangesInvalidateTheLensWithoutChangingItsBlur() {
        val tab = dock.copy(indicator=true,navBlurPx=6.25f)
        for (value in 0..100) {
            val amount = value / 100f
            val adjusted = tab.copy(refraction=amount)
            if (amount != 1f) assertNotEquals(tab,adjusted)
            for (drift in listOf(-1f, .5f, 0f)) {
                val pane=adjusted.withMotion(Offset(drift,0f),drift,false)
                assertEquals(tab.effectiveBlur,pane.effectiveBlur,0f)
                assertEquals(amount,pane.refraction,0f)
            }
        }
    }
}
