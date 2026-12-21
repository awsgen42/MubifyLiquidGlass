package studio.mubilabs.glass.live

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.Assert.assertTrue

class GlassModeTest {
    @Test fun android8To11() {
        for (sdk in 26..30) for (mode in GlassMode.entries)
            assertEquals(GlassMode.Solid, chooseMode(mode, sdk))
    }
    @Test fun android12() {
        for (sdk in 31..32) {
            assertEquals(GlassMode.Blur, chooseMode(GlassMode.Lens, sdk))
            assertEquals(GlassMode.Blur, chooseMode(GlassMode.Blur, sdk))
            assertEquals(GlassMode.Solid, chooseMode(GlassMode.Solid, sdk))
        }
    }
    @Test fun android13Plus() {
        for (sdk in 33..36) for (mode in GlassMode.entries)
            assertEquals(mode, chooseMode(mode, sdk))
    }

    @Test fun clarityNeverIncreasesDiffusion() {
        for (mode in GlassMode.entries) for (loupe in listOf(false, true)) {
            val levels = (0..100).map { diffusionDp(mode, loupe, it / 100f) }
            assertTrue(levels.all { it.isFinite() && it >= 0f })
            assertTrue(levels.zipWithNext().all { (a, b) -> a >= b })
            if (mode == GlassMode.Solid) assertTrue(levels.all { it == 0f })
            else assertTrue(levels.first() > levels.last())
        }
    }

    @Test fun lensHasClearCenterAndRetainsDiffusionUnderLabels() {
        assertTrue(diffusionDp(GlassMode.Lens, true, .799f) < .001f)
        for (clarity in listOf(.8f, .90f, 1f)) {
            assertEquals(0f, diffusionDp(GlassMode.Lens, true, clarity), 0f)
            assertTrue(diffusionDp(GlassMode.Lens, false, clarity) > 0f)
            assertTrue(diffusionDp(GlassMode.Blur, true, clarity) > 0f)
        }
    }

    @Test fun highClarityRecoversContrastBeyondTheBlurCutoff() {
        val gain = (80..100).map { definitionGain(it / 100f) }
        assertTrue(gain.zipWithNext().all { (x, y) -> x < y })
        assertEquals(1f, gain.last(), .0001f)
        assertEquals(0f, definitionGain(.10f), 0f)
        assertEquals(0f, definitionGain(.45f), 0f)
    }

    @Test fun labelsRetainSomeDiffusionAtMaximumClarity() {
        assertTrue(diffusionDp(GlassMode.Lens, false, .90f) in .82f..1.35f)
        assertTrue(diffusionDp(GlassMode.Blur, false, .90f) in 1.3f..2.1f)
        assertEquals(8f, diffusionDp(GlassMode.Lens, false, 0f), .001f)
        assertEquals(12f, diffusionDp(GlassMode.Blur, true, 0f), .001f)
    }
}
