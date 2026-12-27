import Foundation

/// Distributes rounded integer percentages across mutually exclusive counts so non-empty shares always sum to 100.
nonisolated func computeNormalizedPercentages(_ counts: [Int]) -> [Int] {
    guard !counts.isEmpty else { return [] }
    // Step 1: Sum clamped positive counts and handle the all-zero edge case.
    let total = counts.reduce(0) { $0 + max($1, 0) }
    guard total > 0 else { return Array(repeating: 0, count: counts.count) }

    // Step 2: Take integer floors of exact percentages and measure remaining points to reach 100.
    let exactPcts = counts.map { Double(max($0, 0)) * 100.0 / Double(total) }
    var floors = exactPcts.map { Int(floor($0)) }
    var remainder = 100 - floors.reduce(0, +)
    // Step 3: Distribute remaining percentage points by largest fractional remainder (then larger count).
    if remainder > 0 {
        let rankedIndices = counts.indices
            .filter { counts[$0] > 0 }
            .sorted { lhs, rhs in
                let fracL = exactPcts[lhs] - Double(floors[lhs])
                let fracR = exactPcts[rhs] - Double(floors[rhs])
                if fracL != fracR { return fracL > fracR }
                if counts[lhs] != counts[rhs] { return counts[lhs] > counts[rhs] }
                return lhs < rhs
            }
        var cursor = 0
        while remainder > 0, !rankedIndices.isEmpty {
            let idx = rankedIndices[cursor % rankedIndices.count]
            floors[idx] += 1
            remainder -= 1
            cursor += 1
        }
    }
    return floors
}

/// Formats a rate percentage, showing "<1%" for small non-zero ratios instead of a misleading "0%".
nonisolated func formatRatePctText(numerator: Int, denominator: Int, pct: Float) -> String {
    guard denominator > 0 else { return "—" }
    guard numerator > 0 else { return "0%" }
    if pct < 0.5 { return "<1%" }
    return "\(Int(pct.rounded()))%"
}

