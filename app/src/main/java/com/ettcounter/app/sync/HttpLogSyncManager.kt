package com.ettcounter.app.sync

import com.ettcounter.app.data.db.EttCounterDao
import com.ettcounter.app.data.db.IngestedFileEntity
import com.ettcounter.app.data.db.PlaySessionEntity
import com.ettcounter.app.data.db.ShotEventEntity
import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.HandPreference
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.parser.EttLogParser
import com.ettcounter.app.util.TimeBucketFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.time.ZoneId
import java.util.concurrent.TimeUnit

// Summary returned after completing a single HTTP log synchronization pass.
data class SyncCycleResult(
    // Resulting server connection and tailing/backfilling state.
    val connectionState: ServerConnectionState,
    // Newly ingested live shots emitted during this sync pass.
    val newlyIngestedShots: List<ShotEventEntity>,
    // True when newlyIngestedShots contains real-time shots suitable for audio feedback.
    val isLiveTailEvents: Boolean,
    // Active match opponent username from the latest log file, if any.
    val latestOpponent: String?,
    // Active match opponent ELO string from the latest log file, if known.
    val latestOpponentElo: String?,
    // Current rally streak from the latest log file.
    val latestRallyStreak: Int,
    // Best rally streak observed in the latest log file.
    val latestBestRallyStreak: Int
)

