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

    @Test fun buttonComparisonRequiresFreshButtonIconAndMenuReports() {
        val window = Reading(60.0, 300, 16.7, 0)
        for (mode in listOf(MreRenderer.Canvas, MreRenderer.Vulkan)) {
            val counters = ControlCounters()
            val streams = listOf(counters.navbarFrame, counters.sliderFrame, counters.switchFrame)
            for (missing in streams.indices) {
                repeat(4) { streams[missing](mode) } // Warmup cannot fill a gap in the trial.
                val start = System.nanoTime()
                fun read(backend: MreRenderer) =
                    counters.measured(window, backend, start, System.nanoTime() + 1L)
                for ((i, report) in streams.withIndex()) {
                    repeat(4) { report(MreRenderer.Fallback) }
                    if (i != missing) repeat(4) { report(mode) }
                }
                assertNull(read(mode))
                assertNull(read(MreRenderer.Fallback))
                repeat(4) { streams[missing](mode) }
                val result = checkNotNull(read(mode))
                assertNotNull(result.navbarHz)
                assertNotNull(result.sliderHz)
                assertNotNull(result.switchHz)
            }
        }
    }

    @Test fun anyFallbackOverridesAStartingOrMixedBackend() {
        for (a in MreRenderer.values()) {
            for (b in MreRenderer.values()) {
                val fallback = MreRenderer.Fallback
                assertEquals(fallback, trialBackend(fallback, a, b))
                assertEquals(fallback, trialBackend(a, fallback, b))
                assertEquals(fallback, trialBackend(a, b, fallback))
            }
        }
    }

    @Test fun switchAndMenuAlternateEveryHalfSecondOnBothBackends() {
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
        assertEquals(2, result.lostReports)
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

    @Test fun separatesLongFramesFromMissedIntervalsAndUnknownReports() {
        val samples = WindowSamples()
        val period = 16_666_667L
        var t = 1_000_000_000L
        samples.add(t, 0, period, 60f)
        t += period
        samples.add(t, 0, period + 1, 60f) // long duration but no gap
        t += period * 3
        samples.add(t, 0, 5_000_000, 60f) // two missed intervals
        t += period * 10
        samples.add(t, 9, 5_000_000, 60f) // unobserved reports
        val result = checkNotNull(samples.read(0L, t+1))
        assertEquals(1, result.slowFrames)
        assertEquals(2, result.missedIntervals)
        assertEquals(9, result.lostReports)
        assertEquals(50.0, result.p95ms, .001)
    }

    @Test fun refreshChangesUsePerFrameBudgetsAndSkipTransitionGap() {
        val samples = WindowSamples()
        samples.add(10_000_000, 0, 10_000_000, 60f)
        samples.add(26_666_667, 0, 10_000_000, 60f)
        samples.add(70_000_000, 0, 10_000_000, 120f)
        samples.add(86_666_667, 0, 10_000_000, 120f)
        val result = checkNotNull(samples.read(0, 100_000_000))
        assertEquals(2, result.slowFrames)
        assertEquals(1, result.missedIntervals)
        assertEquals(0, result.lostReports)
    }

    @Test fun liveMeterExcludesIdleTimeAndComputesP95OnTheNewBurst() {
        val samples = WindowSamples()
        for (frame in 1L..12L) samples.add(frame * 10_000_000, 0, 40_000_000, 100f)
        for (frame in 1L..12L) samples.add(700_000_000 + frame * 10_000_000, 0, 5_000_000, 100f)
        val result = checkNotNull(samples.read(0, 830_000_000, live=true))
        assertEquals(12, result.frames)
        assertEquals(100.0, result.fps, .001)
        assertEquals(10.0, result.p95ms, .001)
        assertEquals(0, result.missedIntervals)
        assertEquals(0, result.slowFrames)
        assertNull(samples.read(0, 1_100_000_000, live=true))
        val fixed = checkNotNull(samples.read(0, 830_000_000))
        assertEquals(24, fixed.frames)
        assertEquals(58, fixed.missedIntervals)
    }

    @Test fun unavailableBudgetsAndMissingGapsAreNotReportedAsZero() {
        val samples = WindowSamples()
        samples.add(100, 0, 5, Float.NaN)
        samples.add(200, 3, 5, 0f)
        val result = checkNotNull(samples.read(0, 300))
        assertNull(result.slowFrames)
        assertNull(result.missedIntervals)
        assertEquals("—", result.p95Label)
        assertEquals(3, result.lostReports)
    }

    @Test fun meterRedrawsCannotReviveAnIdleWindow() {
        val samples = WindowSamples()
        repeat(8) { samples.add((it + 1L) * 350_000_000, 0, 1_000_000, 120f) }
        assertNull(samples.read(0L, 2_810_000_000L, live=true))
    }
}
