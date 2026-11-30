import Foundation

nonisolated struct ClassifiedShot: Sendable, Equatable {
    let wing: Wing
    let isServe: Bool
    let serveType: ServeType?
    let serveSpinTier: ServeSpinTier?
    let spinType: SpinType
    let strokeTier: StrokeTier
    let speedMps: Float
    let topRevPerSec: Float
    let sideRevPerSec: Float
    let totalRevPerSec: Float
    let contactPos: Vec3

    func asServe() -> ClassifiedShot {
        ClassifiedShot(
            wing: wing,
            isServe: true,
            serveType: ServeType.classify(topRevPerSec: topRevPerSec, sideRevPerSec: sideRevPerSec),
            serveSpinTier: ServeSpinTier.classify(topRevPerSec: topRevPerSec, sideRevPerSec: sideRevPerSec),
            spinType: spinType,
            strokeTier: strokeTier,
            speedMps: speedMps,
            topRevPerSec: topRevPerSec,
            sideRevPerSec: sideRevPerSec,
            totalRevPerSec: totalRevPerSec,
            contactPos: contactPos
        )
    }
}

nonisolated enum StrokeClassifier {
    static let defaultDeadzoneMeters: Float = 0.10
    private static let minContactY: Float = 0.20
    private static let maxTableAbsX: Float = 2.50
    private static let maxTableAbsZ: Float = 5.00
    private static let minSpeedMps: Float = 1.0
    private static let minForwardVz: Float = 0.5
    private static let lightTopspinRevPerSec: Float = 30.0
    private static let heavyLoopRevPerSec: Float = 100.0
    private static let lightChopRevPerSec: Float = -15.0
    private static let heavyChopRevPerSec: Float = -40.0
    private static let fastDriveSpeedMps: Float = 12.0

    static func classify(
        pos: Vec3,
        vel: Vec3,
        rRateDegPerSec: Vec3,
        tableSide: TableSide,
        dominantHand: DominantHand,
        gameState: GameState,
        deadzoneMeters: Float = defaultDeadzoneMeters,
        isServeOverride: BooleanCompat = false
    ) -> ClassifiedShot? {
        if pos.y < minContactY { return nil }
        if abs(pos.x) > maxTableAbsX || abs(pos.z) > maxTableAbsZ { return nil }

        let speedMps = vel.magnitude()
        if speedMps < minSpeedMps { return nil }

        let isSideA: Bool
        switch tableSide {
        case .sideA:
            isSideA = true
        case .sideB:
            isSideA = false
        case .spectator:
            if pos.z < 0, vel.z > minForwardVz {
                isSideA = true
            } else if pos.z > 0, vel.z < -minForwardVz {
                isSideA = false
            } else {
                return nil
            }
        }

        let fwdV = isSideA ? vel.z : -vel.z
        if fwdV <= minForwardVz { return nil }

        let sideSign: Float = isSideA ? 1 : -1
        let handSign: Float = dominantHand == .right ? 1 : -1

        let lat = pos.x * sideSign * handSign
        let wing: Wing = if lat > deadzoneMeters {
            .forehand
        } else if lat < -deadzoneMeters {
            .backhand
        } else {
            .middle
        }

        let isServe = isServeOverride ||
            gameState == .postServiceHit ||
            gameState == .postToss ||
            gameState == .potentialStrictFaultHeight

        let horizSpeed = hypot(vel.x, vel.z)
        let hx: Float
        let hz: Float
        if horizSpeed > 1e-4 {
            hx = vel.x / horizSpeed
            hz = vel.z / horizSpeed
        } else {
            hx = 0
            hz = sideSign
        }
        let topRevPerSec = (rRateDegPerSec.x * hz - rRateDegPerSec.z * hx) / 360.0
        let sideRevPerSec = (rRateDegPerSec.y * handSign) / 360.0
        let totalRevPerSec = rRateDegPerSec.magnitude() / 360.0

        let spinType: SpinType = if topRevPerSec >= lightTopspinRevPerSec {
            .topspin
        } else if topRevPerSec <= lightChopRevPerSec {
            .chop
        } else {
            .flat
        }

        let strokeTier: StrokeTier = if topRevPerSec >= heavyLoopRevPerSec {
            .heavyLoop
        } else if topRevPerSec <= heavyChopRevPerSec {
            .heavyChop
        } else if topRevPerSec <= lightChopRevPerSec {
            .pushLightChop
        } else if speedMps >= fastDriveSpeedMps {
            .fastDrive
        } else if topRevPerSec >= lightTopspinRevPerSec {
            .lightTopspin
        } else {
            .flatBlock
        }

        let serveType = isServe ? ServeType.classify(topRevPerSec: topRevPerSec, sideRevPerSec: sideRevPerSec) : nil
        let serveSpinTier = isServe ? ServeSpinTier.classify(topRevPerSec: topRevPerSec, sideRevPerSec: sideRevPerSec) : nil

        return ClassifiedShot(
            wing: wing,
            isServe: isServe,
            serveType: serveType,
            serveSpinTier: serveSpinTier,
            spinType: spinType,
            strokeTier: strokeTier,
            speedMps: speedMps,
            topRevPerSec: topRevPerSec,
            sideRevPerSec: sideRevPerSec,
            totalRevPerSec: totalRevPerSec,
            contactPos: pos
        )
    }

    typealias BooleanCompat = Bool
}
