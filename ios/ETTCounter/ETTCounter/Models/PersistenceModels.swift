import Foundation
import SwiftData

/// SwiftData record tracking incremental byte-offset ingestion state per log file.
@Model
final class IngestedFileRecord {
    /// Unique log filename on the Quest HTTP server.
    @Attribute(.unique) var fileName: String
    /// Parsed start timestamp (epoch ms) from the log filename.
    var fileStartTimeMs: Int64
    /// Last processed UTF-8 byte offset for incremental tailing.
    var lastByteOffset: Int64
    /// Last observed log wall-clock timestamp in epoch ms.
    var lastWallTimeMs: Int64
    /// Last observed log elapsed time counter in milliseconds.
    var lastElapsedMs: Int64
    /// Last observed game frame number from log headers.
    var lastFrame: Int64
    /// Raw DominantHand value carried across file resume boundaries.
    var lastPaddleHand: String?
    /// Raw TableSide value carried across file resume boundaries.
    var lastTableSide: String?
    /// Whether this historical log file has been marked complete.
    var isFinalized: Bool
    /// Timestamp (epoch ms) when this record was last persisted.
    var updatedAtMs: Int64
    /// Local player user ID discovered from authentication or match logs.
    var lastLocalPlayerId: String?
    /// Local player display name discovered from authentication or match logs.
    var lastLocalPlayerName: String?
    /// Match ID still open at the end of the previous chunk, if any.
    var activeMatchId: String?
    /// Opponent name for an in-progress match across incremental chunks.
    var activeOpponent: String?
    /// Opponent ELO string for an in-progress match.
    var activeOpponentElo: String?
    /// Opponent hand string for an in-progress match.
    var activeOpponentHand: String?

    /// Creates a new SwiftData record from an immutable snapshot.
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

    /// Updates all mutable cursor fields from an updated parser snapshot.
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

    /// Exports a Sendable value snapshot for background parsing.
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

/// SwiftData record storing aggregated free-practice statistics for a single calendar day.
@Model
final class FreePracticeDayRecord {
    /// Unique calendar date key (`yyyy-MM-dd`).
    @Attribute(.unique) var localDate: String
    /// ISO week key (`yyyy-Www`) for weekly rollups.
    var localWeek: String
    /// Month key (`yyyy-MM`) for monthly rollups.
    var localMonth: String
    /// JSON-encoded SessionStats blob.
    var statsData: Data

    /// Creates a daily free-practice record with encoded SessionStats.
    init(localDate: String, localWeek: String, localMonth: String, stats: SessionStats) {
        self.localDate = localDate
        self.localWeek = localWeek
        self.localMonth = localMonth
        statsData = (try? JSONEncoder().encode(stats)) ?? Data()
    }

    /// Decoded or re-encoded SessionStats payload for this day.
    var stats: SessionStats {
        get {
            (try? JSONDecoder().decode(SessionStats.self, from: statsData)) ?? SessionStats()
        }
        set {
            statsData = (try? JSONEncoder().encode(newValue)) ?? Data()
        }
    }

    /// Converts the database record into a lightweight summary row for UI rendering.
    func toSummaryRow() -> FreePracticeSummaryRow {
        FreePracticeSummaryRow(localDate: localDate, stats: stats)
    }
}

/// SwiftData record persisting metadata, shot stats, and win-rate breakdowns for a single match.
@Model
final class MatchRecord {
    /// Unique match identifier from Eleven Table Tennis server JSON.
    @Attribute(.unique) var matchId: String
    /// Local calendar date key (`yyyy-MM-dd`) when the match started.
    var localDate: String
    /// ISO week key (`yyyy-MM-dd` mapped to `yyyy-Www`).
    var localWeek: String
    /// Calendar month key (`yyyy-MM`).
    var localMonth: String
    /// Opponent display username.
    var opponentName: String
    /// Opponent ELO rating at match start, if logged.
    var opponentElo: String?
    /// Raw DominantHand of the opponent if detected from their ball hits.
    var opponentHand: String?
    /// True when the match is ranked; false for unranked/friendly matches.
    var isRanked: Bool
    /// Match outcome (`true` win, `false` loss, `nil` undecided/aborted).
    var isWinner: Bool?
    /// Number of sets won by the local player.
    var localSetsWon: Int
    /// Number of sets won by the opponent.
    var opponentSetsWon: Int
    /// True when zero sets were completed or the match ended incomplete/forfeited.
    var isInvalid: Bool { isIncomplete || (localSetsWon == 0 && opponentSetsWon == 0) }
    /// Formatted per-set score string (e.g. "11-8, 9-11, 11-6").
    var roundScores: String?
    /// Match start time in epoch milliseconds.
    var startedAtMs: Int64
    /// Match end (or latest activity) time in epoch milliseconds.
    var endedAtMs: Int64
    /// Whether the user marked this match as saved in their collection.
    var isCollected: Bool = false
    /// Whether this match is a doubles match (4 players).
    var isDoubles: Bool = false
    /// Best-of set count reported by match snapshots, if known.
    var bestOf: Int?
    /// True when the match ended incomplete or forfeited before either side clinched.
    var isIncomplete: Bool = false
    /// JSON-encoded array of DoublesPlayerStats for doubles matches.
    var doublesPlayersData: Data?
    /// JSON-encoded SessionStats for the local player.
    var statsData: Data
    /// JSON-encoded PointWinStats for the local player.
    var pointWinsData: Data
    /// JSON-encoded ShotCategoryWinStats for the local player.
    var shotWinsData: Data
    /// JSON-encoded SessionStats for the opponent.
    var opponentStatsData: Data
    /// JSON-encoded ShotCategoryWinStats for the opponent.
    var opponentShotWinsData: Data

