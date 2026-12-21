package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class ClearControlTest {
    private val base = Lens.Frame(282f,156f,2000f,5f,2.625f,.75f,false,
        blur=3.98f,magnification=0f,tint=.56f,navigation=true)

    @Test fun allControlModesBypassTheGaussianEvenAtMinimumClarity() {
        for (mode in GlassMode.entries) for (level in 0..100) {
            val clarity=level/100f
            for (loupe in listOf(false,true)) {
                assertEquals(0f,plateDiffusionDp(mode,loupe,clarity,true,false),0f)
                assertEquals(diffusionDp(mode,loupe,clarity),
                    plateDiffusionDp(mode,loupe,clarity,false,false),0f)
            }
            val menu=plateDiffusionDp(mode,false,clarity,false,true)
            if (mode==GlassMode.Solid) assertEquals(0f,menu,0f)
            else assertTrue(menu>plateDiffusionDp(mode,false,clarity,false,false))
        }
    }

    @Test fun shaderRolesHaveSeparateSamplingPolicies() {
        val tab=base.copy(indicator=true)
        val button=base.copy(button=true)
        val menu=base.copy(menu=true)
        val lens=base.copy(navigation=false,magnification=.25f)
        assertEquals(listOf(0f,1f,2f,3f),listOf(lens,base,tab,button).map { it.kind })
        for (control in listOf(base,tab,button)) {
            assertTrue(control.clearControl)
            assertEquals(0f,control.effectiveBlur,0f)
        }
        for (surface in listOf(lens,menu)) {
            assertFalse(surface.clearControl)
            assertEquals(base.blur,surface.effectiveBlur,0f)
        }
    }

    @Test fun onlyTheMovingBubbleConsumesVelocityAndItNeverGainsBlur() {
        val tab=base.copy(indicator=true)
        val button=base.copy(button=true)
        for (i in -96..96) {
            val speed=i/96f
            val glint=Offset(speed,0f)
            assertSame(base,base.withMotion(glint,speed,false))
            assertSame(button,button.withMotion(glint,speed,false))
            assertSame(tab,tab.withMotion(glint,speed,true))
            val moving=tab.withMotion(glint,speed,false)
            assertEquals(0f,moving.effectiveBlur,0f)
            assertEquals(speed,moving.prismX,1e-5f)
            assertEquals(speed,moving.flow,1f/48f+.00001f)
        }
    }
}