/// Aggregated shot counts, peak spin/speed metrics, and rally length buckets for a session or period.
nonisolated struct SessionStats: Codable, Sendable, Equatable {
    /// Total non-serve rally strokes logged.
    var totalRallyShots: Int = 0
    /// Total serves hit.
    var serveCount: Int = 0
    /// Total valid returns against a ball machine feed.
    var ballMachineCount: Int = 0
    /// Rally strokes hit from the forehand wing.
    var forehandCount: Int = 0
    /// Rally strokes hit from the middle crossover zone.
    var middleCount: Int = 0
    /// Rally strokes hit from the backhand wing.
    var backhandCount: Int = 0
    /// Rally strokes classified as topspin.
    var topspinCount: Int = 0
    /// Rally strokes classified as chop or push.
    var chopCount: Int = 0
    /// Rally strokes classified as flat drive or block.
    var flatCount: Int = 0
    /// Cumulative rally ball speed (m/s) used to compute average speed.
    var sumRallySpeedMps: Double = 0.0
    /// Peak recorded rally ball speed in meters per second.
    var maxSpeedMps: Float = 0
    /// Peak positive topspin rotation in revolutions per second.
    var maxTopRevPerSec: Float = 0
    /// Peak backspin rotation magnitude in revolutions per second.
    var maxBackRevPerSec: Float = 0
    /// Peak sidespin rotation magnitude in revolutions per second.
    var maxSideRevPerSec: Float = 0

    // 9 ServeType counters
    /// Pendulum topspin serves count.
    var pendulumTopspinCount: Int = 0
    /// Pure pendulum sidespin serves count.
    var pendulumSidespinCount: Int = 0
    /// Pendulum backspin serves count.
    var pendulumBackspinCount: Int = 0
    /// Reverse pendulum topspin serves count.
    var revPendulumTopspinCount: Int = 0
    /// Reverse pendulum sidespin serves count.
    var revPendulumSidespinCount: Int = 0
    /// Reverse pendulum backspin serves count.
    var revPendulumBackspinCount: Int = 0
    /// Straight topspin serves count.
    var straightTopspinServeCount: Int = 0
    /// Straight backspin serves count.
    var straightBackspinServeCount: Int = 0
    /// Flat serves count.
    var flatServeCount: Int = 0

    // 3 ServeSpinTier counters
    /// Serves with heavy spin (>= 40 rev/s).
    var serveHeavyCount: Int = 0
    /// Serves with light/moderate spin (20..<40 rev/s).
    var serveLightCount: Int = 0
    /// Serves with minimal/flat spin (< 20 rev/s).
    var serveFlatTierCount: Int = 0

    // 6 StrokeTier counters (rally only)
    /// High-RPM topspin loop rally shots.
    var heavyLoopCount: Int = 0
    /// Moderate-RPM topspin rally shots.
    var lightTopspinCount: Int = 0
    /// Fast flat drives or smashes.
    var fastDriveCount: Int = 0
    /// Slower flat blocks or control hits.
    var flatBlockCount: Int = 0
    /// Light underspin pushes or chops.
    var pushLightChopCount: Int = 0
    /// Heavy underspin chops.
    var heavyChopCount: Int = 0

    // Rally length distribution
    /// Total completed rallies counted in length buckets.
    var totalRallies: Int = 0
    /// Rallies ending in 1–3 total shots.
    var within3Count: Int = 0
    /// Rallies ending in 1–5 total shots (cumulative bucket).
    var within5Count: Int = 0
    /// Rallies ending in 6–9 total shots.
    var sixToNineCount: Int = 0
    /// Rallies lasting 10 or more total shots.
    var tenPlusCount: Int = 0

    /// Combined count of serves, rally strokes, and ball machine returns.
    var totalShots: Int { serveCount + totalRallyShots + ballMachineCount }

    /// Total non-serve strokes (rally strokes plus ball machine returns) used for breakdown denominators.
    var nonServeShotCount: Int { totalRallyShots + ballMachineCount }

    /// Mean non-serve stroke speed in meters per second.
    var avgSpeedMps: Float {
        nonServeShotCount > 0 ? Float(sumRallySpeedMps / Double(nonServeShotCount)) : 0
    }

    /// True if at least one serve, rally shot, or ball machine return was recorded.
    var hasShots: Bool {
        totalRallyShots > 0 || serveCount > 0 || ballMachineCount > 0
    }

    /// True if any shot, ball machine return, or rally count is non-zero.
    var isNonZero: Bool {
        totalRallyShots > 0 || serveCount > 0 || ballMachineCount > 0 || totalRallies > 0
    }

    /// Creates a SessionStats value with optional counters defaulting to zero.
    init(
        totalRallyShots: Int = 0,
        serveCount: Int = 0,
        ballMachineCount: Int = 0,
        forehandCount: Int = 0,
        middleCount: Int = 0,
        backhandCount: Int = 0,
        topspinCount: Int = 0,
        chopCount: Int = 0,
        flatCount: Int = 0,
        sumRallySpeedMps: Double = 0.0,
        maxSpeedMps: Float = 0,
        maxTopRevPerSec: Float = 0,
        maxBackRevPerSec: Float = 0,
        maxSideRevPerSec: Float = 0,
        pendulumTopspinCount: Int = 0,
        pendulumSidespinCount: Int = 0,
        pendulumBackspinCount: Int = 0,
        revPendulumTopspinCount: Int = 0,
        revPendulumSidespinCount: Int = 0,
        revPendulumBackspinCount: Int = 0,
        straightTopspinServeCount: Int = 0,
        straightBackspinServeCount: Int = 0,
        flatServeCount: Int = 0,
        serveHeavyCount: Int = 0,
        serveLightCount: Int = 0,
        serveFlatTierCount: Int = 0,
        heavyLoopCount: Int = 0,
        lightTopspinCount: Int = 0,
        fastDriveCount: Int = 0,
        flatBlockCount: Int = 0,
        pushLightChopCount: Int = 0,
        heavyChopCount: Int = 0,
        totalRallies: Int = 0,
        within3Count: Int = 0,
        within5Count: Int = 0,
        sixToNineCount: Int = 0,
        tenPlusCount: Int = 0
    ) {
        self.totalRallyShots = totalRallyShots
        self.serveCount = serveCount
        self.ballMachineCount = ballMachineCount
        self.forehandCount = forehandCount
        self.middleCount = middleCount
        self.backhandCount = backhandCount
        self.topspinCount = topspinCount
        self.chopCount = chopCount
        self.flatCount = flatCount
        self.sumRallySpeedMps = sumRallySpeedMps
        self.maxSpeedMps = maxSpeedMps
        self.maxTopRevPerSec = maxTopRevPerSec
        self.maxBackRevPerSec = maxBackRevPerSec
        self.maxSideRevPerSec = maxSideRevPerSec
        self.pendulumTopspinCount = pendulumTopspinCount
        self.pendulumSidespinCount = pendulumSidespinCount
        self.pendulumBackspinCount = pendulumBackspinCount
        self.revPendulumTopspinCount = revPendulumTopspinCount
        self.revPendulumSidespinCount = revPendulumSidespinCount
        self.revPendulumBackspinCount = revPendulumBackspinCount
        self.straightTopspinServeCount = straightTopspinServeCount
        self.straightBackspinServeCount = straightBackspinServeCount
        self.flatServeCount = flatServeCount
        self.serveHeavyCount = serveHeavyCount
        self.serveLightCount = serveLightCount
        self.serveFlatTierCount = serveFlatTierCount
        self.heavyLoopCount = heavyLoopCount
        self.lightTopspinCount = lightTopspinCount
        self.fastDriveCount = fastDriveCount
        self.flatBlockCount = flatBlockCount
        self.pushLightChopCount = pushLightChopCount
        self.heavyChopCount = heavyChopCount
        self.totalRallies = totalRallies
        self.within3Count = within3Count
        self.within5Count = within5Count
        self.sixToNineCount = sixToNineCount
        self.tenPlusCount = tenPlusCount
    }

    /// Decodes persisted JSON blobs while defaulting newly added fields (such as `ballMachineCount`) to zero.
    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        totalRallyShots = try c.decodeIfPresent(Int.self, forKey: .totalRallyShots) ?? 0
        serveCount = try c.decodeIfPresent(Int.self, forKey: .serveCount) ?? 0
        ballMachineCount = try c.decodeIfPresent(Int.self, forKey: .ballMachineCount) ?? 0
        forehandCount = try c.decodeIfPresent(Int.self, forKey: .forehandCount) ?? 0
        middleCount = try c.decodeIfPresent(Int.self, forKey: .middleCount) ?? 0
        backhandCount = try c.decodeIfPresent(Int.self, forKey: .backhandCount) ?? 0
        topspinCount = try c.decodeIfPresent(Int.self, forKey: .topspinCount) ?? 0
        chopCount = try c.decodeIfPresent(Int.self, forKey: .chopCount) ?? 0
        flatCount = try c.decodeIfPresent(Int.self, forKey: .flatCount) ?? 0
        sumRallySpeedMps = try c.decodeIfPresent(Double.self, forKey: .sumRallySpeedMps) ?? 0.0
        maxSpeedMps = try c.decodeIfPresent(Float.self, forKey: .maxSpeedMps) ?? 0
        maxTopRevPerSec = try c.decodeIfPresent(Float.self, forKey: .maxTopRevPerSec) ?? 0
        maxBackRevPerSec = try c.decodeIfPresent(Float.self, forKey: .maxBackRevPerSec) ?? 0
        maxSideRevPerSec = try c.decodeIfPresent(Float.self, forKey: .maxSideRevPerSec) ?? 0
        pendulumTopspinCount = try c.decodeIfPresent(Int.self, forKey: .pendulumTopspinCount) ?? 0
        pendulumSidespinCount = try c.decodeIfPresent(Int.self, forKey: .pendulumSidespinCount) ?? 0
        pendulumBackspinCount = try c.decodeIfPresent(Int.self, forKey: .pendulumBackspinCount) ?? 0
        revPendulumTopspinCount = try c.decodeIfPresent(Int.self, forKey: .revPendulumTopspinCount) ?? 0
        revPendulumSidespinCount = try c.decodeIfPresent(Int.self, forKey: .revPendulumSidespinCount) ?? 0
        revPendulumBackspinCount = try c.decodeIfPresent(Int.self, forKey: .revPendulumBackspinCount) ?? 0
        straightTopspinServeCount = try c.decodeIfPresent(Int.self, forKey: .straightTopspinServeCount) ?? 0
        straightBackspinServeCount = try c.decodeIfPresent(Int.self, forKey: .straightBackspinServeCount) ?? 0
        flatServeCount = try c.decodeIfPresent(Int.self, forKey: .flatServeCount) ?? 0
        serveHeavyCount = try c.decodeIfPresent(Int.self, forKey: .serveHeavyCount) ?? 0
        serveLightCount = try c.decodeIfPresent(Int.self, forKey: .serveLightCount) ?? 0
        serveFlatTierCount = try c.decodeIfPresent(Int.self, forKey: .serveFlatTierCount) ?? 0
        heavyLoopCount = try c.decodeIfPresent(Int.self, forKey: .heavyLoopCount) ?? 0
        lightTopspinCount = try c.decodeIfPresent(Int.self, forKey: .lightTopspinCount) ?? 0
        fastDriveCount = try c.decodeIfPresent(Int.self, forKey: .fastDriveCount) ?? 0
        flatBlockCount = try c.decodeIfPresent(Int.self, forKey: .flatBlockCount) ?? 0
        pushLightChopCount = try c.decodeIfPresent(Int.self, forKey: .pushLightChopCount) ?? 0
        heavyChopCount = try c.decodeIfPresent(Int.self, forKey: .heavyChopCount) ?? 0
        totalRallies = try c.decodeIfPresent(Int.self, forKey: .totalRallies) ?? 0
        within3Count = try c.decodeIfPresent(Int.self, forKey: .within3Count) ?? 0
        within5Count = try c.decodeIfPresent(Int.self, forKey: .within5Count) ?? 0
        sixToNineCount = try c.decodeIfPresent(Int.self, forKey: .sixToNineCount) ?? 0
        tenPlusCount = try c.decodeIfPresent(Int.self, forKey: .tenPlusCount) ?? 0
    }

    /// Combines this stats snapshot with an incremental delta by summing counts and taking max peaks.
    func mergeWith(_ delta: SessionStats) -> SessionStats {
        SessionStats(
            totalRallyShots: totalRallyShots + delta.totalRallyShots,
            serveCount: serveCount + delta.serveCount,
            ballMachineCount: ballMachineCount + delta.ballMachineCount,
            forehandCount: forehandCount + delta.forehandCount,
            middleCount: middleCount + delta.middleCount,
            backhandCount: backhandCount + delta.backhandCount,
            topspinCount: topspinCount + delta.topspinCount,
            chopCount: chopCount + delta.chopCount,
            flatCount: flatCount + delta.flatCount,
            sumRallySpeedMps: sumRallySpeedMps + delta.sumRallySpeedMps,
            maxSpeedMps: max(maxSpeedMps, delta.maxSpeedMps),
            maxTopRevPerSec: max(maxTopRevPerSec, delta.maxTopRevPerSec),
            maxBackRevPerSec: max(maxBackRevPerSec, delta.maxBackRevPerSec),
            maxSideRevPerSec: max(maxSideRevPerSec, delta.maxSideRevPerSec),
            pendulumTopspinCount: pendulumTopspinCount + delta.pendulumTopspinCount,
            pendulumSidespinCount: pendulumSidespinCount + delta.pendulumSidespinCount,
            pendulumBackspinCount: pendulumBackspinCount + delta.pendulumBackspinCount,
            revPendulumTopspinCount: revPendulumTopspinCount + delta.revPendulumTopspinCount,
            revPendulumSidespinCount: revPendulumSidespinCount + delta.revPendulumSidespinCount,
            revPendulumBackspinCount: revPendulumBackspinCount + delta.revPendulumBackspinCount,
            straightTopspinServeCount: straightTopspinServeCount + delta.straightTopspinServeCount,
            straightBackspinServeCount: straightBackspinServeCount + delta.straightBackspinServeCount,
            flatServeCount: flatServeCount + delta.flatServeCount,
            serveHeavyCount: serveHeavyCount + delta.serveHeavyCount,
            serveLightCount: serveLightCount + delta.serveLightCount,
            serveFlatTierCount: serveFlatTierCount + delta.serveFlatTierCount,
            heavyLoopCount: heavyLoopCount + delta.heavyLoopCount,
            lightTopspinCount: lightTopspinCount + delta.lightTopspinCount,
            fastDriveCount: fastDriveCount + delta.fastDriveCount,
            flatBlockCount: flatBlockCount + delta.flatBlockCount,
            pushLightChopCount: pushLightChopCount + delta.pushLightChopCount,
            heavyChopCount: heavyChopCount + delta.heavyChopCount,
            totalRallies: totalRallies + delta.totalRallies,
            within3Count: within3Count + delta.within3Count,
            within5Count: within5Count + delta.within5Count,
            sixToNineCount: sixToNineCount + delta.sixToNineCount,
            tenPlusCount: tenPlusCount + delta.tenPlusCount
        )
    }

    /// Returns a new SessionStats updated with one classified serve or rally shot.
    func withShot(_ shot: ClassifiedShot) -> SessionStats {
        var copy = self
        // Step 1: Update peak topspin, backspin, and sidespin magnitudes across all shots.
        let topPeak = shot.topRevPerSec > 0 ? shot.topRevPerSec : 0
        let backPeak = shot.topRevPerSec < 0 ? -shot.topRevPerSec : 0
        let sidePeak = abs(shot.sideRevPerSec)
        copy.maxTopRevPerSec = max(maxTopRevPerSec, topPeak)
        copy.maxBackRevPerSec = max(maxBackRevPerSec, backPeak)
        copy.maxSideRevPerSec = max(maxSideRevPerSec, sidePeak)

        // Step 2: Increment serve counters when the shot is a serve.
        if shot.isServe {
            let st = shot.serveType
            let tier = shot.serveSpinTier
            copy.serveCount += 1
            if st == .pendulumTopspin { copy.pendulumTopspinCount += 1 }
            if st == .pendulumSidespin { copy.pendulumSidespinCount += 1 }
            if st == .pendulumBackspin { copy.pendulumBackspinCount += 1 }
            if st == .revPendulumTopspin { copy.revPendulumTopspinCount += 1 }
            if st == .revPendulumSidespin { copy.revPendulumSidespinCount += 1 }
            if st == .revPendulumBackspin { copy.revPendulumBackspinCount += 1 }
            if st == .topspin { copy.straightTopspinServeCount += 1 }
            if st == .backspin { copy.straightBackspinServeCount += 1 }
            if st == .flat { copy.flatServeCount += 1 }
            if tier == .heavy { copy.serveHeavyCount += 1 }
            if tier == .light { copy.serveLightCount += 1 }
            if tier == .flat { copy.serveFlatTierCount += 1 }
            return copy
        }

        // Step 3: Increment rally or ball machine counter plus shared wing, spin, speed, and stroke-tier counters.
        if shot.isBallMachine {
            copy.ballMachineCount += 1
        } else {
            copy.totalRallyShots += 1
        }
        switch shot.wing {
        case .forehand: copy.forehandCount += 1
        case .middle: copy.middleCount += 1
        case .backhand: copy.backhandCount += 1
        }
        switch shot.spinType {
        case .topspin: copy.topspinCount += 1
        case .chop: copy.chopCount += 1
        case .flat: copy.flatCount += 1
        }
        copy.sumRallySpeedMps += Double(shot.speedMps)
        copy.maxSpeedMps = max(maxSpeedMps, shot.speedMps)
        switch shot.strokeTier {
        case .heavyLoop: copy.heavyLoopCount += 1
        case .lightTopspin: copy.lightTopspinCount += 1
        case .fastDrive: copy.fastDriveCount += 1
        case .flatBlock: copy.flatBlockCount += 1
        case .pushLightChop: copy.pushLightChopCount += 1
        case .heavyChop: copy.heavyChopCount += 1
        }
        return copy
    }

    /// Increments total rallies and the appropriate rally-length bucket for a finished point.
    func withRallyLength(_ totalShots: Int) -> SessionStats {
        guard totalShots > 0 else { return self }
        var copy = self
        copy.totalRallies += 1
        if totalShots <= 3 { copy.within3Count += 1 }
        if totalShots <= 5 { copy.within5Count += 1 }
        if (6 ... 9).contains(totalShots) { copy.sixToNineCount += 1 }
        if totalShots >= 10 { copy.tenPlusCount += 1 }
        return copy
    }
}

