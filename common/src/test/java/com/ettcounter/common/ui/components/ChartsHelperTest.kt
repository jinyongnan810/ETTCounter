package com.ettcounter.common.ui.components

import com.ettcounter.common.data.db.PeriodCountStats
import com.ettcounter.common.model.PeriodGranularity
import com.ettcounter.common.util.TimeBucketFormatter
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

// Unit tests verifying MonthCalendarChart grid geometry, week date ranges, 7-bar paging, and shot count formatting.
class ChartsHelperTest {

    @Test
    fun `may 2026 starts on friday with five leading empty cells and six weeks`() {
        val spec = buildMonthCalendarGridSpec(YearMonth.of(2026, 5))
        assertEquals(5, spec.leadingEmptyCells)
        assertEquals(31, spec.daysInMonth)
        assertEquals(6, spec.weekCount)
    }

    @Test
    fun `february 2026 starts on sunday with zero leading empty cells and four weeks`() {
        val spec = buildMonthCalendarGridSpec(YearMonth.of(2026, 2))
        assertEquals(0, spec.leadingEmptyCells)
        assertEquals(28, spec.daysInMonth)
        assertEquals(4, spec.weekCount)
    }

    @Test
    fun `formats compact shot counts under and over 1000 cleanly`() {
        assertEquals("0", formatCompactShotCount(0))
        assertEquals("872", formatCompactShotCount(872))
        assertEquals("999", formatCompactShotCount(999))
        assertEquals("1.0K", formatCompactShotCount(1000))
        assertEquals("1.2K", formatCompactShotCount(1200))
        assertEquals("9.9K", formatCompactShotCount(9949))
        assertEquals("10K", formatCompactShotCount(9950))
        assertEquals("12K", formatCompactShotCount(12400))
    }

    @Test
    fun `computes heatmap levels across zero, low, medium, and high shot counts`() {
        assertEquals(0, computeCalendarHeatLevel(0, 500))
        assertEquals(0, computeCalendarHeatLevel(100, 0))
        assertEquals(1, computeCalendarHeatLevel(100, 500))
        assertEquals(1, computeCalendarHeatLevel(165, 500))
        assertEquals(2, computeCalendarHeatLevel(250, 500))
        assertEquals(3, computeCalendarHeatLevel(400, 500))
        assertEquals(3, computeCalendarHeatLevel(500, 500))
    }

    @Test
    fun `formats ISO week date range for same-year and cross-year weeks`() {
        assertEquals("11/23 – 11/29", TimeBucketFormatter.formatIsoWeekDateRange("2026-W48"))
        assertEquals("2024/12/30 – 2025/01/05", TimeBucketFormatter.formatIsoWeekDateRange("2025-W01"))
    }

    @Test
    fun `steps period keys across week month and year boundaries`() {
        assertEquals("2026-W47", TimeBucketFormatter.stepPeriodKey(PeriodGranularity.WEEK, "2026-W48", -1))
        assertEquals("2026-12", TimeBucketFormatter.stepPeriodKey(PeriodGranularity.MONTH, "2027-01", -1))
        assertEquals("2025", TimeBucketFormatter.stepPeriodKey(PeriodGranularity.YEAR, "2026", -1))
        assertEquals("2027", TimeBucketFormatter.stepPeriodKey(PeriodGranularity.YEAR, "2026", +1))
    }

    @Test
    fun `builds 7-bar pages with zero-data gaps for week month and year`() {
        val ref = LocalDate.of(2026, 11, 29)
        val weekItems = listOf(sampleStat("2026-W46", 200), sampleStat("2026-W48", 400))
        val weekPages = buildSevenBarPages(PeriodGranularity.WEEK, weekItems, "2026-W48", ref)
        assertEquals(7, weekPages.last().size)
        assertEquals(
            listOf("2026-W42", "2026-W43", "2026-W44", "2026-W45", "2026-W46", "2026-W47", "2026-W48"),
            weekPages.last().map { it.periodKey }
        )
        assertEquals(0, weekPages.last()[5].totalRallyShots)
        assertEquals(400, weekPages.last()[6].totalRallyShots)

        val monthItems = listOf(sampleStat("2026-09", 100), sampleStat("2026-11", 300))
        val monthPages = buildSevenBarPages(PeriodGranularity.MONTH, monthItems, "2026-11", ref)
        assertEquals(
            listOf("2026-05", "2026-06", "2026-07", "2026-08", "2026-09", "2026-10", "2026-11"),
            monthPages.last().map { it.periodKey }
        )
        assertEquals(0, monthPages.last()[5].totalRallyShots)

        val yearItems = listOf(sampleStat("2025", 500), sampleStat("2026", 800))
        val yearPages = buildSevenBarPages(PeriodGranularity.YEAR, yearItems, "2026", ref)
        assertEquals(
            listOf("2020", "2021", "2022", "2023", "2024", "2025", "2026"),
            yearPages.last().map { it.periodKey }
        )
        assertEquals(0, yearPages.last()[4].totalRallyShots)
        assertEquals(500, yearPages.last()[5].totalRallyShots)
    }

    @Test
    fun `builds inclusive month list for scrollable calendar paging`() {
        val months = buildCalendarMonths(YearMonth.of(2025, 11), YearMonth.of(2026, 2))
        assertEquals(
            listOf(
                YearMonth.of(2025, 11),
                YearMonth.of(2025, 12),
                YearMonth.of(2026, 1),
                YearMonth.of(2026, 2)
            ),
            months
        )
    }

    private fun sampleStat(key: String, total: Int) = PeriodCountStats(
        periodKey = key,
        totalRallyShots = total,
        forehandCount = total / 2,
        backhandCount = total - total / 2,
        middleCount = 0,
        serveCount = 10,
        topspinCount = total,
        chopCount = 0,
        flatCount = 0,
        matchCount = 1,
        activeDaysCount = 1,
        avgSpeedMps = 8f,
        maxSpeedMps = 14f,
        maxTopRevPerSec = 90f,
        maxBackRevPerSec = 40f,
        maxSideRevPerSec = 30f
    )
}
