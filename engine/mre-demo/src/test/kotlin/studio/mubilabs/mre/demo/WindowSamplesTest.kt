package studio.mubilabs.mre.demo

import org.junit.Assert.*
import org.junit.Test
import studio.mubilabs.mre.MreRenderer

class WindowSamplesTest {
    @Test fun frameReportsStayWithTheirOwnControlAndBackend() {
        val counters = ControlCounters()
        val start = System.nanoTime()
        repeat(8) {
            counters.navbarFrame(MreRenderer.Vulkan)
            counters.sliderFrame(MreRenderer.Canvas)
            counters.switchFrame(MreRenderer.Fallback)
        }
        val end = System.nanoTime() + 1_000_000L
        assertNotNull(counters.navRate(MreRenderer.Vulkan, start, end))
        assertNotNull(counters.sliderRate(MreRenderer.Canvas, start, end))
        assertNull(counters.sliderRate(MreRenderer.Vulkan, start, end))
        assertNull(counters.navRate(MreRenderer.Canvas, start, end))
        assertNotNull(counters.switchRate(MreRenderer.Fallback, start, end))
        assertNull(counters.switchRate(MreRenderer.Vulkan, start, end))
        assertNull(counters.switchRate(MreRenderer.Canvas, start, end))
    }

    @Test fun comparisonRequiresAllThreeUpdatesInTheSamePass() {
        val counters = ControlCounters()
        val mode = MreRenderer.Vulkan
        val window = Reading(60.0, 300, 16.7, 0)
        repeat(4) { counters.switchFrame(mode) }
        val start = System.nanoTime()
        repeat(8) {
            counters.navbarFrame(mode)
            counters.sliderFrame(mode)
            counters.switchFrame(MreRenderer.Canvas)
        }
        assertNull(counters.measured(window, mode, start, System.nanoTime() + 1L))
        repeat(4) { counters.switchFrame(mode) }
        val until = System.nanoTime() + 1L
        val result = checkNotNull(counters.measured(window, mode, start, until))
        assertEquals(window.fps, result.fps, .001)
        assertNotNull(result.navbarHz)
        assertNotNull(result.sliderHz)
        assertNotNull(result.switchHz)
    }

    @Test fun switchCanDelayOrInvalidateAnOtherwiseReadyRun() {
        for (mode in listOf(MreRenderer.Canvas, MreRenderer.Vulkan)) {
            assertEquals(mode, trialBackend(mode, mode, mode))
            assertEquals(MreRenderer.Starting, trialBackend(mode, mode, MreRenderer.Starting))
            assertEquals(MreRenderer.Fallback, trialBackend(mode, mode, MreRenderer.Fallback))
        }
        assertEquals(MreRenderer.Starting,
            trialBackend(MreRenderer.Canvas, MreRenderer.Canvas, MreRenderer.Vulkan))
    }

    @Test fun buttonComparisonRequiresFreshReportsFromBothButtonsOnly() {
        val counters = ControlCounters()
        val window = Reading(60.0, 300, 16.7, 0)
        val mode = MreRenderer.Vulkan
        repeat(4) { counters.sliderFrame(mode) }
        val start = System.nanoTime()
        repeat(4) {
            counters.navbarFrame(mode)
            counters.sliderFrame(MreRenderer.Canvas)
        }
        fun read(backend: MreRenderer) =
            counters.measured(window, backend, start, System.nanoTime() + 1L, buttons = true)
        assertNull(read(mode))
        assertNull(read(MreRenderer.Canvas))
        repeat(4) { counters.sliderFrame(mode) }
        val result = checkNotNull(read(mode))
        assertNotNull(result.navbarHz)
        assertNotNull(result.sliderHz)
        assertNull(result.switchHz)
        assertNull(counters.measured(window, mode, start, System.nanoTime() + 1L))
        repeat(4) {
            counters.switchFrame(mode)
            counters.navbarFrame(MreRenderer.Fallback)
            counters.sliderFrame(MreRenderer.Fallback)
        }
        assertNull(read(MreRenderer.Fallback))
        assertNull(checkNotNull(read(mode)).switchHz)
    }

    @Test fun buttonsIgnoreInactiveSwitchButRejectMixedOrFallbackBackends() {
        for (mode in listOf(MreRenderer.Canvas, MreRenderer.Vulkan)) {
            for (inactive in MreRenderer.values()) {
                assertEquals(mode, trialBackend(mode, mode, inactive, buttons = true))
                assertEquals(MreRenderer.Starting,
                    trialBackend(mode, MreRenderer.Starting, inactive, buttons = true))
                assertEquals(MreRenderer.Fallback,
                    trialBackend(MreRenderer.Fallback, mode, inactive, buttons = true))
                assertEquals(MreRenderer.Fallback,
                    trialBackend(mode, MreRenderer.Fallback, inactive, buttons = true))
            }
        }
        assertEquals(MreRenderer.Starting, trialBackend(MreRenderer.Vulkan,
            MreRenderer.Canvas, MreRenderer.Fallback, buttons = true))
    }

    @Test fun switchAlternatesEveryHalfSecondOnBothBackends() {
        for (step in 0L..9L) {
            val start = step * 500_000_000L
            for (elapsed in listOf(start, start + 499_999_999L)) {
                val gpu = pose(true, elapsed)
                assertEquals(step % 2L != 0L, gpu.checked)
                assertEquals(gpu.copy(vulkan = false), pose(false, elapsed))
            }
        }
    }

    @Test fun countsOnlyTheMeasuredWindowAndToleratesDuplicateReports() {
        val samples = WindowSamples()
        repeat(560) {
            val t = (it + 1L) * 10_000_000L
            samples.add(t, if (it == 55) 2 else 0)
            samples.add(t, 5)
            samples.add(t - 1, 5)
        }
        val result = checkNotNull(samples.read(500_000_000L,5_500_000_000L))
        assertEquals(500, result.frames)
        assertEquals(100.0, result.fps, .0001)
        assertEquals(10.0, result.p95ms, .0001)
        assertEquals(2, result.missed)
    }

    @Test fun computesNearestRankIntervalsAndClearsIdleDisplay() {
        val samples = WindowSamples()
        var t = 1_000_000_000L
        samples.add(t, 0)
        repeat(20) {
            t += if (it < 2) 34_000_000L else 17_000_000L
            samples.add(t, 0)
        }
        assertEquals(34.0, samples.read(0L, t + 1)!!.p95ms, .0001)
        assertNotNull(samples.read(0L, t + 1, true))
        assertNull(samples.read(0L, t + 300_000_000L, true))
        assertNull(samples.read(t, t + 1))
    }

    @Test fun newestFramesSurviveWrappingAtHighRefreshRates() {
        val samples = WindowSamples()
        repeat(10000) { samples.add((it + 1L) * 5_000_000L, 0) }
        val result = checkNotNull(samples.read(45_000_000_001L, 50_000_000_001L))
        assertEquals(1000, result.frames)
        assertEquals(200.0, result.fps, .0001)
        assertEquals(5.0, result.p95ms, .0001)
    }
}