/// Point-outcome counters split by serve/receive role and rally length.
nonisolated struct PointWinStats: Codable, Sendable, Equatable {
    /// Total points served by the local player.
    var serveTotalPoints: Int = 0
    /// Points won while serving.
    var serveWonPoints: Int = 0
    /// Serves won without the opponent landing a return.
    var serveUnreturnedCount: Int = 0
    /// Local serves lost immediately due to a serve fault.
    var serveFaultCount: Int = 0
    /// Total points received by the local player.
    var receiveTotalPoints: Int = 0
    /// Points won while receiving.
    var receiveWonPoints: Int = 0
    /// Receives lost immediately without landing a valid return.
    var receiveErrorCount: Int = 0
    /// Receive points won directly from an opponent serve fault.
    var receiveOpponentFaultCount: Int = 0
    /// Points won in 1–3 total shots.
    var within3Won: Int = 0
    /// Points won in 1–5 total shots.
    var within5Won: Int = 0
    /// Points won in 6–9 total shots.
    var sixToNineWon: Int = 0
    /// Points won in 10+ total shots.
    var tenPlusWon: Int = 0

    /// Sums this PointWinStats with an incremental delta.
    func mergeWith(_ delta: PointWinStats) -> PointWinStats {
        PointWinStats(
            serveTotalPoints: serveTotalPoints + delta.serveTotalPoints,
            serveWonPoints: serveWonPoints + delta.serveWonPoints,
            serveUnreturnedCount: serveUnreturnedCount + delta.serveUnreturnedCount,
            serveFaultCount: serveFaultCount + delta.serveFaultCount,
            receiveTotalPoints: receiveTotalPoints + delta.receiveTotalPoints,
            receiveWonPoints: receiveWonPoints + delta.receiveWonPoints,
            receiveErrorCount: receiveErrorCount + delta.receiveErrorCount,
            receiveOpponentFaultCount: receiveOpponentFaultCount + delta.receiveOpponentFaultCount,
            within3Won: within3Won + delta.within3Won,
            within5Won: within5Won + delta.within5Won,
            sixToNineWon: sixToNineWon + delta.sixToNineWon,
            tenPlusWon: tenPlusWon + delta.tenPlusWon
        )
    }

    /// Records a single decided point into serve/receive outcome and rally-length win counters.
    func withDecidedPoint(
        isLocalServe: Bool,
        localWon: Bool,
        totalShotCount: Int,
        receiverHitCount: Int? = nil
    ) -> PointWinStats {
        let effectiveReceiverHits = receiverHitCount ?? (totalShotCount <= 1 ? 0 : 1)
        let serverHitCount = totalShotCount - effectiveReceiverHits
        return PointWinStats(
            serveTotalPoints: serveTotalPoints + (isLocalServe ? 1 : 0),
            serveWonPoints: serveWonPoints + (isLocalServe && localWon ? 1 : 0),
            serveUnreturnedCount: serveUnreturnedCount + (isLocalServe && serverHitCount == 1 && localWon ? 1 : 0),
            serveFaultCount: serveFaultCount + (isLocalServe && effectiveReceiverHits == 0 && !localWon ? 1 : 0),
            receiveTotalPoints: receiveTotalPoints + (!isLocalServe ? 1 : 0),
            receiveWonPoints: receiveWonPoints + (!isLocalServe && localWon ? 1 : 0),
            receiveErrorCount: receiveErrorCount + (!isLocalServe && serverHitCount == 1 && !localWon ? 1 : 0),
            receiveOpponentFaultCount: receiveOpponentFaultCount + (!isLocalServe && effectiveReceiverHits == 0 && localWon ? 1 : 0),
            within3Won: within3Won + (localWon && (1 ... 3).contains(totalShotCount) ? 1 : 0),
            within5Won: within5Won + (localWon && (1 ... 5).contains(totalShotCount) ? 1 : 0),
            sixToNineWon: sixToNineWon + (localWon && (6 ... 9).contains(totalShotCount) ? 1 : 0),
            tenPlusWon: tenPlusWon + (localWon && totalShotCount >= 10 ? 1 : 0)
        )
    }

    /// Records only the rally-length win outcome for non-serving/non-receiving doubles teammates.
    func withRallyLengthOutcome(won: Bool, totalShotCount: Int) -> PointWinStats {
        guard won, totalShotCount > 0 else { return self }
        return PointWinStats(
            serveTotalPoints: serveTotalPoints,
            serveWonPoints: serveWonPoints,
            serveUnreturnedCount: serveUnreturnedCount,
            serveFaultCount: serveFaultCount,
            receiveTotalPoints: receiveTotalPoints,
            receiveWonPoints: receiveWonPoints,
            receiveErrorCount: receiveErrorCount,
            receiveOpponentFaultCount: receiveOpponentFaultCount,
            within3Won: within3Won + ((1 ... 3).contains(totalShotCount) ? 1 : 0),
            within5Won: within5Won + ((1 ... 5).contains(totalShotCount) ? 1 : 0),
            sixToNineWon: sixToNineWon + ((6 ... 9).contains(totalShotCount) ? 1 : 0),
            tenPlusWon: tenPlusWon + (totalShotCount >= 10 ? 1 : 0)
        )
    }
}