    /// Initializes a persisted match record and encodes its five stats payloads as JSON.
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
        isCollected: Bool = false,
        isDoubles: Bool = false,
        bestOf: Int? = nil,
        isIncomplete: Bool = false,
        doublesPlayers: [DoublesPlayerStats] = [],
        stats: SessionStats,
        pointWins: PointWinStats,
        shotWins: ShotCategoryWinStats,
        opponentStats: SessionStats,
        opponentShotWins: ShotCategoryWinStats
    ) {
        // Step 1: Store scalar metadata fields.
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
        self.isCollected = isCollected
        self.isDoubles = isDoubles
        self.bestOf = bestOf
        self.isIncomplete = isIncomplete
        // Step 2: Encode local and opponent statistical structs into JSON Data blobs.
        let encoder = JSONEncoder()
        doublesPlayersData = doublesPlayers.isEmpty ? nil : (try? encoder.encode(doublesPlayers))
        statsData = (try? encoder.encode(stats)) ?? Data()
        pointWinsData = (try? encoder.encode(pointWins)) ?? Data()
        shotWinsData = (try? encoder.encode(shotWins)) ?? Data()
        opponentStatsData = (try? encoder.encode(opponentStats)) ?? Data()
        opponentShotWinsData = (try? encoder.encode(opponentShotWins)) ?? Data()
    }

    /// Decoded or re-encoded local player shot statistics.
    var stats: SessionStats {
        get { (try? JSONDecoder().decode(SessionStats.self, from: statsData)) ?? SessionStats() }
        set { statsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    /// Decoded or re-encoded point-outcome statistics (serve/receive/rally length).
    var pointWins: PointWinStats {
        get { (try? JSONDecoder().decode(PointWinStats.self, from: pointWinsData)) ?? PointWinStats() }
        set { pointWinsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    /// Decoded or re-encoded shot-category win statistics for the local player.
    var shotWins: ShotCategoryWinStats {
        get { (try? JSONDecoder().decode(ShotCategoryWinStats.self, from: shotWinsData)) ?? ShotCategoryWinStats() }
        set { shotWinsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    /// Decoded or re-encoded shot statistics for the opponent.
    var opponentStats: SessionStats {
        get { (try? JSONDecoder().decode(SessionStats.self, from: opponentStatsData)) ?? SessionStats() }
        set { opponentStatsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    /// Decoded or re-encoded shot-category win statistics for the opponent.
    var opponentShotWins: ShotCategoryWinStats {
        get { (try? JSONDecoder().decode(ShotCategoryWinStats.self, from: opponentShotWinsData)) ?? ShotCategoryWinStats() }
        set { opponentShotWinsData = (try? JSONEncoder().encode(newValue)) ?? Data() }
    }

    /// Decoded or re-encoded per-player doubles statistics array.
    var doublesPlayers: [DoublesPlayerStats] {
        get {
            guard let data = doublesPlayersData else { return [] }
            return (try? JSONDecoder().decode([DoublesPlayerStats].self, from: data)) ?? []
        }
        set {
            doublesPlayersData = newValue.isEmpty ? nil : (try? JSONEncoder().encode(newValue))
        }
    }

    /// Projects the persisted match into an immutable MatchSummaryRow with both POV win rates.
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
            isCollected: isCollected,
            isDoubles: isDoubles,
            bestOf: bestOf,
            isIncomplete: isIncomplete,
            doublesPlayers: doublesPlayers,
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
