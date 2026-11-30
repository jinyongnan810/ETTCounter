import Foundation
import SwiftData

@Model
final class IngestedFileRecord {
    @Attribute(.unique) var fileName: String
    var fileStartTimeMs: Int64
    var lastByteOffset: Int64
    var lastWallTimeMs: Int64
    var lastElapsedMs: Int64
    var lastFrame: Int64
    var lastPaddleHand: String?
    var lastTableSide: String?
    var isFinalized: Bool
    var updatedAtMs: Int64
    var lastLocalPlayerId: String?
    var lastLocalPlayerName: String?
    var activeMatchId: String?
    var activeOpponent: String?
    var activeOpponentElo: String?
    var activeOpponentHand: String?

    init(snapshot: IngestedFileSnapshot) {
        fileName = snapshot.fileName
        fileStartTimeMs = snapshot.fileStartTimeMs
        lastByteOffset = snapshot.lastByteOffset
        lastWallTimeMs = snapshot.lastWallTimeMs
        lastElapsedMs = snapshot.lastElapsedMs
        lastFrame = snapshot.lastFrame
        lastPaddleHand = snapshot.lastPaddleHand
        lastTableSide = snapshot.lastTableSide
        isFinalized = snapshot.isFinalized
        updatedAtMs = snapshot.updatedAtMs
        lastLocalPlayerId = snapshot.lastLocalPlayerId
        lastLocalPlayerName = snapshot.lastLocalPlayerName
        activeMatchId = snapshot.activeMatchId
        activeOpponent = snapshot.activeOpponent
        activeOpponentElo = snapshot.activeOpponentElo
        activeOpponentHand = snapshot.activeOpponentHand
    }

    func apply(snapshot: IngestedFileSnapshot) {
        fileStartTimeMs = snapshot.fileStartTimeMs
        lastByteOffset = snapshot.lastByteOffset
        lastWallTimeMs = snapshot.lastWallTimeMs
        lastElapsedMs = snapshot.lastElapsedMs
        lastFrame = snapshot.lastFrame
        lastPaddleHand = snapshot.lastPaddleHand
        lastTableSide = snapshot.lastTableSide
        isFinalized = snapshot.isFinalized
        updatedAtMs = snapshot.updatedAtMs
        lastLocalPlayerId = snapshot.lastLocalPlayerId
        lastLocalPlayerName = snapshot.lastLocalPlayerName
        activeMatchId = snapshot.activeMatchId
        activeOpponent = snapshot.activeOpponent
        activeOpponentElo = snapshot.activeOpponentElo
        activeOpponentHand = snapshot.activeOpponentHand
    }

    func toSnapshot() -> IngestedFileSnapshot {
        IngestedFileSnapshot(
            fileName: fileName,
            fileStartTimeMs: fileStartTimeMs,
            lastByteOffset: lastByteOffset,
            lastWallTimeMs: lastWallTimeMs,
            lastElapsedMs: lastElapsedMs,
            lastFrame: lastFrame,
            lastPaddleHand: lastPaddleHand,
            lastTableSide: lastTableSide,
            isFinalized: isFinalized,
            updatedAtMs: updatedAtMs,
            lastLocalPlayerId: lastLocalPlayerId,
            lastLocalPlayerName: lastLocalPlayerName,
            activeMatchId: activeMatchId,
            activeOpponent: activeOpponent,
            activeOpponentElo: activeOpponentElo,
            activeOpponentHand: activeOpponentHand
        )
    }
}

@Model
final class FreePracticeDayRecord {
    @Attribute(.unique) var localDate: String
    var localWeek: String
    var localMonth: String
    var statsData: Data

    init(localDate: String, localWeek: String, localMonth: String, stats: SessionStats) {
        self.localDate = localDate
        self.localWeek = localWeek
        self.localMonth = localMonth
        statsData = (try? JSONEncoder().encode(stats)) ?? Data()
    }

    var stats: SessionStats {
        get {
            (try? JSONDecoder().decode(SessionStats.self, from: statsData)) ?? SessionStats()
        }
        set {
            statsData = (try? JSONEncoder().encode(newValue)) ?? Data()
        }
    }

