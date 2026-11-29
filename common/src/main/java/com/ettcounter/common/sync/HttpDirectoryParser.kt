package com.ettcounter.common.sync

import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// Descriptor for an ETT log file discovered on the HTTP file server.
data class RemoteLogFile(
    // Log file name (e.g., ALL-11.24.2026.7.20.40.PM.log).
    val fileName: String,
    // Relative server path used to download the file.
    val remotePath: String,
    // Session start timestamp extracted from the file name in epoch milliseconds.
    val fileStartTimeMs: Long,
    // Reported byte size of the remote file, if provided by the server.
    val sizeBytes: Long? = null,
    // Reported last-modified timestamp in epoch milliseconds, if provided.
    val lastModifiedMs: Long? = null
)

// Parses JSON and HTML directory listings from ETT's HTTP server into sorted RemoteLogFile entries.
object HttpDirectoryParser {
    // Regex matching HTML anchor href attributes pointing to ALL-*.log files.
    private val hrefRegex = Regex("""href\s*=\s*["']([^"']*ALL-[^"']+\.log)["']""", RegexOption.IGNORE_CASE)
    // Regex matching bare ALL-<timestamp>.log filenames in HTML text.
    private val bareFileRegex = Regex("""\b(ALL-\d{2}\.\d{2}\.\d{4}\.\d{1,2}\.\d{2}\.\d{2}\.(?:AM|PM)\.log)\b""", RegexOption.IGNORE_CASE)
    // Regex capturing the timestamp segment inside an ALL-*.log filename.
    private val fileNameTimeRegex = Regex("""ALL-(\d{2}\.\d{2}\.\d{4}\.\d{1,2}\.\d{2}\.\d{2}\.(?:AM|PM))\.log""", RegexOption.IGNORE_CASE)
    // Date-time formatter matching ETT's log filename timestamp pattern.
    private val fileTimeFormatter = DateTimeFormatter.ofPattern("MM.dd.yyyy.h.mm.ss.a", Locale.US)

    /**
     * Parses ETT FileShareManager's `/getListing?path=logs` JSON payload:
     * `{"output":[{"name":"ALL-...log","path":"logs/ALL-...log","type":"file","lastModified":"...","size":"..."}]}`
     */
    fun parseFileShareListingJson(jsonBody: String, zoneId: ZoneId = ZoneId.systemDefault()): List<RemoteLogFile> {
        val root = runCatching { JSONObject(jsonBody) }.getOrNull() ?: return emptyList()
        val output = root.optJSONArray("output") ?: return emptyList()
        val files = mutableListOf<RemoteLogFile>()

        for (i in 0 until output.length()) {
            val item = output.optJSONObject(i) ?: continue
            val type = item.optString("type")
            if (type != "file") continue
            val name = item.optString("name")
            if (!name.startsWith("ALL-", ignoreCase = true) || !name.endsWith(".log", ignoreCase = true)) {
                continue
            }
            val path = item.optString("path").ifEmpty { "logs/$name" }
            val size = item.optString("size").toLongOrNull()
                ?: item.optLong("size", -1L).takeIf { it >= 0L }
            val lastMod = item.optString("lastModified").toLongOrNull()
                ?: item.optLong("lastModified", -1L).takeIf { it >= 0L }
            files.add(
                RemoteLogFile(
                    fileName = name,
                    remotePath = path,
                    fileStartTimeMs = parseFileStartTimeMillis(name, zoneId),
                    sizeBytes = size,
                    lastModifiedMs = lastMod
                )
            )
        }

        return files.sortedWith(compareBy<RemoteLogFile> { it.fileStartTimeMs }.thenBy { it.fileName })
    }

    // Fallback parser extracting ALL-*.log entries from an HTML directory index page.
    fun parseHtmlDirectoryListing(body: String, zoneId: ZoneId = ZoneId.systemDefault()): List<RemoteLogFile> {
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
                remotePath = "logs/$name",
                fileStartTimeMs = parseFileStartTimeMillis(name, zoneId)
            )
        }.sortedWith(compareBy<RemoteLogFile> { it.fileStartTimeMs }.thenBy { it.fileName })
    }

    // Extracts the start timestamp in epoch milliseconds from an ETT log filename.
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
