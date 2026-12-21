package studio.mubilabs.glass.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassSliderTest {
    @Test fun centersAndLimitsMirrorInRtl() {
        val ltr = SliderTrack(360f, 16f, false)
        val rtl = SliderTrack(360f, 16f, true)
        assertEquals(16f, ltr.start, 0f)
        assertEquals(344f, rtl.start, 0f)
        assertEquals(.5f, ltr.fraction(180f), 0f)
        assertEquals(.5f, rtl.fraction(180f), 0f)
        assertTrue(rtl.fraction(.2f*360f) in .78f.. .87f)
        assertTrue(ltr.fraction(.86f*360f) > .8f)
        assertTrue(rtl.fraction(.90f*360f) < .15f)
        assertEquals(0f, ltr.fraction(-100f), 0f)
        assertEquals(1f, rtl.fraction(-100f), 0f)
        assertEquals(1f, ltr.fraction(500f), 0f)
        assertEquals(0f, rtl.fraction(500f), 0f)
    }

    @Test fun hitTestingAndPaintAgreeAcrossDensities() {
        for (dpi in listOf(1f, 1.5f, 2.625f, 3f)) for (rtl in listOf(false, true)) {
            val track = SliderTrack(310f*dpi, 22f*dpi, rtl)
            for (i in 0..100) {
                val t = i / 100f
                assertEquals(t, track.fraction(track.x(t)), .0001f)
            }
        }
    }

    @Test fun degenerateBoundsAndInvalidPositionAreSafe() {
        assertEquals(0f, SliderTrack(0f, 16f, false).fraction(5f), 0f)
        assertEquals(.5f, SliderTrack(20f, 16f, false).fraction(10f), 0f)
        assertEquals(0f, SliderTrack(240f, 16f, true).fraction(Float.NaN), 0f)
    }

    @Test fun dragCanCatchMovingThumbWithoutJumpingToItsCenter() {
        for (rtl in listOf(false, true)) {
            val track = SliderTrack(320f, 22f, rtl)
            for (grip in listOf(-18f, -4f, 0f, 3f, 18f)) {
                val visible = .37f
                val finger = track.x(visible) + grip
                val offset = track.grab(finger, visible, 18f)
                assertEquals(grip, offset, .0001f)
                assertEquals(visible, track.fraction(finger - offset), .0001f)
                val moved = track.x(track.fraction(finger + 26f - offset))
                assertEquals(track.x(visible) + 26f, moved, .0001f)
            }
            // Grabbing the track away from the thumb seeks to the finger.
            assertEquals(0f, track.grab(track.x(.3f) + 40f, .3f, 18f), 0f)
        }
    }

    @Test fun lensRespondsToPressureAndSpeedWithoutClippingAtEitherLimit() {
        assertEquals(18f, sliderHalfWidth(0f, 0f), 0f)
        assertTrue(sliderHalfWidth(1f, 0f) > sliderHalfWidth(0f, 0f))
        assertTrue(sliderHalfWidth(1f, 1f) > sliderHalfWidth(1f, 0f))
        assertTrue(sliderHalfHeight(1f, 0f) > sliderHalfHeight(0f, 0f))
        assertTrue(sliderHalfHeight(1f, 1f) < sliderHalfHeight(1f, 0f))
        for (press in listOf(-1f, 0f, .33f, .8f, 1f, 2f)) {
            for (travel in listOf(0f, .5f, .9f, 1f, 4f)) {
                val w = sliderHalfWidth(press, travel)
                val h = sliderHalfHeight(press, travel)
                assertEquals(w, sliderHalfWidth(press, -travel), 0f)
                assertEquals(h, sliderHalfHeight(press, -travel), 0f)
                assertTrue(w <= 22f && w > h)
                assertTrue(h in 11f..14f)
            }
        }
    }
}
