package com.ettcounter.app.parser

import com.ettcounter.app.data.db.MatchEntity
import com.ettcounter.app.data.db.MatchPointEntity
import com.ettcounter.app.data.db.ShotEventEntity
import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.GameState
import com.ettcounter.app.model.HandPreference
import com.ettcounter.app.model.ServeType
import com.ettcounter.app.model.TableSide
import com.ettcounter.app.model.Vec3
import com.ettcounter.app.util.TimeBucketFormatter
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// Batch of parsed entities and updated player/match state drained from EttLogParser.
data class ParserOutput(
    // Newly classified shots accumulated since the previous drain.
    val newShots: List<ShotEventEntity>,
    // Decided multiplayer points accumulated since the previous drain.
    val newPoints: List<MatchPointEntity> = emptyList(),
    // Match records created or finalized since the previous drain.
    val updatedMatches: List<MatchEntity>,
    // Pending outcome update (hitId to outcome) for a shot emitted in an earlier batch.
    val lastShotOutcomeUpdate: Pair<String, String>?,
    // Pending rally point win/loss updates (hitId to localWon) for shots emitted in earlier batches.
    val pointWonUpdates: List<Pair<String, Boolean>> = emptyList(),
    // ETT application version string observed in the log, if seen.
    val appVersion: String?,
    // Local player username observed in authentication JSON, if seen.
    val localPlayerName: String?,
    // Local player account ID observed in authentication JSON, if seen.
    val localPlayerId: String?,
    // Most recently detected dominant hand from the log.
    val detectedHand: DominantHand?,
    // Current table side occupied by the local player.
    val tableSide: TableSide,
    // Current active multiplayer match ID, or null outside a match.
    val activeMatchId: String?,
    // Current active match opponent username, or null outside a match.
    val currentOpponent: String?,
    // Current active match opponent ELO rating string, if available.
    val currentOpponentElo: String?,
    // Current consecutive hit count in the ongoing rally.
    val currentRallyStreak: Int,
    // Highest consecutive rally streak observed so far in this log file.
    val bestRallyStreak: Int,
    // Wall-clock timestamp in epoch milliseconds of the last parsed line.
    val lastWallTimeMs: Long,
    // In-game elapsed milliseconds of the last parsed line.
    val lastElapsedMs: Long,
    // Simulation frame index of the last parsed line.
    val lastFrame: Long,
    // Whether the log file's closing marker line has been encountered.
    val closedFileSeen: Boolean
)

