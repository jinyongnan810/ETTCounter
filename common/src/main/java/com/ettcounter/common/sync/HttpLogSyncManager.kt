package com.ettcounter.common.sync

import com.ettcounter.common.data.db.EttCounterDao
import com.ettcounter.common.data.db.IngestedFileEntity
import com.ettcounter.common.model.DominantHand
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.model.TableSide
import com.ettcounter.common.parser.EttLogParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.time.ZoneId
import java.util.concurrent.TimeUnit

// Summary returned after completing a single HTTP log synchronization pass.
data class SyncCycleResult(
    // Resulting server connection and sync state.
    val connectionState: ServerConnectionState,
    // Total number of newly ingested local shots committed during this sync pass.
    val newlyIngestedShotCount: Int,
    // Active match opponent username from the latest log file, if any.
    val latestOpponent: String?,
    // Active match opponent ELO string from the latest log file, if known.
    val latestOpponentElo: String?,
    // Current rally streak from the latest log file.
    val latestRallyStreak: Int,
    // Best rally streak observed in the latest log file.
    val latestBestRallyStreak: Int
)

// Incrementally fetches, parses, and persists pre-aggregated ETT log statistics from the local HTTP file server.
class HttpLogSyncManager(
    // Room DAO used for reading watermarks and committing parsed batches.
    private val dao: EttCounterDao,
    // Dynamic provider returning the root HTTP URL of the ETT FileShareManager server, or null if not configured.
    private val baseUrlProvider: () -> String? = { DEFAULT_BASE_URL },
    // OkHttp client used to execute directory listing and log download requests.
    private val client: OkHttpClient = defaultOkHttpClient(),
    // Callback notified during multi-file syncs so the UI can show progress.
    private val onProgressState: (ServerConnectionState) -> Unit = {},
    // Time zone used when parsing log filenames and timestamps.
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    // Convenience constructor accepting a static baseUrl string.
    constructor(
        dao: EttCounterDao,
        baseUrl: String,
        client: OkHttpClient = defaultOkHttpClient(),
        onProgressState: (ServerConnectionState) -> Unit = {},
        zoneId: ZoneId = ZoneId.systemDefault()
    ) : this(
        dao = dao,
        baseUrlProvider = { baseUrl },
        client = client,
        onProgressState = onProgressState,
        zoneId = zoneId
    )
    // Mutex ensuring only one sync cycle executes at a time.
    private val syncMutex = Mutex()
    // Cached per-file EttLogParser instances retained across incremental syncs.
    private val parsers = mutableMapOf<String, EttLogParser>()
    // In-memory cache of persisted file watermarks to avoid per-file Room queries on every sync.
    private val cachedWatermarks = mutableMapOf<String, IngestedFileEntity>()
    // Older (non-latest) filenames already finalized so subsequent syncs skip straight to newer logs.
    private val finalizedNonLatestFiles = mutableSetOf<String>()
    // Whether initial watermarks have been seeded from Room into cachedWatermarks.
    private var watermarksLoaded: Boolean = false
    // Dominant hand carried forward across sequential log files.
    private var carriedHand: DominantHand? = null
    // Table side carried forward across sequential log files.
    private var carriedSide: TableSide = TableSide.SPECTATOR
    // Local player ID carried forward across sequential log files and watermark resumes.
    private var carriedLocalPlayerId: String? = null
    // Local player username carried forward across sequential log files and watermark resumes.
    private var carriedLocalPlayerName: String? = null

    // Clears in-memory parser caches and state, typically after wiping stored history.
    suspend fun resetRuntimeState() = syncMutex.withLock {
        parsers.clear()
        cachedWatermarks.clear()
        finalizedNonLatestFiles.clear()
        watermarksLoaded = false
        carriedHand = null
        carriedSide = TableSide.SPECTATOR
        carriedLocalPlayerId = null
        carriedLocalPlayerName = null
    }

    // Clears volatile parser/skip caches when switching Quest endpoints while preserving Room watermarks.
    suspend fun onEndpointChanged() = syncMutex.withLock {
        parsers.clear()
        finalizedNonLatestFiles.clear()
    }

    // Fetches the HTTP server directory and incrementally syncs all new or updated log files.
    suspend fun syncOnce(
        nowMs: Long = System.currentTimeMillis(),
        emitProgress: Boolean = true
    ): SyncCycleResult = syncMutex.withLock {
        currentCoroutineContext().ensureActive()
        val rootBase = baseUrlProvider()?.trim()?.trimEnd('/')
        if (rootBase.isNullOrEmpty()) {
            return SyncCycleResult(
                connectionState = ServerConnectionState.HostNotConfigured,
                newlyIngestedShotCount = 0,
                latestOpponent = null,
                latestOpponentElo = null,
                latestRallyStreak = 0,
                latestBestRallyStreak = 0
            )
        }
        val listingUrl = "$rootBase/getListing?path=logs"
        val listReq = Request.Builder().url(listingUrl).get().build()

        val remoteFiles = try {
            val listingResult = executeCancellable(listReq) { _, resp ->
                when {
                    resp.isSuccessful -> {
                        val body = resp.body?.string().orEmpty()
                        Result.success(HttpDirectoryParser.parseFileShareListingJson(body, zoneId))
                    }
                    resp.code == 404 -> Result.failure(NoSuchElementException("HTTP 404"))
                    else -> Result.failure(IOException("HTTP ${resp.code}"))
                }
            }
            listingResult.getOrElse { err ->
                val state = if (err is NoSuchElementException) {
                    ServerConnectionState.NoLogsFound
                } else {
                    ServerConnectionState.Unreachable(err.message ?: "Connection failed", rootBase)
                }
                return SyncCycleResult(
                    connectionState = state,
                    newlyIngestedShotCount = 0,
                    latestOpponent = null,
                    latestOpponentElo = null,
                    latestRallyStreak = 0,
                    latestBestRallyStreak = 0
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ioe: IOException) {
            return SyncCycleResult(
                connectionState = ServerConnectionState.Unreachable(ioe.message ?: "Connection failed", rootBase),
                newlyIngestedShotCount = 0,
                latestOpponent = null,
                latestOpponentElo = null,
                latestRallyStreak = 0,
                latestBestRallyStreak = 0
            )
        }

        if (remoteFiles.isEmpty()) {
            return SyncCycleResult(
                connectionState = ServerConnectionState.NoLogsFound,
                newlyIngestedShotCount = 0,
                latestOpponent = null,
                latestOpponentElo = null,
                latestRallyStreak = 0,
                latestBestRallyStreak = 0
            )
        }

        if (!watermarksLoaded) {
            dao.getAllIngestedFiles().forEach { wm ->
                cachedWatermarks[wm.fileName] = wm
                wm.lastLocalPlayerId?.let { carriedLocalPlayerId = it }
                wm.lastLocalPlayerName?.let { carriedLocalPlayerName = it }
            }
            watermarksLoaded = true
        }

        var syncedShotCount = 0
        var latestOpponent: String? = null
        var latestOpponentElo: String? = null
        var latestRallyStreak = 0
        var latestBestRallyStreak = 0
        var finalState: ServerConnectionState = ServerConnectionState.NoLogsFound
        var lastFailureReason: String? = null
        var latestFileFailureReason: String? = null

        val totalFiles = remoteFiles.size
        // Step 4a: Count only files requiring sync in this pass so progress ignores previously synced history.
        val pendingFileCount = remoteFiles.withIndex().count { (idx, file) ->
            !shouldSkipFile(
                remoteFile = file,
                isLatestFile = (idx == totalFiles - 1),
                existingWatermark = cachedWatermarks[file.fileName]
            )
        }
        var pendingFileIndex = 0
        for ((index, remoteFile) in remoteFiles.withIndex()) {
            currentCoroutineContext().ensureActive()
            val isLatestFile = (index == totalFiles - 1)

            if (!isLatestFile && finalizedNonLatestFiles.contains(remoteFile.fileName)) {
                parsers.remove(remoteFile.fileName)
                continue
            }

            val existingWatermark = cachedWatermarks[remoteFile.fileName]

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
                carriedLocalPlayerId = existingWatermark.lastLocalPlayerId ?: carriedLocalPlayerId
                carriedLocalPlayerName = existingWatermark.lastLocalPlayerName ?: carriedLocalPlayerName
                finalizedNonLatestFiles.add(remoteFile.fileName)
                parsers.remove(remoteFile.fileName)
                continue
            }

            if (sizeMatchesOffset) {
                val wm = existingWatermark!!
                if (!isLatestFile && !wm.isFinalized) {
                    val finalizedWm = wm.copy(isFinalized = true, updatedAtMs = nowMs)
                    dao.upsertIngestedFile(finalizedWm)
                    cachedWatermarks[remoteFile.fileName] = finalizedWm
                }
                carriedHand = wm.lastPaddleHand?.let {
                    runCatching { DominantHand.valueOf(it) }.getOrNull()
                } ?: carriedHand
                carriedSide = wm.lastTableSide?.let {
                    runCatching { TableSide.valueOf(it) }.getOrNull()
                } ?: carriedSide
                carriedLocalPlayerId = wm.lastLocalPlayerId ?: carriedLocalPlayerId
                carriedLocalPlayerName = wm.lastLocalPlayerName ?: carriedLocalPlayerName
                if (!isLatestFile) {
                    finalizedNonLatestFiles.add(remoteFile.fileName)
                    parsers.remove(remoteFile.fileName)
                } else {
                    finalState = ServerConnectionState.Synced(
                        activeFileName = remoteFile.fileName,
                        tableSide = carriedSide,
                        detectedHand = carriedHand
                    )
                }
                continue
            }

            pendingFileIndex += 1
            if (emitProgress) {
                val syncProgressState = ServerConnectionState.Syncing(
                    currentFile = remoteFile.fileName,
                    fileIndex = pendingFileIndex,
                    totalFiles = pendingFileCount
                )
                onProgressState(syncProgressState)
            }

            when (
                val outcome = syncSingleFile(
                    rootBase = rootBase,
                    remoteFile = remoteFile,
                    existingWatermark = existingWatermark,
                    isLatestFile = isLatestFile,
                    nowMs = nowMs
                )
            ) {
                is FileSyncOutcome.Success -> {
                    val fileResult = outcome.result
                    syncedShotCount += fileResult.insertedShotCount
                    if (!isLatestFile) {
                        finalizedNonLatestFiles.add(remoteFile.fileName)
                    }
                    if (isLatestFile) {
                        latestOpponent = fileResult.opponent
                        latestOpponentElo = fileResult.opponentElo
                        latestRallyStreak = fileResult.rallyStreak
                        latestBestRallyStreak = fileResult.bestRallyStreak
                    }
                    finalState = ServerConnectionState.Synced(
                        activeFileName = remoteFile.fileName,
                        tableSide = fileResult.tableSide,
                        detectedHand = fileResult.detectedHand
                    )
                }
                is FileSyncOutcome.Failure -> {
                    lastFailureReason = outcome.reason
                    if (isLatestFile) {
                        latestFileFailureReason = outcome.reason
                    }
                }
            }
        }

        if (latestFileFailureReason != null) {
            finalState = ServerConnectionState.Unreachable(latestFileFailureReason, rootBase)
        } else if (finalState is ServerConnectionState.NoLogsFound && remoteFiles.isNotEmpty()) {
            if (lastFailureReason != null) {
                finalState = ServerConnectionState.Unreachable(lastFailureReason, rootBase)
            } else {
                val latest = remoteFiles.last()
                finalState = ServerConnectionState.Synced(
                    activeFileName = latest.fileName,
                    tableSide = carriedSide,
                    detectedHand = carriedHand
                )
            }
        }

        return SyncCycleResult(
            connectionState = finalState,
            newlyIngestedShotCount = syncedShotCount,
            latestOpponent = latestOpponent,
            latestOpponentElo = latestOpponentElo,
            latestRallyStreak = latestRallyStreak,
            latestBestRallyStreak = latestBestRallyStreak
        )
    }

    // Returns true when a remote file is already finalized or unchanged at its persisted byte offset.
    private fun shouldSkipFile(
        remoteFile: RemoteLogFile,
        isLatestFile: Boolean,
        existingWatermark: IngestedFileEntity?
    ): Boolean {
        if (!isLatestFile && finalizedNonLatestFiles.contains(remoteFile.fileName)) {
            return true
        }
        if (existingWatermark?.isFinalized == true && !isLatestFile) {
            return true
        }
        return existingWatermark != null &&
            remoteFile.sizeBytes != null &&
            remoteFile.sizeBytes == existingWatermark.lastByteOffset
    }

    private sealed interface FileSyncOutcome {
        data class Success(val result: FileSyncResult) : FileSyncOutcome
        data class Failure(val reason: String) : FileSyncOutcome
    }

    private data class FileSyncResult(
        val insertedShotCount: Int,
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
    ): FileSyncOutcome {
        var offset = existingWatermark?.lastByteOffset ?: 0L
        if (remoteFile.sizeBytes != null && remoteFile.sizeBytes < offset) {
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
        val resumeFromOffset = offset > 0L
        val parser = getOrCreateParser(
            remoteFile = remoteFile,
            watermark = effectiveWatermark,
            useTimestampWatermark = !resumeFromOffset && existingWatermark != null,
            initialLocalPlayerId = effectiveWatermark?.lastLocalPlayerId ?: carriedLocalPlayerId,
            initialLocalPlayerName = effectiveWatermark?.lastLocalPlayerName ?: carriedLocalPlayerName,
            initialActiveMatchId = if (resumeFromOffset) effectiveWatermark?.activeMatchId else null,
            initialOpponent = if (resumeFromOffset) effectiveWatermark?.activeOpponent else null,
            initialOpponentElo = if (resumeFromOffset) effectiveWatermark?.activeOpponentElo else null,
            initialOpponentHand = if (resumeFromOffset) {
                effectiveWatermark?.activeOpponentHand?.let {
                    runCatching { DominantHand.valueOf(it) }.getOrNull()
                }
            } else {
                null
            }
        )

        var parserTouched = false
        val outcomeOrBytes: Pair<FileSyncOutcome.Failure?, Long> = try {
            executeCancellable(reqBuilder.build()) { call, resp ->
                when (resp.code) {
                    206 -> {
                        val stream = resp.body?.byteStream()
                        if (stream == null) {
                            FileSyncOutcome.Failure("Empty response") to 0L
                        } else {
                            null to consumeStream(stream, parser, call) { parserTouched = true }
                        }
                    }
                    200 -> {
                        val stream = resp.body?.byteStream()
                        if (stream == null) {
                            FileSyncOutcome.Failure("Empty response") to 0L
                        } else {
                            if (offset > 0L) {
                                skipExactBytes(stream, offset, call)
                            }
                            null to consumeStream(stream, parser, call) { parserTouched = true }
                        }
                    }
                    416 -> {
                        val contentRange = resp.header("Content-Range")
                        val totalLen = contentRange?.substringAfter('/')?.toLongOrNull()
                        if (totalLen != null && totalLen < offset) {
                            FileSyncOutcome.Failure("RETRY_FROM_ZERO") to 0L
                        } else {
                            null to 0L
                        }
                    }
                    else -> FileSyncOutcome.Failure("HTTP ${resp.code}") to 0L
                }
            }
        } catch (ce: CancellationException) {
            if (parserTouched) {
                parsers.remove(remoteFile.fileName)
            }
            throw ce
        } catch (ioe: IOException) {
            if (parserTouched) {
                parsers.remove(remoteFile.fileName)
            }
            return FileSyncOutcome.Failure(ioe.message ?: "Connection failed")
        }

        val (earlyFailure, bytesConsumed) = outcomeOrBytes
        if (earlyFailure != null) {
            if (earlyFailure.reason == "RETRY_FROM_ZERO") {
                parsers.remove(remoteFile.fileName)
                return syncSingleFileFromZero(rootBase, remoteFile, existingWatermark, isLatestFile, nowMs)
            }
            return earlyFailure
        }

        currentCoroutineContext().ensureActive()

        val newOffset = offset + bytesConsumed
        val output = parser.drainOutput()
        carriedHand = output.detectedHand ?: carriedHand
        carriedSide = output.tableSide
        carriedLocalPlayerId = output.localPlayerId ?: carriedLocalPlayerId
        carriedLocalPlayerName = output.localPlayerName ?: carriedLocalPlayerName

        val fileStartMs = remoteFile.fileStartTimeMs.takeIf { it > 0L }
            ?: existingWatermark?.fileStartTimeMs?.takeIf { it > 0L }
            ?: nowMs

        val isFinalized = !isLatestFile || output.closedFileSeen
        val newWatermark = IngestedFileEntity(
            fileName = remoteFile.fileName,
            fileStartTimeMs = fileStartMs,
            lastByteOffset = newOffset,
            lastWallTimeMs = output.lastWallTimeMs,
            lastElapsedMs = output.lastElapsedMs,
            lastFrame = output.lastFrame,
            lastPaddleHand = (output.detectedHand ?: carriedHand)?.name,
            lastTableSide = output.tableSide.name,
            isFinalized = isFinalized,
            updatedAtMs = nowMs,
            lastLocalPlayerId = output.localPlayerId ?: existingWatermark?.lastLocalPlayerId ?: carriedLocalPlayerId,
            lastLocalPlayerName = output.localPlayerName ?: existingWatermark?.lastLocalPlayerName ?: carriedLocalPlayerName,
            activeMatchId = output.activeMatchId,
            activeOpponent = output.currentOpponent,
            activeOpponentElo = output.currentOpponentElo,
            activeOpponentHand = output.currentOpponentHand?.name
        )

        if (output.freePracticeDeltas.isNotEmpty() ||
            output.matchUpdates.isNotEmpty() ||
            bytesConsumed > 0L ||
            existingWatermark == null ||
            newWatermark.isFinalized != existingWatermark.isFinalized
        ) {
            dao.commitParsedBatch(
                matchUpdates = output.matchUpdates,
                freePracticeDeltas = output.freePracticeDeltas,
                watermark = newWatermark
            )
            cachedWatermarks[remoteFile.fileName] = newWatermark
        }

        if (isFinalized) {
            parsers.remove(remoteFile.fileName)
        }

        return FileSyncOutcome.Success(
            FileSyncResult(
                insertedShotCount = output.newlyIngestedShotCount,
                tableSide = output.tableSide,
                detectedHand = output.detectedHand ?: carriedHand,
                opponent = output.currentOpponent,
                opponentElo = output.currentOpponentElo,
                rallyStreak = output.currentRallyStreak,
                bestRallyStreak = output.bestRallyStreak
            )
        )
    }

    private suspend fun syncSingleFileFromZero(
        rootBase: String,
        remoteFile: RemoteLogFile,
        existingWatermark: IngestedFileEntity?,
        isLatestFile: Boolean,
        nowMs: Long
    ): FileSyncOutcome {
        val resetWatermark = existingWatermark?.copy(lastByteOffset = 0L)
        return syncSingleFile(rootBase, remoteFile, resetWatermark, isLatestFile, nowMs)
    }

    private suspend inline fun <T> executeCancellable(
        request: Request,
        crossinline block: (Call, Response) -> T
    ): T {
        val call = client.newCall(request)
        val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                call.cancel()
            }
        }
        return try {
            call.execute().use { resp ->
                currentCoroutineContext().ensureActive()
                block(call, resp)
            }
        } catch (ioe: IOException) {
            currentCoroutineContext().ensureActive()
            throw ioe
        } finally {
            handle?.dispose()
        }
    }

    private fun getOrCreateParser(
        remoteFile: RemoteLogFile,
        watermark: IngestedFileEntity?,
        useTimestampWatermark: Boolean,
        initialLocalPlayerId: String? = carriedLocalPlayerId,
        initialLocalPlayerName: String? = carriedLocalPlayerName,
        initialActiveMatchId: String? = null,
        initialOpponent: String? = null,
        initialOpponentElo: String? = null,
        initialOpponentHand: DominantHand? = null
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
                fileStartTimeMs = remoteFile.fileStartTimeMs,
                initialHand = initHand,
                initialTableSide = initSide,
                initialLocalPlayerId = initialLocalPlayerId,
                initialLocalPlayerName = initialLocalPlayerName,
                initialActiveMatchId = initialActiveMatchId,
                initialOpponent = initialOpponent,
                initialOpponentElo = initialOpponentElo,
                initialOpponentHand = initialOpponentHand,
                watermarkWallTimeMs = if (useTimestampWatermark) watermark?.lastWallTimeMs ?: 0L else 0L,
                watermarkElapsedMs = if (useTimestampWatermark) watermark?.lastElapsedMs ?: -1L else -1L,
                watermarkFrame = if (useTimestampWatermark) watermark?.lastFrame ?: -1L else -1L,
                zoneId = zoneId
            )
        }
    }

    private fun consumeStream(
        stream: java.io.InputStream,
        parser: EttLogParser,
        call: Call,
        onLineProcessed: () -> Unit
    ): Long {
        val lineBuf = ByteArrayOutputStream(512)
        val readBuf = ByteArray(16 * 1024)
        var bytesCommitted = 0L
        var currentLineBytes = 0L

        while (true) {
            if (call.isCanceled()) throw IOException("Canceled")
            val n = stream.read(readBuf)
            if (n <= 0) break
            for (i in 0 until n) {
                val b = readBuf[i]
                lineBuf.write(b.toInt())
                currentLineBytes++
                if (b == '\n'.code.toByte()) {
                    if (call.isCanceled()) throw IOException("Canceled")
                    val lineStr = lineBuf.toString(Charsets.UTF_8.name())
                    onLineProcessed()
                    parser.processLine(lineStr)
                    lineBuf.reset()
                    bytesCommitted += currentLineBytes
                    currentLineBytes = 0L
                }
            }
        }
        return bytesCommitted
    }

    private fun skipExactBytes(stream: java.io.InputStream, bytesToSkip: Long, call: Call) {
        var remaining = bytesToSkip
        val buf = ByteArray(32 * 1024)
        while (remaining > 0) {
            if (call.isCanceled()) throw IOException("Canceled")
            val n = stream.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
            if (n <= 0) break
            remaining -= n
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "http://127.0.0.1:8090"

        fun defaultOkHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(3000, TimeUnit.MILLISECONDS)
                .readTimeout(15000, TimeUnit.MILLISECONDS)
                .build()
        }
    }
}
