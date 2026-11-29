package com.ettcounter.common.util

import java.time.Instant
import java.time.LocalDate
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

// Utility that converts epoch timestamps and LocalDates into TimeBuckets keys.
object TimeBucketFormatter {
    // ISO date formatter for daily bucket keys.
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    // Year-month formatter for monthly bucket keys.
    private val monthFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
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
}
