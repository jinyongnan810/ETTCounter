package com.ettcounter.common.util

import com.ettcounter.common.model.PeriodGranularity
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

// Formatted calendar period keys (day, ISO week, month) derived from a timestamp.
data class TimeBuckets(
    // ISO date string in yyyy-MM-dd format.
    val localDate: String,
    // ISO week string in yyyy-Www format.
    val localWeek: String,
    // Calendar month string in yyyy-MM format.
    val localMonth: String
)

// Utility that converts epoch timestamps and LocalDates into TimeBuckets keys and period steps.
object TimeBucketFormatter {
    // ISO date formatter for daily bucket keys.
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    // Year-month formatter for monthly bucket keys.
    private val monthFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
    // Compact month/day formatter for same-year week ranges.
    private val shortDayFormatter = DateTimeFormatter.ofPattern("MM/dd", Locale.US)
    // Full yyyy/MM/dd formatter for cross-year week ranges.
    private val fullDayFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd", Locale.US)
    // ISO-8601 week field definition used for weekly bucket numbering.
    private val isoWeekFields = WeekFields.ISO

    // Formats an epoch millisecond timestamp into local day, week, and month keys.
    fun fromEpochMillis(
        timestampMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TimeBuckets {
        val localDate = Instant.ofEpochMilli(timestampMs).atZone(zoneId).toLocalDate()
        return fromLocalDate(localDate)
    }

    // Formats a LocalDate into daily, ISO-weekly, and monthly bucket strings.
    fun fromLocalDate(date: LocalDate): TimeBuckets {
        val weekYear = date.get(isoWeekFields.weekBasedYear())
        val weekNum = date.get(isoWeekFields.weekOfWeekBasedYear())
        return TimeBuckets(
            localDate = date.format(dateFormatter),
            localWeek = String.format(Locale.US, "%04d-W%02d", weekYear, weekNum),
            localMonth = date.format(monthFormatter)
        )
    }

    // Parses an ISO week key (yyyy-Www) into the Monday LocalDate of that week, or null if invalid.
    fun parseIsoWeekMonday(weekKey: String): LocalDate? {
        val parts = weekKey.split("-W")
        if (parts.size != 2) return null
        val weekYear = parts[0].toIntOrNull() ?: return null
        val weekNum = parts[1].toIntOrNull() ?: return null
        if (weekYear < 1 || weekNum !in 1..53) return null
        return runCatching {
            val monday = LocalDate.of(weekYear, 1, 4)
                .with(isoWeekFields.weekOfWeekBasedYear(), weekNum.toLong())
                .with(isoWeekFields.dayOfWeek(), 1)
            if (monday.get(isoWeekFields.weekBasedYear()) == weekYear &&
                monday.get(isoWeekFields.weekOfWeekBasedYear()) == weekNum
            ) {
                monday
            } else {
                null
            }
        }.getOrNull()
    }

    // Formats an ISO week key (e.g. "2026-W48") into its Monday–Sunday date range ("11/23 – 11/29").
    fun formatIsoWeekDateRange(weekKey: String): String? {
        val start = parseIsoWeekMonday(weekKey) ?: return null
        val end = start.plusDays(6)
        return if (start.year == end.year) {
            "${start.format(shortDayFormatter)} – ${end.format(shortDayFormatter)}"
        } else {
            "${start.format(fullDayFormatter)} – ${end.format(fullDayFormatter)}"
        }
    }

    // Steps a period bucket key forward or backward by delta calendar units for the given granularity.
    fun stepPeriodKey(granularity: PeriodGranularity, currentKey: String, delta: Int): String? {
        return when (granularity) {
            PeriodGranularity.DAY -> runCatching {
                LocalDate.parse(currentKey, dateFormatter).plusDays(delta.toLong()).format(dateFormatter)
            }.getOrNull()
            PeriodGranularity.WEEK -> parseIsoWeekMonday(currentKey)?.plusWeeks(delta.toLong())?.let {
                fromLocalDate(it).localWeek
            }
            PeriodGranularity.MONTH -> runCatching {
                YearMonth.parse(currentKey, monthFormatter).plusMonths(delta.toLong()).format(monthFormatter)
            }.getOrNull()
            PeriodGranularity.YEAR -> currentKey.toIntOrNull()?.let { year ->
                val nextYear = year + delta
                if (nextYear in 1..9999) String.format(Locale.US, "%04d", nextYear) else null
            }
        }
    }

    // Returns the canonical bucket key for today's date under the requested granularity.
    fun currentPeriodKey(granularity: PeriodGranularity, today: LocalDate = LocalDate.now()): String {
        val buckets = fromLocalDate(today)
        return when (granularity) {
            PeriodGranularity.DAY -> buckets.localDate
            PeriodGranularity.WEEK -> buckets.localWeek
            PeriodGranularity.MONTH -> buckets.localMonth
            PeriodGranularity.YEAR -> String.format(Locale.US, "%04d", today.year)
        }
    }
}