/// Decided-shot and won-shot counts across serve, wing, spin, and stroke-tier categories.
nonisolated struct ShotCategoryWinStats: Codable, Sendable, Equatable {
    /// Decided serve shots count.
    var serveDecidedShots: Int = 0
    /// Won serve shots count.
    var serveWonShots: Int = 0
    /// Decided rally shots count.
    var rallyDecidedShots: Int = 0
    /// Won rally shots count.
    var rallyWonShots: Int = 0
    /// Decided forehand shots count.
    var fhDecidedShots: Int = 0
    /// Won forehand shots count.
    var fhWonShots: Int = 0
    /// Decided middle-zone shots count.
    var midDecidedShots: Int = 0
    /// Won middle-zone shots count.
    var midWonShots: Int = 0
    /// Decided backhand shots count.
    var bhDecidedShots: Int = 0
    /// Won backhand shots count.
    var bhWonShots: Int = 0
    /// Decided topspin rally shots count.
    var topspinDecidedShots: Int = 0
    /// Won topspin rally shots count.
    var topspinWonShots: Int = 0
    /// Decided chop/push rally shots count.
    var chopDecidedShots: Int = 0
    /// Won chop/push rally shots count.
    var chopWonShots: Int = 0
    /// Decided flat rally shots count.
    var flatDecidedShots: Int = 0
    /// Won flat rally shots count.
    var flatWonShots: Int = 0
    /// Decided pendulum topspin serves.
    var pendulumTopspinDecidedShots: Int = 0
    /// Won pendulum topspin serves.
    var pendulumTopspinWonShots: Int = 0
    /// Decided pendulum sidespin serves.
    var pendulumSidespinDecidedShots: Int = 0
    /// Won pendulum sidespin serves.
    var pendulumSidespinWonShots: Int = 0
    /// Decided pendulum backspin serves.
    var pendulumBackspinDecidedShots: Int = 0
    /// Won pendulum backspin serves.
    var pendulumBackspinWonShots: Int = 0
    /// Decided reverse pendulum topspin serves.
    var revPendulumTopspinDecidedShots: Int = 0
    /// Won reverse pendulum topspin serves.
    var revPendulumTopspinWonShots: Int = 0
    /// Decided reverse pendulum sidespin serves.
    var revPendulumSidespinDecidedShots: Int = 0
    /// Won reverse pendulum sidespin serves.
    var revPendulumSidespinWonShots: Int = 0
    /// Decided reverse pendulum backspin serves.
    var revPendulumBackspinDecidedShots: Int = 0
    /// Won reverse pendulum backspin serves.
    var revPendulumBackspinWonShots: Int = 0
    /// Decided straight topspin serves.
    var straightTopspinServeDecidedShots: Int = 0
    /// Won straight topspin serves.
    var straightTopspinServeWonShots: Int = 0
    /// Decided straight backspin serves.
    var straightBackspinServeDecidedShots: Int = 0
    /// Won straight backspin serves.
    var straightBackspinServeWonShots: Int = 0
    /// Decided flat serves.
    var flatServeDecidedShots: Int = 0
    /// Won flat serves.
    var flatServeWonShots: Int = 0
    /// Decided heavy-spin serves.
    var serveHeavyDecidedShots: Int = 0
    /// Won heavy-spin serves.
    var serveHeavyWonShots: Int = 0
    /// Decided light-spin serves.
    var serveLightDecidedShots: Int = 0
    /// Won light-spin serves.
    var serveLightWonShots: Int = 0
    /// Decided flat-tier serves.
    var serveFlatTierDecidedShots: Int = 0
    /// Won flat-tier serves.
    var serveFlatTierWonShots: Int = 0
    /// Decided heavy-loop rally shots.
    var heavyLoopDecidedShots: Int = 0
    /// Won heavy-loop rally shots.
    var heavyLoopWonShots: Int = 0
    /// Decided light-topspin rally shots.
    var lightTopspinDecidedShots: Int = 0
    /// Won light-topspin rally shots.
    var lightTopspinWonShots: Int = 0
    /// Decided fast-drive rally shots.
    var fastDriveDecidedShots: Int = 0
    /// Won fast-drive rally shots.
    var fastDriveWonShots: Int = 0
    /// Decided flat-block rally shots.
    var flatBlockDecidedShots: Int = 0
    /// Won flat-block rally shots.
    var flatBlockWonShots: Int = 0
    /// Decided push/light-chop rally shots.
    var pushLightChopDecidedShots: Int = 0
    /// Won push/light-chop rally shots.
    var pushLightChopWonShots: Int = 0
    /// Decided heavy-chop rally shots.
    var heavyChopDecidedShots: Int = 0
    /// Won heavy-chop rally shots.
    var heavyChopWonShots: Int = 0

    /// Sums this ShotCategoryWinStats with an incremental delta.
    func mergeWith(_ delta: ShotCategoryWinStats) -> ShotCategoryWinStats {
        ShotCategoryWinStats(
            serveDecidedShots: serveDecidedShots + delta.serveDecidedShots,
            serveWonShots: serveWonShots + delta.serveWonShots,
            rallyDecidedShots: rallyDecidedShots + delta.rallyDecidedShots,
            rallyWonShots: rallyWonShots + delta.rallyWonShots,
            fhDecidedShots: fhDecidedShots + delta.fhDecidedShots,
            fhWonShots: fhWonShots + delta.fhWonShots,
            midDecidedShots: midDecidedShots + delta.midDecidedShots,
            midWonShots: midWonShots + delta.midWonShots,
            bhDecidedShots: bhDecidedShots + delta.bhDecidedShots,
            bhWonShots: bhWonShots + delta.bhWonShots,
            topspinDecidedShots: topspinDecidedShots + delta.topspinDecidedShots,
            topspinWonShots: topspinWonShots + delta.topspinWonShots,
            chopDecidedShots: chopDecidedShots + delta.chopDecidedShots,
            chopWonShots: chopWonShots + delta.chopWonShots,
            flatDecidedShots: flatDecidedShots + delta.flatDecidedShots,
            flatWonShots: flatWonShots + delta.flatWonShots,
            pendulumTopspinDecidedShots: pendulumTopspinDecidedShots + delta.pendulumTopspinDecidedShots,
            pendulumTopspinWonShots: pendulumTopspinWonShots + delta.pendulumTopspinWonShots,
            pendulumSidespinDecidedShots: pendulumSidespinDecidedShots + delta.pendulumSidespinDecidedShots,
            pendulumSidespinWonShots: pendulumSidespinWonShots + delta.pendulumSidespinWonShots,
            pendulumBackspinDecidedShots: pendulumBackspinDecidedShots + delta.pendulumBackspinDecidedShots,
            pendulumBackspinWonShots: pendulumBackspinWonShots + delta.pendulumBackspinWonShots,
            revPendulumTopspinDecidedShots: revPendulumTopspinDecidedShots + delta.revPendulumTopspinDecidedShots,
            revPendulumTopspinWonShots: revPendulumTopspinWonShots + delta.revPendulumTopspinWonShots,
            revPendulumSidespinDecidedShots: revPendulumSidespinDecidedShots + delta.revPendulumSidespinDecidedShots,
            revPendulumSidespinWonShots: revPendulumSidespinWonShots + delta.revPendulumSidespinWonShots,
            revPendulumBackspinDecidedShots: revPendulumBackspinDecidedShots + delta.revPendulumBackspinDecidedShots,
            revPendulumBackspinWonShots: revPendulumBackspinWonShots + delta.revPendulumBackspinWonShots,
            straightTopspinServeDecidedShots: straightTopspinServeDecidedShots + delta.straightTopspinServeDecidedShots,
            straightTopspinServeWonShots: straightTopspinServeWonShots + delta.straightTopspinServeWonShots,
            straightBackspinServeDecidedShots: straightBackspinServeDecidedShots + delta.straightBackspinServeDecidedShots,
            straightBackspinServeWonShots: straightBackspinServeWonShots + delta.straightBackspinServeWonShots,
            flatServeDecidedShots: flatServeDecidedShots + delta.flatServeDecidedShots,
            flatServeWonShots: flatServeWonShots + delta.flatServeWonShots,
            serveHeavyDecidedShots: serveHeavyDecidedShots + delta.serveHeavyDecidedShots,
            serveHeavyWonShots: serveHeavyWonShots + delta.serveHeavyWonShots,
            serveLightDecidedShots: serveLightDecidedShots + delta.serveLightDecidedShots,
            serveLightWonShots: serveLightWonShots + delta.serveLightWonShots,
            serveFlatTierDecidedShots: serveFlatTierDecidedShots + delta.serveFlatTierDecidedShots,
            serveFlatTierWonShots: serveFlatTierWonShots + delta.serveFlatTierWonShots,
            heavyLoopDecidedShots: heavyLoopDecidedShots + delta.heavyLoopDecidedShots,
            heavyLoopWonShots: heavyLoopWonShots + delta.heavyLoopWonShots,
            lightTopspinDecidedShots: lightTopspinDecidedShots + delta.lightTopspinDecidedShots,
            lightTopspinWonShots: lightTopspinWonShots + delta.lightTopspinWonShots,
            fastDriveDecidedShots: fastDriveDecidedShots + delta.fastDriveDecidedShots,
            fastDriveWonShots: fastDriveWonShots + delta.fastDriveWonShots,
            flatBlockDecidedShots: flatBlockDecidedShots + delta.flatBlockDecidedShots,
            flatBlockWonShots: flatBlockWonShots + delta.flatBlockWonShots,
            pushLightChopDecidedShots: pushLightChopDecidedShots + delta.pushLightChopDecidedShots,
            pushLightChopWonShots: pushLightChopWonShots + delta.pushLightChopWonShots,
            heavyChopDecidedShots: heavyChopDecidedShots + delta.heavyChopDecidedShots,
            heavyChopWonShots: heavyChopWonShots + delta.heavyChopWonShots
        )
    }

    /// Attributes a point's win or loss to every matching category for the given shot.
    func withDecidedShot(_ shot: ClassifiedShot, won: Bool) -> ShotCategoryWinStats {
        let w = won ? 1 : 0
        var copy = self
        // Step 1: Attribute serve shots by serve type and serve spin tier.
        if shot.isServe {
            copy.serveDecidedShots += 1
            copy.serveWonShots += w
            switch shot.serveType {
            case .pendulumTopspin:
                copy.pendulumTopspinDecidedShots += 1
                copy.pendulumTopspinWonShots += w
            case .pendulumSidespin:
                copy.pendulumSidespinDecidedShots += 1
                copy.pendulumSidespinWonShots += w
            case .pendulumBackspin:
                copy.pendulumBackspinDecidedShots += 1
                copy.pendulumBackspinWonShots += w
            case .revPendulumTopspin:
                copy.revPendulumTopspinDecidedShots += 1
                copy.revPendulumTopspinWonShots += w
            case .revPendulumSidespin:
                copy.revPendulumSidespinDecidedShots += 1
                copy.revPendulumSidespinWonShots += w
            case .revPendulumBackspin:
                copy.revPendulumBackspinDecidedShots += 1
                copy.revPendulumBackspinWonShots += w
            case .topspin:
                copy.straightTopspinServeDecidedShots += 1
                copy.straightTopspinServeWonShots += w
            case .backspin:
                copy.straightBackspinServeDecidedShots += 1
                copy.straightBackspinServeWonShots += w
            case .flat:
                copy.flatServeDecidedShots += 1
                copy.flatServeWonShots += w
            case nil:
                break
            }
            switch shot.serveSpinTier {
            case .heavy:
                copy.serveHeavyDecidedShots += 1
                copy.serveHeavyWonShots += w
            case .light:
                copy.serveLightDecidedShots += 1
                copy.serveLightWonShots += w
            case .flat:
                copy.serveFlatTierDecidedShots += 1
                copy.serveFlatTierWonShots += w
            case nil:
                break
            }
            return copy
        }

        // Step 2: Attribute rally shots across wing, spin type, and stroke tier.
        copy.rallyDecidedShots += 1
        copy.rallyWonShots += w
        switch shot.wing {
        case .forehand:
            copy.fhDecidedShots += 1
            copy.fhWonShots += w
        case .middle:
            copy.midDecidedShots += 1
            copy.midWonShots += w
        case .backhand:
            copy.bhDecidedShots += 1
            copy.bhWonShots += w
        }
        switch shot.spinType {
        case .topspin:
            copy.topspinDecidedShots += 1
            copy.topspinWonShots += w
        case .chop:
            copy.chopDecidedShots += 1
            copy.chopWonShots += w
        case .flat:
            copy.flatDecidedShots += 1
            copy.flatWonShots += w
        }
        switch shot.strokeTier {
        case .heavyLoop:
            copy.heavyLoopDecidedShots += 1
            copy.heavyLoopWonShots += w
        case .lightTopspin:
            copy.lightTopspinDecidedShots += 1
            copy.lightTopspinWonShots += w
        case .fastDrive:
            copy.fastDriveDecidedShots += 1
            copy.fastDriveWonShots += w
        case .flatBlock:
            copy.flatBlockDecidedShots += 1
            copy.flatBlockWonShots += w
        case .pushLightChop:
            copy.pushLightChopDecidedShots += 1
            copy.pushLightChopWonShots += w
        case .heavyChop:
            copy.heavyChopDecidedShots += 1
            copy.heavyChopWonShots += w
        }
        return copy
    }
}

/// Rolled-up shot, spin, speed, and match W/L totals for a single day, week, month, or year bucket.
nonisolated struct PeriodCountStats: Sendable, Equatable, Identifiable {
    /// Stable identifier matching the period bucket key.
    var id: String { periodKey }
    /// Bucket key (`yyyy-MM-dd`, `yyyy-Www`, `yyyy-MM`, or `yyyy`).
    let periodKey: String
    /// Total rally shots in this period.
    let totalRallyShots: Int
    /// Forehand rally shots in this period.
    let forehandCount: Int
    /// Backhand rally shots in this period.
    let backhandCount: Int
    /// Middle-zone rally shots in this period.
    let middleCount: Int
    /// Total serves in this period.
    let serveCount: Int
    /// Topspin rally shots in this period.
    let topspinCount: Int
    /// Chop/push rally shots in this period.
    let chopCount: Int
    /// Flat rally shots in this period.
    let flatCount: Int
    /// Number of matches played in this period.
    let matchCount: Int
    /// Number of distinct days with activity in this period.
    let activeDaysCount: Int
    /// Average rally shot speed (m/s) across the period.
    let avgSpeedMps: Float
    /// Peak rally shot speed (m/s) across the period.
    let maxSpeedMps: Float
    /// Peak topspin rate (rev/s) across the period.
    let maxTopRevPerSec: Float
    /// Peak backspin rate (rev/s) across the period.
    let maxBackRevPerSec: Float
    /// Peak sidespin rate (rev/s) across the period.
    let maxSideRevPerSec: Float
    /// Decided matches won in this period.
    let matchWins: Int
    /// Decided matches lost in this period.
    let matchLosses: Int
    /// Total ball machine return shots in this period.
    let ballMachineCount: Int

    /// Combined serves, rally shots, and ball machine returns in this period.
    var totalShots: Int { serveCount + totalRallyShots + ballMachineCount }

    /// Combined non-serve strokes (rally shots plus ball machine returns).
    var nonServeShotCount: Int { totalRallyShots + ballMachineCount }

    /// Initializes a period aggregate with all rolled-up counts and peaks.
    init(
        periodKey: String,
        totalRallyShots: Int,
        forehandCount: Int,
        backhandCount: Int,
        middleCount: Int,
        serveCount: Int,
        topspinCount: Int,
        chopCount: Int,
        flatCount: Int,
        matchCount: Int,
        activeDaysCount: Int,
        avgSpeedMps: Float,
        maxSpeedMps: Float,
        maxTopRevPerSec: Float,
        maxBackRevPerSec: Float,
        maxSideRevPerSec: Float,
        matchWins: Int = 0,
        matchLosses: Int = 0,
        ballMachineCount: Int = 0
    ) {
        self.periodKey = periodKey
        self.totalRallyShots = totalRallyShots
        self.forehandCount = forehandCount
        self.backhandCount = backhandCount
        self.middleCount = middleCount
        self.serveCount = serveCount
        self.topspinCount = topspinCount
        self.chopCount = chopCount
        self.flatCount = flatCount
        self.matchCount = matchCount
        self.activeDaysCount = activeDaysCount
        self.avgSpeedMps = avgSpeedMps
        self.maxSpeedMps = maxSpeedMps
        self.maxTopRevPerSec = maxTopRevPerSec
        self.maxBackRevPerSec = maxBackRevPerSec
        self.maxSideRevPerSec = maxSideRevPerSec
        self.matchWins = matchWins
        self.matchLosses = matchLosses
        self.ballMachineCount = ballMachineCount
    }

    /// Percentage of non-serve shots hit from the forehand wing.
    var forehandPct: Float {
        nonServeShotCount > 0 ? Float(forehandCount) * 100 / Float(nonServeShotCount) : 0
    }

    /// Percentage of non-serve shots hit from the backhand wing.
    var backhandPct: Float {
        nonServeShotCount > 0 ? Float(backhandCount) * 100 / Float(nonServeShotCount) : 0
    }

    /// Percentage of non-serve shots hit from the middle zone.
    var middlePct: Float {
        nonServeShotCount > 0 ? Float(middleCount) * 100 / Float(nonServeShotCount) : 0
    }

    /// Returns an empty zero-valued PeriodCountStats for the given period key.
    static func zero(periodKey: String) -> PeriodCountStats {
        PeriodCountStats(
            periodKey: periodKey,
            totalRallyShots: 0,
            forehandCount: 0,
            backhandCount: 0,
            middleCount: 0,
            serveCount: 0,
            topspinCount: 0,
            chopCount: 0,
            flatCount: 0,
            matchCount: 0,
            activeDaysCount: 0,
            avgSpeedMps: 0,
            maxSpeedMps: 0,
            maxTopRevPerSec: 0,
            maxBackRevPerSec: 0,
            maxSideRevPerSec: 0,
            matchWins: 0,
            matchLosses: 0
        )
    }
}

