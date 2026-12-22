package studio.mubilabs.mre.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import studio.mubilabs.mre.MreSheetMotion
import studio.mubilabs.mre.MreSheetMotion.Stop

class SheetMotionTest {
    private val motion = MreSheetMotion(800f)

    @Test fun slowDragsFollowTheNearestStopWithAConservativeDismissThreshold() {
        assertEquals(440f, motion.expandedDp, 0f)
        assertEquals(270f, motion.peekDp, 0f)
        assertEquals(Stop.Dismissed, motion.landing(140f, 0f))
        assertEquals(Stop.Collapsed, motion.landing(160f, 0f))
        assertEquals(Stop.Collapsed, motion.landing(350f, -100f))
        assertEquals(Stop.Expanded, motion.landing(360f, 0f))
    }

    @Test fun releaseVelocityCanChangeTheDestination() {
        assertEquals(Stop.Expanded, motion.landing(280f, -800f))
        assertEquals(Stop.Collapsed, motion.landing(410f, 920f))
        assertEquals(Stop.Dismissed, motion.landing(255f, 1000f))
        assertEquals(Stop.Collapsed, motion.landing(125f, -480f))
    }

    @Test fun compactWindowsKeepReachableStopsAndBoundFlingDistance() {
        for (available in listOf(144f, 220f, 340f, 440f, 900f)) {
            val limits = MreSheetMotion(available)
            assertTrue(limits.peekDp < limits.expandedDp && limits.expandedDp <= available)
            assertEquals(Stop.Collapsed, limits.landing(limits.expandedDp, 100000f))
            assertEquals(Stop.Expanded, limits.landing(limits.peekDp, -100000f))
            assertEquals(Stop.Dismissed, limits.landing(limits.peekDp, 100000f))
        }
    }

    @Test fun invalidVelocityFallsBackToPosition() {
        assertEquals(Stop.Collapsed, motion.landing(270f, Float.NaN))
        assertEquals(Stop.Expanded, motion.landing(440f, Float.POSITIVE_INFINITY))
        assertEquals(Stop.Dismissed, motion.landing(-21f, 0f))
        assertEquals(Stop.Collapsed, motion.landing(Float.NaN, 0f))
    }
}
