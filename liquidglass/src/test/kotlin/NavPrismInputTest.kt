package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.*
import org.junit.Test

class NavPrismInputTest {
    private val bubble = Lens.Frame(300f,160f,2000f,20f,2f,.75f,false,4f,.055f,.3f,
        navigation=true, indicator=true)

    @Test fun velocityAndSliderBothReachTheOpticalFrame() {
        for (direction in listOf(-1f,1f)) {
            val motion = Offset(direction*.85f,0f)
            val off = bubble.withMotion(Offset.Zero,motion.x,false)
            val normal = bubble.withMotion(motion*.78f,motion.x,false)
            val full = bubble.withMotion(motion,motion.x,false)
            assertEquals(0f,off.prismX,0f)
            assertEquals(motion.x,off.flow,.021f)
            assertEquals(normal.flow,off.flow,0f)
            assertEquals(full.flow,off.flow,0f)
            assertEquals(motion.x*.78f, normal.prismX,.006f)
            assertEquals(motion.x,full.prismX,.006f)
            assertEquals(0f,normal.prismY,0f)
        }
    }

    @Test fun reducedMotionOffAndStationaryFramesAreReusable() {
        assertSame(bubble,bubble.withMotion(Offset(.77f,0f),.8f,true))
        assertSame(bubble,bubble.withMotion(Offset.Zero,0f,false))
        assertSame(bubble,bubble.withMotion(Offset(Float.NaN,0f),Float.POSITIVE_INFINITY,false))
        val tray = bubble.copy(indicator=false,magnification=0f)
        val panel = tray.copy(menu=true)
        for (surface in listOf(tray,panel)) {
            assertSame(surface,surface.withMotion(Offset(1f,0f),1f,false))
        }
    }

    @Test fun movingAndThenHoldingStopsDispersionWithoutChangingWidth() {
        for (hz in listOf(60,90,120)) {
            val response = PrismResponse()
            val dt = 1f/hz
            var frame = bubble
            repeat(hz/4) {
                val v=response.advance(Offset(360f*dt,0f),dt)
                frame = bubble.withMotion(v*.78f,v.x,false)
            }
            assertTrue(frame.prismX>.55f)
            repeat(hz) {
                val v=response.advance(Offset.Zero,dt)
                frame=bubble.withMotion(v*.78f,v.x,false)
                assertEquals(bubble.w, frame.w,0f)
            }
            assertSame(bubble,frame)
        }
    }

    @Test fun magnifierRetainsBothAxesOfItsOwnPrism() {
        val lens = bubble.copy(navigation=false,indicator=false,magnification=.27f)
        val motion = lens.withMotion(Offset(.38f,-.61f),0f,false)
        assertEquals(.38f,motion.prismX,0f)
        assertEquals(-.61f,motion.prismY,0f)
        assertEquals(0f,motion.flow,0f)
    }
}
