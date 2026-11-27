package com.ettcounter.app.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.WeekFields
import java.util.Locale

data class TimeBuckets(
    val localDate: String,
    val localWeek: String,
    val localMonth: String
)

object TimeBucketFormatter {
    private val dateFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private val monthFormatter = DateTimeFormatter.ofPattern("yyyy-MM", Locale.US)
    private val isoWeekFields = WeekFields.ISO

    fun fromEpochMillis(
        timestampMs: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): TimeBuckets {
        val localDate = Instant.ofEpochMilli(timestampMs).atZone(zoneId).toLocalDate()
        return fromLocalDate(localDate)
    }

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
