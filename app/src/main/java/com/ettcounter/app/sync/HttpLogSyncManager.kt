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
    // In-memory cache of persisted file watermarks to avoid per-file Room queries on every poll.
    private val cachedWatermarks = mutableMapOf<String, IngestedFileEntity>()
    // Older (non-latest) filenames already finalized so steady-state polls skip straight to the active file.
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
    // Becomes true after the first sync completes so later polls treat new shots as live.
    private var hasCompletedInitialCatchup: Boolean = false

    // Clears in-memory parser caches and state, typically after wiping stored history.
    fun resetRuntimeState() {
        // Drop all cached per-file parsers so subsequent syncs rebuild them from clean watermarks.
        parsers.clear()
        // Drop cached watermarks and finalized-file tracking so the next sync reloads cleanly from Room.
        cachedWatermarks.clear()
        finalizedNonLatestFiles.clear()
        watermarksLoaded = false
        // Reset cross-file player state back to unknown hand and spectator side.
        carriedHand = null
        carriedSide = TableSide.SPECTATOR
        carriedLocalPlayerId = null
        carriedLocalPlayerName = null
        // Mark initial catch-up as pending so historical shots are not treated as live tail events.
        hasCompletedInitialCatchup = false
    }

    // Polls the HTTP server directory, backfills older logs, and tails the active log file.
    suspend fun syncOnce(nowMs: Long = System.currentTimeMillis()): SyncCycleResult = syncMutex.withLock {
        // Step 1: Normalize the server base URL and build the `/getListing?path=logs` HTTP request.
        val rootBase = baseUrl.trimEnd('/')
        val listingUrl = "$rootBase/getListing?path=logs"
        val listReq = Request.Builder().url(listingUrl).get().build()

        // Step 2: Fetch and parse the remote log directory listing; abort early on 404, HTTP error, or I/O failure.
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
            // Propagate structured coroutine cancellation instead of mapping it to Unreachable.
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

        // Step 3: Return NoLogsFound immediately when the server reports zero matching log files.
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

        // Step 3b: Seed in-memory watermark cache once from Room so steady-state polls need zero DB reads.
        if (!watermarksLoaded) {
            dao.getAllIngestedFiles().forEach { wm ->
                cachedWatermarks[wm.fileName] = wm
            }
            if (carriedLocalPlayerId == null && carriedLocalPlayerName == null) {
                dao.getLatestSessionWithLocalPlayer()?.let { latest ->
                    carriedLocalPlayerId = latest.localPlayerId
                    carriedLocalPlayerName = latest.localPlayerName
                }
            }
            watermarksLoaded = true
        }

        // Accumulators for live shots, latest match telemetry, and resulting connection state across files.
        val liveShotsCollected = mutableListOf<ShotEventEntity>()
        var latestOpponent: String? = null
        var latestOpponentElo: String? = null
        var latestRallyStreak = 0
        var latestBestRallyStreak = 0
        var finalState: ServerConnectionState = ServerConnectionState.NoLogsFound

        // Step 4: Walk remote files in chronological order, skipping finalized history to tail only the active file.
        val totalFiles = remoteFiles.size
        for ((index, remoteFile) in remoteFiles.withIndex()) {
            val isLatestFile = (index == totalFiles - 1)

            // Step 4a: Fast O(1) skip for older files already finalized in this session (no Room query or HTTP call).
            if (!isLatestFile && finalizedNonLatestFiles.contains(remoteFile.fileName)) {
                continue
            }

            // Look up the cached watermark (seeded from Room on first sync and updated on every commit).
            val existingWatermark = cachedWatermarks[remoteFile.fileName]

            val sizeMatchesOffset = existingWatermark != null &&
                remoteFile.sizeBytes != null &&
                remoteFile.sizeBytes == existingWatermark.lastByteOffset

            // Step 4b: Skip non-latest files already finalized in Room, carry hand/side once, and cache as finalized.
            if (existingWatermark?.isFinalized == true && !isLatestFile) {
                carriedHand = existingWatermark.lastPaddleHand?.let {
                    runCatching { DominantHand.valueOf(it) }.getOrNull()
                } ?: carriedHand
                carriedSide = existingWatermark.lastTableSide?.let {
                    runCatching { TableSide.valueOf(it) }.getOrNull()
                } ?: carriedSide
                finalizedNonLatestFiles.add(remoteFile.fileName)
                continue
            }

            // Fast skip on unchanged file size (critical because ETT Mono-HTTPAPI ignores Range headers)
            // Step 4c: Skip downloading when the remote byte count matches our last ingested offset.
            if (sizeMatchesOffset) {
                val wm = existingWatermark!!
                // Older files with no new bytes can now be marked finalized so future polls skip them immediately.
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
                if (!isLatestFile) {
                    finalizedNonLatestFiles.add(remoteFile.fileName)
                } else {
                    finalState = ServerConnectionState.Tailing(
                        activeFileName = remoteFile.fileName,
                        tableSide = carriedSide,
                        detectedHand = carriedHand
                    )
                }
                continue
            }

            // Step 4d: Notify the UI callback when backfilling an older file before starting its download.
            if (!isLatestFile) {
                val backfillState = ServerConnectionState.Backfilling(
                    currentFile = remoteFile.fileName,
                    fileIndex = index + 1,
                    totalFiles = totalFiles
                )
                onProgressState(backfillState)
            }

            // Step 4e: Incrementally download, parse, and commit new log entries for this file.
            val fileResult = syncSingleFile(
                rootBase = rootBase,
                remoteFile = remoteFile,
                existingWatermark = existingWatermark,
                isLatestFile = isLatestFile,
                nowMs = nowMs
            )

            // Step 4f: Update live-tail shots, opponent/rally HUD info, and connection state from the file result.
            if (fileResult != null) {
                if (!isLatestFile) {
                    finalizedNonLatestFiles.add(remoteFile.fileName)
                }
                if (isLatestFile) {
                    if (hasCompletedInitialCatchup) {
                        // After initial catch-up, treat every newly parsed shot in the active file as live.
                        liveShotsCollected.addAll(fileResult.insertedShots)
                    } else {
                        // On the first pass, only surface recent shots (within LIVE_THRESHOLD_MS) as live audio cues.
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

        // Step 5: Fallback to Tailing on the newest file if no file step set a final state (e.g., transient download failure).
        if (finalState is ServerConnectionState.NoLogsFound && remoteFiles.isNotEmpty()) {
            val latest = remoteFiles.last()
            finalState = ServerConnectionState.Tailing(
                activeFileName = latest.fileName,
                tableSide = carriedSide,
                detectedHand = carriedHand
            )
        }

        // Step 6: Mark initial catch-up complete so subsequent polls treat new active-file shots as live, then return summary.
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
        // Step 1: Determine starting byte offset; reset to 0 and drop stale parser if the remote file shrank.
        var offset = existingWatermark?.lastByteOffset ?: 0L
        if (remoteFile.sizeBytes != null && remoteFile.sizeBytes < offset) {
            // File shrunk/rotated in place -> reset offset to 0, keep timestamp watermark
            offset = 0L
            parsers.remove(remoteFile.fileName)
        }

        // Step 2: Construct the `/downloadFile` URL and request an incremental byte Range when resuming.
        val encodedPath = URLEncoder.encode(remoteFile.remotePath, "UTF-8").replace("+", "%20")
        val fileUrl = "$rootBase/downloadFile?path=$encodedPath"

        val reqBuilder = Request.Builder().url(fileUrl).get()
        if (offset > 0L) {
            reqBuilder.header("Range", "bytes=$offset-")
        }

        // Step 3: Get the cached stateful parser or initialize one seeded with the effective watermark.
        val effectiveWatermark = existingWatermark?.copy(lastByteOffset = offset)
        val existingSession = dao.getSession(remoteFile.fileName)
        val parser = getOrCreateParser(
            remoteFile = remoteFile,
            watermark = effectiveWatermark,
            initialLocalPlayerId = existingSession?.localPlayerId ?: carriedLocalPlayerId,
            initialLocalPlayerName = existingSession?.localPlayerName ?: carriedLocalPlayerName
        )

        // Step 4: Execute the download and feed only newly appended complete lines into the parser.
        val bytesConsumedResult = try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                when (resp.code) {
                    206 -> {
                        // Server honored Range: stream contains only bytes starting at `offset`.
                        val stream = resp.body?.byteStream() ?: return null
                        consumeStream(stream, parser)
                    }
                    200 -> {
                        // Server sent the entire file (Range ignored or offset == 0): discard already-read bytes first.
                        val stream = resp.body?.byteStream() ?: return null
                        if (offset > 0L) {
                            skipExactBytes(stream, offset)
                        }
                        consumeStream(stream, parser)
                    }
                    416 -> {
                        // Range not satisfiable: check Content-Range length to distinguish EOF from in-place truncation.
                        val contentRange = resp.header("Content-Range")
                        val totalLen = contentRange?.substringAfter('/')?.toLongOrNull()
                        if (totalLen != null && totalLen < offset) {
                            // File became smaller than our offset -> clear parser and retry cleanly from byte 0.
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

        // Step 5: Advance the byte watermark by complete lines consumed and drain parsed events from the parser.
        val newOffset = offset + bytesConsumedResult
        val output = parser.drainOutput()
        // Carry forward detected hand, table side, and local player identity for subsequent files/resumes.
        carriedHand = output.detectedHand ?: carriedHand
        carriedSide = output.tableSide
        carriedLocalPlayerId = output.localPlayerId ?: carriedLocalPlayerId
        carriedLocalPlayerName = output.localPlayerName ?: carriedLocalPlayerName

        // Step 6: Build the updated PlaySessionEntity and IngestedFileEntity watermark for persistence.
        val sessionStartMs = remoteFile.fileStartTimeMs.takeIf { it > 0L }
            ?: existingWatermark?.fileStartTimeMs?.takeIf { it > 0L }
            ?: nowMs
        val buckets = TimeBucketFormatter.fromEpochMillis(sessionStartMs, zoneId)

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

        // Step 7: Atomically commit new shots, match updates, session metadata, and watermark if anything changed.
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
                lastShotOutcomeUpdate = output.lastShotOutcomeUpdate,
                replaceExistingShots = existingWatermark == null || offset == 0L
            )
            cachedWatermarks[remoteFile.fileName] = newWatermark
        }

        // Step 8: Return the per-file sync summary to the orchestrating sync loop.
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
        // Keep timestamp/frame watermarks so already-ingested lines are deduplicated while re-reading from byte 0.
        val resetWatermark = existingWatermark?.copy(lastByteOffset = 0L)
        return syncSingleFile(rootBase, remoteFile, resetWatermark, isLatestFile, nowMs)
    }

    // Returns the cached EttLogParser for a file or creates a new one seeded from its watermark.
    private fun getOrCreateParser(
        remoteFile: RemoteLogFile,
        watermark: IngestedFileEntity?,
        initialLocalPlayerId: String? = carriedLocalPlayerId,
        initialLocalPlayerName: String? = carriedLocalPlayerName
    ): EttLogParser {
        return parsers.getOrPut(remoteFile.fileName) {
            // Seed hand and table side from the file's watermark, falling back to state carried from earlier files.
            val initHand = watermark?.lastPaddleHand?.let {
                runCatching { DominantHand.valueOf(it) }.getOrNull()
            } ?: carriedHand
            val initSide = watermark?.lastTableSide?.let {
                runCatching { TableSide.valueOf(it) }.getOrNull()
            } ?: carriedSide
            // Construct the parser with persisted timestamp/elapsed/frame watermarks for idempotent replay.
            EttLogParser(
                fileName = remoteFile.fileName,
                sessionId = remoteFile.fileName,
                fileStartTimeMs = remoteFile.fileStartTimeMs,
                initialHand = initHand,
                initialTableSide = initSide,
                initialLocalPlayerId = initialLocalPlayerId,
                initialLocalPlayerName = initialLocalPlayerName,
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

        // Stream chunks until EOF, forwarding only complete '\n'-terminated lines to avoid partial-line corruption.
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
                    // Commit byte count only after a full newline so an incomplete trailing line is re-fetched next poll.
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
        // Drain up to 32 KB per read until the target offset is reached or the stream ends.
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
