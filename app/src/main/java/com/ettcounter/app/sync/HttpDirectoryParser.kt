package com.ettcounter.app.sync

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class RemoteLogFile(
    val fileName: String,
    val fileStartTimeMs: Long
)

object HttpDirectoryParser {
    private val hrefRegex = Regex("""href\s*=\s*["']([^"']*ALL-[^"']+\.log)["']""", RegexOption.IGNORE_CASE)
    private val bareFileRegex = Regex("""\b(ALL-\d{2}\.\d{2}\.\d{4}\.\d{1,2}\.\d{2}\.\d{2}\.(?:AM|PM)\.log)\b""", RegexOption.IGNORE_CASE)
    private val fileNameTimeRegex = Regex("""ALL-(\d{2}\.\d{2}\.\d{4}\.\d{1,2}\.\d{2}\.\d{2}\.(?:AM|PM))\.log""", RegexOption.IGNORE_CASE)
    private val fileTimeFormatter = DateTimeFormatter.ofPattern("MM.dd.yyyy.h.mm.ss.a", Locale.US)

    fun parseDirectoryListing(body: String, zoneId: ZoneId = ZoneId.systemDefault()): List<RemoteLogFile> {
        val foundNames = linkedSetOf<String>()

        hrefRegex.findAll(body).forEach { match ->
            val raw = match.groupValues[1].substringAfterLast('/').substringBefore('?')
            if (raw.startsWith("ALL-", ignoreCase = true) && raw.endsWith(".log", ignoreCase = true)) {
                foundNames.add(raw)
            }
        }
        bareFileRegex.findAll(body).forEach { match ->
            foundNames.add(match.groupValues[1])
        }

        return foundNames.map { name ->
            RemoteLogFile(
                fileName = name,
                fileStartTimeMs = parseFileStartTimeMillis(name, zoneId)
            )
        }.sortedWith(compareBy<RemoteLogFile> { it.fileStartTimeMs }.thenBy { it.fileName })
    }

    fun parseFileStartTimeMillis(fileName: String, zoneId: ZoneId = ZoneId.systemDefault()): Long {
        val match = fileNameTimeRegex.find(fileName) ?: return 0L
        val timePart = match.groupValues[1].uppercase(Locale.US)
        return runCatching {
            LocalDateTime.parse(timePart, fileTimeFormatter)
                .atZone(zoneId)
                .toInstant()
                .toEpochMilli()
        }.getOrDefault(0L)
    }
}
