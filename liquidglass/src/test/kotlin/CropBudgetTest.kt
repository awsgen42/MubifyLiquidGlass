package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class CropBudgetTest {
    @Test fun guardsKeepBlurSupportAndTrimNeutralControls() {
        for (density in listOf(1f,1.5f,2f,2.625f,3f,4f)) {
            for (blur in listOf(0f,0.1f,3f,12f,20f)) {
                val px = blur*density
                val plain = cropPaddingPx(px,density,false)
                val rgb = cropPaddingPx(px,density,true)
                assertTrue(plain >= 3f*px+1f)
                assertTrue(rgb >= 3f*px+2f*density)
                assertTrue(plain < rgb)
            }
        }
        assertEquals(1,cropPaddingPx(0f,3f,false))
        assertEquals(6,cropPaddingPx(0f,3f,true))
    }
    @Test fun clippedAndFractionalEdgesRetainBacking() {
        val scene = IntSize(300,200)
        val crop = IntSize(100,50)
        fun fill(x:Float,y:Float) = needsBackdropFill(Offset(x,y),crop,6,scene)
        assertFalse(fill(6f,6f))
        assertFalse(fill(206f,156f))
        assertFalse(fill(120.5f,90.5f))
        assertTrue(fill(5.99f,6f))
        assertTrue(fill(6f,5.99f))
        assertTrue(fill(206.01f,6f))
        assertTrue(fill(6f,156.01f))
        assertTrue(needsBackdropFill(Offset.Zero,crop,0,IntSize(60,49)))
    }
}
