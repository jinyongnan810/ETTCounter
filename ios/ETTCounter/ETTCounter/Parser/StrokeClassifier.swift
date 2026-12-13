import Foundation

/// Result of classifying a single ball hit into court wing, spin, speed, and serve categories.
nonisolated struct ClassifiedShot: Sendable, Equatable {
    /// Court wing / lateral zone from which the shot was struck.
    let wing: Wing
    /// True if the shot occurred during a serve state.
    let isServe: Bool
    /// True if the shot was a return against a ball machine feed.
    let isBallMachine: Bool
    /// Nine-way serve classification when `isServe` is true.
    let serveType: ServeType?
    /// Serve spin intensity tier when `isServe` is true.
    let serveSpinTier: ServeSpinTier?
    /// Overall spin family (topspin, chop, or flat).
    let spinType: SpinType
    /// Detailed 6-tier stroke classification combining spin and speed.
    let strokeTier: StrokeTier
    /// Ball speed magnitude in meters per second.
    let speedMps: Float
    /// Forward/backward topspin component in revolutions per second (positive = topspin).
    let topRevPerSec: Float
    /// Sidespin component adjusted for dominant hand in revolutions per second.
    let sideRevPerSec: Float
    /// Total 3D angular spin magnitude in revolutions per second.
    let totalRevPerSec: Float
    /// 3D ball position at paddle contact in table coordinates.
    let contactPos: Vec3

    /// Re-tags this shot as a serve and computes serve-specific type and spin tier.
    func asServe() -> ClassifiedShot {
        ClassifiedShot(
            wing: wing,
            isServe: true,
            isBallMachine: false,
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

    /// Creates a classified shot with an optional ball machine flag.
    init(
        wing: Wing,
        isServe: Bool,
        isBallMachine: Bool = false,
        serveType: ServeType?,
        serveSpinTier: ServeSpinTier?,
        spinType: SpinType,
        strokeTier: StrokeTier,
        speedMps: Float,
        topRevPerSec: Float,
        sideRevPerSec: Float,
        totalRevPerSec: Float,
        contactPos: Vec3
    ) {
        self.wing = wing
        self.isServe = isServe
        self.isBallMachine = isBallMachine
        self.serveType = serveType
        self.serveSpinTier = serveSpinTier
        self.spinType = spinType
        self.strokeTier = strokeTier
        self.speedMps = speedMps
        self.topRevPerSec = topRevPerSec
        self.sideRevPerSec = sideRevPerSec
        self.totalRevPerSec = totalRevPerSec
        self.contactPos = contactPos
    }
}

/// Converts raw ball contact position, velocity, and spin vectors into a ClassifiedShot.
nonisolated enum StrokeClassifier {
    /// Lateral center deadzone half-width (meters) separating middle shots from FH/BH.
    static let defaultDeadzoneMeters: Float = 0.10
    /// Minimum contact height (meters) to filter out dropped or floor-bouncing balls.
    private static let minContactY: Float = 0.20
    /// Maximum lateral distance from table center (meters) for valid shots.
    private static let maxTableAbsX: Float = 2.50
    /// Maximum longitudinal distance from net (meters) for valid shots.
    private static let maxTableAbsZ: Float = 5.00
    /// Minimum ball speed (m/s) required to treat a hit as an intentional shot.
    private static let minSpeedMps: Float = 1.0
    /// Minimum forward Z velocity (m/s) toward the opponent's table half.
    private static let minForwardVz: Float = 0.5
    /// Minimum topspin rev/s threshold to classify a rally shot as topspin.
    private static let lightTopspinRevPerSec: Float = 30.0
    /// Topspin rev/s threshold separating heavy loops from light topspin.
    private static let heavyLoopRevPerSec: Float = 100.0
    /// Maximum (negative) rev/s threshold to classify a rally shot as chop/push.
    private static let lightChopRevPerSec: Float = -15.0
    /// Backspin rev/s threshold separating heavy chops from pushes/light chops.
    private static let heavyChopRevPerSec: Float = -40.0
    /// Speed threshold (m/s) separating fast drives from flat blocks.
    private static let fastDriveSpeedMps: Float = 12.0

    /// Classifies a single ball hit event or returns nil if the hit fails physical sanity checks.
    static func classify(
        pos: Vec3,
        vel: Vec3,
        rRateDegPerSec: Vec3,
        tableSide: TableSide,
        dominantHand: DominantHand,
        gameState: GameState,
        deadzoneMeters: Float = defaultDeadzoneMeters,
        isServeOverride: BooleanCompat = false,
        isBallMachineOverride: BooleanCompat = false
    ) -> ClassifiedShot? {
        // Step 1: Reject contacts below table-height floor or outside arena bounds.
        if pos.y < minContactY { return nil }
        if abs(pos.x) > maxTableAbsX || abs(pos.z) > maxTableAbsZ { return nil }

        // Step 2: Reject slow taps and verify forward motion toward the opponent side.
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

        // Step 3: Map lateral X position to forehand, backhand, or middle using side and hand signs.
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

        // Step 4: Determine whether this hit is a serve from override or current GameState (ball machine returns are never serves).
        let isServe = !isBallMachineOverride && (
            isServeOverride ||
                gameState == .postServiceHit ||
                gameState == .postToss ||
                gameState == .potentialStrictFaultHeight
        )

        // Step 5: Project angular velocity onto the horizontal shot trajectory to extract top/side rev/s.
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

        // Step 6: Classify coarse SpinType, 6-way StrokeTier, and optional serve classifications.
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
            isBallMachine: isBallMachineOverride,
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

    /// Cross-platform typealias matching Android/Kotlin signature readability.
    typealias BooleanCompat = Bool
}
