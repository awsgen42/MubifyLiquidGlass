package studio.mubilabs.glass.live

import org.junit.Assert.*
import org.junit.Test

class RenderQualityTest {
    @Test fun autoUsesEconomyOnlyWhenAndroidReportsLowRam() {
        assertTrue(economyOptics(GlassRenderQuality.Auto, true))
        assertFalse(economyOptics(GlassRenderQuality.Auto, false))
        assertFalse(economyOptics(GlassRenderQuality.Full, true))
        assertTrue(economyOptics(GlassRenderQuality.Economy, false))
    }
    @Test fun economyRetainsIndependentControlAndMenuBlur() {
        for (radius in listOf(0f,1f,5f,8f,12f)) {
            assertEquals(radius,qualityDiffusion(radius,true,true),0f)
            assertEquals(radius,qualityDiffusion(radius,false,false),0f)
            assertEquals(minOf(radius,5f),qualityDiffusion(radius,true,false),0f)
        }
    }
}
