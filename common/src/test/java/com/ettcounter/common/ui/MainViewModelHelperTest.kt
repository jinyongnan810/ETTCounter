package com.ettcounter.common.ui

import com.ettcounter.common.data.db.PeriodCountStats
import com.ettcounter.common.model.PeriodGranularity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests verifying [HistoryPeriodSelector] defaults to today in DAY mode and steps cleanly across active days and today. */
class MainViewModelHelperTest {

    private val todayKey = "2026-11-29"
    private val pastDays = listOf(
        sampleDay("2026-11-28"),
        sampleDay("2026-11-26")
    )

    @Test
    fun `day mode defaults to today even when today has no activity and earlier days exist`() {
        val activeKey = HistoryPeriodSelector.resolveActivePeriodKey(
            granularity = PeriodGranularity.DAY,
            list = pastDays,
            requestedKey = null,
            todayKey = todayKey
        )
        assertEquals(todayKey, activeKey)
    }

    @Test
    fun `day mode defaults to today when no activity exists at all`() {
        val activeKey = HistoryPeriodSelector.resolveActivePeriodKey(
            granularity = PeriodGranularity.DAY,
            list = emptyList(),
            requestedKey = null,
            todayKey = todayKey
        )
        assertEquals(todayKey, activeKey)
    }

    @Test
    fun `day mode allows selecting an active past day or today explicitly`() {
        assertEquals(
            "2026-11-28",
            HistoryPeriodSelector.resolveActivePeriodKey(
                granularity = PeriodGranularity.DAY,
                list = pastDays,
                requestedKey = "2026-11-28",
                todayKey = todayKey
            )
        )
        assertEquals(
            todayKey,
            HistoryPeriodSelector.resolveActivePeriodKey(
                granularity = PeriodGranularity.DAY,
                list = pastDays,
                requestedKey = todayKey,
                todayKey = todayKey
            )
        )
    }

    @Test
    fun `day mode steps backward from inactive today to last active day and forward back to today`() {
        val (canPrevFromToday, canNextFromToday) = HistoryPeriodSelector.computeStepBounds(
            granularity = PeriodGranularity.DAY,
            list = pastDays,
            activeKey = todayKey,
            todayKey = todayKey
        )
        assertTrue(canPrevFromToday)
        assertFalse(canNextFromToday)
        assertEquals(
            "2026-11-28",
            HistoryPeriodSelector.stepPreviousPeriodKey(PeriodGranularity.DAY, pastDays, todayKey)
        )

        val (canPrevFromLastActive, canNextFromLastActive) = HistoryPeriodSelector.computeStepBounds(
            granularity = PeriodGranularity.DAY,
            list = pastDays,
            activeKey = "2026-11-28",
            todayKey = todayKey
        )
        assertTrue(canPrevFromLastActive)
        assertTrue(canNextFromLastActive)
        assertEquals(
            "2026-11-26",
            HistoryPeriodSelector.stepPreviousPeriodKey(PeriodGranularity.DAY, pastDays, "2026-11-28")
        )
        assertEquals(
            todayKey,
            HistoryPeriodSelector.stepNextPeriodKey(PeriodGranularity.DAY, pastDays, "2026-11-28", todayKey)
        )

        val (canPrevFromOldest, canNextFromOldest) = HistoryPeriodSelector.computeStepBounds(
            granularity = PeriodGranularity.DAY,
            list = pastDays,
            activeKey = "2026-11-26",
            todayKey = todayKey
        )
        assertFalse(canPrevFromOldest)
        assertTrue(canNextFromOldest)
        assertNull(HistoryPeriodSelector.stepPreviousPeriodKey(PeriodGranularity.DAY, pastDays, "2026-11-26"))
        assertEquals(
            "2026-11-28",
            HistoryPeriodSelector.stepNextPeriodKey(PeriodGranularity.DAY, pastDays, "2026-11-26", todayKey)
        )
    }

    @Test
    fun `day mode disables both step buttons when history is empty`() {
        val (canPrev, canNext) = HistoryPeriodSelector.computeStepBounds(
            granularity = PeriodGranularity.DAY,
            list = emptyList(),
            activeKey = todayKey,
            todayKey = todayKey
        )
        assertFalse(canPrev)
        assertFalse(canNext)
    }

    private fun sampleDay(key: String) = PeriodCountStats(
        periodKey = key,
        totalRallyShots = 100,
        forehandCount = 50,
        backhandCount = 40,
        middleCount = 10,
        serveCount = 12,
        topspinCount = 60,
        chopCount = 25,
        flatCount = 15,
        matchCount = 1,
        activeDaysCount = 1,
        avgSpeedMps = 8.5f,
        maxSpeedMps = 15.0f,
        maxTopRevPerSec = 95.0f,
        maxBackRevPerSec = 42.0f,
        maxSideRevPerSec = 31.0f
    )
}