    func toSummaryRow() -> FreePracticeSummaryRow {
        FreePracticeSummaryRow(localDate: localDate, stats: stats)
    }
}

@Model
final class MatchRecord {
    @Attribute(.unique) var matchId: String
    var localDate: String
    var localWeek: String
    var localMonth: String
    var opponentName: String
    var opponentElo: String?
    var opponentHand: String?
    var isRanked: Bool
    var isWinner: Bool?
    var localSetsWon: Int
    var opponentSetsWon: Int
    var roundScores: String?
    var startedAtMs: Int64
    var endedAtMs: Int64
    var statsData: Data
    var pointWinsData: Data
    var shotWinsData: Data
    var opponentStatsData: Data
    var opponentShotWinsData: Data

    init(
        matchId: String,
        localDate: String,
        localWeek: String,
        localMonth: String,
        opponentName: String,
        opponentElo: String?,
        opponentHand: String?,
        isRanked: Bool,
        isWinner: Bool?,
        localSetsWon: Int,
        opponentSetsWon: Int,
        roundScores: String?,
        startedAtMs: Int64,
        endedAtMs: Int64,
        stats: SessionStats,
        pointWins: PointWinStats,
        shotWins: ShotCategoryWinStats,
        opponentStats: SessionStats,
        opponentShotWins: ShotCategoryWinStats
    ) {
        self.matchId = matchId
        self.localDate = localDate
        self.localWeek = localWeek
        self.localMonth = localMonth
        self.opponentName = opponentName
        self.opponentElo = opponentElo
        self.opponentHand = opponentHand
        self.isRanked = isRanked
        self.isWinner = isWinner
        self.localSetsWon = localSetsWon
        self.opponentSetsWon = opponentSetsWon
        self.roundScores = roundScores
        self.startedAtMs = startedAtMs
        self.endedAtMs = endedAtMs
        let encoder = JSONEncoder()
        statsData = (try? encoder.encode(stats)) ?? Data()
        pointWinsData = (try? encoder.encode(pointWins)) ?? Data()
        shotWinsData = (try? encoder.encode(shotWins)) ?? Data()
        opponentStatsData = (try? encoder.encode(opponentStats)) ?? Data()
        opponentShotWinsData = (try? encoder.encode(opponentShotWins)) ?? Data()
    }

    var stats: SessionStats {
        get { (try? JSONDecoder().decode(SessionStats.self, from: statsData)) ?? SessionStats() }
        set { statsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    var pointWins: PointWinStats {
        get { (try? JSONDecoder().decode(PointWinStats.self, from: pointWinsData)) ?? PointWinStats() }
        set { pointWinsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    var shotWins: ShotCategoryWinStats {
        get { (try? JSONDecoder().decode(ShotCategoryWinStats.self, from: shotWinsData)) ?? ShotCategoryWinStats() }
        set { shotWinsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    var opponentStats: SessionStats {
        get { (try? JSONDecoder().decode(SessionStats.self, from: opponentStatsData)) ?? SessionStats() }
        set { opponentStatsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    var opponentShotWins: ShotCategoryWinStats {
        get { (try? JSONDecoder().decode(ShotCategoryWinStats.self, from: opponentShotWinsData)) ?? ShotCategoryWinStats() }
        set { opponentShotWinsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    func toSummaryRow() -> MatchSummaryRow {
        let s = stats
        let pw = pointWins
        let sw = shotWins
        let oppS = opponentStats
        let oppSw = opponentShotWins
        return MatchSummaryRow(
            matchId: matchId,
            localDate: localDate,
            opponentName: opponentName,
            opponentElo: opponentElo,
            opponentHand: opponentHand,
            isRanked: isRanked,
            isWinner: isWinner,
            localSetsWon: localSetsWon,
            opponentSetsWon: opponentSetsWon,
            roundScores: roundScores,
            startedAtMs: startedAtMs,
            endedAtMs: endedAtMs,
            stats: s,
            opponentStats: oppS,
            localWinRates: .fromAggregates(stats: s, pointWins: pw, shotWins: sw),
            opponentWinRates: .fromOpponentAggregates(
                matchStats: s,
                matchPointWins: pw,
                opponentStats: oppS,
                opponentShotWins: oppSw
            )
        )
    }
}