// Stateful line-by-line parser extracting shots, matches, and player metadata from an ETT log file.
class EttLogParser(
    // Name of the log file being parsed, used in deterministic hit ID generation.
    private val fileName: String,
    // Initial timestamp parsed from the filename in epoch milliseconds.
    private val fileStartTimeMs: Long,
    initialHand: DominantHand? = null,
    initialTableSide: TableSide = TableSide.SPECTATOR,
    initialLocalPlayerId: String? = null,
    initialLocalPlayerName: String? = null,
    initialActiveMatchId: String? = null,
    initialOpponent: String? = null,
    initialOpponentElo: String? = null,
    // Provider returning the current user hand preference override.
    private val handPreference: () -> HandPreference = { HandPreference.AUTO },
    // Provider returning the current center deadzone width in meters.
    private val deadzoneMeters: () -> Float = { 0.05f },
    // Wall-clock timestamp watermark; events at or before this watermark are skipped.
    private val watermarkWallTimeMs: Long = 0L,
    // In-game elapsed time watermark used for deduplication on resume.
    private val watermarkElapsedMs: Long = -1L,
    // Simulation frame watermark used for deduplication on resume.
    private val watermarkFrame: Long = -1L,
    // Time zone used to convert log timestamps into epoch milliseconds and calendar buckets.
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    // ETT game version parsed from the log header line.
    private var appVersion: String? = null
    // Local player's username parsed from server authentication payloads.
    private var localPlayerName: String? = initialLocalPlayerName
    // Local player's user ID parsed from server authentication payloads.
    private var localPlayerId: String? = initialLocalPlayerId
    // Dominant hand detected from log configuration lines.
    private var detectedHand: DominantHand? = initialHand
    // Table side currently occupied by the local player.
    private var tableSide: TableSide = initialTableSide
    // Current rally state machine phase tracked across log lines.
    private var gameState: GameState = GameState.NULL_STATE

    // Active multiplayer match ID between MatchCreated and MatchFinished events.
    private var activeMatchId: String? = initialActiveMatchId
    // Active match opponent's display name.
    private var currentOpponent: String? = initialOpponent
    // Active match opponent's ELO rating string.
    private var currentOpponentElo: String? = initialOpponentElo
    // Running count of consecutive hits in the current rally.
    private var currentRallyStreak: Int = 0
    // Peak consecutive rally streak recorded in this parser instance.
    private var bestRallyStreak: Int = 0

    // Latest wall-clock timestamp seen across parsed lines.
    private var lastWallTimeMs: Long = fileStartTimeMs
    // Latest in-game elapsed milliseconds seen across parsed lines.
    private var lastElapsedMs: Long = 0L
    // Latest simulation frame index seen across parsed lines.
    private var lastFrame: Long = 0L
    // Flag set when the log footer "[Info]Closed file at" is observed.
    private var closedFileSeen: Boolean = false

    // Physics postCollisionState buffer (for pairing outgoing vel/spin with MyCollision)
    // Elapsed time of the most recent buffered postCollisionState event.
    private var pendingPostElapsedMs: Long = -1L
    // Frame number of the most recent buffered postCollisionState event.
    private var pendingPostFrame: Long = -1L
    // Ball position from the buffered postCollisionState event.
    private var pendingPostPos: Vec3? = null
    // Outgoing ball velocity from the buffered postCollisionState event.
    private var pendingPostVel: Vec3? = null
    // Outgoing ball rotation rate in deg/s from the buffered postCollisionState event.
    private var pendingPostRRate: Vec3? = null

    // MyCollision multiline accumulator
    // Whether the parser is currently reading indented fields of a MyCollision block.
    private var inMyCollision: Boolean = false
    // Elapsed time of the active MyCollision block.
    private var myCollElapsedMs: Long = -1L
    // Frame index of the active MyCollision block.
    private var myCollFrame: Long = -1L
    // Wall-clock timestamp of the active MyCollision block.
    private var myCollWallTimeMs: Long = fileStartTimeMs
    // Ball contact position accumulated from the active MyCollision block.
    private var myCollPos: Vec3? = null
    // Collision type string (e.g., HitA or HitB) from the active MyCollision block.
    private var myCollType: String? = null

    // Deduplication between MyCollision and MPMatch Sending ball hit
    // Elapsed time of the last shot emitted via MyCollision for MPMatch deduplication.
    private var lastEmittedMyCollElapsedMs: Long = -1L
    // Frame index of the last shot emitted via MyCollision for MPMatch deduplication.
    private var lastEmittedMyCollFrame: Long = -1L
    // Ball contact position of the last shot emitted via MyCollision.
    private var lastEmittedMyCollPos: Vec3? = null

    // Outcome tracking
    // Identifies which side struck the most recent ball in the rally.
    private enum class Hitter {
        // Shot struck by the local player.
        LOCAL,
        // Shot struck by the opponent.
        OPPONENT
    }
    // Side that served the currently active point (local serve vs opponent serve / receive).
    private enum class PointRole {
        // Point initiated by a local player serve.
        SERVE,
        // Point initiated by an opponent serve (local player receiving).
        RECEIVE
    }
    // Side that struck the most recent shot in the current point.
    private var lastHitter: Hitter? = null
    // Whether the current point is a local serve point or an opponent serve (receive) point.
    private var currentPointRole: PointRole? = null
    // Hit ID of the local player's most recent shot awaiting a point outcome.
    private var lastLocalHitId: String? = null
    // In-game elapsed ms and frame of the most recent local hit for same-frame PostServiceHit fallback.
    private var lastLocalHitElapsedMs: Long = -1L
    private var lastLocalHitFrame: Long = -1L
    // In-game elapsed ms of the most recent upward MPMatch ball toss for warmup serve detection.
    private var pendingMpTossElapsedMs: Long = -1L
    // Persisted MatchCreated start timestamps keyed by matchId across batches.
    private val matchStartTimes = mutableMapOf<String, Long>()

    // Hit IDs of all local shots struck during the currently active rally point.
    private val pointLocalHitIds = mutableListOf<String>()
    // Count of opponent hits observed during the currently active rally point.
    private var pointOpponentHitCount: Int = 0

    // Shots accumulated for the current batch before drainOutput() is called.
    private val batchShots = mutableListOf<ShotEventEntity>()
    // Decided multiplayer points accumulated for the current batch before drainOutput() is called.
    private val batchPoints = mutableListOf<MatchPointEntity>()
    // Matches created or updated during the current batch keyed by matchId.
    private val batchMatches = mutableMapOf<String, MatchEntity>()
    // Pending outcome update for a shot emitted prior to the current batch.
    private var batchLastOutcome: Pair<String, String>? = null
    // Pending point win/loss updates for shots emitted prior to the current batch.
    private val batchPointWonUpdates = mutableMapOf<String, Boolean>()

    // Parses a single line from an ETT log file and updates internal parser and batch state.
    fun processLine(rawLine: String) {
        // Step 1: Strip trailing newline characters and skip blank lines.
        val line = rawLine.trimEnd('\r', '\n')
        if (line.isEmpty()) return

        // Continuation lines inside [GameLogic] MyCollision block
        // Step 2: Accumulate indented fields of an active MyCollision block, or finalize it once indentation ends.
        if (inMyCollision && (line.startsWith("\t") || line.startsWith(" "))) {
            parseMyCollisionField(line.trim())
            return
        } else if (inMyCollision) {
            finalizeMyCollision()
        }

        // Fast-path skip (>75% of lines are ACK / VOIP / Trackables chatter)
        // Step 3: Filter out high-volume irrelevant lines before doing prefix or string parsing.
        if (!isRelevantLine(line)) {
            return
        }

        // Step 4: Parse the leading [wallTime][elapsedMs,frame] prefix, advance watermarks, and check replay status.
        val prefix = parsePrefix(line)
        if (prefix != null) {
            lastWallTimeMs = prefix.wallTimeMs
            if (prefix.elapsedMs >= 0L) {
                lastElapsedMs = prefix.elapsedMs
                lastFrame = prefix.frame
            }
        }

        val wallTimeMs = prefix?.wallTimeMs ?: lastWallTimeMs
        val elapsedMs = prefix?.elapsedMs?.takeIf { it >= 0L } ?: lastElapsedMs
        val frame = prefix?.frame?.takeIf { it >= 0L } ?: lastFrame
        // Only events strictly after the persisted watermark emit new DB entities, while earlier lines still rebuild state.
        val afterWatermark = isAfterWatermark(wallTimeMs, elapsedMs, frame)

        // Step 5: Dispatch by log event type to update session state, physics buffers, shots, outcomes, or matches.
        when {
            line.contains("application version --") -> {
                // Capture the ETT game version token from the startup header.
                appVersion = line.substringAfter("application version --").trim().split(" ").firstOrNull()
            }

            line.contains("\"paddleHand\"") -> {
                // Update auto-detected dominant hand whenever paddle configuration JSON is logged.
                when {
                    line.contains("\"Right\"", ignoreCase = true) -> detectedHand = DominantHand.RIGHT
                    line.contains("\"Left\"", ignoreCase = true) -> detectedHand = DominantHand.LEFT
                }
            }

            line.contains("[Info]Closed file at") -> {
                // Mark that the log footer was reached so the file can be finalized.
                closedFileSeen = true
            }

            line.contains("MoveUserIntoPosition(") -> {
                // Track which side of the table the local player occupies (or SPECTATOR).
                val sideArg = line.substringAfter("MoveUserIntoPosition(").substringBefore(")").trim()
                tableSide = when (sideArg) {
                    "TableSideA" -> TableSide.SIDE_A
                    "TableSideB" -> TableSide.SIDE_B
                    else -> TableSide.SPECTATOR
                }
            }

            line.contains("[GameLogic]setting current state from ") -> {
                // Advance the rally state machine (e.g., PostServiceHit vs. PostHit) for serve detection.
                val toState = line.substringAfter(" to ").trim().split(" ").firstOrNull()
                gameState = parseGameState(toState)
                if (gameState == GameState.PRE_POINT) {
                    pendingMpTossElapsedMs = -1L
                    currentPointRole = null
                    pointOpponentHitCount = 0
                }
                if (gameState == GameState.POST_SERVICE_HIT && lastLocalHitId != null) {
                    val sameFrame = (lastLocalHitFrame == frame && frame >= 0L) ||
                        (lastLocalHitElapsedMs >= 0L && abs(lastLocalHitElapsedMs - elapsedMs) <= 25L)
                    if (sameFrame) {
                        val serveHitId = lastLocalHitId!!
                        currentPointRole = PointRole.SERVE
                        if (afterWatermark) {
                            val idx = batchShots.indexOfLast { it.hitId == serveHitId }
                            if (idx >= 0 && !batchShots[idx].isServe) {
                                val existingShot = batchShots[idx]
                                batchShots[idx] = existingShot.copy(
                                    isServe = true,
                                    serveType = ServeType.classify(
                                        existingShot.topRevPerSec,
                                        existingShot.sideRevPerSec
                                    ).name
                                )
                                currentRallyStreak = 1
                                if (currentRallyStreak > bestRallyStreak) bestRallyStreak = currentRallyStreak
                            }
                        }
                        // A serve starts a new point, so drop any earlier pre-serve hits from pointLocalHitIds.
                        pointLocalHitIds.clear()
                        pointLocalHitIds.add(serveHitId)
                        pointOpponentHitCount = 0
                    }
                }
                if ((gameState == GameState.POST_SERVICE_HIT || gameState == GameState.POST_SERVICE_BOUNCE) &&
                    currentPointRole == null &&
                    lastHitter == Hitter.OPPONENT &&
                    pointLocalHitIds.isEmpty()
                ) {
                    currentPointRole = PointRole.RECEIVE
                }
            }

            line.contains("[Physics-BallCollisions]..postCollisionState:") -> {
                // Buffer outgoing ball kinematics so the immediately following MyCollision block can pair with them.
                val vecs = parseStateVectors(line)
                if (vecs != null) {
                    pendingPostElapsedMs = elapsedMs
                    pendingPostFrame = frame
                    pendingPostPos = vecs.first
                    pendingPostVel = vecs.second
                    pendingPostRRate = vecs.third
                }
            }

            line.contains("[GameLogic]") && line.contains(": MyCollision:") -> {
                // Begin collecting indented position/collision-type fields for a multiline MyCollision block.
                inMyCollision = true
                myCollElapsedMs = elapsedMs
                myCollFrame = frame
                myCollWallTimeMs = wallTimeMs
                myCollPos = null
                myCollType = null
            }

            line.contains("[MPMatch]Sending ball toss to opponent:") -> {
                // Track upward ball tosses for serve detection during multiplayer free-hit warmups.
                val tossVel = extractParenVec(line, "v:(")
                if (tossVel != null && tossVel.y > 0.5f) {
                    pendingMpTossElapsedMs = elapsedMs
                }
            }

            line.contains("[MPMatch]Sending ball hit to opponent:") -> {
                // Fallback/multiplayer shot path, deduplicated against any MyCollision already emitted for this hit.
                handleMpSendingHit(line, wallTimeMs, elapsedMs, frame, afterWatermark)
            }

            line.contains("[MPMatch]Received ball hit from opponent:") -> {
                // Opponent return extends the active rally streak and shifts last-hitter ownership to OPPONENT.
                if (currentPointRole == null &&
                    pointLocalHitIds.isEmpty() &&
                    (gameState == GameState.PRE_POINT ||
                        gameState == GameState.POST_TOSS ||
                        gameState == GameState.POTENTIAL_STRICT_FAULT_HEIGHT ||
                        gameState == GameState.POST_SERVICE_HIT ||
                        gameState == GameState.POST_SERVICE_BOUNCE)
                ) {
                    currentPointRole = PointRole.RECEIVE
                }
                lastHitter = Hitter.OPPONENT
                pointOpponentHitCount += 1
                if (afterWatermark) {
                    currentRallyStreak += 1
                    if (currentRallyStreak > bestRallyStreak) bestRallyStreak = currentRallyStreak
                }
            }

            line.contains("[GameLogic]Local Response:") || line.contains("[GameLogic]Remote Response:") -> {
                // A non-Continue response ends or resets the point: tag all local shots in the point with win/loss.
                val resp = line.substringAfter("Response:").trim().removePrefix("PongGameResponse_")
                if (resp != "Continue") {
                    if (resp != "Reset") {
                        val localWon = resolveLocalPointOutcome(resp, lastHitter)
                        if (afterWatermark) {
                            if (lastHitter == Hitter.LOCAL && lastLocalHitId != null) {
                                val hitId = lastLocalHitId!!
                                val idx = batchShots.indexOfLast { it.hitId == hitId }
                                if (idx >= 0) {
                                    // Shot was emitted in this batch: update it in place.
                                    batchShots[idx] = batchShots[idx].copy(pointOutcome = resp)
                                } else {
                                    // Shot was already persisted in an earlier batch: emit a deferred outcome update.
                                    batchLastOutcome = hitId to resp
                                }
                            }
                            if (localWon != null && pointLocalHitIds.isNotEmpty()) {
                                val batchIndexById = batchShots.withIndex().associate { it.value.hitId to it.index }
                                for (hitId in pointLocalHitIds) {
                                    val idx = batchIndexById[hitId]
                                    if (idx != null) {
                                        batchShots[idx] = batchShots[idx].copy(pointWon = localWon)
                                    } else {
                                        batchPointWonUpdates[hitId] = localWon
                                    }
                                }
                            }
                            val matchId = activeMatchId
                            val role = currentPointRole
                            if (localWon != null && matchId != null && role != null) {
                                val isLocalServe = role == PointRole.SERVE
                                val buckets = TimeBucketFormatter.fromEpochMillis(wallTimeMs, zoneId)
                                batchPoints.add(
                                    MatchPointEntity(
                                        pointId = buildPointId(
                                            fileName = fileName,
                                            matchId = matchId,
                                            wallTimeMs = wallTimeMs,
                                            elapsedMs = elapsedMs,
                                            frame = frame,
                                            isLocalServe = isLocalServe
                                        ),
                                        matchId = matchId,
                                        timestampMs = wallTimeMs,
                                        localDate = buckets.localDate,
                                        localWeek = buckets.localWeek,
                                        localMonth = buckets.localMonth,
                                        elapsedMs = elapsedMs,
                                        frame = frame,
                                        isLocalServe = isLocalServe,
                                        localWon = localWon,
                                        endOutcome = resp,
                                        localHitCount = pointLocalHitIds.size,
                                        totalShotCount = pointLocalHitIds.size + pointOpponentHitCount
                                    )
                                )
                            }
                        }
                    }
                    currentPointRole = null
                    pointLocalHitIds.clear()
                    pointOpponentHitCount = 0
                    lastHitter = null
                    lastLocalHitId = null
                    if (afterWatermark) {
                        currentRallyStreak = 0
                    }
                }
            }

            line.contains("[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]") -> {
                // Parse inbound server JSON for player identity and match creation/completion events.
                handleInboundServerJson(line, wallTimeMs, afterWatermark)
            }
        }
    }

    // Flushes accumulated shots, matches, and metadata into a ParserOutput and resets batch buffers.
    fun drainOutput(): ParserOutput {
        // Step 1: Finalize any trailing MyCollision block before snapshotting batch results.
        if (inMyCollision) {
            finalizeMyCollision()
        }
        // Step 2: Copy accumulated entities and current parser state into an immutable ParserOutput.
        val output = ParserOutput(
            newShots = batchShots.toList(),
            newPoints = batchPoints.toList(),
            updatedMatches = batchMatches.values.toList(),
            lastShotOutcomeUpdate = batchLastOutcome,
            pointWonUpdates = batchPointWonUpdates.entries.map { it.key to it.value },
            appVersion = appVersion,
            localPlayerName = localPlayerName,
            localPlayerId = localPlayerId,
            detectedHand = detectedHand,
            tableSide = tableSide,
            activeMatchId = activeMatchId,
            currentOpponent = currentOpponent,
            currentOpponentElo = currentOpponentElo,
            currentRallyStreak = currentRallyStreak,
            bestRallyStreak = bestRallyStreak,
            lastWallTimeMs = lastWallTimeMs,
            lastElapsedMs = lastElapsedMs,
            lastFrame = lastFrame,
            closedFileSeen = closedFileSeen
        )
        // Step 3: Clear per-batch accumulators while preserving cross-batch state (hand, side, streaks, watermarks).
        batchShots.clear()
        batchPoints.clear()
        batchMatches.clear()
        batchLastOutcome = null
        batchPointWonUpdates.clear()
        return output
    }

    // Parses an indented continuation line belonging to an active MyCollision log block.
    private fun parseMyCollisionField(trimmed: String) {
        when {
            trimmed.startsWith("position:") -> {
                // Capture the 3D ball contact position from the collision block.
                myCollPos = parseVec3(trimmed.substringAfter("position:"))
            }
            trimmed.startsWith("pongGameCollisionType:") -> {
                // Capture the collision type (final expected field) and immediately finalize the block.
                myCollType = trimmed.substringAfter("pongGameCollisionType:").trim()
                finalizeMyCollision()
            }
        }
    }

    // Completes a MyCollision block and emits a shot if it represents a valid local hit.
    private fun finalizeMyCollision() {
        // Step 1: Close the multiline block and verify the collision type matches the local player's table side.
        inMyCollision = false
        val collType = myCollType ?: return
        val isLocalHit = (collType == "HitA" && tableSide == TableSide.SIDE_A) ||
            (collType == "HitB" && tableSide == TableSide.SIDE_B)
        if (!isLocalHit) return

        // Step 2: Ensure we have a contact position and a matching buffered postCollisionState (same frame or <=25 ms).
        val pos = myCollPos ?: return
        val hasMatchingPost = (pendingPostFrame == myCollFrame && pendingPostFrame >= 0L) ||
            (pendingPostElapsedMs >= 0L && abs(pendingPostElapsedMs - myCollElapsedMs) <= 25L)
        if (!hasMatchingPost) return

        // Step 3: Classify using the paired post-collision velocity/spin and record emission keys for MPMatch dedup.
        val vel = pendingPostVel ?: return
        val rRate = pendingPostRRate ?: return
        val afterWatermark = isAfterWatermark(myCollWallTimeMs, myCollElapsedMs, myCollFrame)

        if (emitClassifiedShot(pos, vel, rRate, myCollWallTimeMs, myCollElapsedMs, myCollFrame, afterWatermark)) {
            lastEmittedMyCollElapsedMs = myCollElapsedMs
            lastEmittedMyCollFrame = myCollFrame
            lastEmittedMyCollPos = pos
        }
    }

    // Handles a multiplayer outgoing ball hit line, deduplicating against MyCollision events.
    private fun handleMpSendingHit(
        line: String,
        wallTimeMs: Long,
        elapsedMs: Long,
        frame: Long,
        afterWatermark: Boolean
    ) {
        // Step 1: Extract position, velocity, and rotation vectors from the MPMatch payload.
        val vecs = parseMpHitVectors(line) ?: return
        val (pos, vel, rRate) = vecs

        // Deduplicate if MyCollision already emitted this exact frame/shot
        // Step 2: Skip if MyCollision already emitted a hit on the same frame/time or within 25 ms and 5 cm in X/Z.
        if (lastEmittedMyCollFrame == frame && frame >= 0L && abs(lastEmittedMyCollElapsedMs - elapsedMs) <= 25L) {
            return
        }
        val prevPos = lastEmittedMyCollPos
        if (prevPos != null && abs(lastEmittedMyCollElapsedMs - elapsedMs) <= 25L &&
            abs(prevPos.x - pos.x) < 0.05f && abs(prevPos.z - pos.z) < 0.05f
        ) {
            return
        }

        // Step 3: Emit the shot (covers cases where MPMatch logs a hit without a preceding local MyCollision).
        emitClassifiedShot(pos, vel, rRate, wallTimeMs, elapsedMs, frame, afterWatermark)
    }

    // Classifies raw physics vectors and records a ShotEventEntity if valid and past watermark.
    private fun emitClassifiedShot(
        pos: Vec3,
        vel: Vec3,
        rRate: Vec3,
        wallTimeMs: Long,
        elapsedMs: Long,
        frame: Long,
        afterWatermark: Boolean
    ): Boolean {
        // Step 1: Resolve dominant hand using user preference override, falling back to detected hand or RIGHT.
        val effectiveHand = when (handPreference()) {
            HandPreference.AUTO -> detectedHand ?: DominantHand.RIGHT
            HandPreference.RIGHT -> DominantHand.RIGHT
            HandPreference.LEFT -> DominantHand.LEFT
        }

        // Step 2: Classify kinematics into wing, serve status, spin type, and stroke tier; abort if filtered out.
        val isWarmupServe = (gameState == GameState.NULL_STATE || gameState == GameState.PRE_POINT) &&
            pendingMpTossElapsedMs >= 0L &&
            (elapsedMs - pendingMpTossElapsedMs) in 100L..2500L

        val classified = StrokeClassifier.classify(
            pos = pos,
            vel = vel,
            rRateDegPerSec = rRate,
            tableSide = tableSide,
            dominantHand = effectiveHand,
            gameState = gameState,
            deadzoneMeters = deadzoneMeters(),
            isServeOverride = isWarmupServe
        ) ?: return false

        pendingMpTossElapsedMs = -1L

        val hitId = buildHitId(fileName, wallTimeMs, elapsedMs, frame, pos)
        if (classified.isServe) {
            pointLocalHitIds.clear()
            pointOpponentHitCount = 0
            currentPointRole = PointRole.SERVE
        }
        pointLocalHitIds.add(hitId)
        lastHitter = Hitter.LOCAL
        lastLocalHitId = hitId
        lastLocalHitElapsedMs = elapsedMs
        lastLocalHitFrame = frame

        // Step 3: During watermark replay, return true (valid shot for dedup) without mutating rally streaks or DB batch.
        if (!afterWatermark) return true

        // Step 4: Update rally streak counters (serves restart the streak at 1; other shots extend it).
        if (classified.isServe) {
            currentRallyStreak = 1
        } else {
            currentRallyStreak += 1
        }
        if (currentRallyStreak > bestRallyStreak) bestRallyStreak = currentRallyStreak

        // Step 5: Construct a deterministic ShotEventEntity and append to batchShots.
        val buckets = TimeBucketFormatter.fromEpochMillis(wallTimeMs, zoneId)
        val shot = ShotEventEntity(
            hitId = hitId,
            matchId = activeMatchId,
            timestampMs = wallTimeMs,
            localDate = buckets.localDate,
            localWeek = buckets.localWeek,
            localMonth = buckets.localMonth,
            elapsedMs = elapsedMs,
            frame = frame,
            wing = classified.wing.name,
            isServe = classified.isServe,
            serveType = classified.serveType?.name,
            spinType = classified.spinType.name,
            strokeTier = classified.strokeTier.name,
            speedMps = classified.speedMps,
            topRevPerSec = classified.topRevPerSec,
            sideRevPerSec = classified.sideRevPerSec,
            totalRevPerSec = classified.totalRevPerSec,
            contactX = pos.x,
            contactY = pos.y,
            contactZ = pos.z
        )
        batchShots.add(shot)
        return true
    }

    // Parses inbound server JSON messages for user authentication and match lifecycle updates.
    private fun handleInboundServerJson(line: String, wallTimeMs: Long, afterWatermark: Boolean) {
        // Step 1: Locate and extract the JSON payload substring starting at the first '{'.
        val idx = line.indexOf('{')
        if (idx < 0) return
        val jsonStr = line.substring(idx)
        runCatching {
            val obj = JSONObject(jsonStr)
            val dataArr = obj.optJSONArray("data")
            val firstDataObj = dataArr?.optJSONObject(0)

            // Step 2: Handle authentication response (wrapped in data[0] or top-level) to capture local player ID/name.
            val authPayload = when {
                firstDataObj?.optString("response") == "Authenticated" -> firstDataObj
                obj.optString("response") == "Authenticated" -> obj
                else -> null
            }
            if (authPayload != null) {
                val user = authPayload.optJSONObject("user")
                if (user != null) {
                    localPlayerId = user.optString("Id").ifEmpty { user.optString("id") }.ifEmpty { localPlayerId }
                    localPlayerName = user.optString("UserName").ifEmpty { user.optString("userName") }.ifEmpty { localPlayerName }
                }
                return
            }

            // Step 3: Filter for MatchCreated / MatchFinished events and extract core match attributes.
            val key = obj.optString("key")
            if (key != "MatchCreated" && key != "MatchFinished") return
            val matchObj = firstDataObj ?: obj.optJSONObject("data") ?: return
            val matchId = matchObj.optString("Id").ifEmpty { return }
            val ranked = matchObj.optString("Ranked").equals("True", ignoreCase = true)
            val winnerSide = matchObj.optString("Winner", "-1").toIntOrNull() ?: -1
            val players = matchObj.optJSONArray("Players") ?: JSONArray()

            // Step 4: Identify the local player's team/index (for Winner matching) and extract opponent info.
            var oppName = "Opponent"
            var oppElo: String? = null
            var localTeam = -1

            for (i in 0 until players.length()) {
                val p = players.optJSONObject(i) ?: continue
                val pName = p.optString("userName").ifEmpty { p.optString("UserName") }
                    .ifEmpty { p.optString("censoredName") }
                val pId = p.optString("userId").ifEmpty { p.optString("UserId") }
                    .ifEmpty { p.optString("Id") }.ifEmpty { p.optString("id") }
                val pElo = p.optString("CurrentELO").ifEmpty { p.optString("currentELO") }
                    .ifEmpty { p.optString("ELO") }.ifEmpty { null }
                val pTeam = p.optString("Team").toIntOrNull() ?: i
                val isLocal = (localPlayerId != null && pId == localPlayerId) ||
                    (localPlayerName != null && pName == localPlayerName)
                if (isLocal) {
                    localTeam = pTeam
                } else if (pName.isNotEmpty()) {
                    oppName = pName
                    oppElo = pElo
                }
            }
            if (localTeam < 0 && localPlayerId != null) {
                localTeam = when (localPlayerId) {
                    matchObj.optString("HomeUserId") -> 0
                    matchObj.optString("AwayUserId") -> 1
                    else -> -1
                }
            }

            // Step 5: Update active match context and enqueue MatchEntity creation or finalization in batchMatches.
            val roundsJson = matchObj.optJSONArray("Rounds")?.toString()
            if (key == "MatchCreated") {
                val startedAt = matchStartTimes.getOrPut(matchId) { wallTimeMs }
                val existing = batchMatches[matchId]
                val effectiveStartedAt = existing?.startedAtMs ?: startedAt
                val matchBuckets = TimeBucketFormatter.fromEpochMillis(effectiveStartedAt, zoneId)
                activeMatchId = matchId
                currentOpponent = oppName
                currentOpponentElo = oppElo
                gameState = GameState.PRE_POINT
                pendingMpTossElapsedMs = -1L
                currentPointRole = null
                pointLocalHitIds.clear()
                pointOpponentHitCount = 0
                lastHitter = null
                lastLocalHitId = null
                if (afterWatermark) currentRallyStreak = 0
                if (afterWatermark) {
                    batchMatches[matchId] = MatchEntity(
                        matchId = matchId,
                        localDate = matchBuckets.localDate,
                        localWeek = matchBuckets.localWeek,
                        localMonth = matchBuckets.localMonth,
                        opponentName = oppName,
                        opponentElo = oppElo,
                        isRanked = ranked,
                        isWinner = existing?.isWinner,
                        roundScoresJson = roundsJson ?: existing?.roundScoresJson,
                        startedAtMs = effectiveStartedAt,
                        endedAtMs = existing?.endedAtMs ?: wallTimeMs
                    )
                }
            } else {
                // Resolve win/loss by comparing the Winner team index against the local player's team index.
                val isWinner = if (winnerSide >= 0 && localTeam >= 0) winnerSide == localTeam else null
                val existingInBatch = batchMatches[matchId]
                val startedAt = matchStartTimes.remove(matchId) ?: existingInBatch?.startedAtMs ?: wallTimeMs
                val matchBuckets = TimeBucketFormatter.fromEpochMillis(startedAt, zoneId)
                if (afterWatermark) {
                    val resolvedOpponent = if (oppName == "Opponent" && existingInBatch != null && existingInBatch.opponentName.isNotBlank()) {
                        existingInBatch.opponentName
                    } else {
                        oppName
                    }
                    batchMatches[matchId] = MatchEntity(
                        matchId = matchId,
                        localDate = existingInBatch?.localDate ?: matchBuckets.localDate,
                        localWeek = existingInBatch?.localWeek ?: matchBuckets.localWeek,
                        localMonth = existingInBatch?.localMonth ?: matchBuckets.localMonth,
                        opponentName = resolvedOpponent,
                        opponentElo = oppElo ?: existingInBatch?.opponentElo,
                        isRanked = ranked,
                        isWinner = isWinner,
                        roundScoresJson = roundsJson ?: existingInBatch?.roundScoresJson,
                        startedAtMs = startedAt,
                        endedAtMs = wallTimeMs
                    )
                }
                // Clear active match HUD context once the active match finishes.
                if (activeMatchId == matchId) {
                    activeMatchId = null
                    currentOpponent = null
                    currentOpponentElo = null
                    gameState = GameState.NULL_STATE
                    pendingMpTossElapsedMs = -1L
                    currentPointRole = null
                    pointLocalHitIds.clear()
                    pointOpponentHitCount = 0
                    lastHitter = null
                    lastLocalHitId = null
                    if (afterWatermark) currentRallyStreak = 0
                }
            }
        }
    }

    // Resolves whether the local player won (true), lost (false), or had an undecided/non-scoring response (null).
    private fun resolveLocalPointOutcome(resp: String, hitter: Hitter?): Boolean? {
        if (hitter == null) return null
        return when {
            resp.startsWith("SenderWin", ignoreCase = true) -> hitter == Hitter.LOCAL
            resp.startsWith("SenderLoss", ignoreCase = true) -> hitter == Hitter.OPPONENT
            resp.startsWith("ReceiverWin", ignoreCase = true) -> hitter == Hitter.OPPONENT
            resp.startsWith("ReceiverLoss", ignoreCase = true) -> hitter == Hitter.LOCAL
            else -> null
        }
    }

    // Returns true if the given timestamp/elapsed/frame tuple is strictly newer than the watermark.
    private fun isAfterWatermark(wallTimeMs: Long, elapsedMs: Long, frame: Long): Boolean {
        // Negative elapsed watermark indicates a fresh parse with no prior resume point.
        if (watermarkElapsedMs < 0L) return true
        // Compare lexicographically by wallTimeMs, then elapsedMs, then simulation frame.
        return when {
            wallTimeMs > watermarkWallTimeMs -> true
            wallTimeMs < watermarkWallTimeMs -> false
            elapsedMs > watermarkElapsedMs -> true
            elapsedMs < watermarkElapsedMs -> false
            else -> frame > watermarkFrame
        }
    }

    // Quickly filters out high-volume irrelevant log lines before prefix or regex parsing.
    private fun isRelevantLine(line: String): Boolean {
        return line.contains("[MPMatch]") ||
            line.contains("[GameLogic]") ||
            line.contains("[Physics-BallCollisions]") ||
            line.contains("[RoomPosition]") ||
            line.contains("\"paddleHand\"") ||
            line.contains("\"MatchCreated\"") ||
            line.contains("\"MatchFinished\"") ||
            line.contains("\"Authenticated\"") ||
            line.contains("application version --") ||
            line.contains("[Info]Closed file at")
    }

    // Parsed leading bracketed metadata from a single log line.
    private data class LinePrefix(
        // Wall-clock timestamp in epoch milliseconds.
        val wallTimeMs: Long,
        // In-game elapsed time in milliseconds, or -1 if absent.
        val elapsedMs: Long,
        // Simulation frame index, or -1 if absent.
        val frame: Long
    )

    // Extracts the leading wall-clock timestamp and optional [elapsedMs,frame] prefix from a line.
    private fun parsePrefix(line: String): LinePrefix? {
        // Step 1: Extract the first bracketed timestamp `[MM/dd/yyyy HH:mm:ss]` and convert to epoch ms.
        if (!line.startsWith("[")) return null
        val firstClose = line.indexOf(']')
        if (firstClose <= 1) return null
        val tsStr = line.substring(1, firstClose)
        val wallTimeMs = parseLogTimestamp(tsStr, zoneId) ?: return null

        // Step 2: If a second `[elapsedMs,frame]` bracket immediately follows, parse both numeric fields.
        var elapsedMs = -1L
        var frame = -1L
        if (firstClose + 1 < line.length && line[firstClose + 1] == '[') {
            val secondClose = line.indexOf(']', firstClose + 2)
            if (secondClose > firstClose + 2) {
                val inner = line.substring(firstClose + 2, secondClose)
                val comma = inner.indexOf(',')
                if (comma > 0) {
                    elapsedMs = inner.substring(0, comma).toLongOrNull() ?: -1L
                    frame = inner.substring(comma + 1).toLongOrNull() ?: -1L
                }
            }
        }
        return LinePrefix(wallTimeMs, elapsedMs, frame)
    }

    // Static parsing helpers and date-time formatters for ETT log lines.
    companion object {
        // Formatter for ETT's bracketed MM/dd/yyyy HH:mm:ss line timestamps.
        private val LINE_TS_FORMATTER = DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss", Locale.US)

        // Parses a log timestamp string into epoch milliseconds using the specified time zone.
        fun parseLogTimestamp(ts: String, zoneId: ZoneId = ZoneId.systemDefault()): Long? {
            return runCatching {
                LocalDateTime.parse(ts, LINE_TS_FORMATTER).atZone(zoneId).toInstant().toEpochMilli()
            }.getOrNull()
        }

        // Maps a raw GameLogic state name string to its GameState enum value.
        private fun parseGameState(raw: String?): GameState {
            return when (raw) {
                "PrePoint" -> GameState.PRE_POINT
                "PostToss" -> GameState.POST_TOSS
                "PotentialStrictFaultHeight" -> GameState.POTENTIAL_STRICT_FAULT_HEIGHT
                "PostServiceHit" -> GameState.POST_SERVICE_HIT
                "PostServiceBounce" -> GameState.POST_SERVICE_BOUNCE
                "PostHit" -> GameState.POST_HIT
                "PostBounce" -> GameState.POST_BOUNCE
                else -> GameState.NULL_STATE
            }
        }

        // Extracts pos, vel, and rRate Vec3 triples from a Physics-BallCollisions line.
        private fun parseStateVectors(line: String): Triple<Vec3, Vec3, Vec3>? {
            val pos = extractParenVec(line, "pos:(") ?: return null
            val vel = extractParenVec(line, "vel:(") ?: return null
            val rRate = extractParenVec(line, "rRate:(") ?: return null
            return Triple(pos, vel, rRate)
        }

        // Extracts p, v, and r Vec3 triples from an MPMatch ball hit line.
        private fun parseMpHitVectors(line: String): Triple<Vec3, Vec3, Vec3>? {
            val pos = extractParenVec(line, "p:(") ?: return null
            val vel = extractParenVec(line, "v:(") ?: return null
            val rRate = extractParenVec(line, "r:(") ?: return null
            return Triple(pos, vel, rRate)
        }

        // Finds a parenthesized vector following marker and parses its three float components.
        private fun extractParenVec(text: String, marker: String): Vec3? {
            val idx = text.indexOf(marker)
            if (idx < 0) return null
            val start = idx + marker.length
            val end = text.indexOf(')', start)
            if (end <= start) return null
            return parseVec3Raw(text.substring(start, end))
        }

        // Parses a standalone "(x,y,z)" string into a Vec3.
        private fun parseVec3(raw: String): Vec3? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("(")) return null
            val end = trimmed.indexOf(')')
            if (end <= 1) return null
            return parseVec3Raw(trimmed.substring(1, end))
        }

        // Parses a comma-separated "x,y,z" string into a Vec3.
        private fun parseVec3Raw(csv: String): Vec3? {
            val parts = csv.split(',')
            if (parts.size != 3) return null
            val x = parts[0].trim().toFloatOrNull() ?: return null
            val y = parts[1].trim().toFloatOrNull() ?: return null
            val z = parts[2].trim().toFloatOrNull() ?: return null
            return Vec3(x, y, z)
        }

        // Computes a deterministic SHA-1 hex identifier for a shot event to prevent duplicates.
        private fun buildHitId(
            fileName: String,
            wallTimeMs: Long,
            elapsedMs: Long,
            frame: Long,
            pos: Vec3
        ): String {
            // Quantize position to millimeters so floating-point formatting noise produces the same key.
            val key = "$fileName|$wallTimeMs|$elapsedMs|$frame|${(pos.x * 1000).roundToInt()}_${(pos.y * 1000).roundToInt()}_${(pos.z * 1000).roundToInt()}"
            val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        // Computes a deterministic SHA-1 hex identifier for a decided match point to prevent duplicates.
        private fun buildPointId(
            fileName: String,
            matchId: String,
            wallTimeMs: Long,
            elapsedMs: Long,
            frame: Long,
            isLocalServe: Boolean
        ): String {
            val key = "$fileName|$matchId|$wallTimeMs|$elapsedMs|$frame|$isLocalServe"
            val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
