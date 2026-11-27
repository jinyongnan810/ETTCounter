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

data class ParserOutput(
    val newShots: List<ShotEventEntity>,
    val updatedMatches: List<MatchEntity>,
    val lastShotOutcomeUpdate: Pair<String, String>?,
    val appVersion: String?,
    val localPlayerName: String?,
    val localPlayerId: String?,
    val detectedHand: DominantHand?,
    val tableSide: TableSide,
    val currentOpponent: String?,
    val currentOpponentElo: String?,
    val currentRallyStreak: Int,
    val bestRallyStreak: Int,
    val lastWallTimeMs: Long,
    val lastElapsedMs: Long,
    val lastFrame: Long,
    val closedFileSeen: Boolean
)

class EttLogParser(
    private val fileName: String,
    private val sessionId: String,
    private val fileStartTimeMs: Long,
    initialHand: DominantHand? = null,
    initialTableSide: TableSide = TableSide.SPECTATOR,
    private val handPreference: () -> HandPreference = { HandPreference.AUTO },
    private val deadzoneMeters: () -> Float = { 0.05f },
    private val watermarkWallTimeMs: Long = 0L,
    private val watermarkElapsedMs: Long = -1L,
    private val watermarkFrame: Long = -1L,
    private val zoneId: ZoneId = ZoneId.systemDefault()
) {
    private var appVersion: String? = null
    private var localPlayerName: String? = null
    private var localPlayerId: String? = null
    private var detectedHand: DominantHand? = initialHand
    private var tableSide: TableSide = initialTableSide
    private var gameState: GameState = GameState.NULL_STATE

    private var activeMatchId: String? = null
    private var currentOpponent: String? = null
    private var currentOpponentElo: String? = null
    private var currentRallyStreak: Int = 0
    private var bestRallyStreak: Int = 0

    private var lastWallTimeMs: Long = fileStartTimeMs
    private var lastElapsedMs: Long = 0L
    private var lastFrame: Long = 0L
    private var closedFileSeen: Boolean = false

    // Physics postCollisionState buffer (for pairing outgoing vel/spin with MyCollision)
    private var pendingPostElapsedMs: Long = -1L
    private var pendingPostFrame: Long = -1L
    private var pendingPostPos: Vec3? = null
    private var pendingPostVel: Vec3? = null
    private var pendingPostRRate: Vec3? = null

    // MyCollision multiline accumulator
    private var inMyCollision: Boolean = false
    private var myCollElapsedMs: Long = -1L
    private var myCollFrame: Long = -1L
    private var myCollWallTimeMs: Long = fileStartTimeMs
    private var myCollPos: Vec3? = null
    private var myCollType: String? = null

    // Deduplication between MyCollision and MPMatch Sending ball hit
    private var lastEmittedMyCollElapsedMs: Long = -1L
    private var lastEmittedMyCollFrame: Long = -1L
    private var lastEmittedMyCollPos: Vec3? = null

    // Outcome tracking
    private enum class Hitter { LOCAL, OPPONENT }
    private var lastHitter: Hitter? = null
    private var lastLocalHitId: String? = null

    private val batchShots = mutableListOf<ShotEventEntity>()
    private val batchMatches = mutableMapOf<String, MatchEntity>()
    private var batchLastOutcome: Pair<String, String>? = null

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

    private data class LinePrefix(val wallTimeMs: Long, val elapsedMs: Long, val frame: Long)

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

    companion object {
        private val LINE_TS_FORMATTER = DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss", Locale.US)

        fun parseLogTimestamp(ts: String, zoneId: ZoneId = ZoneId.systemDefault()): Long? {
            return runCatching {
                LocalDateTime.parse(ts, LINE_TS_FORMATTER).atZone(zoneId).toInstant().toEpochMilli()
            }.getOrNull()
        }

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

        private fun parseStateVectors(line: String): Triple<Vec3, Vec3, Vec3>? {
            val pos = extractParenVec(line, "pos:(") ?: return null
            val vel = extractParenVec(line, "vel:(") ?: return null
            val rRate = extractParenVec(line, "rRate:(") ?: return null
            return Triple(pos, vel, rRate)
        }

        private fun parseMpHitVectors(line: String): Triple<Vec3, Vec3, Vec3>? {
            val pos = extractParenVec(line, "p:(") ?: return null
            val vel = extractParenVec(line, "v:(") ?: return null
            val rRate = extractParenVec(line, "r:(") ?: return null
            return Triple(pos, vel, rRate)
        }

        private fun extractParenVec(text: String, marker: String): Vec3? {
            val idx = text.indexOf(marker)
            if (idx < 0) return null
            val start = idx + marker.length
            val end = text.indexOf(')', start)
            if (end <= start) return null
            return parseVec3Raw(text.substring(start, end))
        }

        private fun parseVec3(raw: String): Vec3? {
            val trimmed = raw.trim()
            if (!trimmed.startsWith("(")) return null
            val end = trimmed.indexOf(')')
            if (end <= 1) return null
            return parseVec3Raw(trimmed.substring(1, end))
        }

        private fun parseVec3Raw(csv: String): Vec3? {
            val parts = csv.split(',')
            if (parts.size != 3) return null
            val x = parts[0].trim().toFloatOrNull() ?: return null
            val y = parts[1].trim().toFloatOrNull() ?: return null
            val z = parts[2].trim().toFloatOrNull() ?: return null
            return Vec3(x, y, z)
        }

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