// Incrementally fetches, parses, and persists ETT log files from the local HTTP file server.
class HttpLogSyncManager(
    // Room DAO used for reading watermarks and committing parsed batches.
    private val dao: EttCounterDao,
    // Root HTTP URL of the ETT FileShareManager server.
    private val baseUrl: String = DEFAULT_BASE_URL,
    // OkHttp client used to execute directory listing and log download requests.
    private val client: OkHttpClient = defaultOkHttpClient(),
    // Provider returning the current user hand preference override.
    private val handPreference: () -> HandPreference = { HandPreference.AUTO },
    // Provider returning the current center deadzone width in meters.
    private val deadzoneMeters: () -> Float = { 0.05f },
    // Callback notified during multi-file backfills so the UI can show progress.
    private val onProgressState: (ServerConnectionState) -> Unit = {},
    // Time zone used when parsing log filenames and timestamps.
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    // Mutex ensuring only one sync cycle executes at a time.
    private val syncMutex = Mutex()
    // Cached per-file EttLogParser instances retained across incremental tail polls.
    private val parsers = mutableMapOf<String, EttLogParser>()
    // Dominant hand carried forward across sequential log files.
    private var carriedHand: DominantHand? = null
    // Table side carried forward across sequential log files.
    private var carriedSide: TableSide = TableSide.SPECTATOR
    // Becomes true after the first sync completes so later polls treat new shots as live.
    private var hasCompletedInitialCatchup: Boolean = false

    // Clears in-memory parser caches and state, typically after wiping stored history.
    fun resetRuntimeState() {
        parsers.clear()
        carriedHand = null
        carriedSide = TableSide.SPECTATOR
        hasCompletedInitialCatchup = false
    }

    // Polls the HTTP server directory, backfills older logs, and tails the active log file.
    suspend fun syncOnce(nowMs: Long = System.currentTimeMillis()): SyncCycleResult = syncMutex.withLock {
        val rootBase = baseUrl.trimEnd('/')
        val listingUrl = "$rootBase/getListing?path=logs"
        val listReq = Request.Builder().url(listingUrl).get().build()

        val remoteFiles = try {
            client.newCall(listReq).execute().use { resp ->
                when {
                    resp.isSuccessful -> {
                        val body = resp.body?.string().orEmpty()
                        HttpDirectoryParser.parseFileShareListingJson(body, zoneId)
                    }
                    resp.code == 404 -> {
                        return SyncCycleResult(
                            connectionState = ServerConnectionState.NoLogsFound,
                            newlyIngestedShots = emptyList(),
                            isLiveTailEvents = false,
                            latestOpponent = null,
                            latestOpponentElo = null,
                            latestRallyStreak = 0,
                            latestBestRallyStreak = 0
                        )
                    }
                    else -> {
                        return SyncCycleResult(
                            connectionState = ServerConnectionState.Unreachable("HTTP ${resp.code}"),
                            newlyIngestedShots = emptyList(),
                            isLiveTailEvents = false,
                            latestOpponent = null,
                            latestOpponentElo = null,
                            latestRallyStreak = 0,
                            latestBestRallyStreak = 0
                        )
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ioe: IOException) {
            return SyncCycleResult(
                connectionState = ServerConnectionState.Unreachable(ioe.message ?: "Connection failed"),
                newlyIngestedShots = emptyList(),
                isLiveTailEvents = false,
                latestOpponent = null,
                latestOpponentElo = null,
                latestRallyStreak = 0,
                latestBestRallyStreak = 0
            )
        }

        if (remoteFiles.isEmpty()) {
            return SyncCycleResult(
                connectionState = ServerConnectionState.NoLogsFound,
                newlyIngestedShots = emptyList(),
                isLiveTailEvents = false,
                latestOpponent = null,
                latestOpponentElo = null,
                latestRallyStreak = 0,
                latestBestRallyStreak = 0
            )
        }

        val liveShotsCollected = mutableListOf<ShotEventEntity>()
        var latestOpponent: String? = null
        var latestOpponentElo: String? = null
        var latestRallyStreak = 0
        var latestBestRallyStreak = 0
        var finalState: ServerConnectionState = ServerConnectionState.NoLogsFound

        val totalFiles = remoteFiles.size
        for ((index, remoteFile) in remoteFiles.withIndex()) {
            val isLatestFile = (index == totalFiles - 1)
            val existingWatermark = dao.getIngestedFile(remoteFile.fileName)

            val sizeMatchesOffset = existingWatermark != null &&
                remoteFile.sizeBytes != null &&
                remoteFile.sizeBytes == existingWatermark.lastByteOffset

            if (existingWatermark?.isFinalized == true && !isLatestFile) {
                carriedHand = existingWatermark.lastPaddleHand?.let {
                    runCatching { DominantHand.valueOf(it) }.getOrNull()
                } ?: carriedHand
                carriedSide = existingWatermark.lastTableSide?.let {
                    runCatching { TableSide.valueOf(it) }.getOrNull()
                } ?: carriedSide
                continue
            }

            // Fast skip on unchanged file size (critical because ETT Mono-HTTPAPI ignores Range headers)
            if (sizeMatchesOffset) {
                val wm = existingWatermark!!
                if (!isLatestFile && !wm.isFinalized) {
                    dao.upsertIngestedFile(wm.copy(isFinalized = true, updatedAtMs = nowMs))
                }
                carriedHand = wm.lastPaddleHand?.let {
                    runCatching { DominantHand.valueOf(it) }.getOrNull()
                } ?: carriedHand
                carriedSide = wm.lastTableSide?.let {
                    runCatching { TableSide.valueOf(it) }.getOrNull()
                } ?: carriedSide
                if (isLatestFile) {
                    finalState = ServerConnectionState.Tailing(
                        activeFileName = remoteFile.fileName,
                        tableSide = carriedSide,
                        detectedHand = carriedHand
                    )
                }
                continue
            }

            if (!isLatestFile) {
                val backfillState = ServerConnectionState.Backfilling(
                    currentFile = remoteFile.fileName,
                    fileIndex = index + 1,
                    totalFiles = totalFiles
                )
                onProgressState(backfillState)
            }

            val fileResult = syncSingleFile(
                rootBase = rootBase,
                remoteFile = remoteFile,
                existingWatermark = existingWatermark,
                isLatestFile = isLatestFile,
                nowMs = nowMs
            )

            if (fileResult != null) {
                if (isLatestFile) {
                    if (hasCompletedInitialCatchup) {
                        liveShotsCollected.addAll(fileResult.insertedShots)
                    } else {
                        liveShotsCollected.addAll(
                            fileResult.insertedShots.filter { nowMs - it.timestampMs <= LIVE_THRESHOLD_MS }
                        )
                    }
                    latestOpponent = fileResult.opponent
                    latestOpponentElo = fileResult.opponentElo
                    latestRallyStreak = fileResult.rallyStreak
                    latestBestRallyStreak = fileResult.bestRallyStreak
                    finalState = ServerConnectionState.Tailing(
                        activeFileName = remoteFile.fileName,
                        tableSide = fileResult.tableSide,
                        detectedHand = fileResult.detectedHand
                    )
                } else {
                    finalState = ServerConnectionState.Backfilling(
                        currentFile = remoteFile.fileName,
                        fileIndex = index + 1,
                        totalFiles = totalFiles
                    )
                }
            }
        }

        if (finalState is ServerConnectionState.NoLogsFound && remoteFiles.isNotEmpty()) {
            val latest = remoteFiles.last()
            finalState = ServerConnectionState.Tailing(
                activeFileName = latest.fileName,
                tableSide = carriedSide,
                detectedHand = carriedHand
            )
        }

        hasCompletedInitialCatchup = true
        return SyncCycleResult(
            connectionState = finalState,
            newlyIngestedShots = liveShotsCollected,
            isLiveTailEvents = liveShotsCollected.isNotEmpty(),
            latestOpponent = latestOpponent,
            latestOpponentElo = latestOpponentElo,
            latestRallyStreak = latestRallyStreak,
            latestBestRallyStreak = latestBestRallyStreak
        )
    }

    // Internal summary returned after downloading and parsing one remote log file.
    private data class FileSyncResult(
        // Shots parsed and newly committed for this file.
        val insertedShots: List<ShotEventEntity>,
        // Player table side at the end of parsing this file.
        val tableSide: TableSide,
        // Detected dominant hand from this file, if any.
        val detectedHand: DominantHand?,
        // Active opponent username at the end of this file, if any.
        val opponent: String?,
        // Active opponent ELO rating string at the end of this file, if known.
        val opponentElo: String?,
        // Current rally streak at the end of this file.
        val rallyStreak: Int,
        // Best rally streak seen in this file.
        val bestRallyStreak: Int
    )

    // Downloads new bytes for a single log file, parses complete lines, and commits the batch.
    private suspend fun syncSingleFile(
        rootBase: String,
        remoteFile: RemoteLogFile,
        existingWatermark: IngestedFileEntity?,
        isLatestFile: Boolean,
        nowMs: Long
    ): FileSyncResult? {
        var offset = existingWatermark?.lastByteOffset ?: 0L
        if (remoteFile.sizeBytes != null && remoteFile.sizeBytes < offset) {
            // File shrunk/rotated in place -> reset offset to 0, keep timestamp watermark
            offset = 0L
            parsers.remove(remoteFile.fileName)
        }

        val encodedPath = URLEncoder.encode(remoteFile.remotePath, "UTF-8").replace("+", "%20")
        val fileUrl = "$rootBase/downloadFile?path=$encodedPath"

        val reqBuilder = Request.Builder().url(fileUrl).get()
        if (offset > 0L) {
            reqBuilder.header("Range", "bytes=$offset-")
        }

        val effectiveWatermark = existingWatermark?.copy(lastByteOffset = offset)
        val parser = getOrCreateParser(remoteFile, effectiveWatermark)

        val bytesConsumedResult = try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    206 -> {
                        val stream = resp.body?.byteStream() ?: return null
                        consumeStream(stream, parser)
                    }
                    200 -> {
                        val stream = resp.body?.byteStream() ?: return null
                        if (offset > 0L) {
                            skipExactBytes(stream, offset)
                        }
                        consumeStream(stream, parser)
                    }
                    416 -> {
                        val contentRange = resp.header("Content-Range")
                        val totalLen = contentRange?.substringAfter('/')?.toLongOrNull()
                        if (totalLen != null && totalLen < offset) {
                            offset = 0L
                            parsers.remove(remoteFile.fileName)
                            return syncSingleFileFromZero(rootBase, remoteFile, existingWatermark, isLatestFile, nowMs)
                        }
                        0L
                    }
                    else -> return null
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: IOException) {
            return null
        }

        val newOffset = offset + bytesConsumedResult
        val output = parser.drainOutput()
        carriedHand = output.detectedHand ?: carriedHand
        carriedSide = output.tableSide

        val sessionStartMs = remoteFile.fileStartTimeMs.takeIf { it > 0L }
            ?: existingWatermark?.fileStartTimeMs?.takeIf { it > 0L }
            ?: nowMs
        val buckets = TimeBucketFormatter.fromEpochMillis(sessionStartMs, zoneId)
        val existingSession = dao.getSession(remoteFile.fileName)

        val sessionEntity = PlaySessionEntity(
            sessionId = remoteFile.fileName,
            fileName = remoteFile.fileName,
            appVersion = output.appVersion ?: existingSession?.appVersion,
            startedAtMs = existingSession?.startedAtMs ?: sessionStartMs,
            endedAtMs = maxOf(existingSession?.endedAtMs ?: sessionStartMs, output.lastWallTimeMs),
            localDate = existingSession?.localDate ?: buckets.localDate,
            localWeek = existingSession?.localWeek ?: buckets.localWeek,
            localMonth = existingSession?.localMonth ?: buckets.localMonth,
            localPlayerName = output.localPlayerName ?: existingSession?.localPlayerName,
            localPlayerId = output.localPlayerId ?: existingSession?.localPlayerId,
            dominantHand = (output.detectedHand ?: carriedHand ?: DominantHand.RIGHT).name,
            bestRallyStreak = maxOf(existingSession?.bestRallyStreak ?: 0, output.bestRallyStreak)
        )

        val newWatermark = IngestedFileEntity(
            fileName = remoteFile.fileName,
            fileStartTimeMs = sessionStartMs,
            lastByteOffset = newOffset,
            lastWallTimeMs = output.lastWallTimeMs,
            lastElapsedMs = output.lastElapsedMs,
            lastFrame = output.lastFrame,
            lastPaddleHand = (output.detectedHand ?: carriedHand)?.name,
            lastTableSide = output.tableSide.name,
            isFinalized = !isLatestFile || output.closedFileSeen,
            updatedAtMs = nowMs
        )

        if (output.newShots.isNotEmpty() ||
            output.updatedMatches.isNotEmpty() ||
            bytesConsumedResult > 0L ||
            existingWatermark == null ||
            newWatermark.isFinalized != existingWatermark.isFinalized
        ) {
            dao.commitParsedBatch(
                session = sessionEntity,
                matches = output.updatedMatches,
                shots = output.newShots,
                watermark = newWatermark,
                lastShotOutcomeUpdate = output.lastShotOutcomeUpdate
            )
        }

        return FileSyncResult(
            insertedShots = output.newShots,
            tableSide = output.tableSide,
            detectedHand = output.detectedHand ?: carriedHand,
            opponent = output.currentOpponent,
            opponentElo = output.currentOpponentElo,
            rallyStreak = output.currentRallyStreak,
            bestRallyStreak = output.bestRallyStreak
        )
    }

    // Retries syncing a remote log file from byte offset 0 after detecting truncation or rotation.
    private suspend fun syncSingleFileFromZero(
        rootBase: String,
        remoteFile: RemoteLogFile,
        existingWatermark: IngestedFileEntity?,
        isLatestFile: Boolean,
        nowMs: Long
    ): FileSyncResult? {
        val resetWatermark = existingWatermark?.copy(lastByteOffset = 0L)
        return syncSingleFile(rootBase, remoteFile, resetWatermark, isLatestFile, nowMs)
    }

    // Returns the cached EttLogParser for a file or creates a new one seeded from its watermark.
    private fun getOrCreateParser(
        remoteFile: RemoteLogFile,
        watermark: IngestedFileEntity?
    ): EttLogParser {
        return parsers.getOrPut(remoteFile.fileName) {
            val initHand = watermark?.lastPaddleHand?.let {
                runCatching { DominantHand.valueOf(it) }.getOrNull()
            } ?: carriedHand
            val initSide = watermark?.lastTableSide?.let {
                runCatching { TableSide.valueOf(it) }.getOrNull()
            } ?: carriedSide
            EttLogParser(
                fileName = remoteFile.fileName,
                sessionId = remoteFile.fileName,
                fileStartTimeMs = remoteFile.fileStartTimeMs,
                initialHand = initHand,
                initialTableSide = initSide,
                handPreference = handPreference,
                deadzoneMeters = deadzoneMeters,
                watermarkWallTimeMs = watermark?.lastWallTimeMs ?: 0L,
                watermarkElapsedMs = watermark?.lastElapsedMs ?: -1L,
                watermarkFrame = watermark?.lastFrame ?: -1L,
                zoneId = zoneId
            )
        }
    }

    // Reads newline-terminated lines from an HTTP stream into the parser and returns committed bytes.
    private fun consumeStream(
        stream: java.io.InputStream,
        parser: EttLogParser
    ): Long {
        val lineBuf = ByteArrayOutputStream(512)
        val readBuf = ByteArray(16 * 1024)
        var bytesCommitted = 0L
        var currentLineBytes = 0L

        while (true) {
            val n = stream.read(readBuf)
            if (n <= 0) break
            for (i in 0 until n) {
                val b = readBuf[i]
                lineBuf.write(b.toInt())
                currentLineBytes++
                if (b == '\n'.code.toByte()) {
                    val lineStr = lineBuf.toString(Charsets.UTF_8.name())
                    parser.processLine(lineStr)
                    lineBuf.reset()
                    bytesCommitted += currentLineBytes
                    currentLineBytes = 0L
                }
            }
        }
        return bytesCommitted
    }

    // Discards the first bytesToSkip bytes when the server ignores Range headers and sends 200 OK.
    private fun skipExactBytes(stream: java.io.InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val buf = ByteArray(32 * 1024)
        while (remaining > 0) {
            val n = stream.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (n <= 0) break
            remaining -= n
        }
    }

    // Default HTTP configuration and live-tail threshold constants.
    companion object {
        // Default localhost base URL for ETT's FileShareManager HTTP server on Quest/Android.
        const val DEFAULT_BASE_URL = "http://127.0.0.1:8090"
        // Maximum age in milliseconds for initial-catchup shots to still trigger live notifications.
        private const val LIVE_THRESHOLD_MS = 15_000L

        // Builds the default OkHttpClient with short connect and read timeouts for local polling.
        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(2000, TimeUnit.MILLISECONDS)
                .readTimeout(15000, TimeUnit.MILLISECONDS)
                .build()
        }
    }
}
