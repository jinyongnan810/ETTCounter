package com.ettcounter.app.sync

import org.json.JSONObject
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class RemoteLogFile(
    val fileName: String,
    val remotePath: String,
    val fileStartTimeMs: Long,
    val sizeBytes: Long? = null,
    val lastModifiedMs: Long? = null
)

object HttpDirectoryParser {
    private val hrefRegex = Regex("""href\s*=\s*["']([^"']*ALL-[^"']+\.log)["']""", RegexOption.IGNORE_CASE)
    private val bareFileRegex = Regex("""\b(ALL-\d{2}\.\d{2}\.\d{4}\.\d{1,2}\.\d{2}\.\d{2}\.(?:AM|PM)\.log)\b""", RegexOption.IGNORE_CASE)
    private val fileNameTimeRegex = Regex("""ALL-(\d{2}\.\d{2}\.\d{4}\.\d{1,2}\.\d{2}\.\d{2}\.(?:AM|PM))\.log""", RegexOption.IGNORE_CASE)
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