/// Numerator/denominator pair representing one category's share of a total.
nonisolated struct CategoryShareStat: Sendable, Equatable {
    /// Shots or rallies belonging to this category.
    let count: Int
    /// Total denominator for computing percentage share.
    let total: Int

    /// Share as a percentage from 0 to 100.
    var sharePct: Float {
        total > 0 ? Float(count) * 100 / Float(total) : 0
    }
}

/// Precomputed breakdown dictionaries for wing, spin, serve type, stroke tier, and rally length shares.
nonisolated struct SessionDistributionSummary: Sendable, Equatable {
    /// Total rally shots in the session.
    let totalRallyShots: Int
    /// Total serves in the session.
    let serveCount: Int
    /// Total rallies in the session.
    let totalRallies: Int
    /// Rally share breakdown by court wing.
    let byWing: [Wing: CategoryShareStat]
    /// Rally share breakdown by spin type.
    let bySpin: [SpinType: CategoryShareStat]
    /// Serve share breakdown across all 9 serve types.
    let byServeType: [ServeType: CategoryShareStat]
    /// Serve share breakdown by spin intensity tier.
    let byServeSpinTier: [ServeSpinTier: CategoryShareStat]
    /// Rally share breakdown across all 6 stroke tiers.
    let byStrokeTier: [StrokeTier: CategoryShareStat]
    /// Share of rallies ending within 1–3 shots.
    let within3Rallies: CategoryShareStat
    /// Share of rallies ending in 4–5 shots.
    let fourToFiveRallies: CategoryShareStat
    /// Share of rallies ending within 1–5 shots.
    let within5Rallies: CategoryShareStat
    /// Share of rallies ending in 6–9 shots.
    let sixToNineRallies: CategoryShareStat
    /// Share of rallies lasting 10+ shots.
    let tenPlusRallies: CategoryShareStat
    /// Total ball machine returns in the session.
    let ballMachineCount: Int

    /// Empty distribution summary with zero totals.
    static let empty = fromStats(SessionStats())

    /// Builds a SessionDistributionSummary from raw SessionStats counters.
    static func fromStats(_ stats: SessionStats) -> SessionDistributionSummary {
        let rallyTotal = stats.totalRallyShots
        let nonServeTotal = stats.nonServeShotCount
        let serveTotal = stats.serveCount
        let ralliesTotal = stats.totalRallies
        return SessionDistributionSummary(
            totalRallyShots: rallyTotal,
            serveCount: serveTotal,
            totalRallies: ralliesTotal,
            byWing: [
                .forehand: CategoryShareStat(count: stats.forehandCount, total: nonServeTotal),
                .backhand: CategoryShareStat(count: stats.backhandCount, total: nonServeTotal),
                .middle: CategoryShareStat(count: stats.middleCount, total: nonServeTotal),
            ],
            bySpin: [
                .topspin: CategoryShareStat(count: stats.topspinCount, total: nonServeTotal),
                .chop: CategoryShareStat(count: stats.chopCount, total: nonServeTotal),
                .flat: CategoryShareStat(count: stats.flatCount, total: nonServeTotal),
            ],
            byServeType: [
                .pendulumTopspin: CategoryShareStat(count: stats.pendulumTopspinCount, total: serveTotal),
                .pendulumSidespin: CategoryShareStat(count: stats.pendulumSidespinCount, total: serveTotal),
                .pendulumBackspin: CategoryShareStat(count: stats.pendulumBackspinCount, total: serveTotal),
                .revPendulumTopspin: CategoryShareStat(count: stats.revPendulumTopspinCount, total: serveTotal),
                .revPendulumSidespin: CategoryShareStat(count: stats.revPendulumSidespinCount, total: serveTotal),
                .revPendulumBackspin: CategoryShareStat(count: stats.revPendulumBackspinCount, total: serveTotal),
                .topspin: CategoryShareStat(count: stats.straightTopspinServeCount, total: serveTotal),
                .backspin: CategoryShareStat(count: stats.straightBackspinServeCount, total: serveTotal),
                .flat: CategoryShareStat(count: stats.flatServeCount, total: serveTotal),
            ],
            byServeSpinTier: [
                .heavy: CategoryShareStat(count: stats.serveHeavyCount, total: serveTotal),
                .light: CategoryShareStat(count: stats.serveLightCount, total: serveTotal),
                .flat: CategoryShareStat(count: stats.serveFlatTierCount, total: serveTotal),
            ],
            byStrokeTier: [
                .heavyLoop: CategoryShareStat(count: stats.heavyLoopCount, total: nonServeTotal),
                .lightTopspin: CategoryShareStat(count: stats.lightTopspinCount, total: nonServeTotal),
                .fastDrive: CategoryShareStat(count: stats.fastDriveCount, total: nonServeTotal),
                .flatBlock: CategoryShareStat(count: stats.flatBlockCount, total: nonServeTotal),
                .pushLightChop: CategoryShareStat(count: stats.pushLightChopCount, total: nonServeTotal),
                .heavyChop: CategoryShareStat(count: stats.heavyChopCount, total: nonServeTotal),
            ],
            within3Rallies: CategoryShareStat(count: stats.within3Count, total: ralliesTotal),
            fourToFiveRallies: CategoryShareStat(count: max(stats.within5Count - stats.within3Count, 0), total: ralliesTotal),
            within5Rallies: CategoryShareStat(count: stats.within5Count, total: ralliesTotal),
            sixToNineRallies: CategoryShareStat(count: stats.sixToNineCount, total: ralliesTotal),
            tenPlusRallies: CategoryShareStat(count: stats.tenPlusCount, total: ralliesTotal),
            ballMachineCount: stats.ballMachineCount
        )
    }
}

/// Read-only view model summarizing a day's free-practice session.
nonisolated struct FreePracticeSummaryRow: Sendable, Equatable {
    /// Calendar date key (`yyyy-MM-dd`).
    let localDate: String
    /// Aggregated free-practice stats for that date.
    let stats: SessionStats

    /// Combined serve, rally, and ball machine shot count.
    var totalShots: Int { stats.totalShots }
    /// Rally stroke count excluding serves and ball machine returns.
    var totalRallyShots: Int { stats.totalRallyShots }
    /// Ball machine return shot count.
    var ballMachineCount: Int { stats.ballMachineCount }
    /// Forehand rally shot count.
    var forehandCount: Int { stats.forehandCount }
    /// Backhand rally shot count.
    var backhandCount: Int { stats.backhandCount }
    /// Middle-zone rally shot count.
    var middleCount: Int { stats.middleCount }
    /// Serve shot count.
    var serveCount: Int { stats.serveCount }
    /// Topspin rally shot count.
    var topspinCount: Int { stats.topspinCount }
    /// Chop/push rally shot count.
    var chopCount: Int { stats.chopCount }
    /// Flat rally shot count.
    var flatCount: Int { stats.flatCount }
    /// Average rally shot speed (m/s).
    var avgSpeedMps: Float { stats.avgSpeedMps }
    /// Peak rally shot speed (m/s).
    var maxSpeedMps: Float { stats.maxSpeedMps }
    /// Peak topspin rotation rate (rev/s).
    var maxTopRevPerSec: Float { stats.maxTopRevPerSec }
    /// Peak backspin rotation rate (rev/s).
    var maxBackRevPerSec: Float { stats.maxBackRevPerSec }
    /// Peak sidespin rotation rate (rev/s).
    var maxSideRevPerSec: Float { stats.maxSideRevPerSec }
    /// True if any serve or rally shot exists.
    var hasShots: Bool { stats.hasShots }
    /// Computed distribution percentages across shot categories.
    var distribution: SessionDistributionSummary { .fromStats(stats) }
}

/// Win-rate metric pairing total shots, decided shots, and won shots for a category.
nonisolated struct ShotTypeWinRate: Sendable, Equatable {
    /// Total shots hit in this category (including undecided/in-progress).
    let totalShots: Int
    /// Shots whose point reached a recorded outcome.
    let decidedShots: Int
    /// Decided shots belonging to points won by the player.
    let wonShots: Int

    /// Empty zero-valued win-rate instance.
    static let zero = ShotTypeWinRate(totalShots: 0, decidedShots: 0, wonShots: 0)

    /// Win rate percentage (`wonShots / decidedShots * 100`), or 0 when undecided.
    var winRatePct: Float {
        decidedShots > 0 ? Float(wonShots) * 100 / Float(decidedShots) : 0
    }
}

