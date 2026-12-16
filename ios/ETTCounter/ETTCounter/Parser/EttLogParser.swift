import Foundation

/// Snapshot of parsed deltas, player metadata, and cursor watermarks returned by EttLogParser.
nonisolated struct ParserOutput: Sendable {
    /// Free-practice shot deltas grouped by calendar date.
    let freePracticeDeltas: [FreePracticeDayDelta]
    /// Match updates and shot/point win deltas ordered by encounter.
    let matchUpdates: [MatchBatchUpdate]
    /// Number of newly ingested local player shots in this batch.
    let newlyIngestedShotCount: Int
    /// Eleven Table Tennis app version parsed from log headers, if present.
    let appVersion: String?
    /// Local player display username discovered from auth logs.
    let localPlayerName: String?
    /// Local player user ID discovered from auth logs.
    let localPlayerId: String?
    /// Detected dominant paddle hand for the local player.
    let detectedHand: DominantHand?
    /// Current table side occupied by the local player.
    let tableSide: TableSide
    /// Active unclosed match ID at the end of the parsed chunk.
    let activeMatchId: String?
    /// Active opponent display name, if inside a match.
    let currentOpponent: String?
    /// Active opponent ELO rating string, if inside a match.
    let currentOpponentElo: String?
    /// Detected dominant paddle hand for the active opponent.
    let currentOpponentHand: DominantHand?
    /// Current consecutive local/rally shot streak.
    let currentRallyStreak: Int
    /// Highest rally streak seen during this parser run.
    let bestRallyStreak: Int
    /// Wall-clock timestamp (epoch ms) of the last parsed line.
    let lastWallTimeMs: Int64
    /// Elapsed ms counter of the last parsed line.
    let lastElapsedMs: Int64
    /// Frame index of the last parsed line.
    let lastFrame: Int64
    /// True if `[Info]Closed file at` appeared in the log.
    let closedFileSeen: Bool
}

