package studio.mubilabs.glass.live

import androidx.compose.ui.geometry.Size
import org.junit.Assert.*
import org.junit.Test

class ButtonBubbleTest {
    private val icon = Size(48f, 48f)

    @Test fun singleFrameTapCompressesReboundsAndSleeps() {
        for (hz in listOf(60, 90, 120)) {
            val bubble = ButtonBubble()
            val dt = 1_000_000_000L / hz
            val rest = buttonScale(icon, 0f, 0f)
            var narrow = 1f
            var wide = 0f
            bubble.fire()
            repeat(hz) {
                bubble.advance(false, dt, 1f)
                val shape = buttonScale(icon, bubble.squeeze, bubble.swell)
                narrow = minOf(narrow, shape.y)
                wide = maxOf(wide, shape.y)
            }
            assertTrue("Missing compression at $hz Hz", narrow < rest.y - .04f)
            assertTrue("Missing lift at $hz Hz", wide > rest.y + .06f)
            assertFalse(bubble.advance(false, dt, 1f))
            assertEquals(rest, buttonScale(icon, bubble.squeeze, bubble.swell))
            assertEquals(1f, bubble.wave, 0f)
        }
    }

    @Test fun holdKeepsGlassInsideRectAndStopsRequestingFrames() {
        val bubble = ButtonBubble()
        val dt = 16_666_667L
        repeat(60) { bubble.advance(true, dt, 1f) }
        assertFalse(bubble.advance(true, dt, 1f))
        val pressed = buttonScale(icon, bubble.squeeze, bubble.swell)
        assertTrue(pressed.x > .98f && pressed.y < .90f)
        for (shape in listOf(icon, Size(140f, 48f), Size(48f, 62f))) {
            for (step in 0..80) {
                if (step % 9 == 0) bubble.fire()
                bubble.advance(false, dt, 1f)
                val scale = buttonScale(shape, bubble.squeeze, bubble.swell)
                assertTrue(scale.x in .8f..1f && scale.y in .8f..1f)
            }
        }
    }

    @Test fun interruptionRestartsWaveWithoutResettingSpringPosition() {
        val bubble = ButtonBubble()
        val dt = 16_666_667L
        bubble.fire()
        repeat(6) { bubble.advance(false, dt, 1f) }
        val size = buttonScale(icon, bubble.squeeze, bubble.swell)
        val phase = bubble.wave
        bubble.fire()
        assertEquals(size, buttonScale(icon, bubble.squeeze, bubble.swell))
        bubble.advance(false, dt, 1f)
        assertTrue(bubble.wave < phase)
        assertTrue(bubble.swell > .2f)
        assertFalse(bubble.advance(true, dt, 0f))
        assertEquals(0f, bubble.squeeze, 0f)
        assertEquals(0f, bubble.swell, 0f)
        assertEquals(1f, bubble.wave, 0f)
    }

    @Test fun toggleMorphReversesAspectRatioInsideItsHitBox() {
        for (hz in listOf(60, 90, 120)) {
            val bubble = ButtonBubble()
            val dt = 1_000_000_000L / hz
            bubble.fire()
            val ratios = List(hz) {
                bubble.advance(false, dt, 1f)
                toggleScale(icon, bubble.squeeze, bubble.swell)
            }
            assertTrue(ratios.all { it.x in .80f..1f && it.y in .80f..1f })
            assertTrue(ratios.any { it.x > it.y + .08f })
            assertTrue(ratios.any { it.y > it.x + .08f })
            assertEquals(buttonScale(icon,0f,0f),ratios.last())
            assertFalse(bubble.advance(false,dt,1f))
        }
    }
}
