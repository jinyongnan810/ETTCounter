package com.ettcounter.common.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.YearMonth

// Unit tests verifying MonthCalendarChart grid geometry and compact shot count formatting.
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
}
