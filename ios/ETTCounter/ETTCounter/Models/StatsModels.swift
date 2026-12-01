import Foundation

/// Distributes rounded integer percentages across mutually exclusive counts so non-empty shares always sum to 100.
nonisolated func computeNormalizedPercentages(_ counts: [Int]) -> [Int] {
    guard !counts.isEmpty else { return [] }
    let total = counts.reduce(0) { $0 + max($1, 0) }
    guard total > 0 else { return Array(repeating: 0, count: counts.count) }

    let exactPcts = counts.map { Double(max($0, 0)) * 100.0 / Double(total) }
    var floors = exactPcts.map { Int(floor($0)) }
    var remainder = 100 - floors.reduce(0, +)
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

nonisolated struct SessionStats: Codable, Sendable, Equatable {
    var totalRallyShots: Int = 0
    var serveCount: Int = 0
    var forehandCount: Int = 0
    var middleCount: Int = 0
    var backhandCount: Int = 0
    var topspinCount: Int = 0
    var chopCount: Int = 0
    var flatCount: Int = 0
    var sumRallySpeedMps: Double = 0.0
    var maxSpeedMps: Float = 0
    var maxTopRevPerSec: Float = 0
    var maxBackRevPerSec: Float = 0
    var maxSideRevPerSec: Float = 0

    // 9 ServeType counters
    var pendulumTopspinCount: Int = 0
    var pendulumSidespinCount: Int = 0
    var pendulumBackspinCount: Int = 0
    var revPendulumTopspinCount: Int = 0
    var revPendulumSidespinCount: Int = 0
    var revPendulumBackspinCount: Int = 0
    var straightTopspinServeCount: Int = 0
    var straightBackspinServeCount: Int = 0
    var flatServeCount: Int = 0

    // 3 ServeSpinTier counters
    var serveHeavyCount: Int = 0
    var serveLightCount: Int = 0
    var serveFlatTierCount: Int = 0

    // 6 StrokeTier counters (rally only)
    var heavyLoopCount: Int = 0
    var lightTopspinCount: Int = 0
    var fastDriveCount: Int = 0
    var flatBlockCount: Int = 0
    var pushLightChopCount: Int = 0
    var heavyChopCount: Int = 0

    // Rally length distribution
    var totalRallies: Int = 0
    var within3Count: Int = 0
    var within5Count: Int = 0
    var sixToNineCount: Int = 0
    var tenPlusCount: Int = 0

    var totalShots: Int { serveCount + totalRallyShots }

    var avgSpeedMps: Float {
        totalRallyShots > 0 ? Float(sumRallySpeedMps / Double(totalRallyShots)) : 0
    }

    var hasShots: Bool {
        totalRallyShots > 0 || serveCount > 0
    }

    var isNonZero: Bool {
        totalRallyShots > 0 || serveCount > 0 || totalRallies > 0
    }

    func mergeWith(_ delta: SessionStats) -> SessionStats {
        SessionStats(
            totalRallyShots: totalRallyShots + delta.totalRallyShots,
            serveCount: serveCount + delta.serveCount,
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

    func withShot(_ shot: ClassifiedShot) -> SessionStats {
        var copy = self
        let topPeak = shot.topRevPerSec > 0 ? shot.topRevPerSec : 0
        let backPeak = shot.topRevPerSec < 0 ? -shot.topRevPerSec : 0
        let sidePeak = abs(shot.sideRevPerSec)
        copy.maxTopRevPerSec = max(maxTopRevPerSec, topPeak)
        copy.maxBackRevPerSec = max(maxBackRevPerSec, backPeak)
        copy.maxSideRevPerSec = max(maxSideRevPerSec, sidePeak)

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

        copy.totalRallyShots += 1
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

nonisolated struct PointWinStats: Codable, Sendable, Equatable {
    var serveTotalPoints: Int = 0
    var serveWonPoints: Int = 0
    var serveUnreturnedCount: Int = 0
    var serveFaultCount: Int = 0
    var receiveTotalPoints: Int = 0
    var receiveWonPoints: Int = 0
    var receiveErrorCount: Int = 0
    var receiveOpponentFaultCount: Int = 0
    var within3Won: Int = 0
    var within5Won: Int = 0
    var sixToNineWon: Int = 0
    var tenPlusWon: Int = 0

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
}

nonisolated struct ShotCategoryWinStats: Codable, Sendable, Equatable {
    var serveDecidedShots: Int = 0
    var serveWonShots: Int = 0
    var rallyDecidedShots: Int = 0
    var rallyWonShots: Int = 0
    var fhDecidedShots: Int = 0
    var fhWonShots: Int = 0
    var midDecidedShots: Int = 0
    var midWonShots: Int = 0
    var bhDecidedShots: Int = 0
    var bhWonShots: Int = 0
    var topspinDecidedShots: Int = 0
    var topspinWonShots: Int = 0
    var chopDecidedShots: Int = 0
    var chopWonShots: Int = 0
    var flatDecidedShots: Int = 0
    var flatWonShots: Int = 0
    var pendulumTopspinDecidedShots: Int = 0
    var pendulumTopspinWonShots: Int = 0
    var pendulumSidespinDecidedShots: Int = 0
    var pendulumSidespinWonShots: Int = 0
    var pendulumBackspinDecidedShots: Int = 0
    var pendulumBackspinWonShots: Int = 0
    var revPendulumTopspinDecidedShots: Int = 0
    var revPendulumTopspinWonShots: Int = 0
    var revPendulumSidespinDecidedShots: Int = 0
    var revPendulumSidespinWonShots: Int = 0
    var revPendulumBackspinDecidedShots: Int = 0
    var revPendulumBackspinWonShots: Int = 0
    var straightTopspinServeDecidedShots: Int = 0
    var straightTopspinServeWonShots: Int = 0
    var straightBackspinServeDecidedShots: Int = 0
    var straightBackspinServeWonShots: Int = 0
    var flatServeDecidedShots: Int = 0
    var flatServeWonShots: Int = 0
    var serveHeavyDecidedShots: Int = 0
    var serveHeavyWonShots: Int = 0
    var serveLightDecidedShots: Int = 0
    var serveLightWonShots: Int = 0
    var serveFlatTierDecidedShots: Int = 0
    var serveFlatTierWonShots: Int = 0
    var heavyLoopDecidedShots: Int = 0
    var heavyLoopWonShots: Int = 0
    var lightTopspinDecidedShots: Int = 0
    var lightTopspinWonShots: Int = 0
    var fastDriveDecidedShots: Int = 0
    var fastDriveWonShots: Int = 0
    var flatBlockDecidedShots: Int = 0
    var flatBlockWonShots: Int = 0
    var pushLightChopDecidedShots: Int = 0
    var pushLightChopWonShots: Int = 0
    var heavyChopDecidedShots: Int = 0
    var heavyChopWonShots: Int = 0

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

    func withDecidedShot(_ shot: ClassifiedShot, won: Bool) -> ShotCategoryWinStats {
        let w = won ? 1 : 0
        var copy = self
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

nonisolated struct PeriodCountStats: Sendable, Equatable, Identifiable {
    var id: String { periodKey }
    let periodKey: String
    let totalRallyShots: Int
    let forehandCount: Int
    let backhandCount: Int
    let middleCount: Int
    let serveCount: Int
    let topspinCount: Int
    let chopCount: Int
    let flatCount: Int
    let matchCount: Int
    let activeDaysCount: Int
    let avgSpeedMps: Float
    let maxSpeedMps: Float
    let maxTopRevPerSec: Float
    let maxBackRevPerSec: Float
    let maxSideRevPerSec: Float
    let matchWins: Int
    let matchLosses: Int

    var totalShots: Int { serveCount + totalRallyShots }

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
        matchLosses: Int = 0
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
    }

    var forehandPct: Float {
        totalRallyShots > 0 ? Float(forehandCount) * 100 / Float(totalRallyShots) : 0
    }

    var backhandPct: Float {
        totalRallyShots > 0 ? Float(backhandCount) * 100 / Float(totalRallyShots) : 0
    }

    var middlePct: Float {
        totalRallyShots > 0 ? Float(middleCount) * 100 / Float(totalRallyShots) : 0
    }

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

nonisolated struct CategoryShareStat: Sendable, Equatable {
    let count: Int
    let total: Int

    var sharePct: Float {
        total > 0 ? Float(count) * 100 / Float(total) : 0
    }
}

nonisolated struct SessionDistributionSummary: Sendable, Equatable {
    let totalRallyShots: Int
    let serveCount: Int
    let totalRallies: Int
    let byWing: [Wing: CategoryShareStat]
    let bySpin: [SpinType: CategoryShareStat]
    let byServeType: [ServeType: CategoryShareStat]
    let byServeSpinTier: [ServeSpinTier: CategoryShareStat]
    let byStrokeTier: [StrokeTier: CategoryShareStat]
    let within3Rallies: CategoryShareStat
    let fourToFiveRallies: CategoryShareStat
    let within5Rallies: CategoryShareStat
    let sixToNineRallies: CategoryShareStat
    let tenPlusRallies: CategoryShareStat

    static let empty = fromStats(SessionStats())

    static func fromStats(_ stats: SessionStats) -> SessionDistributionSummary {
        let rallyTotal = stats.totalRallyShots
        let serveTotal = stats.serveCount
        let ralliesTotal = stats.totalRallies
        return SessionDistributionSummary(
            totalRallyShots: rallyTotal,
            serveCount: serveTotal,
            totalRallies: ralliesTotal,
            byWing: [
                .forehand: CategoryShareStat(count: stats.forehandCount, total: rallyTotal),
                .backhand: CategoryShareStat(count: stats.backhandCount, total: rallyTotal),
                .middle: CategoryShareStat(count: stats.middleCount, total: rallyTotal),
            ],
            bySpin: [
                .topspin: CategoryShareStat(count: stats.topspinCount, total: rallyTotal),
                .chop: CategoryShareStat(count: stats.chopCount, total: rallyTotal),
                .flat: CategoryShareStat(count: stats.flatCount, total: rallyTotal),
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
                .heavyLoop: CategoryShareStat(count: stats.heavyLoopCount, total: rallyTotal),
                .lightTopspin: CategoryShareStat(count: stats.lightTopspinCount, total: rallyTotal),
                .fastDrive: CategoryShareStat(count: stats.fastDriveCount, total: rallyTotal),
                .flatBlock: CategoryShareStat(count: stats.flatBlockCount, total: rallyTotal),
                .pushLightChop: CategoryShareStat(count: stats.pushLightChopCount, total: rallyTotal),
                .heavyChop: CategoryShareStat(count: stats.heavyChopCount, total: rallyTotal),
            ],
            within3Rallies: CategoryShareStat(count: stats.within3Count, total: ralliesTotal),
            fourToFiveRallies: CategoryShareStat(count: max(stats.within5Count - stats.within3Count, 0), total: ralliesTotal),
            within5Rallies: CategoryShareStat(count: stats.within5Count, total: ralliesTotal),
            sixToNineRallies: CategoryShareStat(count: stats.sixToNineCount, total: ralliesTotal),
            tenPlusRallies: CategoryShareStat(count: stats.tenPlusCount, total: ralliesTotal)
        )
    }
}

nonisolated struct FreePracticeSummaryRow: Sendable, Equatable {
    let localDate: String
    let stats: SessionStats

    var totalShots: Int { stats.totalShots }
    var totalRallyShots: Int { stats.totalRallyShots }
    var forehandCount: Int { stats.forehandCount }
    var backhandCount: Int { stats.backhandCount }
    var middleCount: Int { stats.middleCount }
    var serveCount: Int { stats.serveCount }
    var topspinCount: Int { stats.topspinCount }
    var chopCount: Int { stats.chopCount }
    var flatCount: Int { stats.flatCount }
    var avgSpeedMps: Float { stats.avgSpeedMps }
    var maxSpeedMps: Float { stats.maxSpeedMps }
    var maxTopRevPerSec: Float { stats.maxTopRevPerSec }
    var maxBackRevPerSec: Float { stats.maxBackRevPerSec }
    var maxSideRevPerSec: Float { stats.maxSideRevPerSec }
    var hasShots: Bool { stats.hasShots }
    var distribution: SessionDistributionSummary { .fromStats(stats) }
}

nonisolated struct ShotTypeWinRate: Sendable, Equatable {
    let totalShots: Int
    let decidedShots: Int
    let wonShots: Int

    static let zero = ShotTypeWinRate(totalShots: 0, decidedShots: 0, wonShots: 0)

    var winRatePct: Float {
        decidedShots > 0 ? Float(wonShots) * 100 / Float(decidedShots) : 0
    }
}

nonisolated struct MatchShotWinRateSummary: Sendable, Equatable {
    let totalMatchShots: Int
    let totalDecidedShots: Int
    let totalWonShots: Int
    let serve: ShotTypeWinRate
    let receive: ShotTypeWinRate
    let rally: ShotTypeWinRate
    let serveUnreturned: ShotTypeWinRate
    let serveFault: ShotTypeWinRate
    let receiveError: ShotTypeWinRate
    let receiveOpponentFault: ShotTypeWinRate
    let within3Shots: ShotTypeWinRate
    let within5Shots: ShotTypeWinRate
    let sixToNineShots: ShotTypeWinRate
    let tenPlusShots: ShotTypeWinRate
    let byServeType: [ServeType: ShotTypeWinRate]
    let byServeSpinTier: [ServeSpinTier: ShotTypeWinRate]
    let byWing: [Wing: ShotTypeWinRate]
    let bySpin: [SpinType: ShotTypeWinRate]
    let byStrokeTier: [StrokeTier: ShotTypeWinRate]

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

    static func fromAggregates(
        stats: SessionStats,
        pointWins: PointWinStats,
        shotWins: ShotCategoryWinStats
    ) -> MatchShotWinRateSummary {
        let totalShots = stats.serveCount + stats.totalRallyShots
        let totalDecided = shotWins.serveDecidedShots + shotWins.rallyDecidedShots
        let totalWon = shotWins.serveWonShots + shotWins.rallyWonShots
        if totalShots == 0, totalDecided == 0, pointWins.serveTotalPoints == 0, pointWins.receiveTotalPoints == 0 {
            return .empty
        }
        let serveDecided = max(shotWins.serveDecidedShots, pointWins.serveTotalPoints)
        let serveTotal = max(stats.serveCount, serveDecided)
        let serveWon = (pointWins.serveTotalPoints >= shotWins.serveDecidedShots && pointWins.serveTotalPoints > 0)
            ? pointWins.serveWonPoints
            : shotWins.serveWonShots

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

    static func fromOpponentAggregates(
        matchStats: SessionStats,
        matchPointWins: PointWinStats,
        opponentStats: SessionStats,
        opponentShotWins: ShotCategoryWinStats
    ) -> MatchShotWinRateSummary {
        let totalShots = opponentStats.serveCount + opponentStats.totalRallyShots
        let totalDecided = opponentShotWins.serveDecidedShots + opponentShotWins.rallyDecidedShots
        let totalWon = opponentShotWins.serveWonShots + opponentShotWins.rallyWonShots
        if totalShots == 0, totalDecided == 0, matchPointWins.serveTotalPoints == 0, matchPointWins.receiveTotalPoints == 0 {
            return .empty
        }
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

nonisolated struct MatchSummaryRow: Sendable, Equatable, Identifiable {
    var id: String { matchId }
    let matchId: String
    let localDate: String
    let opponentName: String
    let opponentElo: String?
    let opponentHand: String?
    let isRanked: Bool
    let isWinner: Bool?
    let localSetsWon: Int
    let opponentSetsWon: Int
    let roundScores: String?
    let startedAtMs: Int64
    let endedAtMs: Int64
    let stats: SessionStats
    let opponentStats: SessionStats
    let localWinRates: MatchShotWinRateSummary
    let opponentWinRates: MatchShotWinRateSummary

    var totalShots: Int { stats.totalShots }
    var totalRallyShots: Int { stats.totalRallyShots }
    var forehandCount: Int { stats.forehandCount }
    var backhandCount: Int { stats.backhandCount }
    var middleCount: Int { stats.middleCount }
    var serveCount: Int { stats.serveCount }
    var topspinCount: Int { stats.topspinCount }
    var chopCount: Int { stats.chopCount }
    var flatCount: Int { stats.flatCount }
    var avgSpeedMps: Float { stats.avgSpeedMps }
    var maxSpeedMps: Float { stats.maxSpeedMps }
    var maxTopRevPerSec: Float { stats.maxTopRevPerSec }
    var maxBackRevPerSec: Float { stats.maxBackRevPerSec }
    var maxSideRevPerSec: Float { stats.maxSideRevPerSec }
}

nonisolated struct MatchBatchUpdate: Sendable, Equatable {
    let matchId: String
    let localDate: String
    let localWeek: String
    let localMonth: String
    let opponentName: String
    let opponentElo: String?
    let opponentHand: String?
    let isRanked: Bool?
    let isWinner: Bool?
    let localSetsWon: Int
    let opponentSetsWon: Int
    let roundScores: String?
    let hasSnapshotRoundScores: Bool
    let startedAtMs: Int64
    let endedAtMs: Int64
    let statsDelta: SessionStats
    let pointWinsDelta: PointWinStats
    let shotWinsDelta: ShotCategoryWinStats
    let opponentStatsDelta: SessionStats
    let opponentShotWinsDelta: ShotCategoryWinStats
}

nonisolated struct FreePracticeDayDelta: Sendable, Equatable {
    let localDate: String
    let localWeek: String
    let localMonth: String
    let stats: SessionStats
}

nonisolated struct IngestedFileSnapshot: Sendable, Equatable {
    let fileName: String
    let fileStartTimeMs: Int64
    let lastByteOffset: Int64
    let lastWallTimeMs: Int64
    let lastElapsedMs: Int64
    let lastFrame: Int64
    let lastPaddleHand: String?
    let lastTableSide: String?
    let isFinalized: Bool
    let updatedAtMs: Int64
    let lastLocalPlayerId: String?
    let lastLocalPlayerName: String?
    let activeMatchId: String?
    let activeOpponent: String?
    let activeOpponentElo: String?
    let activeOpponentHand: String?
}
