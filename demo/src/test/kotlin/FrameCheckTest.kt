package studio.mubilabs.glasslab

import org.junit.Assert.*
import org.junit.Test

class FrameCheckTest {
    @Test fun noMeasurementsNeverProduceInventedResults() {
        val series = FrameSeries(60f)
        assertNull(series.report())
        series.add(-1, 1)
        series.add(0, 16)
        assertNull(series.report())
    }

    @Test fun medianNearestRankAndActualPerFrameBudgets() {
        val series = FrameSeries(120f)
        for (ms in 20 downTo 1) series.add(ms * 1_000_000L, 10_000_000L)
        val report = series.report()!!
        assertEquals(10.5, report.medianMs, 0.0)
        assertEquals(19.0, report.p95Ms, 0.0)
        assertEquals(10, report.overBudget)
        assertEquals(20, report.compared)
        assertEquals(0, report.estimated)
    }

    @Test fun reportsDroppedAreSeparateFromOverBudgetFrames() {
        val series = FrameSeries(60f)
        series.add(16_000_000L, -1L, 4)
        series.add(17_000_000L, -1L)
        series.add(20_000_000L, 24_000_000L)
        val report = series.report()!!
        assertEquals(3, report.count)
        assertEquals(2, report.estimated)
        assertEquals(4L, report.lostReports)
        assertEquals(1, report.overBudget)
        assertEquals(17.0, report.medianMs, 0.0)
    }

    @Test fun missingRefreshRateStillReportsDurationsAndSkipsUnknownBudgets() {
        val series = FrameSeries(Float.NaN)
        series.add(9_000_000L, -1L)
        assertEquals(FrameReport(1, 9.0, 9.0, 0, 0, 0, 0L), series.report())
        repeat(2000) { series.add(8_000_000L, 7_000_000L) }
        val many = series.report()!!
        assertEquals(2001, many.count)
        assertEquals(2000, many.compared)
        assertEquals(2000, many.overBudget)
        assertEquals(8.0, many.p95Ms, 0.0)
    }
}
