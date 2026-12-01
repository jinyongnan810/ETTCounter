import Foundation

nonisolated struct ParserOutput: Sendable {
    let freePracticeDeltas: [FreePracticeDayDelta]
    let matchUpdates: [MatchBatchUpdate]
    let newlyIngestedShotCount: Int
    let appVersion: String?
    let localPlayerName: String?
    let localPlayerId: String?
    let detectedHand: DominantHand?
    let tableSide: TableSide
    let activeMatchId: String?
    let currentOpponent: String?
    let currentOpponentElo: String?
    let currentOpponentHand: DominantHand?
    let currentRallyStreak: Int
    let bestRallyStreak: Int
    let lastWallTimeMs: Int64
    let lastElapsedMs: Int64
    let lastFrame: Int64
    let closedFileSeen: Bool
}

final nonisolated class EttLogParser {
    private let fileName: String
    private let fileStartTimeMs: Int64
    private let watermarkWallTimeMs: Int64
    private let watermarkElapsedMs: Int64
    private let watermarkFrame: Int64
    private let timeZone: TimeZone

    private var appVersion: String?
    private var localPlayerName: String?
    private var localPlayerId: String?
    private var detectedHand: DominantHand?
    private var tableSide: TableSide
    private var gameState: GameState = .nullState

    private var activeMatchId: String?
    private var currentOpponent: String?
    private var currentOpponentElo: String?
    private var currentOpponentHand: DominantHand?
    private var opponentHandsByName: [String: DominantHand] = [:]

    private var currentRallyStreak: Int = 0
    private var bestRallyStreak: Int = 0

    private var lastWallTimeMs: Int64
    private var lastElapsedMs: Int64 = 0
    private var lastFrame: Int64 = 0
    private var closedFileSeen: Bool = false

    private var pendingPostElapsedMs: Int64 = -1
    private var pendingPostFrame: Int64 = -1
    private var pendingPostPos: Vec3?
    private var pendingPostVel: Vec3?
    private var pendingPostRRate: Vec3?

    private var inMyCollision: Bool = false
    private var myCollElapsedMs: Int64 = -1
    private var myCollFrame: Int64 = -1
    private var myCollWallTimeMs: Int64
    private var myCollPos: Vec3?
    private var myCollType: String?

    private var lastEmittedMyCollElapsedMs: Int64 = -1
    private var lastEmittedMyCollFrame: Int64 = -1
    private var lastEmittedMyCollPos: Vec3?

    private var lastOppHitElapsedMs: Int64 = -1
    private var lastOppHitFrame: Int64 = -1

    private enum Hitter {
        case local
        case opponent
    }

    private enum PointRole {
        case serve
        case receive
    }

    private var lastHitter: Hitter?
    private var currentPointRole: PointRole?
    private var lastLocalShotElapsedMs: Int64 = -1
    private var lastLocalShotFrame: Int64 = -1
    private var lastOppShotElapsedMs: Int64 = -1
    private var lastOppShotFrame: Int64 = -1
    private var pendingMpTossElapsedMs: Int64 = -1
    private var matchStartTimes: [String: Int64] = [:]

    private var pointLocalShots: [ClassifiedShot] = []
    private var pointOpponentShots: [ClassifiedShot] = []
    private var pointLocalHitCount: Int = 0
    private var pointOpponentHitCount: Int = 0
    private var isMatchPointDead: Bool = false
    private var gameLogicHeld: Bool = false
    private var pendingLocalPointResponse: String?

    private var inFreePracticeRally: Bool = false
    private var freePracticeRallyShots: Int = 0
    private var freePracticeRallyWallTimeMs: Int64
    private var inMirrorPractice: Bool = false
    private var lastFreePracticeHitter: Hitter?
    private var lastFreePracticeActivityElapsedMs: Int64 = -1
    private var lastFreePracticeActivityWallTimeMs: Int64 = 0

    private static let freePracticeIdleTimeoutMs: Int64 = 6000
    private static let mirrorMinReturnMs: Int64 = 250

    private struct ParsedMatchScore {
        let localSetsWon: Int
        let opponentSetsWon: Int
        let roundScores: String?
    }

    private var snapshotScoresByMatch: [String: ParsedMatchScore] = [:]
    private var lastSnapshotPointTotalsByMatch: [String: (Int, Int)] = [:]

    private final class MutableMatchBatch {
        let matchId: String
        var localDate: String
        var localWeek: String
        var localMonth: String
        var opponentName: String
        var opponentElo: String?
        var opponentHand: String?
        var isRanked: Bool?
        var isWinner: Bool?
        var localSetsWon: Int = 0
        var opponentSetsWon: Int = 0
        var roundScores: String?
        var hasSnapshotRoundScores: Bool = false
        var startedAtMs: Int64
        var endedAtMs: Int64
        var statsDelta: SessionStats = .init()
        var pointWinsDelta: PointWinStats = .init()
        var shotWinsDelta: ShotCategoryWinStats = .init()
        var opponentStatsDelta: SessionStats = .init()
        var opponentShotWinsDelta: ShotCategoryWinStats = .init()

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

    private struct BatchShotRecord {
        let matchId: String?
        let wallTimeMs: Int64
        let isLocal: Bool
        var shot: ClassifiedShot
    }

    private var batchShots: [BatchShotRecord] = []
    private var batchFreePracticeRallies: [(TimeBuckets, Int)] = []
    private var batchMatches: [String: MutableMatchBatch] = [:]
    private var batchMatchOrder: [String] = []

    private let lineTimestampFormatter: DateFormatter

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

    func processLine(_ rawLine: String) {
        var line = rawLine
        while line.hasSuffix("\r") || line.hasSuffix("\n") {
            line.removeLast()
        }
        if line.isEmpty { return }

        if inMyCollision && (line.hasPrefix("\t") || line.hasPrefix(" ")) {
            parseMyCollisionField(line.trimmingCharacters(in: .whitespaces))
            return
        } else if inMyCollision {
            finalizeMyCollision()
        }

        if activeMatchId == nil, inFreePracticeRally, line.hasPrefix("["), let idlePrefix = parsePrefix(line) {
            checkFreePracticeIdleTimeout(wallTimeMs: idlePrefix.wallTimeMs, elapsedMs: idlePrefix.elapsedMs)
        }

        if !isRelevantLine(line) {
            return
        }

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
        } else if line.contains("OnEnable Trackable Prefab:") {
            if line.contains("SingleplayerMatchActivity") || line.contains("MultiplayerFreeHitActivity") {
                inMirrorPractice = false
            }
            if line.contains("Model(") {
                detectOpponentHandFromTrackable(line: line, wallTimeMs: wallTimeMs, afterWatermark: afterWatermark)
            }
        } else if line.contains("Disabling activity:") {
            if activeMatchId == nil, line.contains("MultiplayerFreeHitActivity") || line.contains("SingleplayerMatchActivity") {
                confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: true)
                closeFreePracticeRally(afterWatermark: afterWatermark)
            }
        } else if line.contains("MoveUserIntoPosition(") {
            let afterMarker = Self.substringAfter(line, "MoveUserIntoPosition(")
            let sideArg = Self.substringBefore(afterMarker, ")").trimmingCharacters(in: .whitespaces)
            switch sideArg {
            case "TableSideA": tableSide = .sideA
            case "TableSideB": tableSide = .sideB
            default: tableSide = .spectator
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
                    startFreePracticeRally(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, afterWatermark: afterWatermark)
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
            }
        } else if line.contains("[GameLogic]"), line.contains(": MyCollision:") {
            inMyCollision = true
            myCollElapsedMs = elapsedMs
            myCollFrame = frame
            myCollWallTimeMs = wallTimeMs
            myCollPos = nil
            myCollType = nil
        } else if line.contains("[MPMatch]Sending ball toss to opponent:") {
            if let tossVel = Self.extractParenVec(line, marker: "v:(") ?? Self.extractParenVec(line, marker: "vel:("),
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
                    startFreePracticeRally(wallTimeMs: wallTimeMs, elapsedMs: elapsedMs, afterWatermark: afterWatermark)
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

    func drainOutput() -> ParserOutput {
        if inMyCollision {
            finalizeMyCollision()
        }
        let drainAfterWatermark = isAfterWatermark(wallTimeMs: lastWallTimeMs, elapsedMs: lastElapsedMs, frame: lastFrame)
        confirmPendingLocalPointResponse(wallTimeMs: lastWallTimeMs, afterWatermark: drainAfterWatermark, force: false)

        var freePracticeByDate: [String: FreePracticeDayDelta] = [:]
        var freePracticeOrder: [String] = []
        var localShotCount = 0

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

    private func startFreePracticeRally(wallTimeMs: Int64, elapsedMs: Int64, afterWatermark: Bool) {
        if activeMatchId != nil { return }
        closeFreePracticeRally(afterWatermark: afterWatermark)
        inFreePracticeRally = true
        freePracticeRallyShots = 0
        freePracticeRallyWallTimeMs = wallTimeMs
        lastFreePracticeHitter = nil
        lastFreePracticeActivityElapsedMs = elapsedMs
        lastFreePracticeActivityWallTimeMs = wallTimeMs
    }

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

    private func closeFreePracticeRally(afterWatermark: Bool) {
        if inFreePracticeRally, freePracticeRallyShots >= 1, afterWatermark {
            let buckets = TimeBucketFormatter.fromEpochMillis(freePracticeRallyWallTimeMs, timeZone: timeZone)
            batchFreePracticeRallies.append((buckets, freePracticeRallyShots))
        }
        inFreePracticeRally = false
        freePracticeRallyShots = 0
        lastFreePracticeHitter = nil
        lastFreePracticeActivityElapsedMs = -1
        lastFreePracticeActivityWallTimeMs = 0
    }

    private func confirmPendingLocalPointResponse(wallTimeMs: Int64, afterWatermark: Bool, force: Bool) {
        guard let resp = pendingLocalPointResponse else { return }
        if !force, gameLogicHeld { return }
        if activeMatchId != nil, isMatchPointDead {
            pendingLocalPointResponse = nil
            return
        }
        finalizePointFromResponse(resp: resp, wallTimeMs: wallTimeMs, afterWatermark: afterWatermark)
    }

    private func finalizePointFromResponse(resp: String, wallTimeMs: Int64, afterWatermark: Bool) {
        pendingLocalPointResponse = nil
        if activeMatchId == nil {
            if resp == "Reset" {
                inFreePracticeRally = false
                freePracticeRallyShots = 0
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

    private func detectOpponentHandFromTrackable(line: String, wallTimeMs: Int64, afterWatermark: Bool) {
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

    private func parseSnapshotRoundScores(line: String, wallTimeMs: Int64, afterWatermark: Bool) {
        guard let jsonStart = line.firstIndex(of: "{") else { return }
        let jsonStr = String(line[jsonStart...])
        guard let data = jsonStr.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { return }

        let matchId = Self.jsonString(obj, "MatchId")?.trimmingCharacters(in: .whitespaces) ?? ""
        if matchId.isEmpty { return }
        guard let roundScoresArr = obj["RoundScores"] as? [[Any]], !roundScoresArr.isEmpty else { return }

        let playerIds = obj["PlayerIds"] as? [Any]
        let playerNames = obj["PlayerNames"] as? [Any]
        let localIdx = resolveLocalSnapshotIndex(playerIds: playerIds, playerNames: playerNames)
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

    private func resolveLocalSnapshotIndex(playerIds: [Any]?, playerNames: [Any]?) -> Int {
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
        return 0
    }

    private func parseMyCollisionField(_ trimmed: String) {
        if trimmed.hasPrefix("position:") {
            myCollPos = Self.parseVec3(Self.substringAfter(trimmed, "position:"))
        } else if trimmed.hasPrefix("pongGameCollisionType:") {
            myCollType = Self.substringAfter(trimmed, "pongGameCollisionType:").trimmingCharacters(in: .whitespaces)
            finalizeMyCollision()
        }
    }

    private func finalizeMyCollision() {
        inMyCollision = false
        guard let collType = myCollType else { return }
        let isLocalHit = (collType == "HitA" && tableSide == .sideA) ||
            (collType == "HitB" && tableSide == .sideB)
        let isOppositeHit = (collType == "HitB" && tableSide == .sideA) ||
            (collType == "HitA" && tableSide == .sideB)

        guard let pos = myCollPos else { return }
        let hasMatchingPost = (pendingPostFrame == myCollFrame && pendingPostFrame >= 0) ||
            (pendingPostElapsedMs >= 0 && abs(pendingPostElapsedMs - myCollElapsedMs) <= 25)
        guard hasMatchingPost,
              let vel = pendingPostVel,
              let rRate = pendingPostRRate
        else { return }

        let afterWatermark = isAfterWatermark(wallTimeMs: myCollWallTimeMs, elapsedMs: myCollElapsedMs, frame: myCollFrame)

        if isLocalHit {
            if activeMatchId != nil && isMatchPointDead { return }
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

    private func handleMpSendingHit(line: String, wallTimeMs: Int64, elapsedMs: Int64, frame: Int64, afterWatermark: Bool) {
        guard let (pos, vel, rRate) = Self.parseMpHitVectors(line) else { return }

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

    private func handleMpReceivingHit(line: String, wallTimeMs: Int64, elapsedMs: Int64, frame: Int64, afterWatermark: Bool) {
        if activeMatchId != nil && isMatchPointDead { return }
        guard let (pos, vel, rRate) = Self.parseMpReceiveVectors(line),
              pos.y >= 0.20,
              vel.magnitude() >= 0.2,
              hypot(vel.x, vel.z) >= 0.10
        else { return }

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
            currentRallyStreak += 1
            if currentRallyStreak > bestRallyStreak { bestRallyStreak = currentRallyStreak }
        }

        guard let matchId = activeMatchId else {
            if inFreePracticeRally, afterWatermark, vel.magnitude() >= 0.5 {
                freePracticeRallyShots += 1
                lastFreePracticeHitter = .opponent
                lastFreePracticeActivityElapsedMs = elapsedMs
                lastFreePracticeActivityWallTimeMs = wallTimeMs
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

    private func emitClassifiedShot(
        pos: Vec3,
        vel: Vec3,
        rRate: Vec3,
        wallTimeMs: Int64,
        elapsedMs: Int64,
        frame: Int64,
        afterWatermark: Bool
    ) -> Bool {
        let effectiveHand = detectedHand ?? .right
        let isWarmupServe = (gameState == .nullState || gameState == .prePoint) &&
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
            isServeOverride: isWarmupServe
        ) else { return false }

        pendingMpTossElapsedMs = -1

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

        batchShots.append(BatchShotRecord(matchId: activeMatchId, wallTimeMs: wallTimeMs, isLocal: true, shot: classified))
        return true
    }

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

    private func handleInboundServerJson(line: String, wallTimeMs: Int64, afterWatermark: Bool) {
        guard let idx = line.firstIndex(of: "{") else { return }
        let jsonStr = String(line[idx...])
        guard let data = jsonStr.data(using: .utf8),
              let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any]
        else { return }

        let dataArr = obj["data"] as? [[String: Any]]
        let firstDataObj = dataArr?.first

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

        let isLocalHome: Bool = if let localPlayerId, Self.jsonString(matchObj, "HomeUserId") == localPlayerId {
            true
        } else if let localPlayerId, Self.jsonString(matchObj, "AwayUserId") == localPlayerId {
            false
        } else {
            localTeam != 1
        }

        let detectedOppHand = opponentHandsByName[oppName]

        if key == "MatchCreated" {
            confirmPendingLocalPointResponse(wallTimeMs: wallTimeMs, afterWatermark: afterWatermark, force: true)
            closeFreePracticeRally(afterWatermark: afterWatermark)
            inMirrorPractice = false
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

    private func isNonScoringResponse(_ resp: String) -> Bool {
        let lower = resp.lowercased()
        return lower == "reset" ||
            lower == "servicefault_tosslow" ||
            lower.hasPrefix("let") ||
            lower.hasPrefix("servicelet")
    }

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

    private func isAfterWatermark(wallTimeMs: Int64, elapsedMs: Int64, frame: Int64) -> Bool {
        if watermarkElapsedMs < 0 { return true }
        if wallTimeMs > watermarkWallTimeMs { return true }
        if wallTimeMs < watermarkWallTimeMs { return false }
        if elapsedMs > watermarkElapsedMs { return true }
        if elapsedMs < watermarkElapsedMs { return false }
        return frame > watermarkFrame
    }

    private func isRelevantLine(_ line: String) -> Bool {
        line.contains("[MPMatch]") ||
            line.contains("[GameLogic]") ||
            line.contains("[Physics-BallCollisions]") ||
            line.contains("[RoomPosition]") ||
            line.contains("OnEnable Trackable Prefab:") ||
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

    private struct LinePrefix {
        let wallTimeMs: Int64
        let elapsedMs: Int64
        let frame: Int64
    }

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

    private static func parseStateVectors(_ line: String) -> (Vec3, Vec3, Vec3)? {
        guard let pos = extractParenVec(line, marker: "pos:("),
              let vel = extractParenVec(line, marker: "vel:("),
              let rRate = extractParenVec(line, marker: "rRate:(")
        else { return nil }
        return (pos, vel, rRate)
    }

    private static func parseMpHitVectors(_ line: String) -> (Vec3, Vec3, Vec3)? {
        guard let pos = extractParenVec(line, marker: "p:("),
              let vel = extractParenVec(line, marker: "v:("),
              let rRate = extractParenVec(line, marker: "r:(")
        else { return nil }
        return (pos, vel, rRate)
    }

    private static func parseMpReceiveVectors(_ line: String) -> (Vec3, Vec3, Vec3)? {
        guard let pos = extractParenVec(line, marker: "pos:(") ?? extractParenVec(line, marker: "p:("),
              let vel = extractParenVec(line, marker: "vel:(") ?? extractParenVec(line, marker: "v:("),
              let rRate = extractParenVec(line, marker: "rrate:(")
              ?? extractParenVec(line, marker: "rRate:(")
              ?? extractParenVec(line, marker: "r:(")
        else { return nil }
        return (pos, vel, rRate)
    }

    private static func extractParenVec(_ text: String, marker: String) -> Vec3? {
        guard let range = text.range(of: marker) else { return nil }
        let start = range.upperBound
        guard let end = text[start...].firstIndex(of: ")"), end > start else { return nil }
        return parseVec3Raw(String(text[start ..< end]))
    }

    private static func parseVec3(_ raw: String) -> Vec3? {
        let trimmed = raw.trimmingCharacters(in: .whitespaces)
        guard trimmed.hasPrefix("("),
              let end = trimmed.firstIndex(of: ")"),
              end > trimmed.index(after: trimmed.startIndex)
        else { return nil }
        return parseVec3Raw(String(trimmed[trimmed.index(after: trimmed.startIndex) ..< end]))
    }

    private static func parseVec3Raw(_ csv: String) -> Vec3? {
        let parts = csv.split(separator: ",", omittingEmptySubsequences: false)
        guard parts.count == 3,
              let x = Float(parts[0].trimmingCharacters(in: .whitespaces)),
              let y = Float(parts[1].trimmingCharacters(in: .whitespaces)),
              let z = Float(parts[2].trimmingCharacters(in: .whitespaces))
        else { return nil }
        return Vec3(x: x, y: y, z: z)
    }

    private static func substringAfter(_ text: String, _ delimiter: String) -> String {
        guard let range = text.range(of: delimiter) else { return "" }
        return String(text[range.upperBound...])
    }

    private static func substringBefore(_ text: String, _ delimiter: String) -> String {
        guard let range = text.range(of: delimiter) else { return text }
        return String(text[..<range.lowerBound])
    }

    private static func nonEmpty(_ str: String?) -> String? {
        guard let str, !str.isEmpty else { return nil }
        return str
    }

    private static func jsonString(_ dict: [String: Any]?, _ key: String) -> String? {
        guard let val = dict?[key] else { return nil }
        return anyString(val)
    }

    private static func jsonInt(_ dict: [String: Any]?, _ key: String) -> Int? {
        guard let val = dict?[key] else { return nil }
        return anyInt(val)
    }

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