/// Stateful line-by-line parser turning Eleven Table Tennis log lines into shot and match deltas.
final nonisolated class EttLogParser {
    /// Name of the log file being parsed.
    private let fileName: String
    /// Start timestamp (epoch ms) parsed from the log filename.
    private let fileStartTimeMs: Int64
    /// Previously ingested wall-clock watermark used to skip already-committed lines.
    private let watermarkWallTimeMs: Int64
    /// Previously ingested elapsed-ms watermark.
    private let watermarkElapsedMs: Int64
    /// Previously ingested frame watermark.
    private let watermarkFrame: Int64
    /// Timezone used to map timestamps to local calendar buckets.
    private let timeZone: TimeZone

    /// App version string read from log startup lines.
    private var appVersion: String?
    /// Authenticated local player username.
    private var localPlayerName: String?
    /// Authenticated local player ID.
    private var localPlayerId: String?
    /// Local player's detected dominant hand.
    private var detectedHand: DominantHand?
    /// Local player's current table side.
    private var tableSide: TableSide
    /// Latest GameLogic point-lifecycle state.
    private var gameState: GameState = .nullState

    /// Active match ID between MatchCreated and MatchFinished.
    private var activeMatchId: String?
    /// Active opponent username.
    private var currentOpponent: String?
    /// Active opponent ELO string.
    private var currentOpponentElo: String?
    /// Active opponent dominant hand.
    private var currentOpponentHand: DominantHand?
    /// Cache mapping opponent usernames to detected dominant hands.
    private var opponentHandsByName: [String: DominantHand] = [:]

    /// Live rally hit streak counter.
    private var currentRallyStreak: Int = 0
    /// Peak rally hit streak observed.
    private var bestRallyStreak: Int = 0

    /// Latest wall-clock timestamp seen across processed lines.
    private var lastWallTimeMs: Int64
    /// Latest elapsed milliseconds counter seen.
    private var lastElapsedMs: Int64 = 0
    /// Latest frame counter seen.
    private var lastFrame: Int64 = 0
    /// Whether the file-close footer marker was encountered.
    private var closedFileSeen: Bool = false

    /// Elapsed ms of the most recent `[Physics-BallCollisions]..postCollisionState` line.
    private var pendingPostElapsedMs: Int64 = -1
    /// Frame number of the most recent post-collision physics state.
    private var pendingPostFrame: Int64 = -1
    /// Post-collision ball position vector.
    private var pendingPostPos: Vec3?
    /// Post-collision ball velocity vector.
    private var pendingPostVel: Vec3?
    /// Post-collision ball angular velocity vector (deg/s).
    private var pendingPostRRate: Vec3?

    /// True while parsing indented child lines inside a `MyCollision:` block.
    private var inMyCollision: Bool = false
    /// Elapsed ms of the active `MyCollision:` block.
    private var myCollElapsedMs: Int64 = -1
    /// Frame number of the active `MyCollision:` block.
    private var myCollFrame: Int64 = -1
    /// Wall-clock timestamp of the active `MyCollision:` block.
    private var myCollWallTimeMs: Int64
    /// Contact position parsed from `MyCollision:`.
    private var myCollPos: Vec3?
    /// Collision type (`HitA`/`HitB`/etc.) parsed from `MyCollision:`.
    private var myCollType: String?

    /// Elapsed ms of the last local shot emitted from `MyCollision:` to deduplicate MP echo lines.
    private var lastEmittedMyCollElapsedMs: Int64 = -1
    /// Frame of the last local shot emitted from `MyCollision:`.
    private var lastEmittedMyCollFrame: Int64 = -1
    /// Contact position of the last local shot emitted from `MyCollision:`.
    private var lastEmittedMyCollPos: Vec3?

    /// Elapsed ms of the last opponent MP hit for deduplicating `MyCollision:` mirror hits.
    private var lastOppHitElapsedMs: Int64 = -1
    /// Frame of the last opponent MP hit.
    private var lastOppHitFrame: Int64 = -1

    /// Identifies which side struck the last ball contact in the active point.
    private enum Hitter {
        /// Local user.
        case local
        /// Remote/AI opponent.
        case opponent
    }

    /// Identifies whether the local player is serving or receiving in the current point.
    private enum PointRole {
        /// Local player served this point.
        case serve
        /// Opponent served this point.
        case receive
    }

    /// Side that hit the latest shot in the active point.
    private var lastHitter: Hitter?
    /// Local player's serve/receive role for the active point.
    private var currentPointRole: PointRole?
    /// Elapsed ms of the latest local shot in the current point.
    private var lastLocalShotElapsedMs: Int64 = -1
    /// Frame of the latest local shot in the current point.
    private var lastLocalShotFrame: Int64 = -1
    /// Elapsed ms of the latest opponent shot in the current point.
    private var lastOppShotElapsedMs: Int64 = -1
    /// Frame of the latest opponent shot in the current point.
    private var lastOppShotFrame: Int64 = -1
    /// Elapsed ms of a recent upward ball toss used to detect warmup serves.
    private var pendingMpTossElapsedMs: Int64 = -1
    /// Recorded MatchCreated timestamps keyed by match ID.
    private var matchStartTimes: [String: Int64] = [:]

    /// Local classified shots buffered for the active point until point outcome resolves.
    private var pointLocalShots: [ClassifiedShot] = []
    /// Opponent classified shots buffered for the active point until point outcome resolves.
    private var pointOpponentShots: [ClassifiedShot] = []
    /// Total local paddle contacts in the active point (including unclassified contacts).
    private var pointLocalHitCount: Int = 0
    /// Total opponent paddle contacts in the active point.
    private var pointOpponentHitCount: Int = 0
    /// True after a point ends until the next point starts to suppress duplicate responses.
    private var isMatchPointDead: Bool = false
    /// True while GameLogic temporarily holds point resolution (e.g., potential let/rollback).
    private var gameLogicHeld: Bool = false
    /// Speculative Local Response buffered until confirmed or rolled back.
    private var pendingLocalPointResponse: String?

    /// Whether a free-practice rally is currently open.
    private var inFreePracticeRally: Bool = false
    /// Shot count accumulated in the open free-practice rally.
    private var freePracticeRallyShots: Int = 0
    /// True once at least one local shot has been recorded in the open free-practice rally.
    private var freePracticeHasLocalHit: Bool = false
    /// Start timestamp (epoch ms) of the open free-practice rally.
    private var freePracticeRallyWallTimeMs: Int64
    /// True when practicing against the Mirror AI activity (doubles local returns).
    private var inMirrorPractice: Bool = false
    /// Hitter of the previous free-practice shot.
    private var lastFreePracticeHitter: Hitter?
    /// Elapsed ms of the latest free-practice rally activity.
    private var lastFreePracticeActivityElapsedMs: Int64 = -1
    /// Wall-clock time of the latest free-practice rally activity.
    private var lastFreePracticeActivityWallTimeMs: Int64 = 0

    /// True while inside solo `ballMachine` game state.
    private var inSoloBallMachine: Bool = false
    /// True while inside solo `echoMachine` game state.
    private var inEchoMachine: Bool = false
    /// True while an `EchoMachineBall` physics object is active in Echo Mode.
    private var echoMachineBallActive: Bool = false
    /// True while a local player-owned `BallLauncherMesh` trackable is active.
    private var activeLocalLauncher: Bool = false
    /// Set of remote player usernames whose `BallLauncherMesh(<owner>)` is active.
    private var activeRemoteLaunchers: Set<String> = []
    /// Last known world positions for active remote `BallLauncherMesh(<owner>)` instances.
    private var remoteLauncherPositions: [String: Vec3] = [:]
    /// Elapsed ms of the latest incoming ball machine feed aimed at the local player.
    private var pendingBallMachineFeedElapsedMs: Int64 = -1

    /// Idle timeout (ms) after which an inactive free-practice rally is closed.
    private static let freePracticeIdleTimeoutMs: Int64 = 6000
    /// Minimum elapsed time (ms) between local shots in mirror practice to count an implied mirror return.
    private static let mirrorMinReturnMs: Int64 = 250

    /// Parsed set totals and formatted round score summary for a match.
    private struct ParsedMatchScore {
        /// Sets won by the local player.
        let localSetsWon: Int
        /// Sets won by the opponent.
        let opponentSetsWon: Int
        /// Comma-separated round scores (e.g. "11-7, 11-9").
        let roundScores: String?
    }

    /// Latest authoritative round scores parsed from Snapshot reads, keyed by match ID.
    private var snapshotScoresByMatch: [String: ParsedMatchScore] = [:]
    /// Last seen cumulative point totals `(local, opponent)` from Snapshot reads per match.
    private var lastSnapshotPointTotalsByMatch: [String: (Int, Int)] = [:]

    /// Mutable per-match accumulator built while draining a parsed log chunk.
    private final class MutableMatchBatch {
        /// Unique match ID.
        let matchId: String
        /// Calendar day key (`yyyy-MM-dd`).
        var localDate: String
        /// ISO week key (`yyyy-Www`).
        var localWeek: String
        /// Calendar month key (`yyyy-MM`).
        var localMonth: String
        /// Opponent display username.
        var opponentName: String
        /// Opponent ELO string, if known.
        var opponentElo: String?
        /// Opponent dominant hand string, if known.
        var opponentHand: String?
        /// Ranked flag parsed from MatchCreated/MatchFinished.
        var isRanked: Bool?
        /// Match winner boolean if resolved.
        var isWinner: Bool?
        /// Local sets won count.
        var localSetsWon: Int = 0
        /// Opponent sets won count.
        var opponentSetsWon: Int = 0
        /// Formatted set score string.
        var roundScores: String?
        /// True when roundScores originated from an authoritative Snapshot JSON line.
        var hasSnapshotRoundScores: Bool = false
        /// Match start time in epoch ms.
        var startedAtMs: Int64
        /// Match end time in epoch ms.
        var endedAtMs: Int64
        /// Local player shot delta.
        var statsDelta: SessionStats = .init()
        /// Point-outcome delta.
        var pointWinsDelta: PointWinStats = .init()
        /// Local player shot-category win delta.
        var shotWinsDelta: ShotCategoryWinStats = .init()
        /// Opponent shot delta.
        var opponentStatsDelta: SessionStats = .init()
        /// Opponent shot-category win delta.
        var opponentShotWinsDelta: ShotCategoryWinStats = .init()

        /// Initializes a mutable match batch accumulator with metadata and initial scores.
        init(
            matchId: String,
            localDate: String,
            localWeek: String,
            localMonth: String,
            opponentName: String,
            opponentElo: String?,
            opponentHand: String?,
            localSetsWon: Int,
            opponentSetsWon: Int,
            roundScores: String?,
            hasSnapshotRoundScores: Bool,
            startedAtMs: Int64,
            endedAtMs: Int64
        ) {
            self.matchId = matchId
            self.localDate = localDate
            self.localWeek = localWeek
            self.localMonth = localMonth
            self.opponentName = opponentName
            self.opponentElo = opponentElo
            self.opponentHand = opponentHand
            self.localSetsWon = localSetsWon
            self.opponentSetsWon = opponentSetsWon
            self.roundScores = roundScores
            self.hasSnapshotRoundScores = hasSnapshotRoundScores
            self.startedAtMs = startedAtMs
            self.endedAtMs = endedAtMs
        }
    }

    /// Buffered classified shot awaiting aggregation in `drainOutput()`.
    private struct BatchShotRecord {
        /// Match ID if hit during a match, or nil for free practice.
        let matchId: String?
        /// Wall-clock timestamp of the shot in epoch ms.
        let wallTimeMs: Int64
        /// True for local player shots, false for opponent shots.
        let isLocal: Bool
        /// Classified shot attributes (mutable so `postServiceHit` can upgrade it to a serve).
        var shot: ClassifiedShot
    }

    /// Shots collected in the current chunk after the watermark.
    private var batchShots: [BatchShotRecord] = []
    /// Completed free-practice rally lengths `(buckets, shotCount)` in the current chunk.
    private var batchFreePracticeRallies: [(TimeBuckets, Int)] = []
    /// Match accumulators keyed by match ID for the current chunk.
    private var batchMatches: [String: MutableMatchBatch] = [:]
    /// Insertion order of match IDs encountered in the current chunk.
    private var batchMatchOrder: [String] = []

    /// Formatter for parsing `[MM/dd/yyyy HH:mm:ss]` log line timestamps.
    private let lineTimestampFormatter: DateFormatter

    /// Creates a parser seeded with optional resume state and watermark thresholds.
    init(
        fileName: String,
        fileStartTimeMs: Int64,
        initialHand: DominantHand? = nil,
        initialTableSide: TableSide = .spectator,
        initialLocalPlayerId: String? = nil,
        initialLocalPlayerName: String? = nil,
        initialActiveMatchId: String? = nil,
        initialOpponent: String? = nil,
        initialOpponentElo: String? = nil,
        initialOpponentHand: DominantHand? = nil,
        watermarkWallTimeMs: Int64 = 0,
        watermarkElapsedMs: Int64 = -1,
        watermarkFrame: Int64 = -1,
        timeZone: TimeZone = .current
    ) {
        self.fileName = fileName
        self.fileStartTimeMs = fileStartTimeMs
        detectedHand = initialHand
        tableSide = initialTableSide
        localPlayerId = initialLocalPlayerId
        localPlayerName = initialLocalPlayerName
        activeMatchId = initialActiveMatchId
        currentOpponent = initialOpponent
        currentOpponentElo = initialOpponentElo
        currentOpponentHand = initialOpponentHand
        if let initialOpponent, let initialOpponentHand {
            opponentHandsByName[initialOpponent] = initialOpponentHand
        }
        self.watermarkWallTimeMs = watermarkWallTimeMs
        self.watermarkElapsedMs = watermarkElapsedMs
        self.watermarkFrame = watermarkFrame
        self.timeZone = timeZone
        lastWallTimeMs = fileStartTimeMs
        myCollWallTimeMs = fileStartTimeMs
        freePracticeRallyWallTimeMs = fileStartTimeMs

        let fmt = DateFormatter()
        fmt.calendar = Calendar(identifier: .gregorian)
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = timeZone
        fmt.dateFormat = "MM/dd/yyyy HH:mm:ss"
        lineTimestampFormatter = fmt
    }

    /// Processes a single raw log line, updating parser state and buffering post-watermark events.
    func processLine(_ rawLine: String) {
        // Step 1: Trim trailing line breaks and ignore empty lines.
        var line = rawLine
        while line.hasSuffix("\r") || line.hasSuffix("\n") {
            line.removeLast()
        }
        if line.isEmpty { return }

        // Step 2: Handle multi-line MyCollision indented fields or close the block on the next non-indented line.
        if inMyCollision && (line.hasPrefix("\t") || line.hasPrefix(" ")) {
            parseMyCollisionField(line.trimmingCharacters(in: .whitespaces))
            return
        } else if inMyCollision {
            finalizeMyCollision()
        }

        // Step 3: Close stale free-practice rallies before filtering irrelevant log lines.
        if activeMatchId == nil, inFreePracticeRally, line.hasPrefix("["), let idlePrefix = parsePrefix(line) {
            checkFreePracticeIdleTimeout(wallTimeMs: idlePrefix.wallTimeMs, elapsedMs: idlePrefix.elapsedMs)
        }

        if !isRelevantLine(line) {
            return
        }

        // Step 4: Parse timestamp/elapsed/frame prefix and determine whether this line passes the resume watermark.
        let prefix = parsePrefix(line)
        if let prefix {
            lastWallTimeMs = prefix.wallTimeMs
            if prefix.elapsedMs >= 0 {
                lastElapsedMs = prefix.elapsedMs
                lastFrame = prefix.frame
            }
        }

        let wallTimeMs = prefix?.wallTimeMs ?? lastWallTimeMs
        let elapsedMs: Int64 = (prefix != nil && prefix!.elapsedMs >= 0) ? prefix!.elapsedMs : lastElapsedMs
        let frame: Int64 = (prefix != nil && prefix!.frame >= 0) ? prefix!.frame : lastFrame
        let afterWatermark = isAfterWatermark(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, frame: frame)
        checkFreePracticeIdleTimeout(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs)

        // Step 5: Dispatch line content to metadata, GameLogic state machine, physics, or MP/server-JSON handlers.
        if line.contains("application version --") {
            let tail = Self.substringAfter(line, "application version --").trimmingCharacters(in: .whitespaces)
            appVersion = tail.split(separator: " ").first.map(String.init)
        } else if line.contains("\"paddleHand\"") {
            if line.range(of: "\"Right\"", options: .caseInsensitive) != nil {
                detectedHand = .right
            } else if line.range(of: "\"Left\"", options: .caseInsensitive) != nil {
                detectedHand = .left
            }
        } else if line.contains("[Info]Closed file at") {
            confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: true)
            closeFreePracticeRally(afterWatermark: afterWatermark)
            closedFileSeen = true
        } else if line.contains("[Info][MIRROR]:") || line.contains("MirrorSpace") || line.contains("MirrorPongManager") {
            inMirrorPractice = true
        } else if line.contains("GAME STATE PREV"), line.contains("CURRENT ") {
            let tail = Self.substringAfter(line, "CURRENT ").trimmingCharacters(in: .whitespaces)
            let currentState = tail.split(separator: " ").first.map(String.init) ?? ""
            inSoloBallMachine = currentState == "ballMachine"
            inEchoMachine = currentState == "echoMachine"
            if !inEchoMachine {
                echoMachineBallActive = false
            }
            if inSoloBallMachine || inEchoMachine {
                inMirrorPractice = false
                pendingMpTossElapsedMs = -1
                closeFreePracticeRally(afterWatermark: afterWatermark)
            } else if currentState == "Home" ||
                currentState == "Match_MP" ||
                currentState == "Match_SP" ||
                currentState == "LoadingMultiplayer"
            {
                resetBallLauncherTracking()
            }
        } else if line.contains("Running collectListeners for EchoMachineBall") {
            echoMachineBallActive = true
            inMirrorPractice = false
            pendingMpTossElapsedMs = -1
            closeFreePracticeRally(afterWatermark: afterWatermark)
        } else if line.contains("Actually destroying the fun ball component for game object: EchoMachineBall") {
            echoMachineBallActive = false
        } else if line.contains("OnEnable Trackable Prefab:") {
            if line.contains("SingleplayerMatchActivity") || line.contains("MultiplayerFreeHitActivity") {
                inMirrorPractice = false
                inSoloBallMachine = false
                inEchoMachine = false
                echoMachineBallActive = false
            }
            if line.contains("BallLauncherMesh") {
                inMirrorPractice = false
                if line.contains("BallLauncherMesh(") {
                    let after = Self.substringAfter(line, "BallLauncherMesh(")
                    let owner = Self.substringBefore(after, ")").trimmingCharacters(in: .whitespaces)
                    if !owner.isEmpty {
                        activeRemoteLaunchers.insert(owner)
                    }
                } else if Self.substringAfter(line, "OnEnable Trackable Prefab:").trimmingCharacters(in: .whitespaces) == "BallLauncherMesh" {
                    activeLocalLauncher = true
                }
            }
            if line.contains("Model(") {
                detectOpponentHandFromTrackable(line: line, wallTimeMs: wallTimeMs, afterWatermark: afterWatermark)
            }
        } else if line.contains("in ReadInitBytes for trackable:BallLauncherMesh(") {
            let after = Self.substringAfter(line, "BallLauncherMesh(")
            let owner = Self.substringBefore(after, ")").trimmingCharacters(in: .whitespaces)
            let pos = Self.extractParenVec(line, marker: "with pos: (") ?? Self.extractParenVec(line, marker: "with pos:(")
            if !owner.isEmpty {
                activeRemoteLaunchers.insert(owner)
                if let pos {
                    remoteLauncherPositions[owner] = pos
                }
            }
        } else if line.contains("UnregisterTrackablePrefab called on BallLauncherMesh") {
            activeLocalLauncher = false
            if !inSoloBallMachine, activeRemoteLaunchers.isEmpty {
                pendingBallMachineFeedElapsedMs = -1
            }
        } else if line.contains("Destroying prefab with id:"), line.contains("name:BallLauncherMesh") {
            let tail = Self.substringAfter(line, "and owner:").trimmingCharacters(in: .whitespaces)
            let owner = tail.split(separator: " ").first.map(String.init) ?? ""
            if !owner.isEmpty {
                activeRemoteLaunchers.remove(owner)
                remoteLauncherPositions.removeValue(forKey: owner)
            }
            if !inSoloBallMachine, !activeLocalLauncher, activeRemoteLaunchers.isEmpty {
                pendingBallMachineFeedElapsedMs = -1
            }
        } else if line.contains("Disabling activity:") {
            if activeMatchId == nil, line.contains("MultiplayerFreeHitActivity") || line.contains("SingleplayerMatchActivity") {
                confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: true)
                closeFreePracticeRally(afterWatermark: afterWatermark)
                resetBallLauncherTracking()
            }
        } else if line.contains("MoveUserIntoPosition(") {
            let afterMarker = Self.substringAfter(line, "MoveUserIntoPosition(")
            let sideArg = Self.substringBefore(afterMarker, ")").trimmingCharacters(in: .whitespaces)
            switch sideArg {
            case "TableSideA": tableSide = .sideA
            case "TableSideB": tableSide = .sideB
            default:
                tableSide = .spectator
                if activeMatchId == nil {
                    closeFreePracticeRally(afterWatermark: afterWatermark)
                    if afterWatermark { currentRallyStreak = 0 }
                }
            }
        } else if line.contains("Model(") {
            detectOpponentHandFromTrackable(line: line, wallTimeMs: wallTimeMs, afterWatermark: afterWatermark)
        } else if line.contains("Snapshot reads"), line.contains("\"RoundScores\"") {
            parseSnapshotRoundScores(line: line, wallTimeMs: wallTimeMs, afterWatermark: afterWatermark)
        } else if line.contains("[GameLogic]Changing [gameLogicHeld] from [False] to [True]") {
            gameLogicHeld = true
        } else if line.contains("[GameLogic]Changing [gameLogicHeld] from [True] to [False]") {
            gameLogicHeld = false
            if line.contains("changeIndex:8") {
                pendingLocalPointResponse = nil
            }
        } else if line.contains("[GameLogic]ProcessGameEvent result") {
            if line.contains("CONFIRMED_") {
                confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: true)
            }
        } else if line.contains("[GameLogic]Changing [pointRunning] from [True] to [False]") {
            if let pending = pendingLocalPointResponse {
                finalizePointFromResponse(resp: pending, wallTimeMs: wallTimeMs, afterWatermark: afterWatermark)
            } else {
                isMatchPointDead = true
                if activeMatchId == nil, inFreePracticeRally {
                    closeFreePracticeRally(afterWatermark: afterWatermark)
                }
                if afterWatermark { currentRallyStreak = 0 }
            }
        } else if line.contains("[GameLogic]Changing [pointRunning] from [False] to [True]") {
            pendingLocalPointResponse = nil
            isMatchPointDead = false
        } else if line.contains("[GameLogic]setting current state from ") {
            let prevState = gameState
            let fromState = Self.substringAfter(line, "setting current state from ")
                .components(separatedBy: " to ")
                .first?
                .trimmingCharacters(in: .whitespaces)
            let afterTo = Self.substringAfter(line, " to ").trimmingCharacters(in: .whitespaces)
            let toState = afterTo.split(separator: " ").first.map(String.init)
            gameState = Self.parseGameState(toState)
            switch gameState {
            case .prePoint:
                confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: false)
                pendingLocalPointResponse = nil
                pendingMpTossElapsedMs = -1
                isMatchPointDead = true
            case .postToss, .potentialStrictFaultHeight:
                confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: false)
                pendingLocalPointResponse = nil
                isMatchPointDead = false
                if activeMatchId == nil {
                    if tableSide != .spectator {
                        startFreePracticeRally(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, afterWatermark: afterWatermark)
                    }
                } else if !pointLocalShots.isEmpty || !pointOpponentShots.isEmpty || pointLocalHitCount > 0 || pointOpponentHitCount > 0 {
                    resetActivePointState(afterWatermark: afterWatermark)
                }
            case .postServiceHit, .postServiceBounce, .postHit, .postBounce:
                if fromState == "PrePoint" {
                    confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: false)
                    pendingLocalPointResponse = nil
                    if activeMatchId != nil,
                       !pointLocalShots.isEmpty || !pointOpponentShots.isEmpty || pointLocalHitCount > 0 || pointOpponentHitCount > 0
                    {
                        resetActivePointState(afterWatermark: afterWatermark)
                    }
                }
                isMatchPointDead = false
                if gameState == .postHit, prevState == .postBounce || prevState == .postServiceBounce {
                    pendingLocalPointResponse = nil
                }
            case .nullState:
                break
            }

            if gameState == .postServiceHit {
                let localSameFrame = (lastLocalShotFrame == frame && frame >= 0) ||
                    (lastLocalShotElapsedMs >= 0 && abs(lastLocalShotElapsedMs - elapsedMs) <= 25)
                let oppSameFrame = (lastOppShotFrame == frame && frame >= 0) ||
                    (lastOppShotElapsedMs >= 0 && abs(lastOppShotElapsedMs - elapsedMs) <= 25)

                if localSameFrame, lastHitter == .local || !oppSameFrame {
                    currentPointRole = .serve
                    upgradeLatestShotToServe(isLocal: true, afterWatermark: afterWatermark)
                    if pointLocalShots.count > 1, let serveShot = pointLocalShots.last {
                        pointLocalShots = [serveShot]
                    }
                    pointLocalHitCount = max(pointLocalShots.count, 1)
                    pointOpponentShots.removeAll()
                    pointOpponentHitCount = 0
                    if activeMatchId == nil, !inFreePracticeRally {
                        startFreePracticeRally(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, afterWatermark: afterWatermark)
                        if afterWatermark {
                            freePracticeRallyShots = 1
                            lastFreePracticeHitter = .local
                            lastFreePracticeActivityElapsedMs = elapsedMs
                            lastFreePracticeActivityWallTimeMs = wallTimeMs
                        }
                    }
                } else if oppSameFrame, lastHitter == .opponent {
                    if pointLocalShots.isEmpty, pointLocalHitCount == 0 {
                        currentPointRole = .receive
                    }
                    upgradeLatestShotToServe(isLocal: false, afterWatermark: afterWatermark)
                }
            }

            if gameState == .postServiceHit || gameState == .postServiceBounce,
               currentPointRole == nil,
               lastHitter == .opponent,
               pointLocalShots.isEmpty,
               pointLocalHitCount == 0
            {
                currentPointRole = .receive
            }
        } else if line.contains("[Physics-BallCollisions]..postCollisionState:") {
            if let vecs = Self.parseStateVectors(line) {
                pendingPostElapsedMs = elapsedMs
                pendingPostFrame = frame
                pendingPostPos = vecs.0
                pendingPostVel = vecs.1
                pendingPostRRate = vecs.2
                // Echo Mode omits MyCollision and MPMatch SendingHit; emit returns directly from postCollisionState.
                if activeMatchId == nil, inEchoMachine || echoMachineBallActive {
                    let emitted = emitClassifiedShot(
                        pos: vecs.0,
                        vel: vecs.1,
                        rRate: vecs.2,
                        wallTimeMs: wallTimeMs,
                        elapsedMs: elapsedMs,
                        frame: frame,
                        afterWatermark: afterWatermark
                    )
                    if emitted {
                        lastEmittedMyCollElapsedMs = elapsedMs
                        lastEmittedMyCollFrame = frame
                        lastEmittedMyCollPos = vecs.0
                    }
                }
            }
        } else if line.contains("[GameLogic]"), line.contains(": MyCollision:") {
            inMyCollision = true
            myCollElapsedMs = elapsedMs
            myCollFrame = frame
            myCollWallTimeMs = wallTimeMs
            myCollPos = nil
            myCollType = nil
        } else if line.contains("[MPMatch]Sending ball toss to opponent:") {
            let tossPos = Self.extractParenVec(line, marker: "p:(") ?? Self.extractParenVec(line, marker: "pos:(")
            let tossVel = Self.extractParenVec(line, marker: "v:(") ?? Self.extractParenVec(line, marker: "vel:(")
            if !handlePossibleBallMachineToss(pos: tossPos, vel: tossVel, elapsedMs: elapsedMs, afterWatermark: afterWatermark),
               let tossVel,
               tossVel.y > 0.5
            {
                confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: false)
                pendingLocalPointResponse = nil
                pendingMpTossElapsedMs = elapsedMs
                if activeMatchId == nil {
                    startFreePracticeRally(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, afterWatermark: afterWatermark)
                } else {
                    isMatchPointDead = false
                    if pointLocalShots.isEmpty, pointLocalHitCount == 0, pointOpponentHitCount == 0 {
                        currentPointRole = .serve
                        lastHitter = .local
                    }
                }
            }
        } else if line.contains("[MPMatch]Received ball toss from opponent:") {
            if let tossVel = Self.extractParenVec(line, marker: "vel:(") ?? Self.extractParenVec(line, marker: "v:("),
               tossVel.y > 0.5
            {
                confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: false)
                pendingLocalPointResponse = nil
                if activeMatchId == nil {
                    if tableSide != .spectator {
                        startFreePracticeRally(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, afterWatermark: afterWatermark)
                    }
                } else {
                    isMatchPointDead = false
                    if pointLocalShots.isEmpty, pointLocalHitCount == 0, pointOpponentHitCount == 0 {
                        currentPointRole = .receive
                        lastHitter = .opponent
                    }
                }
            }
        } else if line.contains("[MPMatch]Sending ball hit to opponent:") {
            handleMpSendingHit(line: line, wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, frame: frame, afterWatermark: afterWatermark)
        } else if line.contains("[MPMatch]Received ball hit from opponent:") {
            handleMpReceivingHit(line: line, wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, frame: frame, afterWatermark: afterWatermark)
        } else if line.contains("[GameLogic]Remote Response:") {
            var resp = Self.substringAfter(line, "Response:").trimmingCharacters(in: .whitespaces)
            if resp.hasPrefix("PongGameResponse_") {
                resp.removeFirst("PongGameResponse_".count)
            }
            if resp != "Continue" {
                pendingLocalPointResponse = nil
                finalizePointFromResponse(resp: resp, wallTimeMs: wallTimeMs, afterWatermark: afterWatermark)
            }
        } else if line.contains("[GameLogic]Local Response:") {
            var resp = Self.substringAfter(line, "Response:").trimmingCharacters(in: .whitespaces)
            if resp.hasPrefix("PongGameResponse_") {
                resp.removeFirst("PongGameResponse_".count)
            }
            if resp == "Continue" {
                pendingLocalPointResponse = nil
            } else if activeMatchId == nil || !isMatchPointDead {
                pendingLocalPointResponse = resp
            }
        } else if line.contains("[TCPSERVERCOMMUNICATIONS][SERVER-JSON][INBOUND]") {
            handleInboundServerJson(line: line, wallTimeMs: wallTimeMs, afterWatermark: afterWatermark)
        }
    }

    /// Flushes buffered shots, free-practice rallies, and match updates into a ParserOutput batch.
    func drainOutput() -> ParserOutput {
        // Step 1: Close any dangling collision or pending point response at the end of the chunk.
        if inMyCollision {
            finalizeMyCollision()
        }
        let drainAfterWatermark = isAfterWatermark(wallTimeMs: lastWallTimeMs, elapsedMs: lastElapsedMs, frame: lastFrame)
        confirmPendingLocalPointResponse(wallTimeMs: lastWallTimeMs, afterWatermark: drainAfterWatermark, force: false)

        var freePracticeByDate: [String: FreePracticeDayDelta] = [:]
        var freePracticeOrder: [String] = []
        var localShotCount = 0

        // Step 2: Fold buffered local and opponent shots into match batches or daily free-practice deltas.
        for record in batchShots {
            let buckets = TimeBucketFormatter.fromEpochMillis(record.wallTimeMs, timeZone: timeZone)
            if let matchId = record.matchId {
                let batch = getOrCreateMatchBatch(matchId: matchId, timestampMs: record.wallTimeMs)
                batch.endedAtMs = max(batch.endedAtMs, record.wallTimeMs)
                if record.isLocal {
                    localShotCount += 1
                    batch.statsDelta = batch.statsDelta.withShot(record.shot)
                } else {
                    batch.opponentStatsDelta = batch.opponentStatsDelta.withShot(record.shot)
                }
            } else if record.isLocal {
                localShotCount += 1
                let existing = freePracticeByDate[buckets.localDate]
                if existing == nil {
                    freePracticeOrder.append(buckets.localDate)
                }
                let updatedStats = (existing?.stats ?? SessionStats()).withShot(record.shot)
                freePracticeByDate[buckets.localDate] = FreePracticeDayDelta(
                    localDate: buckets.localDate,
                    localWeek: buckets.localWeek,
                    localMonth: buckets.localMonth,
                    stats: updatedStats
                )
            }
        }

        // Step 3: Fold completed free-practice rally lengths into their respective date deltas.
        for (buckets, rallyShotCount) in batchFreePracticeRallies {
            let existing = freePracticeByDate[buckets.localDate]
            if existing == nil {
                freePracticeOrder.append(buckets.localDate)
            }
            let updatedStats = (existing?.stats ?? SessionStats()).withRallyLength(rallyShotCount)
            freePracticeByDate[buckets.localDate] = FreePracticeDayDelta(
                localDate: buckets.localDate,
                localWeek: buckets.localWeek,
                localMonth: buckets.localMonth,
                stats: updatedStats
            )
        }

        // Step 4: Materialize ordered delta arrays and clear transient batch buffers.
        let freePracticeDeltas = freePracticeOrder.compactMap { freePracticeByDate[$0] }
        let matchUpdates = batchMatchOrder.compactMap { id -> MatchBatchUpdate? in
            guard let mb = batchMatches[id] else { return nil }
            return MatchBatchUpdate(
                matchId: mb.matchId,
                localDate: mb.localDate,
                localWeek: mb.localWeek,
                localMonth: mb.localMonth,
                opponentName: mb.opponentName,
                opponentElo: mb.opponentElo,
                opponentHand: mb.opponentHand,
                isRanked: mb.isRanked,
                isWinner: mb.isWinner,
                localSetsWon: mb.localSetsWon,
                opponentSetsWon: mb.opponentSetsWon,
                roundScores: mb.roundScores,
                hasSnapshotRoundScores: mb.hasSnapshotRoundScores,
                startedAtMs: mb.startedAtMs,
                endedAtMs: mb.endedAtMs,
                statsDelta: mb.statsDelta,
                pointWinsDelta: mb.pointWinsDelta,
                shotWinsDelta: mb.shotWinsDelta,
                opponentStatsDelta: mb.opponentStatsDelta,
                opponentShotWinsDelta: mb.opponentShotWinsDelta
            )
        }

        let output = ParserOutput(
            freePracticeDeltas: freePracticeDeltas,
            matchUpdates: matchUpdates,
            newlyIngestedShotCount: localShotCount,
            appVersion: appVersion,
            localPlayerName: localPlayerName,
            localPlayerId: localPlayerId,
            detectedHand: detectedHand,
            tableSide: tableSide,
            activeMatchId: activeMatchId,
            currentOpponent: currentOpponent,
            currentOpponentElo: currentOpponentElo,
            currentOpponentHand: currentOpponentHand,
            currentRallyStreak: currentRallyStreak,
            bestRallyStreak: bestRallyStreak,
            lastWallTimeMs: lastWallTimeMs,
            lastElapsedMs: lastElapsedMs,
            lastFrame: lastFrame,
            closedFileSeen: closedFileSeen
        )

        batchShots.removeAll()
        batchFreePracticeRallies.removeAll()
        batchMatches.removeAll()
        batchMatchOrder.removeAll()
        return output
    }

    /// Retroactively marks the most recent buffered shot as a serve when `PostServiceHit` arrives after contact.
    private func upgradeLatestShotToServe(isLocal: Bool, afterWatermark: Bool) {
        if isLocal {
            if let last = pointLocalShots.last, !last.isServe {
                pointLocalShots[pointLocalShots.count - 1] = last.asServe()
            }
        } else {
            if let last = pointOpponentShots.last, !last.isServe {
                pointOpponentShots[pointOpponentShots.count - 1] = last.asServe()
            }
        }
        if afterWatermark, let idx = batchShots.lastIndex(where: { $0.isLocal == isLocal }), !batchShots[idx].shot.isServe {
            batchShots[idx].shot = batchShots[idx].shot.asServe()
            if isLocal {
                currentRallyStreak = 1
                if currentRallyStreak > bestRallyStreak { bestRallyStreak = currentRallyStreak }
            }
        }
    }

    /// Starts a new free-practice rally after closing any previously open rally.
    private func startFreePracticeRally(wallTimeMs: Int64, elapsedMs: Int64, afterWatermark: Bool) {
        if activeMatchId != nil { return }
        closeFreePracticeRally(afterWatermark: afterWatermark)
        inFreePracticeRally = true
        freePracticeRallyShots = 0
        freePracticeHasLocalHit = false
        freePracticeRallyWallTimeMs = wallTimeMs
        lastFreePracticeHitter = nil
        lastFreePracticeActivityElapsedMs = elapsedMs
        lastFreePracticeActivityWallTimeMs = wallTimeMs
        if afterWatermark {
            currentRallyStreak = 0
        }
    }

    /// Closes an active free-practice rally when elapsed or wall time exceeds the idle timeout.
    private func checkFreePracticeIdleTimeout(wallTimeMs: Int64, elapsedMs: Int64) {
        if activeMatchId != nil || !inFreePracticeRally { return }
        let elapsedIdle = lastFreePracticeActivityElapsedMs >= 0 &&
            elapsedMs >= 0 &&
            (elapsedMs - lastFreePracticeActivityElapsedMs) > Self.freePracticeIdleTimeoutMs
        let wallIdle = lastFreePracticeActivityWallTimeMs > 0 &&
            wallTimeMs > 0 &&
            (wallTimeMs - lastFreePracticeActivityWallTimeMs) > Self.freePracticeIdleTimeoutMs
        if elapsedIdle || wallIdle {
            let afterWatermark = isAfterWatermark(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, frame: lastFrame)
            closeFreePracticeRally(afterWatermark: afterWatermark)
        }
    }

    /// Commits the open free-practice rally shot count if post-watermark and local-participated, then resets rally state.
    private func closeFreePracticeRally(afterWatermark: Bool) {
        if inFreePracticeRally, freePracticeRallyShots >= 1, freePracticeHasLocalHit, afterWatermark {
            let buckets = TimeBucketFormatter.fromEpochMillis(freePracticeRallyWallTimeMs, timeZone: timeZone)
            batchFreePracticeRallies.append((buckets, freePracticeRallyShots))
        }
        inFreePracticeRally = false
        freePracticeRallyShots = 0
        freePracticeHasLocalHit = false
        lastFreePracticeHitter = nil
        lastFreePracticeActivityElapsedMs = -1
        lastFreePracticeActivityWallTimeMs = 0
    }

    /// Confirms a buffered Local Response once GameLogic releases hold (or when forced).
    private func confirmPendingLocalPointResponse(wallTimeMs: Int64, afterWatermark: Bool, force: Bool) {
        guard let resp = pendingLocalPointResponse else { return }
        if !force, gameLogicHeld { return }
        if activeMatchId != nil, isMatchPointDead {
            pendingLocalPointResponse = nil
            return
        }
        finalizePointFromResponse(resp: resp, wallTimeMs: wallTimeMs, afterWatermark: afterWatermark)
    }

    /// Resolves a point response string for either free practice or an active match and resets point buffers.
    private func finalizePointFromResponse(resp: String, wallTimeMs: Int64, afterWatermark: Bool) {
        pendingLocalPointResponse = nil
        if activeMatchId == nil {
            if resp == "Reset" {
                inFreePracticeRally = false
                freePracticeRallyShots = 0
                freePracticeHasLocalHit = false
                lastFreePracticeHitter = nil
                lastFreePracticeActivityElapsedMs = -1
                lastFreePracticeActivityWallTimeMs = 0
            } else {
                closeFreePracticeRally(afterWatermark: afterWatermark)
            }
        } else {
            if !isMatchPointDead, !isNonScoringResponse(resp), let matchId = activeMatchId,
               let localWon = resolveLocalPointOutcome(resp: resp, hitter: lastHitter, role: currentPointRole)
            {
                recordMatchPointOutcome(
                    matchId: matchId,
                    wallTimeMs: wallTimeMs,
                    role: currentPointRole,
                    localWon: localWon,
                    afterWatermark: afterWatermark
                )
            }
            isMatchPointDead = true
        }
        resetActivePointState(afterWatermark: afterWatermark)
    }

    /// Infers an opponent's dominant paddle hand from Unity trackable model prefabs (mirrored avatar rule).
    private func detectOpponentHandFromTrackable(line: String, wallTimeMs: Int64, afterWatermark: Bool) {
        // Step 1: Extract the opponent hand from LeftModel/RightModel prefab naming.
        let markerStart: String.Index?
        let detectedOppHand: DominantHand
        if let r = line.range(of: "LeftModel(") {
            markerStart = r.lowerBound
            detectedOppHand = .right
        } else if let r = line.range(of: "RightModel(") {
            markerStart = r.lowerBound
            detectedOppHand = .left
        } else {
            return
        }
        guard let start = markerStart,
              let openParen = line[start...].firstIndex(of: "("),
              let closeParen = line[line.index(after: openParen)...].firstIndex(of: ")"),
              closeParen > line.index(after: openParen)
        else { return }

        // Step 2: Ignore clones and the local user, then cache and attach to the active match batch.
        let owner = String(line[line.index(after: openParen) ..< closeParen]).trimmingCharacters(in: .whitespaces)
        if owner.isEmpty || owner == "Clone" || owner == localPlayerName { return }

        opponentHandsByName[owner] = detectedOppHand
        if owner == currentOpponent {
            currentOpponentHand = detectedOppHand
            if afterWatermark, let matchId = activeMatchId {
                let batch = getOrCreateMatchBatch(matchId: matchId, timestampMs: wallTimeMs)
                batch.opponentHand = detectedOppHand.rawValue
            }
        }
    }

    /// Parses authoritative Snapshot RoundScores JSON and reconciles single-point score deltas.
    private func parseSnapshotRoundScores(line: String, wallTimeMs: Int64, afterWatermark: Bool) {
        // Step 1: Parse the embedded JSON payload and verify MatchId and RoundScores exist.
        guard let jsonStart = line.firstIndex(of: "{") else { return }
        let jsonStr = String(line[jsonStart...])
        guard let data = jsonStr.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { return }

        let matchId = Self.jsonString(obj, "MatchId")?.trimmingCharacters(in: .whitespaces) ?? ""
        if matchId.isEmpty { return }
        guard let roundScoresArr = obj["RoundScores"] as? [[Any]], !roundScoresArr.isEmpty else { return }

        // Step 2: Map array slot 0/1 to local vs opponent, ignoring snapshots for matches without the local player.
        let playerIds = obj["PlayerIds"] as? [Any]
        let playerNames = obj["PlayerNames"] as? [Any]
        guard let localIdx = resolveLocalSnapshotIndex(playerIds: playerIds, playerNames: playerNames) else { return }
        let oppIdx = localIdx == 0 ? 1 : 0

        var formattedRounds: [String] = []
        var localSets = 0
        var oppSets = 0
        var totalLocalPts = 0
        var totalOppPts = 0

        for round in roundScoresArr {
            guard round.count >= 2 else { continue }
            let localPts = Self.anyInt(round[localIdx]) ?? 0
            let oppPts = Self.anyInt(round[oppIdx]) ?? 0
            totalLocalPts += localPts
            totalOppPts += oppPts
            if localPts == 0, oppPts == 0 { continue }
            formattedRounds.append("\(localPts)-\(oppPts)")
            if max(localPts, oppPts) >= 11, abs(localPts - oppPts) >= 2 {
                if localPts > oppPts { localSets += 1 } else { oppSets += 1 }
            }
        }

        // Step 3: If cumulative points advanced by exactly 1 while shots are buffered, close the point.
        let prevTotals = lastSnapshotPointTotalsByMatch[matchId] ?? (0, 0)
        let deltaLocal = totalLocalPts - prevTotals.0
        let deltaOpp = totalOppPts - prevTotals.1
        if matchId == activeMatchId,
           currentPointRole != nil,
           !pointLocalShots.isEmpty || pointLocalHitCount > 0 || pointOpponentHitCount > 0,
           deltaLocal >= 0,
           deltaOpp >= 0,
           (deltaLocal + deltaOpp) == 1
        {
            recordMatchPointOutcome(
                matchId: matchId,
                wallTimeMs: wallTimeMs,
                role: currentPointRole,
                localWon: deltaLocal == 1,
                afterWatermark: afterWatermark
            )
            resetActivePointState(afterWatermark: afterWatermark)
        }
        if totalLocalPts + totalOppPts >= prevTotals.0 + prevTotals.1 {
            lastSnapshotPointTotalsByMatch[matchId] = (totalLocalPts, totalOppPts)
        }

        if formattedRounds.isEmpty { return }

        // Step 4: Store formatted score text and update the post-watermark match batch.
        let scoreText = formattedRounds.joined(separator: ", ")
        let parsed = ParsedMatchScore(localSetsWon: localSets, opponentSetsWon: oppSets, roundScores: scoreText)
        snapshotScoresByMatch[matchId] = parsed

        if afterWatermark {
            let batch = getOrCreateMatchBatch(matchId: matchId, timestampMs: wallTimeMs)
            batch.localSetsWon = parsed.localSetsWon
            batch.opponentSetsWon = parsed.opponentSetsWon
            batch.roundScores = parsed.roundScores
            batch.hasSnapshotRoundScores = true
            batch.endedAtMs = max(batch.endedAtMs, wallTimeMs)
        }
    }

    /// Finds the local player's index (0 or 1) inside Snapshot PlayerIds/PlayerNames, or nil if the match excludes the local player.
    private func resolveLocalSnapshotIndex(playerIds: [Any]?, playerNames: [Any]?) -> Int? {
        if let playerIds, let localPlayerId {
            for (idx, val) in playerIds.enumerated() where Self.anyString(val) == localPlayerId {
                return idx
            }
        }
        if let playerNames, let localPlayerName {
            for (idx, val) in playerNames.enumerated() where Self.anyString(val) == localPlayerName {
                return idx
            }
        }
        let hasKnownLocal = localPlayerId != nil || localPlayerName != nil
        let hasSnapshotPlayers = !(playerIds?.isEmpty ?? true) || !(playerNames?.isEmpty ?? true)
        if hasKnownLocal, hasSnapshotPlayers {
            return nil
        }
        return 0
    }

    /// Parses one indented field line inside a multi-line `MyCollision:` log block.
    private func parseMyCollisionField(_ trimmed: String) {
        if trimmed.hasPrefix("position:") {
            myCollPos = Self.parseVec3(Self.substringAfter(trimmed, "position:"))
        } else if trimmed.hasPrefix("pongGameCollisionType:") {
            myCollType = Self.substringAfter(trimmed, "pongGameCollisionType:").trimmingCharacters(in: .whitespaces)
            finalizeMyCollision()
        }
    }

    /// Matches a completed `MyCollision:` block with its `postCollisionState` vectors and emits local or practice hits.
    private func finalizeMyCollision() {
        // Step 1: Close the MyCollision block and map HitA/HitB to local vs opposite hitter.
        inMyCollision = false
        guard let collType = myCollType else { return }
        let isLocalHit = (collType == "HitA" && tableSide == .sideA) ||
            (collType == "HitB" && tableSide == .sideB)
        let isOppositeHit = (collType == "HitB" && tableSide == .sideA) ||
            (collType == "HitA" && tableSide == .sideB)

        // Step 2: Join with the matching postCollisionState vectors within the same frame or 25ms window.
        guard let pos = myCollPos else { return }
        let hasMatchingPost = (pendingPostFrame == myCollFrame && pendingPostFrame >= 0) ||
            (pendingPostElapsedMs >= 0 && abs(pendingPostElapsedMs - myCollElapsedMs) <= 25)
        guard hasMatchingPost,
              let vel = pendingPostVel,
              let rRate = pendingPostRRate
        else { return }

        let afterWatermark = isAfterWatermark(wallTimeMs: myCollWallTimeMs, elapsedMs: myCollElapsedMs, frame: myCollFrame)

        // Step 3: Emit classified local shots (or record fallback contact) and track free-practice bot returns.
        if isLocalHit {
            if activeMatchId != nil && isMatchPointDead { return }
            let alreadyEmittedInEcho = (inEchoMachine || echoMachineBallActive) &&
                lastEmittedMyCollFrame == myCollFrame &&
                myCollFrame >= 0 &&
                abs(lastEmittedMyCollElapsedMs - myCollElapsedMs) <= 25
            if alreadyEmittedInEcho { return }
            pendingLocalPointResponse = nil
            let emitted = emitClassifiedShot(
                pos: pos,
                vel: vel,
                rRate: rRate,
                wallTimeMs: myCollWallTimeMs,
                elapsedMs: myCollElapsedMs,
                frame: myCollFrame,
                afterWatermark: afterWatermark
            )
            let tracked = emitted || recordUnclassifiedLocalMatchContact(pos: pos, vel: vel, elapsedMs: myCollElapsedMs, frame: myCollFrame)
            if tracked {
                lastEmittedMyCollElapsedMs = myCollElapsedMs
                lastEmittedMyCollFrame = myCollFrame
                lastEmittedMyCollPos = pos
            }
        } else if isOppositeHit, activeMatchId == nil, inFreePracticeRally {
            let sameAsMpOpp = (lastOppHitFrame == myCollFrame && myCollFrame >= 0 && abs(lastOppHitElapsedMs - myCollElapsedMs) <= 25)
            if !sameAsMpOpp, pos.y >= 0.20, vel.magnitude() >= 0.5, afterWatermark {
                freePracticeRallyShots += 1
                lastFreePracticeHitter = .opponent
                lastFreePracticeActivityElapsedMs = myCollElapsedMs
                lastFreePracticeActivityWallTimeMs = myCollWallTimeMs
            }
        }
    }

    /// Processes `[MPMatch]Sending ball hit to opponent:`, deduplicating against prior `MyCollision:` emissions.
    private func handleMpSendingHit(line: String, wallTimeMs: Int64, elapsedMs: Int64, frame: Int64, afterWatermark: Bool) {
        guard let (pos, vel, rRate) = Self.parseMpHitVectors(line) else { return }

        // Step 1: Skip if already emitted by MyCollision on the same frame or near-identical position.
        if lastEmittedMyCollFrame == frame, frame >= 0, abs(lastEmittedMyCollElapsedMs - elapsedMs) <= 25 {
            return
        }
        if let prevPos = lastEmittedMyCollPos,
           abs(lastEmittedMyCollElapsedMs - elapsedMs) <= 25,
           abs(prevPos.x - pos.x) < 0.05,
           abs(prevPos.z - pos.z) < 0.05
        {
            return
        }

        // Step 2: Clear speculative response on valid hits and emit the classified local shot.
        if activeMatchId != nil, isMatchPointDead { return }
        if pos.y >= 0.20, vel.magnitude() >= 0.5 {
            pendingLocalPointResponse = nil
        }
        if !emitClassifiedShot(
            pos: pos,
            vel: vel,
            rRate: rRate,
            wallTimeMs: wallTimeMs,
            elapsedMs: elapsedMs,
            frame: frame,
            afterWatermark: afterWatermark
        ) {
            _ = recordUnclassifiedLocalMatchContact(pos: pos, vel: vel, elapsedMs: elapsedMs, frame: frame)
        }
    }

    /// Processes `[MPMatch]Received ball hit from opponent:`, tracking opponent shots and rally streaks.
    private func handleMpReceivingHit(line: String, wallTimeMs: Int64, elapsedMs: Int64, frame: Int64, afterWatermark: Bool) {
        // Step 1: Ignore dead-ball events and validate physical hit vectors.
        if activeMatchId != nil && isMatchPointDead { return }
        guard let (pos, vel, rRate) = Self.parseMpReceiveVectors(line),
              pos.y >= 0.20,
              vel.magnitude() >= 0.2,
              hypot(vel.x, vel.z) >= 0.10
        else { return }

        // Step 2: Update point role, opponent hit counters, and live rally streak.
        pendingLocalPointResponse = nil
        lastOppHitElapsedMs = elapsedMs
        lastOppHitFrame = frame

        let isFirstOppShotOfPoint = pointLocalShots.isEmpty && pointLocalHitCount == 0 && pointOpponentHitCount == 0 && currentPointRole != .serve
        if currentPointRole == nil,
           pointLocalShots.isEmpty,
           pointLocalHitCount == 0,
           gameState == .prePoint || gameState == .postToss || gameState == .potentialStrictFaultHeight ||
           gameState == .postServiceHit || gameState == .postServiceBounce
        {
            currentPointRole = .receive
        }
        lastHitter = .opponent
        pointOpponentHitCount += 1
        lastOppShotElapsedMs = elapsedMs
        lastOppShotFrame = frame

        if afterWatermark {
            if activeMatchId != nil {
                currentRallyStreak += 1
                if currentRallyStreak > bestRallyStreak { bestRallyStreak = currentRallyStreak }
            }
        }

        // Step 3: In free practice, ignore spectator/third-party rallies and increment participated rally counters.
        guard let matchId = activeMatchId else {
            if tableSide == .spectator {
                return
            }
            if isRemoteBallMachineFeed(pos: pos, vel: vel) {
                pendingBallMachineFeedElapsedMs = elapsedMs
                return
            }
            if inFreePracticeRally, !freePracticeHasLocalHit, lastFreePracticeHitter == .opponent {
                // Two remote players are rallying without local participation; discard and reset streak.
                closeFreePracticeRally(afterWatermark: afterWatermark)
                if afterWatermark { currentRallyStreak = 0 }
                return
            }
            if inFreePracticeRally, afterWatermark {
                currentRallyStreak += 1
                if freePracticeHasLocalHit, currentRallyStreak > bestRallyStreak {
                    bestRallyStreak = currentRallyStreak
                }
                if vel.magnitude() >= 0.5 {
                    freePracticeRallyShots += 1
                    lastFreePracticeHitter = .opponent
                    lastFreePracticeActivityElapsedMs = elapsedMs
                    lastFreePracticeActivityWallTimeMs = wallTimeMs
                }
            }
            return
        }

        let oppSide: TableSide = switch tableSide {
        case .sideA: .sideB
        case .sideB: .sideA
        case .spectator: .spectator
        }
        let oppHand = currentOpponentHand ?? .right
        let oppGameState = isFirstOppShotOfPoint ? gameState : .postBounce
        guard let oppClassified = StrokeClassifier.classify(
            pos: pos,
            vel: vel,
            rRateDegPerSec: rRate,
            tableSide: oppSide,
            dominantHand: oppHand,
            gameState: oppGameState,
            deadzoneMeters: StrokeClassifier.defaultDeadzoneMeters
        ) else { return }

        pointOpponentShots.append(oppClassified)
        if afterWatermark {
            batchShots.append(BatchShotRecord(matchId: matchId, wallTimeMs: wallTimeMs, isLocal: false, shot: oppClassified))
        }
    }

    /// Classifies a local hit and records it in active point buffers, free-practice state, and `batchShots`.
    private func emitClassifiedShot(
        pos: Vec3,
        vel: Vec3,
        rRate: Vec3,
        wallTimeMs: Int64,
        elapsedMs: Int64,
        frame: Int64,
        afterWatermark: Bool
    ) -> Bool {
        // Step 1: Detect ball machine returns and warmup/free-hit serves before running StrokeClassifier.
        let effectiveHand = detectedHand ?? .right
        let isRecentMachineFeed = pendingBallMachineFeedElapsedMs >= 0 &&
            (100 ... 2500).contains(elapsedMs - pendingBallMachineFeedElapsedMs)
        let isBallMachineShot = activeMatchId == nil && (
            inSoloBallMachine ||
                inEchoMachine ||
                echoMachineBallActive ||
                ((activeLocalLauncher || !activeRemoteLaunchers.isEmpty) && isRecentMachineFeed) ||
                (isRecentMachineFeed && !inFreePracticeRally)
        )
        let isWarmupServe = !isBallMachineShot &&
            (gameState == .nullState || gameState == .prePoint) &&
            pendingMpTossElapsedMs >= 0 &&
            (100 ... 2500).contains(elapsedMs - pendingMpTossElapsedMs)

        guard let classified = StrokeClassifier.classify(
            pos: pos,
            vel: vel,
            rRateDegPerSec: rRate,
            tableSide: tableSide,
            dominantHand: effectiveHand,
            gameState: gameState,
            deadzoneMeters: StrokeClassifier.defaultDeadzoneMeters,
            isServeOverride: isWarmupServe,
            isBallMachineOverride: isBallMachineShot
        ) else { return false }

        pendingMpTossElapsedMs = -1
        pendingBallMachineFeedElapsedMs = -1

        if classified.isBallMachine {
            if inFreePracticeRally {
                closeFreePracticeRally(afterWatermark: afterWatermark)
            }
            if afterWatermark {
                currentRallyStreak = 0
                batchShots.append(BatchShotRecord(matchId: nil, wallTimeMs: wallTimeMs, isLocal: true, shot: classified))
            }
            return true
        }

        // Step 2: Update active-point shot buffers and hitter tracking (resetting buffers on serves).
        if classified.isServe {
            pointLocalShots.removeAll()
            pointOpponentShots.removeAll()
            pointLocalHitCount = 1
            pointOpponentHitCount = 0
            currentPointRole = .serve
            if activeMatchId == nil, !inFreePracticeRally || freePracticeRallyShots > 0 {
                startFreePracticeRally(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, afterWatermark: afterWatermark)
            }
        } else {
            pointLocalHitCount += 1
        }
        pointLocalShots.append(classified)
        lastHitter = .local
        lastLocalShotElapsedMs = elapsedMs
        lastLocalShotFrame = frame

        if !afterWatermark { return true }

        // Step 3: Advance free-practice rally length (accounting for mirror mode) and live rally streak.
        if activeMatchId == nil, inFreePracticeRally {
            if inMirrorPractice,
               !classified.isServe,
               lastFreePracticeHitter == .local,
               freePracticeRallyShots >= 1,
               lastFreePracticeActivityElapsedMs >= 0,
               (Self.mirrorMinReturnMs ... Self.freePracticeIdleTimeoutMs).contains(elapsedMs - lastFreePracticeActivityElapsedMs)
            {
                freePracticeRallyShots += 1
            }
            freePracticeRallyShots += 1
            freePracticeHasLocalHit = true
            lastFreePracticeHitter = .local
            lastFreePracticeActivityElapsedMs = elapsedMs
            lastFreePracticeActivityWallTimeMs = wallTimeMs
        }

        if classified.isServe {
            currentRallyStreak = 1
        } else {
            currentRallyStreak += 1
        }
        if currentRallyStreak > bestRallyStreak { bestRallyStreak = currentRallyStreak }

        // Step 4: Append the shot to the pending batch for `drainOutput()`.
        batchShots.append(BatchShotRecord(matchId: activeMatchId, wallTimeMs: wallTimeMs, isLocal: true, shot: classified))
        return true
    }

    /// Tracks local match paddle contacts that failed full classification (e.g. mishits) so shot counts remain accurate.
    private func recordUnclassifiedLocalMatchContact(pos: Vec3, vel: Vec3, elapsedMs: Int64, frame: Int64) -> Bool {
        if activeMatchId == nil || pos.y < 0.20 || vel.magnitude() < 0.2 {
            return false
        }
        pendingLocalPointResponse = nil
        let isServeContact = pointLocalHitCount == 0 &&
            pointOpponentHitCount == 0 &&
            (currentPointRole == .serve ||
                gameState == .postToss ||
                gameState == .potentialStrictFaultHeight ||
                gameState == .postServiceHit ||
                (pendingMpTossElapsedMs >= 0 && (0 ... 2500).contains(elapsedMs - pendingMpTossElapsedMs)))
        if isServeContact {
            currentPointRole = .serve
        }
        pendingMpTossElapsedMs = -1
        pointLocalHitCount += 1
        lastHitter = .local
        lastLocalShotElapsedMs = elapsedMs
        lastLocalShotFrame = frame
        return true
    }

    /// Parses inbound server JSON envelopes for Authenticated user info and MatchCreated/MatchFinished lifecycle events.
    private func handleInboundServerJson(line: String, wallTimeMs: Int64, afterWatermark: Bool) {
        // Step 1: Deserialize the JSON payload from the inbound server message line.
        guard let idx = line.firstIndex(of: "{") else { return }
        let jsonStr = String(line[idx...])
        guard let data = jsonStr.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { return }

        let dataArr = obj["data"] as? [[String: Any]]
        let firstDataObj = dataArr?.first

        // Step 2: Extract local player ID and username if this is an Authenticated response.
        let authPayload: [String: Any]? = if Self.jsonString(firstDataObj, "response") == "Authenticated" {
            firstDataObj
        } else if Self.jsonString(obj, "response") == "Authenticated" {
            obj
        } else {
            nil
        }

        if let authPayload {
            if let user = authPayload["user"] as? [String: Any] {
                if let id = Self.nonEmpty(Self.jsonString(user, "Id")) ?? Self.nonEmpty(Self.jsonString(user, "id")) {
                    localPlayerId = id
                }
                if let name = Self.nonEmpty(Self.jsonString(user, "UserName")) ?? Self.nonEmpty(Self.jsonString(user, "userName")) {
                    localPlayerName = name
                }
            }
            return
        }

        // Step 3: Filter for MatchCreated, MatchFinished, or Completed match Responses and identify players.
        let key = Self.jsonString(obj, "key") ?? ""
        let msgType = Self.jsonString(obj, "msgType") ?? ""
        let isCompletedMatchResponse = msgType == "Response" &&
            firstDataObj != nil &&
            Self.jsonString(firstDataObj, "State") == "Completed" &&
            firstDataObj?["Rounds"] != nil

        if key != "MatchCreated", key != "MatchFinished", !isCompletedMatchResponse { return }
        guard let matchObj = firstDataObj ?? (obj["data"] as? [String: Any]),
              let matchId = Self.nonEmpty(Self.jsonString(matchObj, "Id"))
        else { return }

        let ranked = (Self.jsonString(matchObj, "Ranked") ?? "").caseInsensitiveCompare("True") == .orderedSame
        let winnerSide = Self.jsonInt(matchObj, "Winner") ?? -1
        let players = matchObj["Players"] as? [[String: Any]] ?? []

        var oppName = "Opponent"
        var oppElo: String?
        var localTeam = -1

        for (i, p) in players.enumerated() {
            let pName = Self.nonEmpty(Self.jsonString(p, "userName"))
                ?? Self.nonEmpty(Self.jsonString(p, "UserName"))
                ?? Self.nonEmpty(Self.jsonString(p, "censoredName"))
                ?? ""
            let pId = Self.nonEmpty(Self.jsonString(p, "userId"))
                ?? Self.nonEmpty(Self.jsonString(p, "UserId"))
                ?? Self.nonEmpty(Self.jsonString(p, "Id"))
                ?? Self.nonEmpty(Self.jsonString(p, "id"))
                ?? ""
            let pElo = Self.nonEmpty(Self.jsonString(p, "CurrentELO"))
                ?? Self.nonEmpty(Self.jsonString(p, "currentELO"))
                ?? Self.nonEmpty(Self.jsonString(p, "ELO"))
            let pTeam = Self.jsonInt(p, "Team") ?? i
            let isLocal = (localPlayerId != nil && pId == localPlayerId) ||
                (localPlayerName != nil && pName == localPlayerName)
            if isLocal {
                localTeam = pTeam
            } else if !pName.isEmpty {
                oppName = pName
                oppElo = pElo
            }
        }

        if localTeam < 0, let localPlayerId {
            if Self.jsonString(matchObj, "HomeUserId") == localPlayerId {
                localTeam = 0
            } else if Self.jsonString(matchObj, "AwayUserId") == localPlayerId {
                localTeam = 1
            }
        }

        // Step 3b: Ignore third-party matches in custom rooms when the local player is known and absent.
        let knowsLocalPlayer = localPlayerId != nil || localPlayerName != nil
        let hasMatchParticipants = !players.isEmpty ||
            Self.nonEmpty(Self.jsonString(matchObj, "HomeUserId")) != nil ||
            Self.nonEmpty(Self.jsonString(matchObj, "AwayUserId")) != nil
        if knowsLocalPlayer, hasMatchParticipants, localTeam < 0 {
            return
        }

        let isLocalHome: Bool = if let localPlayerId, Self.jsonString(matchObj, "HomeUserId") == localPlayerId {
            true
        } else if let localPlayerId, Self.jsonString(matchObj, "AwayUserId") == localPlayerId {
            false
        } else {
            localTeam != 1
        }

        let detectedOppHand = opponentHandsByName[oppName]

        // Step 4: Open a new match session on MatchCreated, or finalize outcome/scores on MatchFinished.
        if key == "MatchCreated" {
            confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: true)
            closeFreePracticeRally(afterWatermark: afterWatermark)
            inMirrorPractice = false
            inSoloBallMachine = false
            inEchoMachine = false
            echoMachineBallActive = false
            resetBallLauncherTracking()
            let startedAt: Int64
            if let existingStart = matchStartTimes[matchId] {
                startedAt = existingStart
            } else {
                matchStartTimes[matchId] = wallTimeMs
                startedAt = wallTimeMs
            }
            let effectiveStartedAt = batchMatches[matchId]?.startedAtMs ?? startedAt
            let matchBuckets = TimeBucketFormatter.fromEpochMillis(effectiveStartedAt, timeZone: timeZone)
            activeMatchId = matchId
            currentOpponent = oppName
            currentOpponentElo = oppElo
            currentOpponentHand = detectedOppHand
            gameState = .prePoint
            isMatchPointDead = true
            gameLogicHeld = false
            pendingLocalPointResponse = nil
            pendingMpTossElapsedMs = -1
            lastSnapshotPointTotalsByMatch[matchId] = (0, 0)
            resetActivePointState(afterWatermark: afterWatermark)

            if afterWatermark {
                let batch = getOrCreateMatchBatch(matchId: matchId, timestampMs: effectiveStartedAt)
                batch.localDate = matchBuckets.localDate
                batch.localWeek = matchBuckets.localWeek
                batch.localMonth = matchBuckets.localMonth
                batch.opponentName = oppName
                batch.opponentElo = oppElo ?? batch.opponentElo
                batch.opponentHand = detectedOppHand?.rawValue ?? batch.opponentHand
                batch.isRanked = ranked
                batch.startedAtMs = effectiveStartedAt
                batch.endedAtMs = max(batch.endedAtMs, wallTimeMs)
            }
        } else {
            let isWinner: Bool? = (winnerSide >= 0 && localTeam >= 0) ? (winnerSide == localTeam) : nil
            let startedAt: Int64 = if key == "MatchFinished" {
                matchStartTimes.removeValue(forKey: matchId) ?? batchMatches[matchId]?.startedAtMs ?? wallTimeMs
            } else {
                batchMatches[matchId]?.startedAtMs ?? wallTimeMs
            }
            let matchBuckets = TimeBucketFormatter.fromEpochMillis(startedAt, timeZone: timeZone)
            let fallbackScore: ParsedMatchScore? = if snapshotScoresByMatch[matchId] == nil {
                parseServerRoundsFallback(matchObj["Rounds"] as? [[String: Any]], isLocalHome: isLocalHome)
            } else {
                nil
            }
            let effectiveScore = snapshotScoresByMatch[matchId] ?? fallbackScore

            if afterWatermark {
                let existingInBatch = batchMatches[matchId]
                let batch = getOrCreateMatchBatch(matchId: matchId, timestampMs: startedAt)
                if existingInBatch == nil {
                    batch.localDate = matchBuckets.localDate
                    batch.localWeek = matchBuckets.localWeek
                    batch.localMonth = matchBuckets.localMonth
                }
                if !(oppName == "Opponent" && batch.opponentName != "Opponent" && !batch.opponentName.trimmingCharacters(in: .whitespaces).isEmpty) {
                    batch.opponentName = oppName
                }
                batch.opponentElo = oppElo ?? batch.opponentElo
                batch.opponentHand = detectedOppHand?.rawValue ?? batch.opponentHand
                batch.isRanked = ranked
                batch.isWinner = isWinner ?? batch.isWinner
                if let effectiveScore {
                    batch.localSetsWon = effectiveScore.localSetsWon
                    batch.opponentSetsWon = effectiveScore.opponentSetsWon
                    batch.roundScores = effectiveScore.roundScores
                    if snapshotScoresByMatch[matchId] != nil {
                        batch.hasSnapshotRoundScores = true
                    }
                }
                batch.endedAtMs = max(batch.endedAtMs, wallTimeMs)
            }

            if key == "MatchFinished", activeMatchId == matchId {
                confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: true)
                activeMatchId = nil
                currentOpponent = nil
                currentOpponentElo = nil
                currentOpponentHand = nil
                gameState = .nullState
                isMatchPointDead = false
                gameLogicHeld = false
                pendingLocalPointResponse = nil
                pendingMpTossElapsedMs = -1
                lastSnapshotPointTotalsByMatch.removeValue(forKey: matchId)
                resetActivePointState(afterWatermark: afterWatermark)
            }
        }
    }

    /// Builds a ParsedMatchScore from MatchFinished `Rounds` array when no Snapshot score was captured.
    private func parseServerRoundsFallback(_ roundsArr: [[String: Any]]?, isLocalHome: Bool) -> ParsedMatchScore? {
        guard let roundsArr, !roundsArr.isEmpty else { return nil }
        var formatted: [String] = []
        var localSets = 0
        var oppSets = 0
        for r in roundsArr {
            guard let home = Self.jsonInt(r, "HomeScore"),
                  let away = Self.jsonInt(r, "AwayScore")
            else { continue }
            let localPts = isLocalHome ? home : away
            let oppPts = isLocalHome ? away : home
            if localPts == 0, oppPts == 0 { continue }
            formatted.append("\(localPts)-\(oppPts)")
            if max(localPts, oppPts) >= 11, abs(localPts - oppPts) >= 2 {
                if localPts > oppPts { localSets += 1 } else { oppSets += 1 }
            }
        }
        if formatted.isEmpty { return nil }
        return ParsedMatchScore(localSetsWon: localSets, opponentSetsWon: oppSets, roundScores: formatted.joined(separator: ", "))
    }

    /// Returns the existing MutableMatchBatch for `matchId` or creates and registers a new one.
    private func getOrCreateMatchBatch(matchId: String, timestampMs: Int64) -> MutableMatchBatch {
        if let existing = batchMatches[matchId] {
            return existing
        }
        let startedAt = matchStartTimes[matchId] ?? timestampMs
        let buckets = TimeBucketFormatter.fromEpochMillis(startedAt, timeZone: timeZone)
        let snap = snapshotScoresByMatch[matchId]
        let created = MutableMatchBatch(
            matchId: matchId,
            localDate: buckets.localDate,
            localWeek: buckets.localWeek,
            localMonth: buckets.localMonth,
            opponentName: currentOpponent ?? "Opponent",
            opponentElo: currentOpponentElo,
            opponentHand: currentOpponentHand?.rawValue,
            localSetsWon: snap?.localSetsWon ?? 0,
            opponentSetsWon: snap?.opponentSetsWon ?? 0,
            roundScores: snap?.roundScores,
            hasSnapshotRoundScores: snap != nil,
            startedAtMs: startedAt,
            endedAtMs: timestampMs
        )
        batchMatches[matchId] = created
        batchMatchOrder.append(matchId)
        return created
    }

    /// Attributes a resolved point's win/loss across buffered shots, rally-length buckets, and point stats.
    private func recordMatchPointOutcome(
        matchId: String,
        wallTimeMs: Int64,
        role: PointRole?,
        localWon: Bool,
        afterWatermark: Bool
    ) {
        if !afterWatermark { return }
        let batch = getOrCreateMatchBatch(matchId: matchId, timestampMs: wallTimeMs)
        batch.endedAtMs = max(batch.endedAtMs, wallTimeMs)
        for localShot in pointLocalShots {
            batch.shotWinsDelta = batch.shotWinsDelta.withDecidedShot(localShot, won: localWon)
        }
        for oppShot in pointOpponentShots {
            batch.opponentShotWinsDelta = batch.opponentShotWinsDelta.withDecidedShot(oppShot, won: !localWon)
        }
        if let role {
            let isLocalServe = role == .serve
            let localHits = max(pointLocalShots.count, pointLocalHitCount)
            let totalShotCount = localHits + pointOpponentHitCount
            let receiverHitCount = isLocalServe ? pointOpponentHitCount : localHits
            batch.statsDelta = batch.statsDelta.withRallyLength(totalShotCount)
            batch.opponentStatsDelta = batch.opponentStatsDelta.withRallyLength(totalShotCount)
            batch.pointWinsDelta = batch.pointWinsDelta.withDecidedPoint(
                isLocalServe: isLocalServe,
                localWon: localWon,
                totalShotCount: totalShotCount,
                receiverHitCount: receiverHitCount
            )
        }
    }

    /// Clears per-point shot buffers, hit counts, and rally streak on point completion.
    private func resetActivePointState(afterWatermark: Bool) {
        currentPointRole = nil
        pointLocalShots.removeAll()
        pointOpponentShots.removeAll()
        pointLocalHitCount = 0
        pointOpponentHitCount = 0
        lastHitter = nil
        lastLocalShotElapsedMs = -1
        lastLocalShotFrame = -1
        lastOppShotElapsedMs = -1
        lastOppShotFrame = -1
        if afterWatermark {
            currentRallyStreak = 0
        }
    }

    /// Returns true for point responses that do not score a point (resets, lets, low tosses).
    private func isNonScoringResponse(_ resp: String) -> Bool {
        let lower = resp.lowercased()
        return lower == "reset" ||
            lower == "servicefault_tosslow" ||
            lower.hasPrefix("let") ||
            lower.hasPrefix("servicelet")
    }

    /// Determines whether the local player won a point given the GameLogic response, last hitter, and role.
    private func resolveLocalPointOutcome(resp: String, hitter: Hitter?, role: PointRole?) -> Bool? {
        let lower = resp.lowercased()
        if lower.hasPrefix("servicefault") {
            if role == .serve { return false }
            if role == .receive { return true }
            if let hitter { return hitter == .opponent }
            return nil
        }
        guard let hitter else { return nil }
        if lower.hasPrefix("senderwin") { return hitter == .local }
        if lower.hasPrefix("senderloss") { return hitter == .opponent }
        if lower.hasPrefix("receiverwin") { return hitter == .opponent }
        if lower.hasPrefix("receiverloss") { return hitter == .local }
        return nil
    }

    /// Returns true if `(wallTimeMs, elapsedMs, frame)` is strictly newer than the stored resume watermark.
    private func isAfterWatermark(wallTimeMs: Int64, elapsedMs: Int64, frame: Int64) -> Bool {
        if watermarkElapsedMs < 0 { return true }
        if wallTimeMs > watermarkWallTimeMs { return true }
        if wallTimeMs < watermarkWallTimeMs { return false }
        if elapsedMs > watermarkElapsedMs { return true }
        if elapsedMs < watermarkElapsedMs { return false }
        return frame > watermarkFrame
    }

    /// Clears active BallLauncherMesh and feed-arming state when leaving free-practice or entering a match.
    private func resetBallLauncherTracking() {
        activeLocalLauncher = false
        activeRemoteLaunchers.removeAll()
        remoteLauncherPositions.removeAll()
        pendingBallMachineFeedElapsedMs = -1
    }

    /// Detects and arms local/solo ball machine launches from Sending ball toss so they never trigger serve overrides.
    private func handlePossibleBallMachineToss(
        pos: Vec3?,
        vel: Vec3?,
        elapsedMs: Int64,
        afterWatermark: Bool
    ) -> Bool {
        if activeMatchId != nil { return false }
        guard let pos, let vel, pos.y >= 0.20, vel.magnitude() >= 1.0 else {
            return inSoloBallMachine
        }
        let isOppositeSide = (tableSide == .sideA && pos.z > 0.20) ||
            (tableSide == .sideB && pos.z < -0.20)
        let isDirectedAtLocal = (tableSide == .sideA && vel.z < -0.50) ||
            (tableSide == .sideB && vel.z > 0.50)
        let horizSpeed = hypot(vel.x, vel.z)
        let isMachineLaunch = inSoloBallMachine ||
            (activeLocalLauncher && (horizSpeed >= 2.0 || isOppositeSide)) ||
            (isOppositeSide && isDirectedAtLocal && horizSpeed >= 2.0)
        if !isMachineLaunch { return false }

        pendingMpTossElapsedMs = -1
        if inFreePracticeRally {
            closeFreePracticeRally(afterWatermark: afterWatermark)
        }
        if tableSide != .spectator, isDirectedAtLocal || inSoloBallMachine {
            pendingBallMachineFeedElapsedMs = elapsedMs
        }
        return true
    }

    /// Identifies incoming feeds from a remote `BallLauncherMesh(<owner>)` aimed at the local player's side.
    private func isRemoteBallMachineFeed(pos: Vec3, vel: Vec3) -> Bool {
        if activeRemoteLaunchers.isEmpty || tableSide == .spectator { return false }
        let isOppositeSide = (tableSide == .sideA && pos.z > 0.50) ||
            (tableSide == .sideB && pos.z < -0.50)
        let isDirectedAtLocal = (tableSide == .sideA && vel.z < -0.50) ||
            (tableSide == .sideB && vel.z > 0.50)
        if !isOppositeSide || !isDirectedAtLocal { return false }
        let nearLauncher = remoteLauncherPositions.values.contains { lp in
            hypot(Double(pos.x - lp.x), Double(pos.z - lp.z)) <= 0.60
        }
        return nearLauncher || !inFreePracticeRally
    }

    /// Fast pre-filter checking whether a log line contains any marker processed by the parser.
    private func isRelevantLine(_ line: String) -> Bool {
        line.contains("[MPMatch]") ||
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

    /// Parsed header fields (`[MM/dd/yyyy HH:mm:ss][elapsedMs,frame]`) from a log line.
    private struct LinePrefix {
        /// Wall-clock timestamp in epoch milliseconds.
        let wallTimeMs: Int64
        /// Elapsed milliseconds since session start, or -1 if absent.
        let elapsedMs: Int64
        /// Game frame index, or -1 if absent.
        let frame: Int64
    }

    /// Extracts wall timestamp, elapsed ms, and frame index from a bracketed log line prefix.
    private func parsePrefix(_ line: String) -> LinePrefix? {
        guard line.hasPrefix("["),
              let firstClose = line.firstIndex(of: "]"),
              firstClose > line.index(after: line.startIndex)
        else { return nil }

        let tsStr = String(line[line.index(after: line.startIndex) ..< firstClose])
        guard let wallDate = lineTimestampFormatter.date(from: tsStr) else { return nil }
        let wallTimeMs = Int64(wallDate.timeIntervalSince1970 * 1000.0)

        var elapsedMs: Int64 = -1
        var frame: Int64 = -1
        let nextIdx = line.index(after: firstClose)
        if nextIdx < line.endIndex, line[nextIdx] == "[" {
            let afterSecondOpen = line.index(after: nextIdx)
            if afterSecondOpen < line.endIndex,
               let secondClose = line[afterSecondOpen...].firstIndex(of: "]"),
               secondClose > afterSecondOpen
            {
                let inner = line[afterSecondOpen ..< secondClose]
                if let comma = inner.firstIndex(of: ",") {
                    elapsedMs = Int64(inner[..<comma]) ?? -1
                    frame = Int64(inner[inner.index(after: comma)...]) ?? -1
                }
            }
        }
        return LinePrefix(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, frame: frame)
    }

    /// Maps raw GameLogic state strings to GameState enum cases.
    private static func parseGameState(_ raw: String?) -> GameState {
        switch raw {
        case "PrePoint": .prePoint
        case "PostToss": .postToss
        case "PotentialStrictFaultHeight": .potentialStrictFaultHeight
        case "PostServiceHit", "PostServiceStrictHitHeight": .postServiceHit
        case "PostServiceBounce", "PostServiceStrictBounceHeight", "PotentialLet": .postServiceBounce
        case "PostHit": .postHit
        case "PostBounce": .postBounce
        default: .nullState
        }
    }

    /// Parses `pos:(...) vel:(...) rRate:(...)` vectors from a physics postCollisionState line.
    private static func parseStateVectors(_ line: String) -> (Vec3, Vec3, Vec3)? {
        guard let pos = extractParenVec(line, marker: "pos:("),
              let vel = extractParenVec(line, marker: "vel:("),
              let rRate = extractParenVec(line, marker: "rRate:(")
        else { return nil }
        return (pos, vel, rRate)
    }

    /// Parses `p:(...) v:(...) r:(...)` vectors from an outgoing MPMatch ball hit line.
    private static func parseMpHitVectors(_ line: String) -> (Vec3, Vec3, Vec3)? {
        guard let pos = extractParenVec(line, marker: "p:("),
              let vel = extractParenVec(line, marker: "v:("),
              let rRate = extractParenVec(line, marker: "r:(")
        else { return nil }
        return (pos, vel, rRate)
    }

    /// Parses position, velocity, and spin vectors from an incoming MPMatch opponent hit line.
    private static func parseMpReceiveVectors(_ line: String) -> (Vec3, Vec3, Vec3)? {
        guard let pos = extractParenVec(line, marker: "pos:(") ?? extractParenVec(line, marker: "p:("),
              let vel = extractParenVec(line, marker: "vel:(") ?? extractParenVec(line, marker: "v:("),
              let rRate = extractParenVec(line, marker: "rrate:(")
              ?? extractParenVec(line, marker: "rRate:(")
              ?? extractParenVec(line, marker: "r:(")
        else { return nil }
        return (pos, vel, rRate)
    }

    /// Extracts a Vec3 enclosed in parentheses immediately following `marker`.
    private static func extractParenVec(_ text: String, marker: String) -> Vec3? {
        guard let range = text.range(of: marker) else { return nil }
        let start = range.upperBound
        guard let end = text[start...].firstIndex(of: ")"), end > start else { return nil }
        return parseVec3Raw(String(text[start ..< end]))
    }

    /// Parses a parenthesized `(x, y, z)` vector string.
    private static func parseVec3(_ raw: String) -> Vec3? {
        let trimmed = raw.trimmingCharacters(in: .whitespaces)
        guard trimmed.hasPrefix("("),
              let end = trimmed.firstIndex(of: ")"),
              end > trimmed.index(after: trimmed.startIndex)
        else { return nil }
        return parseVec3Raw(String(trimmed[trimmed.index(after: trimmed.startIndex) ..< end]))
    }

    /// Parses comma-separated `x,y,z` floats into a Vec3.
    private static func parseVec3Raw(_ csv: String) -> Vec3? {
        let parts = csv.split(separator: ",", omittingEmptySubsequences: false)
        guard parts.count == 3,
              let x = Float(parts[0].trimmingCharacters(in: .whitespaces)),
              let y = Float(parts[1].trimmingCharacters(in: .whitespaces)),
              let z = Float(parts[2].trimmingCharacters(in: .whitespaces))
        else { return nil }
        return Vec3(x: x, y: y, z: z)
    }

    /// Returns the substring following the first occurrence of `delimiter`, or empty string.
    private static func substringAfter(_ text: String, _ delimiter: String) -> String {
        guard let range = text.range(of: delimiter) else { return "" }
        return String(text[range.upperBound...])
    }

    /// Returns the substring preceding the first occurrence of `delimiter`, or the original string.
    private static func substringBefore(_ text: String, _ delimiter: String) -> String {
        guard let range = text.range(of: delimiter) else { return text }
        return String(text[..<range.lowerBound])
    }

    /// Returns `str` if non-nil and non-empty, otherwise nil.
    private static func nonEmpty(_ str: String?) -> String? {
        guard let str, !str.isEmpty else { return nil }
        return str
    }

    /// Safely extracts a string representation for `key` from a JSON dictionary.
    private static func jsonString(_ dict: [String: Any]?, _ key: String) -> String? {
        guard let val = dict?[key] else { return nil }
        return anyString(val)
    }

    /// Safely extracts an integer value for `key` from a JSON dictionary.
    private static func jsonInt(_ dict: [String: Any]?, _ key: String) -> Int? {
        guard let val = dict?[key] else { return nil }
        return anyInt(val)
    }

    /// Converts heterogeneous JSON values (String, NSNumber, Bool) into String.
    private static func anyString(_ val: Any) -> String? {
        if val is NSNull { return nil }
        if let str = val as? String { return str }
        if let num = val as? NSNumber {
            if CFGetTypeID(num) == CFBooleanGetTypeID() {
                return num.boolValue ? "True" : "False"
            }
            return num.stringValue
        }
        return nil
    }

    /// Converts heterogeneous JSON numeric or numeric-string values into Int.
    private static func anyInt(_ val: Any) -> Int? {
        if val is NSNull { return nil }
        if let i = val as? Int { return i }
        if let num = val as? NSNumber {
            if CFGetTypeID(num) == CFBooleanGetTypeID() { return nil }
            return num.intValue
        }
        if let str = val as? String {
            return Int(str.trimmingCharacters(in: .whitespaces))
        }
        return nil
    }
}
