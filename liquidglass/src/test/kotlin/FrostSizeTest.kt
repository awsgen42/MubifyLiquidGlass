package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class FrostSizeTest {
    @Test fun fallbackTextureHasABoundedSize() {
        for ((w,h) in listOf(390 to 820,780 to 1640, 4320 to 7680,7680 to 4320,1 to 1)) {
            for (density in listOf(1f,2f,2.75f,3.5f)) {
                val size = frostSize(w.toFloat(),h.toFloat(),density)
                assertTrue(size.width in 1..240 && size.height in 1..384)
                assertTrue(size.width*size.height <= 92160)
            }
        }
        val typical = frostSize(780f,1640f,2f)
        assertTrue(typical.width in 146..149 && typical.height in 308..311)
    }

    @Test fun menuChoosesRoomierSideAndRespectsMargins() {
        val screen = IntSize(390,820)
        val menu = IntSize(270,217)
        val above = menuPosition(screen,menu,Rect(326f,410f,374f,458f),9,12)
        val below = menuPosition(screen,menu,Rect(326f,360f,374f,408f),9,12)
        assertTrue(above.y + menu.height <= 410-9)
        assertTrue(below.y>=408+9)
        assertEquals(108,above.x)
        assertEquals(above.x,below.x)
    }
}
