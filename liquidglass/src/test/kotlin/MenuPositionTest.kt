package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.*
import org.junit.Test

class MenuPositionTest {
    private val frame=IntSize(360,760)
    private val popup=IntSize(270,217)
    @Test fun prefersBelowOrFlipsAboveWhenNearBottom() {
        assertEquals(101, menuPosition(frame,popup,Rect(22f,44f,70f,92f),9,12).y)
        assertEquals(454, menuPosition(frame,popup,Rect(215f,680f,256f,735f),9,12).y)
    }
    @Test fun clampsEachHorizontalEdgeAndCentersOnTrigger() {
        for (x in -20..380) {
            val at=menuPosition(frame,popup,Rect(x-10f,110f,x+10f,140f),9,12)
            assertEquals((x-135).coerceIn(12,78),at.x)
        }
    }
    @Test fun safeMarginsSurviveShortLandscapeWindow() {
        val short=IntSize(598,180)
        val card=IntSize(270,156)
        for (y in 0..180) {
            val at=menuPosition(short,card,Rect(410f,y-20f,454f,y+20f),9,12)
            assertEquals(12,at.y)
            assertTrue(at.x>=12 && at.x+card.width<=586)
        }
    }

    @Test fun revealTracksAnchorOnBothSidesOfPanel() {
        assertEquals(Offset(135f, 0f), menuPivot(popup, Offset(135f, -60f), 25f))
        assertEquals(Offset(80f, 217f), menuPivot(popup, Offset(80f, 315f), 25f))
        assertEquals(Offset(104f, 60f), menuPivot(popup, Offset(104f, 60f), 25f))
    }

    @Test fun cornerProjectionStaysOnCurvedRimAndMirrorsInRtl() {
        for (x in -40..24) {
            val left = menuPivot(popup, Offset(x.toFloat(), -20f), 25f)
            val right = menuPivot(popup, Offset(popup.width - x.toFloat(), -20f), 25f)
            assertEquals(25f, (left - Offset(25f, 25f)).getDistance(), .001f)
            assertEquals(popup.width.toFloat(), left.x + right.x, .001f)
            assertEquals(left.y, right.y, .001f)
        }
    }

    @Test fun pivotIsFiniteOnTightOrCollapsingFrames() {
        for (width in 0..45) {
            val size = IntSize(width, width / 2)
            for (point in listOf(Offset.Zero, Offset(-60f, 100f), Offset(18f, 40f))) {
                val pivot = menuPivot(size, point, 25f)
                assertTrue(pivot.x in 0f..size.width.toFloat())
                assertTrue(pivot.y in 0f..size.height.toFloat())
            }
        }
    }
}
