package com.ettcounter.common.parser

import com.ettcounter.common.data.db.FreePracticeDayEntity
import com.ettcounter.common.data.db.MatchBatchUpdate
import com.ettcounter.common.data.db.PointWinStatsEmbedded
import com.ettcounter.common.data.db.SessionStatsEmbedded
import com.ettcounter.common.data.db.ShotCategoryWinStatsEmbedded
import com.ettcounter.common.model.DominantHand
import com.ettcounter.common.model.GameState
import com.ettcounter.common.model.ServeSpinTier
import com.ettcounter.common.model.ServeType
import com.ettcounter.common.model.TableSide
import com.ettcounter.common.model.Vec3
import com.ettcounter.common.util.TimeBucketFormatter
import com.ettcounter.common.util.TimeBuckets
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

// Batch of pre-aggregated match updates, daily free-practice deltas, and updated player/match state drained from EttLogParser.
data class ParserOutput(
    // Aggregated daily free-practice deltas (non-match shots and toss-delimited rallies) accumulated since the previous drain.
    val freePracticeDeltas: List<FreePracticeDayEntity>,
    // Match metadata and delta statistics accumulated since the previous drain.
    val matchUpdates: List<MatchBatchUpdate>,
    // Total number of classified local shots ingested in this batch.
    val newlyIngestedShotCount: Int,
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
    // Current active match opponent dominant hand, if detected.
    val currentOpponentHand: DominantHand?,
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

// Stateful line-by-line parser extracting aggregated shot, rally, match score, and opponent POV stats from an ETT log file.
class EttLogParser(
    // Name of the log file being parsed.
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
    initialOpponentHand: DominantHand? = null,
    // Wall-clock timestamp watermark; events at or before this watermark are skipped for emission.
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
    // Active match opponent's detected dominant hand.
    private var currentOpponentHand: DominantHand? = initialOpponentHand
    // Cached opponent dominant hands observed from [Trackables-Info] controller prefabs keyed by username.
    private val opponentHandsByName = mutableMapOf<String, DominantHand>().apply {
        if (initialOpponent != null && initialOpponentHand != null) {
            put(initialOpponent, initialOpponentHand)
        }
    }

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

    // Deduplication between MPMatch Received ball hit and opposite-side MyCollision in free practice
    private var lastOppHitElapsedMs: Long = -1L
    private var lastOppHitFrame: Long = -1L

    // Outcome tracking
    private enum class Hitter {
        LOCAL,
        OPPONENT
    }
    private enum class PointRole {
        SERVE,
        RECEIVE
    }
    private var lastHitter: Hitter? = null
    private var currentPointRole: PointRole? = null
    private var lastLocalShotElapsedMs: Long = -1L
    private var lastLocalShotFrame: Long = -1L
    private var lastOppShotElapsedMs: Long = -1L
    private var lastOppShotFrame: Long = -1L
    private var pendingMpTossElapsedMs: Long = -1L
    private val matchStartTimes = mutableMapOf<String, Long>()

    // Cross-batch active-point shot buffers (not cleared by drainOutput() so mid-rally syncs preserve win-rate attribution).
    private val pointLocalShots = mutableListOf<ClassifiedShot>()
    private val pointOpponentShots = mutableListOf<ClassifiedShot>()
    private var pointLocalHitCount: Int = 0
    private var pointOpponentHitCount: Int = 0
    private var isMatchPointDead: Boolean = false
    private var gameLogicHeld: Boolean = false
    private var pendingLocalPointResponse: String? = null

    // Free practice toss-delimited rally state
    private var inFreePracticeRally: Boolean = false
    private var freePracticeRallyShots: Int = 0
    // True once at least one local shot has been recorded in the open free-practice rally.
    private var freePracticeHasLocalHit: Boolean = false
    private var freePracticeRallyWallTimeMs: Long = fileStartTimeMs
    private var inMirrorPractice: Boolean = false
    private var lastFreePracticeHitter: Hitter? = null
    private var lastFreePracticeActivityElapsedMs: Long = -1L
    private var lastFreePracticeActivityWallTimeMs: Long = 0L

    // Ball machine state (solo ballMachine mode, Echo Mode, and custom-room BallLauncherMesh instances)
    private var inSoloBallMachine: Boolean = false
    // True while inside solo `echoMachine` game state.
    private var inEchoMachine: Boolean = false
    // True while an `EchoMachineBall` physics object is active in Echo Mode.
    private var echoMachineBallActive: Boolean = false
    private var activeLocalLauncher: Boolean = false
    private val activeRemoteLaunchers = mutableSetOf<String>()
    private val remoteLauncherPositions = mutableMapOf<String, Vec3>()
    private var pendingBallMachineFeedElapsedMs: Long = -1L

    // Snapshot-parsed match set scores keyed by matchId
    private data class ParsedMatchScore(
        val localSetsWon: Int,
        val opponentSetsWon: Int,
        val roundScores: String?
    )
    private val snapshotScoresByMatch = mutableMapOf<String, ParsedMatchScore>()
    private val lastSnapshotPointTotalsByMatch = mutableMapOf<String, Pair<Int, Int>>()

    // Mutable metadata + delta accumulators for a single match within the current batch.
    private class MutableMatchBatch(
        val matchId: String,
        var localDate: String,
        var localWeek: String,
        var localMonth: String,
        var opponentName: String,
        var opponentElo: String? = null,
        var opponentHand: String? = null,
        var isRanked: Boolean? = null,
        var isWinner: Boolean? = null,
        var localSetsWon: Int = 0,
        var opponentSetsWon: Int = 0,
        var roundScores: String? = null,
        var hasSnapshotRoundScores: Boolean = false,
        var startedAtMs: Long,
        var endedAtMs: Long,
        var statsDelta: SessionStatsEmbedded = SessionStatsEmbedded(),
        var pointWinsDelta: PointWinStatsEmbedded = PointWinStatsEmbedded(),
        var shotWinsDelta: ShotCategoryWinStatsEmbedded = ShotCategoryWinStatsEmbedded(),
        var opponentStatsDelta: SessionStatsEmbedded = SessionStatsEmbedded(),
        var opponentShotWinsDelta: ShotCategoryWinStatsEmbedded = ShotCategoryWinStatsEmbedded()
    )

    private data class BatchShotRecord(
        val matchId: String?,
        val wallTimeMs: Long,
        val isLocal: Boolean,
        var shot: ClassifiedShot
    )

    // In-batch shot buffers so same-frame PostServiceHit can upgrade a shot to serve before folding into deltas on drain.
    private val batchShots = mutableListOf<BatchShotRecord>()
    // Daily free-practice rally-length buckets accumulated in the current batch.
    private val batchFreePracticeRallies = mutableListOf<Pair<TimeBuckets, Int>>()
    // Match metadata and point-end deltas accumulated in the current batch keyed by matchId.
    private val batchMatches = mutableMapOf<String, MutableMatchBatch>()

    // Parses a single line from an ETT log file and updates internal parser and batch state.
    fun processLine(rawLine: String) {
        val line = rawLine.trimEnd('\r', '\n')
        if (line.isEmpty()) return

        if (inMyCollision && (line.startsWith("\t") || line.startsWith(" "))) {
            parseMyCollisionField(line.trim())
            return
        } else if (inMyCollision) {
            finalizeMyCollision()
        }

        if (activeMatchId == null && inFreePracticeRally && line.startsWith("[")) {
            parsePrefix(line)?.let { checkFreePracticeIdleTimeout(it.wallTimeMs, it.elapsedMs) }
        }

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
        checkFreePracticeIdleTimeout(wallTimeMs, elapsedMs)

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
                confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = true)
                closeFreePracticeRally(afterWatermark)
                closedFileSeen = true
            }

            line.contains("[Info][MIRROR]:") || line.contains("MirrorSpace") || line.contains("MirrorPongManager") -> {
                inMirrorPractice = true
            }

            line.contains("GAME STATE PREV") && line.contains("CURRENT ") -> {
                val currentState = line.substringAfter("CURRENT ").trim().split(" ").firstOrNull().orEmpty()
                inSoloBallMachine = currentState == "ballMachine"
                inEchoMachine = currentState == "echoMachine"
                if (!inEchoMachine) {
                    echoMachineBallActive = false
                }
                if (inSoloBallMachine || inEchoMachine) {
                    inMirrorPractice = false
                    pendingMpTossElapsedMs = -1L
                    closeFreePracticeRally(afterWatermark)
                } else if (currentState == "Home" ||
                    currentState == "Match_MP" ||
                    currentState == "Match_SP" ||
                    currentState == "LoadingMultiplayer"
                ) {
                    resetBallLauncherTracking()
                }
            }

            line.contains("Running collectListeners for EchoMachineBall") -> {
                echoMachineBallActive = true
                inMirrorPractice = false
                pendingMpTossElapsedMs = -1L
                closeFreePracticeRally(afterWatermark)
            }

            line.contains("Actually destroying the fun ball component for game object: EchoMachineBall") -> {
                echoMachineBallActive = false
            }

            line.contains("OnEnable Trackable Prefab:") -> {
                if (line.contains("SingleplayerMatchActivity") || line.contains("MultiplayerFreeHitActivity")) {
                    inMirrorPractice = false
                    inSoloBallMachine = false
                    inEchoMachine = false
                    echoMachineBallActive = false
                }
                if (line.contains("BallLauncherMesh")) {
                    inMirrorPractice = false
                    if (line.contains("BallLauncherMesh(")) {
                        val owner = line.substringAfter("BallLauncherMesh(").substringBefore(")").trim()
                        if (owner.isNotEmpty()) {
                            activeRemoteLaunchers.add(owner)
                        }
                    } else if (line.substringAfter("OnEnable Trackable Prefab:").trim() == "BallLauncherMesh") {
                        activeLocalLauncher = true
                    }
                }
                if (line.contains("Model(")) {
                    detectOpponentHandFromTrackable(line, wallTimeMs, afterWatermark)
                }
            }

            line.contains("in ReadInitBytes for trackable:BallLauncherMesh(") -> {
                val owner = line.substringAfter("BallLauncherMesh(").substringBefore(")").trim()
                val pos = extractParenVec(line, "with pos: (") ?: extractParenVec(line, "with pos:(")
                if (owner.isNotEmpty()) {
                    activeRemoteLaunchers.add(owner)
                    if (pos != null) {
                        remoteLauncherPositions[owner] = pos
                    }
                }
            }

            line.contains("UnregisterTrackablePrefab called on BallLauncherMesh") -> {
                activeLocalLauncher = false
                if (!inSoloBallMachine && activeRemoteLaunchers.isEmpty()) {
                    pendingBallMachineFeedElapsedMs = -1L
                }
            }

            line.contains("Destroying prefab with id:") && line.contains("name:BallLauncherMesh") -> {
                val owner = line.substringAfter("and owner:").trim().split(" ").firstOrNull().orEmpty()
                if (owner.isNotEmpty()) {
                    activeRemoteLaunchers.remove(owner)
                    remoteLauncherPositions.remove(owner)
                }
                if (!inSoloBallMachine && !activeLocalLauncher && activeRemoteLaunchers.isEmpty()) {
                    pendingBallMachineFeedElapsedMs = -1L
                }
            }

            line.contains("Disabling activity:") -> {
                if (activeMatchId == null && (line.contains("MultiplayerFreeHitActivity") || line.contains("SingleplayerMatchActivity"))) {
                    confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = true)
                    closeFreePracticeRally(afterWatermark)
                    resetBallLauncherTracking()
                }
            }

            line.contains("MoveUserIntoPosition(") -> {
                val sideArg = line.substringAfter("MoveUserIntoPosition(").substringBefore(")").trim()
                tableSide = when (sideArg) {
                    "TableSideA" -> TableSide.SIDE_A
                    "TableSideB" -> TableSide.SIDE_B
                    else -> TableSide.SPECTATOR
                }
                if (tableSide == TableSide.SPECTATOR && activeMatchId == null) {
                    closeFreePracticeRally(afterWatermark)
                    if (afterWatermark) currentRallyStreak = 0
                }
            }

            line.contains("Model(") -> {
                detectOpponentHandFromTrackable(line, wallTimeMs, afterWatermark)
            }

            line.contains("Snapshot reads") && line.contains("\"RoundScores\"") -> {
                parseSnapshotRoundScores(line, wallTimeMs, afterWatermark)
            }

            line.contains("[GameLogic]Changing [gameLogicHeld] from [False] to [True]") -> {
                gameLogicHeld = true
            }

            line.contains("[GameLogic]Changing [gameLogicHeld] from [True] to [False]") -> {
                gameLogicHeld = false
                if (line.contains("changeIndex:8")) {
                    // Opponent hit packet arrived and rolled back our speculative local point-end prediction.
                    pendingLocalPointResponse = null
                }
            }

            line.contains("[GameLogic]ProcessGameEvent result") -> {
                if (line.contains("CONFIRMED_")) {
                    confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = true)
                }
            }

            line.contains("[GameLogic]Changing [pointRunning] from [True] to [False]") -> {
                val pending = pendingLocalPointResponse
                if (pending != null) {
                    finalizePointFromResponse(pending, wallTimeMs, afterWatermark)
                } else {
                    isMatchPointDead = true
                    if (activeMatchId == null && inFreePracticeRally) {
                        closeFreePracticeRally(afterWatermark)
                    }
                    if (afterWatermark) currentRallyStreak = 0
                }
            }

            line.contains("[GameLogic]Changing [pointRunning] from [False] to [True]") -> {
                pendingLocalPointResponse = null
                isMatchPointDead = false
            }

            line.contains("[GameLogic]setting current state from ") -> {
                val prevState = gameState
                val fromState = line.substringAfter("setting current state from ").substringBefore(" to ").trim()
                val toState = line.substringAfter(" to ").trim().split(" ").firstOrNull()
                gameState = parseGameState(toState)
                when (gameState) {
                    GameState.PRE_POINT -> {
                        confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = false)
                        pendingLocalPointResponse = null
                        pendingMpTossElapsedMs = -1L
                        isMatchPointDead = true
                    }
                    GameState.POST_TOSS, GameState.POTENTIAL_STRICT_FAULT_HEIGHT -> {
                        confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = false)
                        pendingLocalPointResponse = null
                        isMatchPointDead = false
                        if (activeMatchId == null) {
                            if (tableSide != TableSide.SPECTATOR) {
                                startFreePracticeRally(wallTimeMs, elapsedMs, afterWatermark)
                            }
                        } else if (pointLocalShots.isNotEmpty() ||
                            pointOpponentShots.isNotEmpty() ||
                            pointLocalHitCount > 0 ||
                            pointOpponentHitCount > 0
                        ) {
                            resetActivePointState(afterWatermark)
                        }
                    }
                    GameState.POST_SERVICE_HIT,
                    GameState.POST_SERVICE_BOUNCE,
                    GameState.POST_HIT,
                    GameState.POST_BOUNCE -> {
                        if (fromState == "PrePoint") {
                            confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = false)
                            pendingLocalPointResponse = null
                            if (activeMatchId != null &&
                                (pointLocalShots.isNotEmpty() ||
                                    pointOpponentShots.isNotEmpty() ||
                                    pointLocalHitCount > 0 ||
                                    pointOpponentHitCount > 0)
                            ) {
                                resetActivePointState(afterWatermark)
                            }
                        }
                        isMatchPointDead = false
                        if (gameState == GameState.POST_HIT &&
                            (prevState == GameState.POST_BOUNCE || prevState == GameState.POST_SERVICE_BOUNCE)
                        ) {
                            pendingLocalPointResponse = null
                        }
                    }
                    GameState.NULL_STATE -> Unit
                }
                if (gameState == GameState.POST_SERVICE_HIT) {
                    val localSameFrame = (lastLocalShotFrame == frame && frame >= 0L) ||
                        (lastLocalShotElapsedMs >= 0L && abs(lastLocalShotElapsedMs - elapsedMs) <= 25L)
                    val oppSameFrame = (lastOppShotFrame == frame && frame >= 0L) ||
                        (lastOppShotElapsedMs >= 0L && abs(lastOppShotElapsedMs - elapsedMs) <= 25L)

                    if (localSameFrame && (lastHitter == Hitter.LOCAL || !oppSameFrame)) {
                        currentPointRole = PointRole.SERVE
                        upgradeLatestShotToServe(isLocal = true, afterWatermark = afterWatermark)
                        if (pointLocalShots.size > 1) {
                            val serveShot = pointLocalShots.last()
                            pointLocalShots.clear()
                            pointLocalShots.add(serveShot)
                        }
                        pointLocalHitCount = maxOf(pointLocalShots.size, 1)
                        pointOpponentShots.clear()
                        pointOpponentHitCount = 0
                        if (activeMatchId == null && !inFreePracticeRally) {
                            startFreePracticeRally(wallTimeMs, elapsedMs, afterWatermark)
                            if (afterWatermark) {
                                freePracticeRallyShots = 1
                                lastFreePracticeHitter = Hitter.LOCAL
                                lastFreePracticeActivityElapsedMs = elapsedMs
                                lastFreePracticeActivityWallTimeMs = wallTimeMs
                            }
                        }
                    } else if (oppSameFrame && lastHitter == Hitter.OPPONENT) {
                        if (pointLocalShots.isEmpty() && pointLocalHitCount == 0) {
                            currentPointRole = PointRole.RECEIVE
                        }
                        upgradeLatestShotToServe(isLocal = false, afterWatermark = afterWatermark)
                    }
                }
                if ((gameState == GameState.POST_SERVICE_HIT || gameState == GameState.POST_SERVICE_BOUNCE) &&
                    currentPointRole == null &&
                    lastHitter == Hitter.OPPONENT &&
                    pointLocalShots.isEmpty() &&
                    pointLocalHitCount == 0
                ) {
                    currentPointRole = PointRole.RECEIVE
                }
            }

            line.contains("[Physics-BallCollisions]..postCollisionState:") -> {
                val vecs = parseStateVectors(line)
                if (vecs != null) {
                    pendingPostElapsedMs = elapsedMs
                    pendingPostFrame = frame
                    pendingPostPos = vecs.first
                    pendingPostVel = vecs.second
                    pendingPostRRate = vecs.third
                    // Echo Mode omits MyCollision and MPMatch SendingHit; emit returns directly from postCollisionState.
                    if (activeMatchId == null && (inEchoMachine || echoMachineBallActive)) {
                        val emitted = emitClassifiedShot(
                            pos = vecs.first,
                            vel = vecs.second,
                            rRate = vecs.third,
                            wallTimeMs = wallTimeMs,
                            elapsedMs = elapsedMs,
                            frame = frame,
                            afterWatermark = afterWatermark
                        )
                        if (emitted) {
                            lastEmittedMyCollElapsedMs = elapsedMs
                            lastEmittedMyCollFrame = frame
                            lastEmittedMyCollPos = vecs.first
                        }
                    }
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

            line.contains("[MPMatch]Sending ball toss to opponent:") -> {
                val tossPos = extractParenVec(line, "p:(") ?: extractParenVec(line, "pos:(")
                val tossVel = extractParenVec(line, "v:(") ?: extractParenVec(line, "vel:(")
                if (handlePossibleBallMachineToss(tossPos, tossVel, elapsedMs, afterWatermark)) {
                    return
                }
                if (tossVel != null && tossVel.y > 0.5f) {
                    confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = false)
                    pendingLocalPointResponse = null
                    pendingMpTossElapsedMs = elapsedMs
                    if (activeMatchId == null) {
                        startFreePracticeRally(wallTimeMs, elapsedMs, afterWatermark)
                    } else {
                        isMatchPointDead = false
                        if (pointLocalShots.isEmpty() && pointLocalHitCount == 0 && pointOpponentHitCount == 0) {
                            currentPointRole = PointRole.SERVE
                            lastHitter = Hitter.LOCAL
                        }
                    }
                }
            }

            line.contains("[MPMatch]Received ball toss from opponent:") -> {
                val tossVel = extractParenVec(line, "vel:(") ?: extractParenVec(line, "v:(")
                if (tossVel != null && tossVel.y > 0.5f) {
                    confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = false)
                    pendingLocalPointResponse = null
                    if (activeMatchId == null) {
                        if (tableSide != TableSide.SPECTATOR) {
                            startFreePracticeRally(wallTimeMs, elapsedMs, afterWatermark)
                        }
                    } else {
                        isMatchPointDead = false
                        if (pointLocalShots.isEmpty() && pointLocalHitCount == 0 && pointOpponentHitCount == 0) {
                            currentPointRole = PointRole.RECEIVE
                            lastHitter = Hitter.OPPONENT
                        }
                    }
                }
            }

            line.contains("[MPMatch]Sending ball hit to opponent:") -> {
                handleMpSendingHit(line, wallTimeMs, elapsedMs, frame, afterWatermark)
            }

            line.contains("[MPMatch]Received ball hit from opponent:") -> {
                handleMpReceivingHit(line, wallTimeMs, elapsedMs, frame, afterWatermark)
            }

            line.contains("[GameLogic]Remote Response:") -> {
                val resp = line.substringAfter("Response:").trim().removePrefix("PongGameResponse_")
                if (resp != "Continue") {
                    pendingLocalPointResponse = null
                    finalizePointFromResponse(resp, wallTimeMs, afterWatermark)
                }
            }

            line.contains("[GameLogic]Local Response:") -> {
                val resp = line.substringAfter("Response:").trim().removePrefix("PongGameResponse_")
                if (resp == "Continue") {
                    pendingLocalPointResponse = null
                } else if (activeMatchId == null || !isMatchPointDead) {
                    // Buffer local predictions until pointRunning/Remote Response/CONFIRMED_ confirms or changeIndex:8 rolls back.
                    pendingLocalPointResponse = resp
                }
            }

            line.contains("[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]") -> {
                handleInboundServerJson(line, wallTimeMs, afterWatermark)
            }
        }
    }

    // Flushes accumulated shots, free-practice rallies, matches, and metadata into a ParserOutput and resets batch buffers.
    fun drainOutput(): ParserOutput {
        if (inMyCollision) {
            finalizeMyCollision()
        }
        val drainAfterWatermark = isAfterWatermark(lastWallTimeMs, lastElapsedMs, lastFrame)
        confirmPendingLocalPointResponse(lastWallTimeMs, drainAfterWatermark, force = false)

        val freePracticeByDate = linkedMapOf<String, FreePracticeDayEntity>()
        var localShotCount = 0

        for (record in batchShots) {
            val buckets = TimeBucketFormatter.fromEpochMillis(record.wallTimeMs, zoneId)
            if (record.matchId != null) {
                val batch = getOrCreateMatchBatch(record.matchId, record.wallTimeMs)
                batch.endedAtMs = maxOf(batch.endedAtMs, record.wallTimeMs)
                if (record.isLocal) {
                    localShotCount += 1
                    batch.statsDelta = batch.statsDelta.withShot(record.shot)
                } else {
                    batch.opponentStatsDelta = batch.opponentStatsDelta.withShot(record.shot)
                }
            } else if (record.isLocal) {
                localShotCount += 1
                val existing = freePracticeByDate[buckets.localDate]
                val updatedStats = (existing?.stats ?: SessionStatsEmbedded()).withShot(record.shot)
                freePracticeByDate[buckets.localDate] = FreePracticeDayEntity(
                    localDate = buckets.localDate,
                    localWeek = buckets.localWeek,
                    localMonth = buckets.localMonth,
                    stats = updatedStats
                )
            }
        }

        for ((buckets, rallyShotCount) in batchFreePracticeRallies) {
            val existing = freePracticeByDate[buckets.localDate]
            val updatedStats = (existing?.stats ?: SessionStatsEmbedded()).withRallyLength(rallyShotCount)
            freePracticeByDate[buckets.localDate] = FreePracticeDayEntity(
                localDate = buckets.localDate,
                localWeek = buckets.localWeek,
                localMonth = buckets.localMonth,
                stats = updatedStats
            )
        }

        val matchUpdates = batchMatches.values.map { mb ->
            MatchBatchUpdate(
                matchId = mb.matchId,
                localDate = mb.localDate,
                localWeek = mb.localWeek,
                localMonth = mb.localMonth,
                opponentName = mb.opponentName,
                opponentElo = mb.opponentElo,
                opponentHand = mb.opponentHand,
                isRanked = mb.isRanked,
                isWinner = mb.isWinner,
                localSetsWon = mb.localSetsWon,
                opponentSetsWon = mb.opponentSetsWon,
                roundScores = mb.roundScores,
                hasSnapshotRoundScores = mb.hasSnapshotRoundScores,
                startedAtMs = mb.startedAtMs,
                endedAtMs = mb.endedAtMs,
                statsDelta = mb.statsDelta,
                pointWinsDelta = mb.pointWinsDelta,
                shotWinsDelta = mb.shotWinsDelta,
                opponentStatsDelta = mb.opponentStatsDelta,
                opponentShotWinsDelta = mb.opponentShotWinsDelta
            )
        }

        val output = ParserOutput(
            freePracticeDeltas = freePracticeByDate.values.toList(),
            matchUpdates = matchUpdates,
            newlyIngestedShotCount = localShotCount,
            appVersion = appVersion,
            localPlayerName = localPlayerName,
            localPlayerId = localPlayerId,
            detectedHand = detectedHand,
            tableSide = tableSide,
            activeMatchId = activeMatchId,
            currentOpponent = currentOpponent,
            currentOpponentElo = currentOpponentElo,
            currentOpponentHand = currentOpponentHand,
            currentRallyStreak = currentRallyStreak,
            bestRallyStreak = bestRallyStreak,
            lastWallTimeMs = lastWallTimeMs,
            lastElapsedMs = lastElapsedMs,
            lastFrame = lastFrame,
            closedFileSeen = closedFileSeen
        )

        batchShots.clear()
        batchFreePracticeRallies.clear()
        batchMatches.clear()
        return output
    }

    // Upgrades the most recently emitted shot (local or opponent) to serve on same-frame PostServiceHit transitions.
    private fun upgradeLatestShotToServe(isLocal: Boolean, afterWatermark: Boolean) {
        val pointList = if (isLocal) pointLocalShots else pointOpponentShots
        if (pointList.isNotEmpty()) {
            val last = pointList.last()
            if (!last.isServe) {
                pointList[pointList.lastIndex] = last.asServe()
            }
        }
        if (afterWatermark) {
            val idx = batchShots.indexOfLast { it.isLocal == isLocal }
            if (idx >= 0 && !batchShots[idx].shot.isServe) {
                batchShots[idx].shot = batchShots[idx].shot.asServe()
                if (isLocal) {
                    currentRallyStreak = 1
                    if (currentRallyStreak > bestRallyStreak) bestRallyStreak = currentRallyStreak
                }
            }
        }
    }

    private fun ClassifiedShot.asServe(): ClassifiedShot = copy(
        isServe = true,
        serveType = ServeType.classify(topRevPerSec, sideRevPerSec),
        serveSpinTier = ServeSpinTier.classify(topRevPerSec, sideRevPerSec)
    )

    // Starts a new free-practice rally after closing any previously open rally.
    private fun startFreePracticeRally(wallTimeMs: Long, elapsedMs: Long, afterWatermark: Boolean) {
        if (activeMatchId != null) return
        closeFreePracticeRally(afterWatermark)
        inFreePracticeRally = true
        freePracticeRallyShots = 0
        freePracticeHasLocalHit = false
        freePracticeRallyWallTimeMs = wallTimeMs
        lastFreePracticeHitter = null
        lastFreePracticeActivityElapsedMs = elapsedMs
        lastFreePracticeActivityWallTimeMs = wallTimeMs
        if (afterWatermark) {
            currentRallyStreak = 0
        }
    }

    private fun checkFreePracticeIdleTimeout(wallTimeMs: Long, elapsedMs: Long) {
        if (activeMatchId != null || !inFreePracticeRally) return
        val elapsedIdle = lastFreePracticeActivityElapsedMs >= 0L &&
            elapsedMs >= 0L &&
            (elapsedMs - lastFreePracticeActivityElapsedMs) > FREE_PRACTICE_IDLE_TIMEOUT_MS
        val wallIdle = lastFreePracticeActivityWallTimeMs > 0L &&
            wallTimeMs > 0L &&
            (wallTimeMs - lastFreePracticeActivityWallTimeMs) > FREE_PRACTICE_IDLE_TIMEOUT_MS
        if (elapsedIdle || wallIdle) {
            val afterWatermark = isAfterWatermark(wallTimeMs, elapsedMs, lastFrame)
            closeFreePracticeRally(afterWatermark)
        }
    }

    // Commits the open free-practice rally if post-watermark and local-participated, then resets rally state.
    private fun closeFreePracticeRally(afterWatermark: Boolean) {
        if (inFreePracticeRally && freePracticeRallyShots >= 1 && freePracticeHasLocalHit && afterWatermark) {
            val buckets = TimeBucketFormatter.fromEpochMillis(freePracticeRallyWallTimeMs, zoneId)
            batchFreePracticeRallies.add(buckets to freePracticeRallyShots)
        }
        inFreePracticeRally = false
        freePracticeRallyShots = 0
        freePracticeHasLocalHit = false
        lastFreePracticeHitter = null
        lastFreePracticeActivityElapsedMs = -1L
        lastFreePracticeActivityWallTimeMs = 0L
    }

    private fun confirmPendingLocalPointResponse(wallTimeMs: Long, afterWatermark: Boolean, force: Boolean) {
        val resp = pendingLocalPointResponse ?: return
        if (!force && gameLogicHeld) return
        if (activeMatchId != null && isMatchPointDead) {
            pendingLocalPointResponse = null
            return
        }
        finalizePointFromResponse(resp, wallTimeMs, afterWatermark)
    }

    private fun finalizePointFromResponse(resp: String, wallTimeMs: Long, afterWatermark: Boolean) {
        pendingLocalPointResponse = null
        if (activeMatchId == null) {
            if (resp == "Reset") {
                inFreePracticeRally = false
                freePracticeRallyShots = 0
                freePracticeHasLocalHit = false
                lastFreePracticeHitter = null
                lastFreePracticeActivityElapsedMs = -1L
                lastFreePracticeActivityWallTimeMs = 0L
            } else {
                closeFreePracticeRally(afterWatermark)
            }
        } else {
            val matchId = activeMatchId
            if (!isMatchPointDead && !isNonScoringResponse(resp) && matchId != null) {
                val localWon = resolveLocalPointOutcome(resp, lastHitter, currentPointRole)
                if (localWon != null) {
                    recordMatchPointOutcome(
                        matchId = matchId,
                        wallTimeMs = wallTimeMs,
                        role = currentPointRole,
                        localWon = localWon,
                        afterWatermark = afterWatermark
                    )
                }
            }
            isMatchPointDead = true
        }
        resetActivePointState(afterWatermark)
    }

    // Detects opponent dominant hand from non-paddle controller trackable prefabs (LeftModel -> RIGHT, RightModel -> LEFT).
    private fun detectOpponentHandFromTrackable(line: String, wallTimeMs: Long, afterWatermark: Boolean) {
        val (markerIdx, detectedOppHand) = when {
            line.contains("LeftModel(") -> line.indexOf("LeftModel(") to DominantHand.RIGHT
            line.contains("RightModel(") -> line.indexOf("RightModel(") to DominantHand.LEFT
            else -> return
        }
        if (markerIdx < 0) return
        val openParen = line.indexOf('(', markerIdx)
        val closeParen = line.indexOf(')', openParen + 1)
        if (openParen < 0 || closeParen <= openParen + 1) return
        val owner = line.substring(openParen + 1, closeParen).trim()
        if (owner.isEmpty() || owner == "Clone" || owner == localPlayerName) return

        opponentHandsByName[owner] = detectedOppHand
        if (owner == currentOpponent) {
            currentOpponentHand = detectedOppHand
            val matchId = activeMatchId
            if (afterWatermark && matchId != null) {
                val batch = getOrCreateMatchBatch(matchId, wallTimeMs)
                batch.opponentHand = detectedOppHand.name
            }
        }
    }

    // Parses authoritative set-by-set scores from `[MPMatch]` `Snapshot reads:` / `FullSnapshot reads` payloads.
    private fun parseSnapshotRoundScores(line: String, wallTimeMs: Long, afterWatermark: Boolean) {
        val jsonStart = line.indexOf('{')
        if (jsonStart < 0) return
        runCatching {
            val obj = JSONObject(line.substring(jsonStart))
            val matchId = obj.optString("MatchId").trim()
            if (matchId.isEmpty()) return
            val roundScoresArr = obj.optJSONArray("RoundScores") ?: return
            if (roundScoresArr.length() == 0) return

            val playerIds = obj.optJSONArray("PlayerIds")
            val playerNames = obj.optJSONArray("PlayerNames")
            val localIdx = resolveLocalSnapshotIndex(playerIds, playerNames) ?: return
            val oppIdx = if (localIdx == 0) 1 else 0

            val formattedRounds = mutableListOf<String>()
            var localSets = 0
            var oppSets = 0
            var totalLocalPts = 0
            var totalOppPts = 0
            for (i in 0 until roundScoresArr.length()) {
                val round = roundScoresArr.optJSONArray(i) ?: continue
                if (round.length() < 2) continue
                val localPts = round.optInt(localIdx, 0)
                val oppPts = round.optInt(oppIdx, 0)
                totalLocalPts += localPts
                totalOppPts += oppPts
                if (localPts == 0 && oppPts == 0) continue
                formattedRounds.add("$localPts-$oppPts")
                if (maxOf(localPts, oppPts) >= 11 && abs(localPts - oppPts) >= 2) {
                    if (localPts > oppPts) localSets += 1 else oppSets += 1
                }
            }

            val prevTotals = lastSnapshotPointTotalsByMatch[matchId] ?: (0 to 0)
            val deltaLocal = totalLocalPts - prevTotals.first
            val deltaOpp = totalOppPts - prevTotals.second
            if (matchId == activeMatchId &&
                currentPointRole != null &&
                (pointLocalShots.isNotEmpty() || pointLocalHitCount > 0 || pointOpponentHitCount > 0) &&
                deltaLocal >= 0 &&
                deltaOpp >= 0 &&
                (deltaLocal + deltaOpp) == 1
            ) {
                recordMatchPointOutcome(
                    matchId = matchId,
                    wallTimeMs = wallTimeMs,
                    role = currentPointRole,
                    localWon = (deltaLocal == 1),
                    afterWatermark = afterWatermark
                )
                resetActivePointState(afterWatermark)
            }
            if (totalLocalPts + totalOppPts >= prevTotals.first + prevTotals.second) {
                lastSnapshotPointTotalsByMatch[matchId] = totalLocalPts to totalOppPts
            }

            if (formattedRounds.isEmpty()) return

            val scoreText = formattedRounds.joinToString(", ")
            val parsed = ParsedMatchScore(
                localSetsWon = localSets,
                opponentSetsWon = oppSets,
                roundScores = scoreText
            )
            snapshotScoresByMatch[matchId] = parsed

            if (afterWatermark) {
                val batch = getOrCreateMatchBatch(matchId, wallTimeMs)
                batch.localSetsWon = parsed.localSetsWon
                batch.opponentSetsWon = parsed.opponentSetsWon
                batch.roundScores = parsed.roundScores
                batch.hasSnapshotRoundScores = true
                batch.endedAtMs = maxOf(batch.endedAtMs, wallTimeMs)
            }
        }
    }

    // Resolves the local player's index (0 or 1) in Snapshot PlayerIds/PlayerNames, or null if excluded from the match.
    private fun resolveLocalSnapshotIndex(playerIds: JSONArray?, playerNames: JSONArray?): Int? {
        if (playerIds != null && localPlayerId != null) {
            for (i in 0 until playerIds.length()) {
                if (playerIds.optString(i) == localPlayerId) return i
            }
        }
        if (playerNames != null && localPlayerName != null) {
            for (i in 0 until playerNames.length()) {
                if (playerNames.optString(i) == localPlayerName) return i
            }
        }
        val hasKnownLocal = localPlayerId != null || localPlayerName != null
        val hasSnapshotPlayers = (playerIds != null && playerIds.length() > 0) ||
            (playerNames != null && playerNames.length() > 0)
        if (hasKnownLocal && hasSnapshotPlayers) {
            return null
        }
        return 0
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

    // Completes a MyCollision block and emits a local shot or counts an opposite-side free-practice return.
    private fun finalizeMyCollision() {
        inMyCollision = false
        val collType = myCollType ?: return
        val isLocalHit = (collType == "HitA" && tableSide == TableSide.SIDE_A) ||
            (collType == "HitB" && tableSide == TableSide.SIDE_B)
        val isOppositeHit = (collType == "HitB" && tableSide == TableSide.SIDE_A) ||
            (collType == "HitA" && tableSide == TableSide.SIDE_B)

        val pos = myCollPos ?: return
        val hasMatchingPost = (pendingPostFrame == myCollFrame && pendingPostFrame >= 0L) ||
            (pendingPostElapsedMs >= 0L && abs(pendingPostElapsedMs - myCollElapsedMs) <= 25L)
        if (!hasMatchingPost) return

        val vel = pendingPostVel ?: return
        val rRate = pendingPostRRate ?: return
        val afterWatermark = isAfterWatermark(myCollWallTimeMs, myCollElapsedMs, myCollFrame)

        if (isLocalHit) {
            if (activeMatchId != null && isMatchPointDead) return
            val alreadyEmittedInEcho = (inEchoMachine || echoMachineBallActive) &&
                lastEmittedMyCollFrame == myCollFrame &&
                myCollFrame >= 0L &&
                abs(lastEmittedMyCollElapsedMs - myCollElapsedMs) <= 25L
            if (alreadyEmittedInEcho) return
            pendingLocalPointResponse = null
            val emitted = emitClassifiedShot(pos, vel, rRate, myCollWallTimeMs, myCollElapsedMs, myCollFrame, afterWatermark)
            val tracked = emitted || recordUnclassifiedLocalMatchContact(pos, vel, myCollElapsedMs, myCollFrame)
            if (tracked) {
                lastEmittedMyCollElapsedMs = myCollElapsedMs
                lastEmittedMyCollFrame = myCollFrame
                lastEmittedMyCollPos = pos
            }
        } else if (isOppositeHit && activeMatchId == null && inFreePracticeRally) {
            val sameAsMpOpp = (lastOppHitFrame == myCollFrame && myCollFrame >= 0L && abs(lastOppHitElapsedMs - myCollElapsedMs) <= 25L)
            if (!sameAsMpOpp && pos.y >= 0.20f && vel.magnitude() >= 0.5f && afterWatermark) {
                freePracticeRallyShots += 1
                lastFreePracticeHitter = Hitter.OPPONENT
                lastFreePracticeActivityElapsedMs = myCollElapsedMs
                lastFreePracticeActivityWallTimeMs = myCollWallTimeMs
            }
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

        if (lastEmittedMyCollFrame == frame && frame >= 0L && abs(lastEmittedMyCollElapsedMs - elapsedMs) <= 25L) {
            return
        }
        val prevPos = lastEmittedMyCollPos
        if (prevPos != null && abs(lastEmittedMyCollElapsedMs - elapsedMs) <= 25L &&
            abs(prevPos.x - pos.x) < 0.05f && abs(prevPos.z - pos.z) < 0.05f
        ) {
            return
        }

        if (activeMatchId != null && isMatchPointDead) return
        if (pos.y >= 0.20f && vel.magnitude() >= 0.5f) {
            pendingLocalPointResponse = null
        }
        if (!emitClassifiedShot(pos, vel, rRate, wallTimeMs, elapsedMs, frame, afterWatermark)) {
            recordUnclassifiedLocalMatchContact(pos, vel, elapsedMs, frame)
        }
    }

    // Handles an incoming opponent ball hit line, classifying opponent shots and updating rally counts.
    private fun handleMpReceivingHit(
        line: String,
        wallTimeMs: Long,
        elapsedMs: Long,
        frame: Long,
        afterWatermark: Boolean
    ) {
        if (activeMatchId != null && isMatchPointDead) return
        val vecs = parseMpReceiveVectors(line)
        val pos = vecs?.first
        val vel = vecs?.second
        val rRate = vecs?.third
        // Ignore ball reset/spawn packets (e.g., pos:(0,-10,0)) and vertical dispenser drops (vel:(0,1.24,0)).
        val horizSpeed = vel?.let { hypot(it.x.toDouble(), it.z.toDouble()).toFloat() } ?: 0f
        if (pos == null || vel == null || rRate == null || pos.y < 0.20f || vel.magnitude() < 0.2f || horizSpeed < 0.10f) {
            return
        }

        pendingLocalPointResponse = null
        lastOppHitElapsedMs = elapsedMs
        lastOppHitFrame = frame

        val isFirstOppShotOfPoint = pointLocalShots.isEmpty() && pointLocalHitCount == 0 && pointOpponentHitCount == 0 && currentPointRole != PointRole.SERVE
        if (currentPointRole == null &&
            pointLocalShots.isEmpty() &&
            pointLocalHitCount == 0 &&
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
        lastOppShotElapsedMs = elapsedMs
        lastOppShotFrame = frame

        val matchId = activeMatchId
        if (matchId == null) {
            if (tableSide == TableSide.SPECTATOR) {
                return
            }
            if (isRemoteBallMachineFeed(pos, vel)) {
                pendingBallMachineFeedElapsedMs = elapsedMs
                return
            }
            if (inFreePracticeRally && !freePracticeHasLocalHit && lastFreePracticeHitter == Hitter.OPPONENT) {
                // Two remote players are rallying without local participation; discard and reset streak.
                closeFreePracticeRally(afterWatermark)
                if (afterWatermark) currentRallyStreak = 0
                return
            }
            if (inFreePracticeRally && afterWatermark) {
                currentRallyStreak += 1
                if (freePracticeHasLocalHit && currentRallyStreak > bestRallyStreak) {
                    bestRallyStreak = currentRallyStreak
                }
                if (vel.magnitude() >= 0.5f) {
                    freePracticeRallyShots += 1
                    lastFreePracticeHitter = Hitter.OPPONENT
                    lastFreePracticeActivityElapsedMs = elapsedMs
                    lastFreePracticeActivityWallTimeMs = wallTimeMs
                }
            }
            return
        }

        if (afterWatermark) {
            currentRallyStreak += 1
            if (currentRallyStreak > bestRallyStreak) bestRallyStreak = currentRallyStreak
        }

        val oppSide = when (tableSide) {
            TableSide.SIDE_A -> TableSide.SIDE_B
            TableSide.SIDE_B -> TableSide.SIDE_A
            TableSide.SPECTATOR -> TableSide.SPECTATOR
        }
        val oppHand = currentOpponentHand ?: DominantHand.RIGHT
        val oppGameState = if (isFirstOppShotOfPoint) gameState else GameState.POST_BOUNCE
        val oppClassified = StrokeClassifier.classify(
            pos = pos,
            vel = vel,
            rRateDegPerSec = rRate,
            tableSide = oppSide,
            dominantHand = oppHand,
            gameState = oppGameState,
            deadzoneMeters = StrokeClassifier.DEFAULT_DEADZONE_METERS
        ) ?: return

        pointOpponentShots.add(oppClassified)
        if (afterWatermark) {
            batchShots.add(
                BatchShotRecord(
                    matchId = matchId,
                    wallTimeMs = wallTimeMs,
                    isLocal = false,
                    shot = oppClassified
                )
            )
        }
    }

    // Classifies raw physics vectors and buffers a local shot if valid and past watermark.
    private fun emitClassifiedShot(
        pos: Vec3,
        vel: Vec3,
        rRate: Vec3,
        wallTimeMs: Long,
        elapsedMs: Long,
        frame: Long,
        afterWatermark: Boolean
    ): Boolean {
        val effectiveHand = detectedHand ?: DominantHand.RIGHT
        val isRecentMachineFeed = pendingBallMachineFeedElapsedMs >= 0L &&
            (elapsedMs - pendingBallMachineFeedElapsedMs) in 100L..2500L
        val isBallMachineShot = activeMatchId == null && (
            inSoloBallMachine ||
                inEchoMachine ||
                echoMachineBallActive ||
                ((activeLocalLauncher || activeRemoteLaunchers.isNotEmpty()) && isRecentMachineFeed) ||
                (isRecentMachineFeed && !inFreePracticeRally)
            )
        val isWarmupServe = !isBallMachineShot &&
            (gameState == GameState.NULL_STATE || gameState == GameState.PRE_POINT) &&
            pendingMpTossElapsedMs >= 0L &&
            (elapsedMs - pendingMpTossElapsedMs) in 100L..2500L

        val classified = StrokeClassifier.classify(
            pos = pos,
            vel = vel,
            rRateDegPerSec = rRate,
            tableSide = tableSide,
            dominantHand = effectiveHand,
            gameState = gameState,
            deadzoneMeters = StrokeClassifier.DEFAULT_DEADZONE_METERS,
            isServeOverride = isWarmupServe,
            isBallMachineOverride = isBallMachineShot
        ) ?: return false

        pendingMpTossElapsedMs = -1L
        pendingBallMachineFeedElapsedMs = -1L

        if (classified.isBallMachine) {
            if (inFreePracticeRally) {
                closeFreePracticeRally(afterWatermark)
            }
            if (afterWatermark) {
                currentRallyStreak = 0
                batchShots.add(
                    BatchShotRecord(
                        matchId = null,
                        wallTimeMs = wallTimeMs,
                        isLocal = true,
                        shot = classified
                    )
                )
            }
            return true
        }

        if (classified.isServe) {
            pointLocalShots.clear()
            pointOpponentShots.clear()
            pointLocalHitCount = 1
            pointOpponentHitCount = 0
            currentPointRole = PointRole.SERVE
            if (activeMatchId == null && (!inFreePracticeRally || freePracticeRallyShots > 0)) {
                startFreePracticeRally(wallTimeMs, elapsedMs, afterWatermark)
            }
        } else {
            pointLocalHitCount += 1
        }
        pointLocalShots.add(classified)
        lastHitter = Hitter.LOCAL
        lastLocalShotElapsedMs = elapsedMs
        lastLocalShotFrame = frame

        if (!afterWatermark) return true

        if (activeMatchId == null && inFreePracticeRally) {
            if (inMirrorPractice &&
                !classified.isServe &&
                lastFreePracticeHitter == Hitter.LOCAL &&
                freePracticeRallyShots >= 1 &&
                lastFreePracticeActivityElapsedMs >= 0L &&
                (elapsedMs - lastFreePracticeActivityElapsedMs) in MIRROR_MIN_RETURN_MS..FREE_PRACTICE_IDLE_TIMEOUT_MS
            ) {
                // Mirror return hits are not logged by ETT; count the return that preceded this local stroke.
                freePracticeRallyShots += 1
            }
            freePracticeRallyShots += 1
            freePracticeHasLocalHit = true
            lastFreePracticeHitter = Hitter.LOCAL
            lastFreePracticeActivityElapsedMs = elapsedMs
            lastFreePracticeActivityWallTimeMs = wallTimeMs
        }

        if (classified.isServe) {
            currentRallyStreak = 1
        } else {
            currentRallyStreak += 1
        }
        if (currentRallyStreak > bestRallyStreak) bestRallyStreak = currentRallyStreak

        batchShots.add(
            BatchShotRecord(
                matchId = activeMatchId,
                wallTimeMs = wallTimeMs,
                isLocal = true,
                shot = classified
            )
        )
        return true
    }

    // Tracks match ball contacts rejected by StrokeClassifier (e.g., downward/backward serve mis-hits) for point-role and fault attribution.
    private fun recordUnclassifiedLocalMatchContact(
        pos: Vec3,
        vel: Vec3,
        elapsedMs: Long,
        frame: Long
    ): Boolean {
        if (activeMatchId == null || pos.y < 0.20f || vel.magnitude() < 0.2f) {
            return false
        }
        pendingLocalPointResponse = null
        val isServeContact = pointLocalHitCount == 0 &&
            pointOpponentHitCount == 0 &&
            (currentPointRole == PointRole.SERVE ||
                gameState == GameState.POST_TOSS ||
                gameState == GameState.POTENTIAL_STRICT_FAULT_HEIGHT ||
                gameState == GameState.POST_SERVICE_HIT ||
                (pendingMpTossElapsedMs >= 0L && (elapsedMs - pendingMpTossElapsedMs) in 0L..2500L))
        if (isServeContact) {
            currentPointRole = PointRole.SERVE
        }
        pendingMpTossElapsedMs = -1L
        pointLocalHitCount += 1
        lastHitter = Hitter.LOCAL
        lastLocalShotElapsedMs = elapsedMs
        lastLocalShotFrame = frame
        return true
    }

    // Parses inbound server JSON messages for user authentication and match lifecycle updates.
    private fun handleInboundServerJson(line: String, wallTimeMs: Long, afterWatermark: Boolean) {
        val idx = line.indexOf('{')
        if (idx < 0) return
        val jsonStr = line.substring(idx)
        runCatching {
            val obj = JSONObject(jsonStr)
            val dataArr = obj.optJSONArray("data")
            val firstDataObj = dataArr?.optJSONObject(0)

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

            val key = obj.optString("key")
            val msgType = obj.optString("msgType")
            val isCompletedMatchResponse = msgType == "Response" &&
                firstDataObj != null &&
                firstDataObj.optString("State") == "Completed" &&
                firstDataObj.has("Rounds")

            if (key != "MatchCreated" && key != "MatchFinished" && !isCompletedMatchResponse) return
            val matchObj = firstDataObj ?: obj.optJSONObject("data") ?: return
            val matchId = matchObj.optString("Id").ifEmpty { return }
            val ranked = matchObj.optString("Ranked").equals("True", ignoreCase = true)
            val winnerSide = matchObj.optString("Winner", "-1").toIntOrNull() ?: -1
            val players = matchObj.optJSONArray("Players") ?: JSONArray()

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
            // Ignore third-party matches in custom rooms when the local player is known and absent.
            val knowsLocalPlayer = localPlayerId != null || localPlayerName != null
            val hasMatchParticipants = players.length() > 0 ||
                matchObj.optString("HomeUserId").isNotEmpty() ||
                matchObj.optString("AwayUserId").isNotEmpty()
            if (knowsLocalPlayer && hasMatchParticipants && localTeam < 0) {
                return
            }
            val isLocalHome = when {
                localPlayerId != null && matchObj.optString("HomeUserId") == localPlayerId -> true
                localPlayerId != null && matchObj.optString("AwayUserId") == localPlayerId -> false
                else -> localTeam != 1
            }

            val detectedOppHand = opponentHandsByName[oppName]

            if (key == "MatchCreated") {
                confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = true)
                closeFreePracticeRally(afterWatermark)
                inMirrorPractice = false
                inSoloBallMachine = false
                inEchoMachine = false
                echoMachineBallActive = false
                resetBallLauncherTracking()
                val startedAt = matchStartTimes.getOrPut(matchId) { wallTimeMs }
                val existing = batchMatches[matchId]
                val effectiveStartedAt = existing?.startedAtMs ?: startedAt
                val matchBuckets = TimeBucketFormatter.fromEpochMillis(effectiveStartedAt, zoneId)
                activeMatchId = matchId
                currentOpponent = oppName
                currentOpponentElo = oppElo
                currentOpponentHand = detectedOppHand
                gameState = GameState.PRE_POINT
                isMatchPointDead = true
                gameLogicHeld = false
                pendingLocalPointResponse = null
                pendingMpTossElapsedMs = -1L
                lastSnapshotPointTotalsByMatch[matchId] = 0 to 0
                resetActivePointState(afterWatermark)
                if (afterWatermark) {
                    val batch = getOrCreateMatchBatch(matchId, effectiveStartedAt)
                    batch.localDate = matchBuckets.localDate
                    batch.localWeek = matchBuckets.localWeek
                    batch.localMonth = matchBuckets.localMonth
                    batch.opponentName = oppName
                    batch.opponentElo = oppElo ?: batch.opponentElo
                    batch.opponentHand = detectedOppHand?.name ?: batch.opponentHand
                    batch.isRanked = ranked
                    batch.startedAtMs = effectiveStartedAt
                    batch.endedAtMs = maxOf(batch.endedAtMs, wallTimeMs)
                }
            } else {
                val isWinner = if (winnerSide >= 0 && localTeam >= 0) winnerSide == localTeam else null
                val startedAt = if (key == "MatchFinished") {
                    matchStartTimes.remove(matchId) ?: batchMatches[matchId]?.startedAtMs ?: wallTimeMs
                } else {
                    batchMatches[matchId]?.startedAtMs ?: wallTimeMs
                }
                val matchBuckets = TimeBucketFormatter.fromEpochMillis(startedAt, zoneId)

                val fallbackScore = if (snapshotScoresByMatch[matchId] == null) {
                    parseServerRoundsFallback(matchObj.optJSONArray("Rounds"), isLocalHome)
                } else {
                    null
                }
                val effectiveScore = snapshotScoresByMatch[matchId] ?: fallbackScore

                if (afterWatermark) {
                    val existingInBatch = batchMatches[matchId]
                    val batch = getOrCreateMatchBatch(matchId, startedAt)
                    if (existingInBatch == null) {
                        batch.localDate = matchBuckets.localDate
                        batch.localWeek = matchBuckets.localWeek
                        batch.localMonth = matchBuckets.localMonth
                    }
                    if (!(oppName == "Opponent" && batch.opponentName != "Opponent" && batch.opponentName.isNotBlank())) {
                        batch.opponentName = oppName
                    }
                    batch.opponentElo = oppElo ?: batch.opponentElo
                    batch.opponentHand = detectedOppHand?.name ?: batch.opponentHand
                    batch.isRanked = ranked
                    batch.isWinner = isWinner ?: batch.isWinner
                    if (effectiveScore != null) {
                        batch.localSetsWon = effectiveScore.localSetsWon
                        batch.opponentSetsWon = effectiveScore.opponentSetsWon
                        batch.roundScores = effectiveScore.roundScores
                        if (snapshotScoresByMatch[matchId] != null) {
                            batch.hasSnapshotRoundScores = true
                        }
                    }
                    batch.endedAtMs = maxOf(batch.endedAtMs, wallTimeMs)
                }

                if (key == "MatchFinished" && activeMatchId == matchId) {
                    confirmPendingLocalPointResponse(wallTimeMs, afterWatermark, force = true)
                    activeMatchId = null
                    currentOpponent = null
                    currentOpponentElo = null
                    currentOpponentHand = null
                    gameState = GameState.NULL_STATE
                    isMatchPointDead = false
                    gameLogicHeld = false
                    pendingLocalPointResponse = null
                    pendingMpTossElapsedMs = -1L
                    lastSnapshotPointTotalsByMatch.remove(matchId)
                    resetActivePointState(afterWatermark)
                }
            }
        }
    }

    private fun parseServerRoundsFallback(roundsArr: JSONArray?, isLocalHome: Boolean): ParsedMatchScore? {
        if (roundsArr == null || roundsArr.length() == 0) return null
        val formatted = mutableListOf<String>()
        var localSets = 0
        var oppSets = 0
        for (i in 0 until roundsArr.length()) {
            val r = roundsArr.optJSONObject(i) ?: continue
            val home = r.optString("HomeScore").toIntOrNull() ?: continue
            val away = r.optString("AwayScore").toIntOrNull() ?: continue
            val localPts = if (isLocalHome) home else away
            val oppPts = if (isLocalHome) away else home
            if (localPts == 0 && oppPts == 0) continue
            formatted.add("$localPts-$oppPts")
            if (maxOf(localPts, oppPts) >= 11 && abs(localPts - oppPts) >= 2) {
                if (localPts > oppPts) localSets += 1 else oppSets += 1
            }
        }
        if (formatted.isEmpty()) return null
        return ParsedMatchScore(localSets, oppSets, formatted.joinToString(", "))
    }

    private fun getOrCreateMatchBatch(matchId: String, timestampMs: Long): MutableMatchBatch {
        return batchMatches.getOrPut(matchId) {
            val startedAt = matchStartTimes[matchId] ?: timestampMs
            val buckets = TimeBucketFormatter.fromEpochMillis(startedAt, zoneId)
            val snap = snapshotScoresByMatch[matchId]
            MutableMatchBatch(
                matchId = matchId,
                localDate = buckets.localDate,
                localWeek = buckets.localWeek,
                localMonth = buckets.localMonth,
                opponentName = currentOpponent ?: "Opponent",
                opponentElo = currentOpponentElo,
                opponentHand = currentOpponentHand?.name,
                isRanked = null,
                isWinner = null,
                localSetsWon = snap?.localSetsWon ?: 0,
                opponentSetsWon = snap?.opponentSetsWon ?: 0,
                roundScores = snap?.roundScores,
                hasSnapshotRoundScores = snap != null,
                startedAtMs = startedAt,
                endedAtMs = timestampMs
            )
        }
    }

    private fun recordMatchPointOutcome(
        matchId: String,
        wallTimeMs: Long,
        role: PointRole?,
        localWon: Boolean,
        afterWatermark: Boolean
    ) {
        if (!afterWatermark) return
        val batch = getOrCreateMatchBatch(matchId, wallTimeMs)
        batch.endedAtMs = maxOf(batch.endedAtMs, wallTimeMs)
        for (localShot in pointLocalShots) {
            batch.shotWinsDelta = batch.shotWinsDelta.withDecidedShot(localShot, won = localWon)
        }
        for (oppShot in pointOpponentShots) {
            batch.opponentShotWinsDelta = batch.opponentShotWinsDelta.withDecidedShot(oppShot, won = !localWon)
        }
        if (role != null) {
            val isLocalServe = role == PointRole.SERVE
            val localHits = maxOf(pointLocalShots.size, pointLocalHitCount)
            val totalShotCount = localHits + pointOpponentHitCount
            val receiverHitCount = if (isLocalServe) pointOpponentHitCount else localHits
            batch.statsDelta = batch.statsDelta.withRallyLength(totalShotCount)
            batch.opponentStatsDelta = batch.opponentStatsDelta.withRallyLength(totalShotCount)
            batch.pointWinsDelta = batch.pointWinsDelta.withDecidedPoint(
                isLocalServe = isLocalServe,
                localWon = localWon,
                totalShotCount = totalShotCount,
                receiverHitCount = receiverHitCount
            )
        }
    }

    private fun resetActivePointState(afterWatermark: Boolean) {
        currentPointRole = null
        pointLocalShots.clear()
        pointOpponentShots.clear()
        pointLocalHitCount = 0
        pointOpponentHitCount = 0
        lastHitter = null
        lastLocalShotElapsedMs = -1L
        lastLocalShotFrame = -1L
        lastOppShotElapsedMs = -1L
        lastOppShotFrame = -1L
        if (afterWatermark) {
            currentRallyStreak = 0
        }
    }

    private fun isNonScoringResponse(resp: String): Boolean {
        return resp.equals("Reset", ignoreCase = true) ||
            resp.equals("ServiceFault_TossLow", ignoreCase = true) ||
            resp.startsWith("Let", ignoreCase = true) ||
            resp.startsWith("ServiceLet", ignoreCase = true)
    }

    private fun resolveLocalPointOutcome(resp: String, hitter: Hitter?, role: PointRole?): Boolean? {
        if (resp.startsWith("ServiceFault", ignoreCase = true)) {
            return when {
                role == PointRole.SERVE -> false
                role == PointRole.RECEIVE -> true
                hitter != null -> hitter == Hitter.OPPONENT
                else -> null
            }
        }
        if (hitter == null) return null
        return when {
            resp.startsWith("SenderWin", ignoreCase = true) -> hitter == Hitter.LOCAL
            resp.startsWith("SenderLoss", ignoreCase = true) -> hitter == Hitter.OPPONENT
            resp.startsWith("ReceiverWin", ignoreCase = true) -> hitter == Hitter.OPPONENT
            resp.startsWith("ReceiverLoss", ignoreCase = true) -> hitter == Hitter.LOCAL
            else -> null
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

    // Clears active BallLauncherMesh and feed-arming state when leaving free-practice or entering a match.
    private fun resetBallLauncherTracking() {
        activeLocalLauncher = false
        activeRemoteLaunchers.clear()
        remoteLauncherPositions.clear()
        pendingBallMachineFeedElapsedMs = -1L
    }

    // Detects and arms local/solo ball machine launches from Sending ball toss so they never trigger serve overrides.
    private fun handlePossibleBallMachineToss(
        pos: Vec3?,
        vel: Vec3?,
        elapsedMs: Long,
        afterWatermark: Boolean
    ): Boolean {
        if (activeMatchId != null) return false
        if (pos == null || vel == null || pos.y < 0.20f || vel.magnitude() < 1.0f) {
            return inSoloBallMachine
        }
        val isOppositeSide = (tableSide == TableSide.SIDE_A && pos.z > 0.20f) ||
            (tableSide == TableSide.SIDE_B && pos.z < -0.20f)
        val isDirectedAtLocal = (tableSide == TableSide.SIDE_A && vel.z < -0.50f) ||
            (tableSide == TableSide.SIDE_B && vel.z > 0.50f)
        val horizSpeed = hypot(vel.x.toDouble(), vel.z.toDouble()).toFloat()
        val isMachineLaunch = inSoloBallMachine ||
            (activeLocalLauncher && (horizSpeed >= 2.0f || isOppositeSide)) ||
            (isOppositeSide && isDirectedAtLocal && horizSpeed >= 2.0f)
        if (!isMachineLaunch) return false

        pendingMpTossElapsedMs = -1L
        if (inFreePracticeRally) {
            closeFreePracticeRally(afterWatermark)
        }
        if (tableSide != TableSide.SPECTATOR && (isDirectedAtLocal || inSoloBallMachine)) {
            pendingBallMachineFeedElapsedMs = elapsedMs
        }
        return true
    }

    // Identifies incoming feeds from a remote BallLauncherMesh(<owner>) aimed at the local player's side.
    private fun isRemoteBallMachineFeed(pos: Vec3, vel: Vec3): Boolean {
        if (activeRemoteLaunchers.isEmpty() || tableSide == TableSide.SPECTATOR) return false
        val isOppositeSide = (tableSide == TableSide.SIDE_A && pos.z > 0.50f) ||
            (tableSide == TableSide.SIDE_B && pos.z < -0.50f)
        val isDirectedAtLocal = (tableSide == TableSide.SIDE_A && vel.z < -0.50f) ||
            (tableSide == TableSide.SIDE_B && vel.z > 0.50f)
        if (!isOppositeSide || !isDirectedAtLocal) return false
        val nearLauncher = remoteLauncherPositions.values.any { lp ->
            hypot((pos.x - lp.x).toDouble(), (pos.z - lp.z).toDouble()) <= 0.60
        }
        return nearLauncher || !inFreePracticeRally
    }

    private fun isRelevantLine(line: String): Boolean {
        return line.contains("[MPMatch]") ||
            line.contains("[GameLogic]") ||
            line.contains("[Physics-BallCollisions]") ||
            line.contains("[RoomPosition]") ||
            line.contains("GAME STATE PREV") ||
            line.contains("EchoMachineBall") ||
            line.contains("OnEnable Trackable Prefab:") ||
            line.contains("UnregisterTrackablePrefab called on BallLauncherMesh") ||
            line.contains("name:BallLauncherMesh") ||
            line.contains("in ReadInitBytes for trackable:BallLauncherMesh(") ||
            line.contains("Disabling activity:") ||
            line.contains("[Info][MIRROR]:") ||
            line.contains("MirrorSpace") ||
            line.contains("MirrorPongManager") ||
            line.contains("Model(") ||
            line.contains("Snapshot reads") ||
            line.contains("\"paddleHand\"") ||
            line.contains("\"MatchCreated\"") ||
            line.contains("\"MatchFinished\"") ||
            line.contains("\"Rounds\"") ||
            line.contains("\"Authenticated\"") ||
            line.contains("application version --") ||
            line.contains("[Info]Closed file at")
    }

    private data class LinePrefix(
        val wallTimeMs: Long,
        val elapsedMs: Long,
        val frame: Long
    )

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
        private const val FREE_PRACTICE_IDLE_TIMEOUT_MS = 6_000L
        private const val MIRROR_MIN_RETURN_MS = 250L
        private val LINE_TS_FORMATTER = DateTimeFormatter.ofPattern("MM/dd/yyyy HH:mm:ss", Locale.US)

        // Parses a log timestamp string into epoch milliseconds using the specified time zone.
        fun parseLogTimestamp(ts: String, zoneId: ZoneId = ZoneId.systemDefault()): Long? {
            return runCatching {
                LocalDateTime.parse(ts, LINE_TS_FORMATTER).atZone(zoneId).toInstant().toEpochMilli()
            }.getOrNull()
        }

        private fun parseGameState(raw: String?): GameState {
            return when (raw) {
                "PrePoint" -> GameState.PRE_POINT
                "PostToss" -> GameState.POST_TOSS
                "PotentialStrictFaultHeight" -> GameState.POTENTIAL_STRICT_FAULT_HEIGHT
                "PostServiceHit", "PostServiceStrictHitHeight" -> GameState.POST_SERVICE_HIT
                "PostServiceBounce", "PostServiceStrictBounceHeight", "PotentialLet" -> GameState.POST_SERVICE_BOUNCE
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

        private fun parseMpReceiveVectors(line: String): Triple<Vec3, Vec3, Vec3>? {
            val pos = extractParenVec(line, "pos:(") ?: extractParenVec(line, "p:(") ?: return null
            val vel = extractParenVec(line, "vel:(") ?: extractParenVec(line, "v:(") ?: return null
            val rRate = extractParenVec(line, "rrate:(")
                ?: extractParenVec(line, "rRate:(")
                ?: extractParenVec(line, "r:(")
                ?: return null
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
    }
}