/// Comprehensive match win-rate breakdown across serve/receive, wings, spins, stroke tiers, and rally lengths.
nonisolated struct MatchShotWinRateSummary: Sendable, Equatable {
    /// Total shots hit in the match.
    let totalMatchShots: Int
    /// Total shots belonging to decided points.
    let totalDecidedShots: Int
    /// Total shots belonging to won points.
    let totalWonShots: Int
    /// Win rate when serving.
    let serve: ShotTypeWinRate
    /// Win rate when receiving.
    let receive: ShotTypeWinRate
    /// Win rate across all rally strokes.
    let rally: ShotTypeWinRate
    /// Rate of serves won without opponent return.
    let serveUnreturned: ShotTypeWinRate
    /// Rate of serves lost to serve faults.
    let serveFault: ShotTypeWinRate
    /// Rate of receives lost immediately without a valid return.
    let receiveError: ShotTypeWinRate
    /// Rate of receives won directly from opponent serve faults.
    let receiveOpponentFault: ShotTypeWinRate
    /// Point win rate in 1–3 shot rallies.
    let within3Shots: ShotTypeWinRate
    /// Point win rate in 1–5 shot rallies.
    let within5Shots: ShotTypeWinRate
    /// Point win rate in 6–9 shot rallies.
    let sixToNineShots: ShotTypeWinRate
    /// Point win rate in 10+ shot rallies.
    let tenPlusShots: ShotTypeWinRate
    /// Win rates broken down by 9 serve types.
    let byServeType: [ServeType: ShotTypeWinRate]
    /// Win rates broken down by serve spin tier.
    let byServeSpinTier: [ServeSpinTier: ShotTypeWinRate]
    /// Win rates broken down by court wing.
    let byWing: [Wing: ShotTypeWinRate]
    /// Win rates broken down by rally spin type.
    let bySpin: [SpinType: ShotTypeWinRate]
    /// Win rates broken down by 6 rally stroke tiers.
    let byStrokeTier: [StrokeTier: ShotTypeWinRate]

    /// Aggregate shot-level win rate across all decided shots.
    var overall: ShotTypeWinRate {
        ShotTypeWinRate(totalShots: totalMatchShots, decidedShots: totalDecidedShots, wonShots: totalWonShots)
    }

    /// Overall point winrate across all serve and receive points.
    var pointOverall: ShotTypeWinRate {
        let decidedPts = serve.decidedShots + receive.decidedShots
        let wonPts = serve.wonShots + receive.wonShots
        if decidedPts > 0 {
            return ShotTypeWinRate(totalShots: serve.totalShots + receive.totalShots, decidedShots: decidedPts, wonShots: wonPts)
        }
        return overall
    }

    /// Empty summary with `.zero` entries for every enum key.
    static let empty = MatchShotWinRateSummary(
        totalMatchShots: 0,
        totalDecidedShots: 0,
        totalWonShots: 0,
        serve: .zero,
        receive: .zero,
        rally: .zero,
        serveUnreturned: .zero,
        serveFault: .zero,
        receiveError: .zero,
        receiveOpponentFault: .zero,
        within3Shots: .zero,
        within5Shots: .zero,
        sixToNineShots: .zero,
        tenPlusShots: .zero,
        byServeType: Dictionary(uniqueKeysWithValues: ServeType.allCases.map { ($0, .zero) }),
        byServeSpinTier: Dictionary(uniqueKeysWithValues: ServeSpinTier.allCases.map { ($0, .zero) }),
        byWing: Dictionary(uniqueKeysWithValues: Wing.allCases.map { ($0, .zero) }),
        bySpin: Dictionary(uniqueKeysWithValues: SpinType.allCases.map { ($0, .zero) }),
        byStrokeTier: Dictionary(uniqueKeysWithValues: StrokeTier.allCases.map { ($0, .zero) })
    )

    /// Computes a local-player win-rate summary from aggregated match stats.
    static func fromAggregates(
        stats: SessionStats,
        pointWins: PointWinStats,
        shotWins: ShotCategoryWinStats
    ) -> MatchShotWinRateSummary {
        // Step 1: Return early if no shots or points were logged.
        let totalShots = stats.serveCount + stats.totalRallyShots
        let totalDecided = shotWins.serveDecidedShots + shotWins.rallyDecidedShots
        let totalWon = shotWins.serveWonShots + shotWins.rallyWonShots
        if totalShots == 0, totalDecided == 0, pointWins.serveTotalPoints == 0, pointWins.receiveTotalPoints == 0 {
            return .empty
        }
        // Step 2: Reconcile point-level and shot-level serve totals, preferring pointWins when available.
        let serveDecided = max(shotWins.serveDecidedShots, pointWins.serveTotalPoints)
        let serveTotal = max(stats.serveCount, serveDecided)
        let serveWon = (pointWins.serveTotalPoints >= shotWins.serveDecidedShots && pointWins.serveTotalPoints > 0)
            ? pointWins.serveWonPoints
            : shotWins.serveWonShots

        // Step 3: Populate all top-level and per-category ShotTypeWinRate entries.
        return buildSummary(
            totalMatchShots: totalShots,
            totalDecidedShots: totalDecided,
            totalWonShots: totalWon,
            stats: stats,
            shotWins: shotWins,
            serve: ShotTypeWinRate(totalShots: serveTotal, decidedShots: serveDecided, wonShots: serveWon),
            receive: ShotTypeWinRate(
                totalShots: pointWins.receiveTotalPoints,
                decidedShots: pointWins.receiveTotalPoints,
                wonShots: pointWins.receiveWonPoints
            ),
            serveUnreturned: ShotTypeWinRate(
                totalShots: pointWins.serveTotalPoints,
                decidedShots: pointWins.serveTotalPoints,
                wonShots: pointWins.serveUnreturnedCount
            ),
            serveFault: ShotTypeWinRate(
                totalShots: pointWins.serveTotalPoints,
                decidedShots: pointWins.serveTotalPoints,
                wonShots: pointWins.serveFaultCount
            ),
            receiveError: ShotTypeWinRate(
                totalShots: pointWins.receiveTotalPoints,
                decidedShots: pointWins.receiveTotalPoints,
                wonShots: pointWins.receiveErrorCount
            ),
            receiveOpponentFault: ShotTypeWinRate(
                totalShots: pointWins.receiveTotalPoints,
                decidedShots: pointWins.receiveTotalPoints,
                wonShots: pointWins.receiveOpponentFaultCount
            ),
            within3: ShotTypeWinRate(
                totalShots: stats.within3Count,
                decidedShots: stats.within3Count,
                wonShots: pointWins.within3Won
            ),
            within5: ShotTypeWinRate(
                totalShots: stats.within5Count,
                decidedShots: stats.within5Count,
                wonShots: pointWins.within5Won
            ),
            sixToNine: ShotTypeWinRate(
                totalShots: stats.sixToNineCount,
                decidedShots: stats.sixToNineCount,
                wonShots: pointWins.sixToNineWon
            ),
            tenPlus: ShotTypeWinRate(
                totalShots: stats.tenPlusCount,
                decidedShots: stats.tenPlusCount,
                wonShots: pointWins.tenPlusWon
            )
        )
    }

    /// Computes an opponent-perspective win-rate summary by inverting point-level outcomes.
    static func fromOpponentAggregates(
        matchStats: SessionStats,
        matchPointWins: PointWinStats,
        opponentStats: SessionStats,
        opponentShotWins: ShotCategoryWinStats
    ) -> MatchShotWinRateSummary {
        // Step 1: Return early if neither opponent shots nor point outcomes exist.
        let totalShots = opponentStats.serveCount + opponentStats.totalRallyShots
        let totalDecided = opponentShotWins.serveDecidedShots + opponentShotWins.rallyDecidedShots
        let totalWon = opponentShotWins.serveWonShots + opponentShotWins.rallyWonShots
        if totalShots == 0, totalDecided == 0, matchPointWins.serveTotalPoints == 0, matchPointWins.receiveTotalPoints == 0 {
            return .empty
        }
        // Step 2: Mirror local serve/receive point outcomes into opponent serve/receive rates.
        let oppServeTotal = matchPointWins.receiveTotalPoints
        let oppServeWon = max(oppServeTotal - matchPointWins.receiveWonPoints, 0)
        let oppServeUnreturned = matchPointWins.receiveErrorCount
        let oppServeFault = matchPointWins.receiveOpponentFaultCount
        let oppServeDecided = max(opponentShotWins.serveDecidedShots, oppServeTotal)
        let oppServeTotalShots = max(opponentStats.serveCount, oppServeDecided)
        let oppServeWonShots = (oppServeTotal >= opponentShotWins.serveDecidedShots && oppServeTotal > 0)
            ? oppServeWon
            : opponentShotWins.serveWonShots
        let oppReceiveTotal = matchPointWins.serveTotalPoints
        let oppReceiveWon = max(oppReceiveTotal - matchPointWins.serveWonPoints, 0)
        let oppReceiveError = matchPointWins.serveUnreturnedCount
        let oppReceiveOpponentFault = matchPointWins.serveFaultCount

        // Step 3: Build the summary using opponent shot stats and complemented rally-length win counts.
        return buildSummary(
            totalMatchShots: totalShots,
            totalDecidedShots: totalDecided,
            totalWonShots: totalWon,
            stats: opponentStats,
            shotWins: opponentShotWins,
            serve: ShotTypeWinRate(totalShots: oppServeTotalShots, decidedShots: oppServeDecided, wonShots: oppServeWonShots),
            receive: ShotTypeWinRate(totalShots: oppReceiveTotal, decidedShots: oppReceiveTotal, wonShots: oppReceiveWon),
            serveUnreturned: ShotTypeWinRate(totalShots: oppServeTotal, decidedShots: oppServeTotal, wonShots: oppServeUnreturned),
            serveFault: ShotTypeWinRate(totalShots: oppServeTotal, decidedShots: oppServeTotal, wonShots: oppServeFault),
            receiveError: ShotTypeWinRate(totalShots: oppReceiveTotal, decidedShots: oppReceiveTotal, wonShots: oppReceiveError),
            receiveOpponentFault: ShotTypeWinRate(
                totalShots: oppReceiveTotal,
                decidedShots: oppReceiveTotal,
                wonShots: oppReceiveOpponentFault
            ),
            within3: ShotTypeWinRate(
                totalShots: matchStats.within3Count,
                decidedShots: matchStats.within3Count,
                wonShots: max(matchStats.within3Count - matchPointWins.within3Won, 0)
            ),
            within5: ShotTypeWinRate(
                totalShots: matchStats.within5Count,
                decidedShots: matchStats.within5Count,
                wonShots: max(matchStats.within5Count - matchPointWins.within5Won, 0)
            ),
            sixToNine: ShotTypeWinRate(
                totalShots: matchStats.sixToNineCount,
                decidedShots: matchStats.sixToNineCount,
                wonShots: max(matchStats.sixToNineCount - matchPointWins.sixToNineWon, 0)
            ),
            tenPlus: ShotTypeWinRate(
                totalShots: matchStats.tenPlusCount,
                decidedShots: matchStats.tenPlusCount,
                wonShots: max(matchStats.tenPlusCount - matchPointWins.tenPlusWon, 0)
            )
        )
    }

    /// Assembles a MatchShotWinRateSummary from pre-resolved point rates and raw shot category counters.
    private static func buildSummary(
        totalMatchShots: Int,
        totalDecidedShots: Int,
        totalWonShots: Int,
        stats: SessionStats,
        shotWins: ShotCategoryWinStats,
        serve: ShotTypeWinRate,
        receive: ShotTypeWinRate,
        serveUnreturned: ShotTypeWinRate,
        serveFault: ShotTypeWinRate,
        receiveError: ShotTypeWinRate,
        receiveOpponentFault: ShotTypeWinRate,
        within3: ShotTypeWinRate,
        within5: ShotTypeWinRate,
        sixToNine: ShotTypeWinRate,
        tenPlus: ShotTypeWinRate
    ) -> MatchShotWinRateSummary {
        MatchShotWinRateSummary(
            totalMatchShots: totalMatchShots,
            totalDecidedShots: totalDecidedShots,
            totalWonShots: totalWonShots,
            serve: serve,
            receive: receive,
            rally: ShotTypeWinRate(
                totalShots: stats.totalRallyShots,
                decidedShots: shotWins.rallyDecidedShots,
                wonShots: shotWins.rallyWonShots
            ),
            serveUnreturned: serveUnreturned,
            serveFault: serveFault,
            receiveError: receiveError,
            receiveOpponentFault: receiveOpponentFault,
            within3Shots: within3,
            within5Shots: within5,
            sixToNineShots: sixToNine,
            tenPlusShots: tenPlus,
            byServeType: [
                .pendulumTopspin: ShotTypeWinRate(
                    totalShots: stats.pendulumTopspinCount,
                    decidedShots: shotWins.pendulumTopspinDecidedShots,
                    wonShots: shotWins.pendulumTopspinWonShots
                ),
                .pendulumSidespin: ShotTypeWinRate(
                    totalShots: stats.pendulumSidespinCount,
                    decidedShots: shotWins.pendulumSidespinDecidedShots,
                    wonShots: shotWins.pendulumSidespinWonShots
                ),
                .pendulumBackspin: ShotTypeWinRate(
                    totalShots: stats.pendulumBackspinCount,
                    decidedShots: shotWins.pendulumBackspinDecidedShots,
                    wonShots: shotWins.pendulumBackspinWonShots
                ),
                .revPendulumTopspin: ShotTypeWinRate(
                    totalShots: stats.revPendulumTopspinCount,
                    decidedShots: shotWins.revPendulumTopspinDecidedShots,
                    wonShots: shotWins.revPendulumTopspinWonShots
                ),
                .revPendulumSidespin: ShotTypeWinRate(
                    totalShots: stats.revPendulumSidespinCount,
                    decidedShots: shotWins.revPendulumSidespinDecidedShots,
                    wonShots: shotWins.revPendulumSidespinWonShots
                ),
                .revPendulumBackspin: ShotTypeWinRate(
                    totalShots: stats.revPendulumBackspinCount,
                    decidedShots: shotWins.revPendulumBackspinDecidedShots,
                    wonShots: shotWins.revPendulumBackspinWonShots
                ),
                .topspin: ShotTypeWinRate(
                    totalShots: stats.straightTopspinServeCount,
                    decidedShots: shotWins.straightTopspinServeDecidedShots,
                    wonShots: shotWins.straightTopspinServeWonShots
                ),
                .backspin: ShotTypeWinRate(
                    totalShots: stats.straightBackspinServeCount,
                    decidedShots: shotWins.straightBackspinServeDecidedShots,
                    wonShots: shotWins.straightBackspinServeWonShots
                ),
                .flat: ShotTypeWinRate(
                    totalShots: stats.flatServeCount,
                    decidedShots: shotWins.flatServeDecidedShots,
                    wonShots: shotWins.flatServeWonShots
                ),
            ],
            byServeSpinTier: [
                .heavy: ShotTypeWinRate(
                    totalShots: stats.serveHeavyCount,
                    decidedShots: shotWins.serveHeavyDecidedShots,
                    wonShots: shotWins.serveHeavyWonShots
                ),
                .light: ShotTypeWinRate(
                    totalShots: stats.serveLightCount,
                    decidedShots: shotWins.serveLightDecidedShots,
                    wonShots: shotWins.serveLightWonShots
                ),
                .flat: ShotTypeWinRate(
                    totalShots: stats.serveFlatTierCount,
                    decidedShots: shotWins.serveFlatTierDecidedShots,
                    wonShots: shotWins.serveFlatTierWonShots
                ),
            ],
            byWing: [
                .forehand: ShotTypeWinRate(
                    totalShots: stats.forehandCount,
                    decidedShots: shotWins.fhDecidedShots,
                    wonShots: shotWins.fhWonShots
                ),
                .backhand: ShotTypeWinRate(
                    totalShots: stats.backhandCount,
                    decidedShots: shotWins.bhDecidedShots,
                    wonShots: shotWins.bhWonShots
                ),
                .middle: ShotTypeWinRate(
                    totalShots: stats.middleCount,
                    decidedShots: shotWins.midDecidedShots,
                    wonShots: shotWins.midWonShots
                ),
            ],
            bySpin: [
                .topspin: ShotTypeWinRate(
                    totalShots: stats.topspinCount,
                    decidedShots: shotWins.topspinDecidedShots,
                    wonShots: shotWins.topspinWonShots
                ),
                .chop: ShotTypeWinRate(
                    totalShots: stats.chopCount,
                    decidedShots: shotWins.chopDecidedShots,
                    wonShots: shotWins.chopWonShots
                ),
                .flat: ShotTypeWinRate(
                    totalShots: stats.flatCount,
                    decidedShots: shotWins.flatDecidedShots,
                    wonShots: shotWins.flatWonShots
                ),
            ],
            byStrokeTier: [
                .heavyLoop: ShotTypeWinRate(
                    totalShots: stats.heavyLoopCount,
                    decidedShots: shotWins.heavyLoopDecidedShots,
                    wonShots: shotWins.heavyLoopWonShots
                ),
                .lightTopspin: ShotTypeWinRate(
                    totalShots: stats.lightTopspinCount,
                    decidedShots: shotWins.lightTopspinDecidedShots,
                    wonShots: shotWins.lightTopspinWonShots
                ),
                .fastDrive: ShotTypeWinRate(
                    totalShots: stats.fastDriveCount,
                    decidedShots: shotWins.fastDriveDecidedShots,
                    wonShots: shotWins.fastDriveWonShots
                ),
                .flatBlock: ShotTypeWinRate(
                    totalShots: stats.flatBlockCount,
                    decidedShots: shotWins.flatBlockDecidedShots,
                    wonShots: shotWins.flatBlockWonShots
                ),
                .pushLightChop: ShotTypeWinRate(
                    totalShots: stats.pushLightChopCount,
                    decidedShots: shotWins.pushLightChopDecidedShots,
                    wonShots: shotWins.pushLightChopWonShots
                ),
                .heavyChop: ShotTypeWinRate(
                    totalShots: stats.heavyChopCount,
                    decidedShots: shotWins.heavyChopDecidedShots,
                    wonShots: shotWins.heavyChopWonShots
                ),
            ]
        )
    }
}

