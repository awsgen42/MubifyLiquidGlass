package studio.mubilabs.glass.live

import org.junit.Assert.*
import org.junit.Test

class ToggleLensTest {
    @Test fun bothLipsExchangeColorOnReboundAndReturnToNeutral() {
        for (side in listOf(-1f,1f)) {
            assertEquals(0f,togglePrism(1f,0f,side).getDistance(),0f)
            assertEquals(0f,togglePrism(1f,1f,side).getDistance(),0f)
            assertTrue(side * togglePrism(.15f,.7f,side).x > 0f)
            assertTrue(side * togglePrism(.7f,0f,side).x < 0f)
        }
        for (step in 0..100) {
            val t = step * .01f
            val right = togglePrism(t,1f-t,1f)
            val left = togglePrism(t,1f-t,-1f)
            assertEquals(-right.x,left.x,.0001f)
            assertEquals(right.y,left.y,.0001f)
            assertTrue(right.x in -1f..1f && right.y in -1f..1f)
        }
    }

    @Test fun noShapeShiftAtRestOrZeroBending() {
        for (side in listOf(48f,64f,140f)) {
            assertEquals(0f,toggleShift(6f,side,0f,0f,-1f),0f)
            assertEquals(0f,toggleShift(6f,side,1f,.4f,0f),0f)
            assertTrue(toggleShift(6f,side,1f,0f,1f)>0f)
            assertTrue(toggleShift(6f,side,0f,1f,1f)<0f)
        }
    }

    @Test fun reboundCannotPushEitherEdgeOutsideTheHitArea() {
        for (side in listOf(48f,64f,108f)) for (room in 0..22) {
            val allowance = room*.5f
            for (press in listOf(0f,.5f,1.7f)) for (lift in listOf(-.2f,.5f,1.8f)) {
                val dx = toggleShift(room.toFloat(),side,press,lift,1f)
                val mirror = toggleShift(room.toFloat(),side,press,lift,-1f)
                assertEquals(-dx,mirror,.0001f)
                assertTrue(dx in -allowance..allowance)
            }
        }
    }
}
