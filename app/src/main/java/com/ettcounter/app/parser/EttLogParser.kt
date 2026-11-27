package com.ettcounter.app.parser

import com.ettcounter.app.data.db.MatchEntity
import com.ettcounter.app.data.db.ShotEventEntity
import com.ettcounter.app.model.DominantHand
import com.ettcounter.app.model.GameState
import com.ettcounter.app.model.HandPreference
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

// Batch of parsed entities and updated session state drained from EttLogParser.
data class ParserOutput(
    // Newly classified shots accumulated since the previous drain.
    val newShots: List<ShotEventEntity>,
    // Match records created or finalized since the previous drain.
    val updatedMatches: List<MatchEntity>,
    // Pending outcome update (hitId to outcome) for a shot emitted in an earlier batch.
    val lastShotOutcomeUpdate: Pair<String, String>?,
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
    // Current active match opponent username, or null outside a match.
    val currentOpponent: String?,
    // Current active match opponent ELO rating string, if available.
    val currentOpponentElo: String?,
    // Current consecutive hit count in the ongoing rally.
    val currentRallyStreak: Int,
    // Highest consecutive rally streak observed so far in this session.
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
    // Session ID assigned to all shots and matches parsed from this file.
    private val sessionId: String,
    // Initial session timestamp parsed from the filename in epoch milliseconds.
    private val fileStartTimeMs: Long,
    initialHand: DominantHand? = null,
    initialTableSide: TableSide = TableSide.SPECTATOR,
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
    private var localPlayerName: String? = null
    // Local player's user ID parsed from server authentication payloads.
    private var localPlayerId: String? = null
    // Dominant hand detected from log configuration lines.
    private var detectedHand: DominantHand? = initialHand
    // Table side currently occupied by the local player.
    private var tableSide: TableSide = initialTableSide
    // Current rally state machine phase tracked across log lines.
    private var gameState: GameState = GameState.NULL_STATE

    // Active multiplayer match ID between MatchCreated and MatchFinished events.
    private var activeMatchId: String? = null
    // Active match opponent's display name.
    private var currentOpponent: String? = null
    // Active match opponent's ELO rating string.
    private var currentOpponentElo: String? = null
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
    // Side that struck the most recent shot in the current point.
    private var lastHitter: Hitter? = null
    // Hit ID of the local player's most recent shot awaiting a point outcome.
    private var lastLocalHitId: String? = null

    // Shots accumulated for the current batch before drainOutput() is called.
    private val batchShots = mutableListOf<ShotEventEntity>()
    // Matches created or updated during the current batch keyed by matchId.
    private val batchMatches = mutableMapOf<String, MatchEntity>()
    // Pending outcome update for a shot emitted prior to the current batch.
    private var batchLastOutcome: Pair<String, String>? = null

    // Parses a single line from an ETT log file and updates internal parser and batch state.
    fun processLine(rawLine: String) {
        val line = rawLine.trimEnd('\r', '\n')
        if (line.isEmpty()) return

        // Continuation lines inside [GameLogic] MyCollision block
        if (inMyCollision && (line.startsWith("\t") || line.startsWith(" "))) {
            parseMyCollisionField(line.trim())
            return
        } else if (inMyCollision) {
            finalizeMyCollision()
        }

        // Fast-path skip (>75% of lines are ACK / VOIP / Trackables chatter)
        if (!isRelevantLine(line)) {
            return
        }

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
        val afterWatermark = isAfterWatermark(wallTimeMs, elapsedMs, frame)

        when {
            line.contains("application version --") -> {
                appVersion = line.substringAfter("application version --").trim().split(" ").firstOrNull()
            }

            line.contains("\"paddleHand\"") -> {
                when {
                    line.contains("\"Right\"", ignoreCase = true) -> detectedHand = DominantHand.RIGHT
                    line.contains("\"Left\"", ignoreCase = true) -> detectedHand = DominantHand.LEFT
                }
            }

            line.contains("[Info]Closed file at") -> {
                closedFileSeen = true
            }

            line.contains("MoveUserIntoPosition(") -> {
                val sideArg = line.substringAfter("MoveUserIntoPosition(").substringBefore(")").trim()
                tableSide = when (sideArg) {
                    "TableSideA" -> TableSide.SIDE_A
                    "TableSideB" -> TableSide.SIDE_B
                    else -> TableSide.SPECTATOR
                }
            }

            line.contains("[GameLogic]setting current state from ") -> {
                val toState = line.substringAfter(" to ").trim().split(" ").firstOrNull()
                gameState = parseGameState(toState)
            }

            line.contains("[Physics-BallCollisions]..postCollisionState:") -> {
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
                inMyCollision = true
                myCollElapsedMs = elapsedMs
                myCollFrame = frame
                myCollWallTimeMs = wallTimeMs
                myCollPos = null
                myCollType = null
            }

            line.contains("[MPMatch]Sending ball hit to opponent:") -> {
                handleMpSendingHit(line, wallTimeMs, elapsedMs, frame, afterWatermark)
            }

            line.contains("[MPMatch]Received ball hit from opponent:") -> {
                if (afterWatermark) {
                    currentRallyStreak += 1
                    if (currentRallyStreak > bestRallyStreak) bestRallyStreak = currentRallyStreak
                    lastHitter = Hitter.OPPONENT
                }
            }

            line.contains("[GameLogic]Local Response:") || line.contains("[GameLogic]Remote Response:") -> {
                val resp = line.substringAfter("Response:").trim().removePrefix("PongGameResponse_")
                if (resp != "Continue" && resp != "Reset") {
                    if (afterWatermark && lastHitter == Hitter.LOCAL && lastLocalHitId != null) {
                        val hitId = lastLocalHitId!!
                        val idx = batchShots.indexOfLast { it.hitId == hitId }
                        if (idx >= 0) {
                            batchShots[idx] = batchShots[idx].copy(pointOutcome = resp)
                        } else {
                            batchLastOutcome = hitId to resp
                        }
                    }
                    if (afterWatermark) {
                        currentRallyStreak = 0
                        lastHitter = null
                    }
                }
            }

            line.contains("[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]") -> {
                handleInboundServerJson(line, wallTimeMs, afterWatermark)
            }
        }
    }

    // Flushes accumulated shots, matches, and metadata into a ParserOutput and resets batch buffers.
    fun drainOutput(): ParserOutput {
        if (inMyCollision) {
            finalizeMyCollision()
        }
        val output = ParserOutput(
            newShots = batchShots.toList(),
            updatedMatches = batchMatches.values.toList(),
            lastShotOutcomeUpdate = batchLastOutcome,
            appVersion = appVersion,
            localPlayerName = localPlayerName,
            localPlayerId = localPlayerId,
            detectedHand = detectedHand,
            tableSide = tableSide,
            currentOpponent = currentOpponent,
            currentOpponentElo = currentOpponentElo,
            currentRallyStreak = currentRallyStreak,
            bestRallyStreak = bestRallyStreak,
            lastWallTimeMs = lastWallTimeMs,
            lastElapsedMs = lastElapsedMs,
            lastFrame = lastFrame,
            closedFileSeen = closedFileSeen
        )
        batchShots.clear()
        batchMatches.clear()
        batchLastOutcome = null
        return output
    }

    // Parses an indented continuation line belonging to an active MyCollision log block.
    private fun parseMyCollisionField(trimmed: String) {
        when {
            trimmed.startsWith("position:") -> {
                myCollPos = parseVec3(trimmed.substringAfter("position:"))
            }
            trimmed.startsWith("pongGameCollisionType:") -> {
                myCollType = trimmed.substringAfter("pongGameCollisionType:").trim()
                finalizeMyCollision()
            }
        }
    }

    // Completes a MyCollision block and emits a shot if it represents a valid local hit.
    private fun finalizeMyCollision() {
        inMyCollision = false
        val collType = myCollType ?: return
        val isLocalHit = (collType == "HitA" && tableSide == TableSide.SIDE_A) ||
            (collType == "HitB" && tableSide == TableSide.SIDE_B)
        if (!isLocalHit) return

        val pos = myCollPos ?: return
        val hasMatchingPost = (pendingPostFrame == myCollFrame && pendingPostFrame >= 0L) ||
            (pendingPostElapsedMs >= 0L && abs(pendingPostElapsedMs - myCollElapsedMs) <= 25L)
        if (!hasMatchingPost) return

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
        val vecs = parseMpHitVectors(line) ?: return
        val (pos, vel, rRate) = vecs

        // Deduplicate if MyCollision already emitted this exact frame/shot
        if (lastEmittedMyCollFrame == frame && frame >= 0L && abs(lastEmittedMyCollElapsedMs - elapsedMs) <= 25L) {
            return
        }
        val prevPos = lastEmittedMyCollPos
        if (prevPos != null && abs(lastEmittedMyCollElapsedMs - elapsedMs) <= 25L &&
            abs(prevPos.x - pos.x) < 0.05f && abs(prevPos.z - pos.z) < 0.05f
        ) {
            return
        }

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
        val effectiveHand = when (handPreference()) {
            HandPreference.AUTO -> detectedHand ?: DominantHand.RIGHT
            HandPreference.RIGHT -> DominantHand.RIGHT
            HandPreference.LEFT -> DominantHand.LEFT
        }

        val classified = StrokeClassifier.classify(
            pos = pos,
            vel = vel,
            rRateDegPerSec = rRate,
            tableSide = tableSide,
            dominantHand = effectiveHand,
            gameState = gameState,
            deadzoneMeters = deadzoneMeters()
        ) ?: return false

        if (!afterWatermark) return true

        if (classified.isServe) {
            currentRallyStreak = 1
        } else {
            currentRallyStreak += 1
        }
        if (currentRallyStreak > bestRallyStreak) bestRallyStreak = currentRallyStreak

        val hitId = buildHitId(fileName, wallTimeMs, elapsedMs, frame, pos)
        val buckets = TimeBucketFormatter.fromEpochMillis(wallTimeMs, zoneId)
        val shot = ShotEventEntity(
            hitId = hitId,
            sessionId = sessionId,
            matchId = activeMatchId,
            timestampMs = wallTimeMs,
            localDate = buckets.localDate,
            localWeek = buckets.localWeek,
            localMonth = buckets.localMonth,
            elapsedMs = elapsedMs,
            frame = frame,
            wing = classified.wing.name,
            isServe = classified.isServe,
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
        lastHitter = Hitter.LOCAL
        lastLocalHitId = hitId
        return true
    }

    // Parses inbound server JSON messages for user authentication and match lifecycle updates.
    private fun handleInboundServerJson(line: String, wallTimeMs: Long, afterWatermark: Boolean) {
        val idx = line.indexOf('{')
        if (idx < 0) return
        val jsonStr = line.substring(idx)
        runCatching {
            val obj = JSONObject(jsonStr)
            if (obj.optString("response") == "Authenticated") {
                val user = obj.optJSONObject("user")
                if (user != null) {
                    localPlayerId = user.optString("Id").ifEmpty { localPlayerId }
                    localPlayerName = user.optString("UserName").ifEmpty { localPlayerName }
                }
                return
            }

            val key = obj.optString("key")
            if (key != "MatchCreated" && key != "MatchFinished") return
            val dataArr = obj.optJSONArray("data") ?: return
            val matchObj = dataArr.optJSONObject(0) ?: return
            val matchId = matchObj.optString("Id").ifEmpty { return }
            val ranked = matchObj.optString("Ranked").equals("True", ignoreCase = true)
            val winnerSide = matchObj.optString("Winner", "-1").toIntOrNull() ?: -1
            val players = matchObj.optJSONArray("Players") ?: JSONArray()

            var oppName = "Opponent"
            var oppElo: String? = null
            var localIndex = -1

            for (i in 0 until players.length()) {
                val p = players.optJSONObject(i) ?: continue
                val pName = p.optString("userName").ifEmpty { p.optString("UserName") }
                val pId = p.optString("Id").ifEmpty { p.optString("id") }
                val pElo = p.optString("ELO").ifEmpty { null }
                val isLocal = (localPlayerId != null && pId == localPlayerId) ||
                    (localPlayerName != null && pName == localPlayerName)
                if (isLocal) {
                    localIndex = i
                } else if (pName.isNotEmpty()) {
                    oppName = pName
                    oppElo = pElo
                }
            }

            val roundsJson = matchObj.optJSONArray("Rounds")?.toString()
            if (key == "MatchCreated") {
                activeMatchId = matchId
                currentOpponent = oppName
                currentOpponentElo = oppElo
                if (afterWatermark) {
                    val existing = batchMatches[matchId]
                    batchMatches[matchId] = MatchEntity(
                        matchId = matchId,
                        sessionId = sessionId,
                        opponentName = oppName,
                        opponentElo = oppElo,
                        isRanked = ranked,
                        isWinner = existing?.isWinner,
                        roundScoresJson = roundsJson ?: existing?.roundScoresJson,
                        startedAtMs = existing?.startedAtMs ?: wallTimeMs,
                        endedAtMs = existing?.endedAtMs ?: wallTimeMs
                    )
                }
            } else {
                val isWinner = if (winnerSide >= 0 && localIndex >= 0) winnerSide == localIndex else null
                if (afterWatermark) {
                    val existing = batchMatches[matchId]
                    batchMatches[matchId] = MatchEntity(
                        matchId = matchId,
                        sessionId = sessionId,
                        opponentName = oppName,
                        opponentElo = oppElo,
                        isRanked = ranked,
                        isWinner = isWinner,
                        roundScoresJson = roundsJson,
                        startedAtMs = existing?.startedAtMs ?: wallTimeMs,
                        endedAtMs = wallTimeMs
                    )
                }
                if (activeMatchId == matchId) {
                    activeMatchId = null
                    currentOpponent = null
                    currentOpponentElo = null
                }
            }
        }
    }

    // Returns true if the given timestamp/elapsed/frame tuple is strictly newer than the watermark.
    private fun isAfterWatermark(wallTimeMs: Long, elapsedMs: Long, frame: Long): Boolean {
        if (watermarkElapsedMs < 0L) return true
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
        if (!line.startsWith("[")) return null
        val firstClose = line.indexOf(']')
        if (firstClose <= 1) return null
        val tsStr = line.substring(1, firstClose)
        val wallTimeMs = parseLogTimestamp(tsStr, zoneId) ?: return null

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
            val key = "$fileName|$wallTimeMs|$elapsedMs|$frame|${(pos.x * 1000).roundToInt()}_${(pos.y * 1000).roundToInt()}_${(pos.z * 1000).roundToInt()}"
            val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