/// Read-only view model representing a single match with both player and opponent stats.
nonisolated struct MatchSummaryRow: Sendable, Equatable, Identifiable {
    /// Stable identifier matching `matchId`.
    var id: String { matchId }
    /// Unique match identifier.
    let matchId: String
    /// Local calendar date key (`yyyy-MM-dd`).
    let localDate: String
    /// Opponent display username.
    let opponentName: String
    /// Opponent ELO rating string, if available.
    let opponentElo: String?
    /// Opponent dominant hand string, if detected.
    let opponentHand: String?
    /// Whether the match was ranked.
    let isRanked: Bool
    /// Match win/loss result (`nil` if undecided).
    let isWinner: Bool?
    /// Sets won by the local player.
    let localSetsWon: Int
    /// Sets won by the opponent.
    let opponentSetsWon: Int
    /// Formatted per-set scores string.
    let roundScores: String?
    /// Match start time in epoch milliseconds.
    let startedAtMs: Int64
    /// Match end time in epoch milliseconds.
    let endedAtMs: Int64
    /// Whether this match is marked in the user's collection.
    let isCollected: Bool
    /// Whether this match is a doubles match (4 players).
    let isDoubles: Bool
    /// Best-of set count reported by match snapshots, if known.
    let bestOf: Int?
    /// True when the match ended incomplete or forfeited before either side clinched.
    let isIncomplete: Bool
    /// Per-player aggregated stats list for doubles matches (Local, Partner, Opponent 1, Opponent 2).
    let doublesPlayers: [DoublesPlayerStats]
    /// Local player shot statistics.
    let stats: SessionStats
    /// Opponent shot statistics.
    let opponentStats: SessionStats
    /// Local player win-rate summary.
    let localWinRates: MatchShotWinRateSummary
    /// Opponent-perspective win-rate summary.
    let opponentWinRates: MatchShotWinRateSummary

    /// Creates a MatchSummaryRow with defaults for optional doubles metadata.
    init(
        matchId: String,
        localDate: String,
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
        isCollected: Bool,
        isDoubles: Bool = false,
        bestOf: Int? = nil,
        isIncomplete: Bool = false,
        doublesPlayers: [DoublesPlayerStats] = [],
        stats: SessionStats,
        opponentStats: SessionStats,
        localWinRates: MatchShotWinRateSummary,
        opponentWinRates: MatchShotWinRateSummary
    ) {
        self.matchId = matchId
        self.localDate = localDate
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
        self.doublesPlayers = doublesPlayers
        self.stats = stats
        self.opponentStats = opponentStats
        self.localWinRates = localWinRates
        self.opponentWinRates = opponentWinRates
    }

    /// Total shots hit by the local player.
    var totalShots: Int { stats.totalShots }
    /// Total rally shots hit by the local player.
    var totalRallyShots: Int { stats.totalRallyShots }
    /// Local forehand shot count.
    var forehandCount: Int { stats.forehandCount }
    /// Local backhand shot count.
    var backhandCount: Int { stats.backhandCount }
    /// Local middle-zone shot count.
    var middleCount: Int { stats.middleCount }
    /// Local serve shot count.
    var serveCount: Int { stats.serveCount }
    /// Local topspin rally shot count.
    var topspinCount: Int { stats.topspinCount }
    /// Local chop/push rally shot count.
    var chopCount: Int { stats.chopCount }
    /// Local flat rally shot count.
    var flatCount: Int { stats.flatCount }
    /// Local average rally shot speed (m/s).
    var avgSpeedMps: Float { stats.avgSpeedMps }
    /// Local peak rally shot speed (m/s).
    var maxSpeedMps: Float { stats.maxSpeedMps }
    /// Local peak topspin rate (rev/s).
    var maxTopRevPerSec: Float { stats.maxTopRevPerSec }
    /// Local peak backspin rate (rev/s).
    var maxBackRevPerSec: Float { stats.maxBackRevPerSec }
    /// Local peak sidespin rate (rev/s).
    var maxSideRevPerSec: Float { stats.maxSideRevPerSec }
    /// True when zero sets were completed or the match ended incomplete/forfeited.
    var isInvalid: Bool { isIncomplete || (localSetsWon == 0 && opponentSetsWon == 0) }
}

