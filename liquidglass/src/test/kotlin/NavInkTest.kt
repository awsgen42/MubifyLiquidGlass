package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class NavInkTest {
    @Test fun stationaryAndReducedMotionSkipTheEffect() {
        val f=NavField()
        f.place(85,-19,308,150,.5f,0f,true)
        assertNull(f.shape)
        f.place(85,-19,308,150,.5f,1f,false)
        assertNull(f.shape)
        f.place(85,-19,308,150,.5f,.94f,true)
        val area=checkNotNull(f.shape)
        assertEquals(239f,area.cx,0f)
        assertEquals(56f,area.cy,0f)
        assertTrue(area.leftRadius<area.rightRadius)
        f.place(85,-19,308,150,-.5f,.94f,true)
        assertEquals(area.leftRadius,f.shape!!.rightRadius,0f)
        f.place(85,0,308,112,0f,0f,true)
        assertNull(f.shape)
    }

    @Test fun onlyTheCurvedSidesDisplaceInk() {
        val f=NavField()
        f.place(100,-24,300,160,0f,1f,true)
        val shape=f.shape!!
        for (x in listOf(40f,99f,210f,250f,286f,400f,455f)) {
            for (y in 0..112 step 4) {
                assertEquals(Offset(x,y.toFloat()),shape.project(x,y.toFloat(),2f))
            }
        }
        val a=shape.project(117f,56f,2f)
        val b=shape.project(383f,56f,2f)
        assertTrue(a.x < 111f && b.x > 389f)
        assertEquals(500f,a.x+b.x,.001f)
        assertEquals(a.y,b.y,.001f)
    }

    @Test fun fallbackMeshRemainsContinuousAtBothEdges() {
        for (density in listOf(1f, 2f, 2.625f, 4f)) {
            val field=NavField()
            val d=(100*density).toInt()
            field.place(d,0,d, (77*density).toInt(),.8f,1f,true)
            val box=field.shape!!
            var prev=-1f
            for (i in 0..1200) {
                val x=(.90f+i/1000f)*d
                val p=box.project(x,box.cy,density)
                assertTrue(p.x>=prev)
                assertTrue(abs(p.x-x) <= 5.9f*density)
                prev=p.x
            }
        }
    }

    @Test fun bendingScalesTheWaistAndForegroundWithoutMovingTheCenter() {
        val field = NavField()
        fun apply(amount: Float) = field.place(100, -24, 300, 160, .8f, 1f, true, amount)
        apply(0f)
        assertNull(field.shape)
        apply(.5f)
        val mid = field.shape!!
        apply(1f)
        val full = field.shape!!
        assertEquals(250f,mid.cx,0f)
        assertEquals(full.cx,mid.cx,0f)
        assertEquals(full.rightRadius,mid.rightRadius,0f)
        assertEquals((80f + full.leftRadius) / 2,mid.leftRadius,.001f)
        assertEquals(full.lift * .5f,mid.lift,0f)
        val x = 383f
        assertTrue(mid.project(x,56f,2f).x > x)
        assertTrue(full.project(x,56f,2f).x > mid.project(x,56f,2f).x)
        assertEquals(Offset(250f,56f),mid.project(250f,56f,2f))
    }
}
