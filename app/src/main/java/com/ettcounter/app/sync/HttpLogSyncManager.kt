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

data class SyncCycleResult(
    val connectionState: ServerConnectionState,
    val newlyIngestedShots: List<ShotEventEntity>,
    val isLiveTailEvents: Boolean,
    val latestOpponent: String?,
    val latestOpponentElo: String?,
    val latestRallyStreak: Int,
    val latestBestRallyStreak: Int
)

class HttpLogSyncManager(
    private val dao: EttCounterDao,
    private val baseUrl: String = DEFAULT_BASE_URL,
    private val client: OkHttpClient = defaultOkHttpClient(),
    private val handPreference: () -> HandPreference = { HandPreference.AUTO },
    private val deadzoneMeters: () -> Float = { 0.05f },
    private val onProgressState: (ServerConnectionState) -> Unit = {},
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    private val syncMutex = Mutex()
    private val parsers = mutableMapOf<String, EttLogParser>()
    private var carriedHand: DominantHand? = null
    private var carriedSide: TableSide = TableSide.SPECTATOR
    private var hasCompletedInitialCatchup: Boolean = false

    fun resetRuntimeState() {
        parsers.clear()
        carriedHand = null
        carriedSide = TableSide.SPECTATOR
        hasCompletedInitialCatchup = false
    }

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

    private data class FileSyncResult(
        val insertedShots: List<ShotEventEntity>,
        val tableSide: TableSide,
        val detectedHand: DominantHand?,
        val opponent: String?,
        val opponentElo: String?,
        val rallyStreak: Int,
        val bestRallyStreak: Int
    )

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

    private fun skipExactBytes(stream: java.io.InputStream, bytesToSkip: Long) {
        var remaining = bytesToSkip
        val buf = ByteArray(32 * 1024)
        while (remaining > 0) {
            val n = stream.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (n <= 0) break
            remaining -= n
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "http://127.0.0.1:8090"
        private const val LIVE_THRESHOLD_MS = 15_000L

        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(2000, TimeUnit.MILLISECONDS)
                .readTimeout(15000, TimeUnit.MILLISECONDS)
                .build()
        }
    }
}