/// Per-player aggregated shot, point, and category win-rate statistics for a doubles match.
nonisolated struct DoublesPlayerStats: Codable, Sendable, Equatable, Identifiable {
    /// Stable identifier matching `playerId`.
    var id: String { playerId }
    /// ETT user ID identifying this player.
    let playerId: String
    /// Display username for this player.
    let playerName: String
    /// Player ELO rating string at match time, if known.
    let elo: String?
    /// Detected dominant paddle hand ("RIGHT" / "LEFT"), if known.
    let hand: String?
    /// Role of this player relative to the local user.
    let role: DoublesPlayerRole
    /// Aggregated shot, speed, spin, and rally-length metrics for this player.
    let stats: SessionStats
    /// Individual serve/receive point and rally-length win metrics for this player.
    let pointWins: PointWinStats
    /// Per-category decided/won shot metrics for this player.
    let shotWins: ShotCategoryWinStats

    /// Creates a new DoublesPlayerStats record.
    init(
        playerId: String,
        playerName: String,
        elo: String? = nil,
        hand: String? = nil,
        role: DoublesPlayerRole,
        stats: SessionStats = SessionStats(),
        pointWins: PointWinStats = PointWinStats(),
        shotWins: ShotCategoryWinStats = ShotCategoryWinStats()
    ) {
        self.playerId = playerId
        self.playerName = playerName
        self.elo = elo
        self.hand = hand
        self.role = role
        self.stats = stats
        self.pointWins = pointWins
        self.shotWins = shotWins
    }

    /// Pre-computed win-rate breakdown for displaying this player's perspective in MatchDetailView.
    var winRates: MatchShotWinRateSummary {
        MatchShotWinRateSummary.fromAggregates(stats: stats, pointWins: pointWins, shotWins: shotWins)
    }

    /// Merges incremental delta stats into this player's accumulated record.
    func mergeWith(_ delta: DoublesPlayerStats) -> DoublesPlayerStats {
        DoublesPlayerStats(
            playerId: playerId,
            playerName: delta.playerName.isEmpty ? playerName : delta.playerName,
            elo: delta.elo ?? elo,
            hand: delta.hand ?? hand,
            role: role,
            stats: stats.mergeWith(delta.stats),
            pointWins: pointWins.mergeWith(delta.pointWins),
            shotWins: shotWins.mergeWith(delta.shotWins)
        )
    }

    /// Merges existing and delta per-player doubles stats lists keyed by playerId.
    static func mergeLists(existing: [DoublesPlayerStats], delta: [DoublesPlayerStats]) -> [DoublesPlayerStats] {
        if delta.isEmpty { return existing }
        if existing.isEmpty { return delta.sorted { $0.role.sortOrder < $1.role.sortOrder } }
        var map: [String: DoublesPlayerStats] = [:]
        var order: [String] = []
        for p in existing {
            map[p.playerId] = p
            order.append(p.playerId)
        }
        for d in delta {
            if let cur = map[d.playerId] {
                map[d.playerId] = cur.mergeWith(d)
            } else {
                map[d.playerId] = d
                order.append(d.playerId)
            }
        }
        return order.compactMap { map[$0] }.sorted { $0.role.sortOrder < $1.role.sortOrder }
    }
}

/// Incremental match metadata and stats delta emitted by EttLogParser for database upsert.
nonisolated struct MatchBatchUpdate: Sendable, Equatable {
    /// Unique match identifier.
    let matchId: String
    /// Local calendar date key (`yyyy-MM-dd`).
    let localDate: String
    /// ISO week key (`yyyy-Www`).
    let localWeek: String
    /// Calendar month key (`yyyy-MM`).
    let localMonth: String
    /// Opponent username.
    let opponentName: String
    /// Opponent ELO rating string, if present.
    let opponentElo: String?
    /// Opponent detected hand string, if known.
    let opponentHand: String?
    /// Ranked flag when newly learned from MatchCreated, or nil on partial updates.
    let isRanked: Bool?
    /// Match winner state if resolved in this batch.
    let isWinner: Bool?
    /// Latest local sets won count.
    let localSetsWon: Int
    /// Latest opponent sets won count.
    let opponentSetsWon: Int
    /// Formatted round scores string when updated.
    let roundScores: String?
    /// Indicates `roundScores` came from an authoritative server snapshot rather than heuristic point inference.
    let hasSnapshotRoundScores: Bool
    /// Match start timestamp in epoch ms.
    let startedAtMs: Int64
    /// Match end timestamp in epoch ms.
    let endedAtMs: Int64
    /// Whether this match is a doubles match (4 players).
    let isDoubles: Bool
    /// Best-of set count reported by match snapshots, if known.
    let bestOf: Int?
    /// True when the match ended incomplete or forfeited before either side clinched.
    let isIncomplete: Bool
    /// Incremental per-player doubles stats deltas for this match.
    let doublesPlayersDelta: [DoublesPlayerStats]
    /// Incremental local player shot stats from this log chunk.
    let statsDelta: SessionStats
    /// Incremental point win stats from this log chunk.
    let pointWinsDelta: PointWinStats
    /// Incremental local shot category win stats from this log chunk.
    let shotWinsDelta: ShotCategoryWinStats
    /// Incremental opponent shot stats from this log chunk.
    let opponentStatsDelta: SessionStats
    /// Incremental opponent shot category win stats from this log chunk.
    let opponentShotWinsDelta: ShotCategoryWinStats

    /// Creates a MatchBatchUpdate with defaults for optional doubles metadata.
    init(
        matchId: String,
        localDate: String,
        localWeek: String,
        localMonth: String,
        opponentName: String,
        opponentElo: String?,
        opponentHand: String?,
        isRanked: Bool?,
        isWinner: Bool?,
        localSetsWon: Int,
        opponentSetsWon: Int,
        roundScores: String?,
        hasSnapshotRoundScores: Bool,
        startedAtMs: Int64,
        endedAtMs: Int64,
        isDoubles: Bool = false,
        bestOf: Int? = nil,
        isIncomplete: Bool = false,
        doublesPlayersDelta: [DoublesPlayerStats] = [],
        statsDelta: SessionStats,
        pointWinsDelta: PointWinStats,
        shotWinsDelta: ShotCategoryWinStats,
        opponentStatsDelta: SessionStats,
        opponentShotWinsDelta: ShotCategoryWinStats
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
        self.hasSnapshotRoundScores = hasSnapshotRoundScores
        self.startedAtMs = startedAtMs
        self.endedAtMs = endedAtMs
        self.isDoubles = isDoubles
        self.bestOf = bestOf
        self.isIncomplete = isIncomplete
        self.doublesPlayersDelta = doublesPlayersDelta
        self.statsDelta = statsDelta
        self.pointWinsDelta = pointWinsDelta
        self.shotWinsDelta = shotWinsDelta
        self.opponentStatsDelta = opponentStatsDelta
        self.opponentShotWinsDelta = opponentShotWinsDelta
    }
}

/// Incremental free-practice stats delta for a single calendar day.
nonisolated struct FreePracticeDayDelta: Sendable, Equatable {
    /// Local calendar date key (`yyyy-MM-dd`).
    let localDate: String
    /// ISO week key (`yyyy-Www`).
    let localWeek: String
    /// Calendar month key (`yyyy-MM`).
    let localMonth: String
    /// Incremental free-practice stats for this date.
    let stats: SessionStats
}

/// Immutable cursor snapshot capturing parser resume state for a log file.
nonisolated struct IngestedFileSnapshot: Sendable, Equatable {
    /// Log filename on the server.
    let fileName: String
    /// Start timestamp parsed from the filename (epoch ms).
    let fileStartTimeMs: Int64
    /// Last ingested byte offset in the log file.
    let lastByteOffset: Int64
    /// Last parsed wall-clock timestamp (epoch ms).
    let lastWallTimeMs: Int64
    /// Last parsed elapsed time counter (ms).
    let lastElapsedMs: Int64
    /// Last parsed game frame counter.
    let lastFrame: Int64
    /// Raw DominantHand string saved across chunks.
    let lastPaddleHand: String?
    /// Raw TableSide string saved across chunks.
    let lastTableSide: String?
    /// Whether the file has been finalized as complete.
    let isFinalized: Bool
    /// Timestamp (epoch ms) of the last sync update.
    let updatedAtMs: Int64
    /// Last observed local player user ID.
    let lastLocalPlayerId: String?
    /// Last observed local player display name.
    let lastLocalPlayerName: String?
    /// Active unclosed match ID at chunk end, if any.
    let activeMatchId: String?
    /// Active opponent username at chunk end, if any.
    let activeOpponent: String?
    /// Active opponent ELO at chunk end, if any.
    let activeOpponentElo: String?
    /// Active opponent hand at chunk end, if any.
    let activeOpponentHand: String?
}
