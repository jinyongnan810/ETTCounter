import Foundation

nonisolated enum DominantHand: String, Codable, Sendable, CaseIterable {
    case right = "RIGHT"
    case left = "LEFT"
}

nonisolated enum TableSide: String, Codable, Sendable, CaseIterable {
    case sideA = "SIDE_A"
    case sideB = "SIDE_B"
    case spectator = "SPECTATOR"
}

nonisolated enum Wing: String, CaseIterable, Identifiable, Sendable {
    case forehand
    case backhand
    case middle

    var id: String { rawValue }

    var label: String {
        switch self {
        case .forehand: String(localized: "wing_forehand")
        case .backhand: String(localized: "wing_backhand")
        case .middle: String(localized: "wing_middle")
        }
    }

    var shortLabel: String {
        switch self {
        case .forehand: String(localized: "wing_fh_short")
        case .backhand: String(localized: "wing_bh_short")
        case .middle: String(localized: "wing_mid_short")
        }
    }

    var tinyLabel: String {
        switch self {
        case .forehand: String(localized: "wing_fh_tiny")
        case .backhand: String(localized: "wing_bh_tiny")
        case .middle: String(localized: "wing_mid_tiny")
        }
    }

    var tooltip: String {
        switch self {
        case .forehand: String(localized: "tooltip_wing_forehand")
        case .backhand: String(localized: "tooltip_wing_backhand")
        case .middle: String(localized: "tooltip_wing_middle")
        }
    }
}

nonisolated enum SpinType: String, CaseIterable, Identifiable, Sendable {
    case topspin
    case chop
    case flat

    var id: String { rawValue }

    var label: String {
        switch self {
        case .topspin: String(localized: "spin_topspin")
        case .chop: String(localized: "spin_chop_push")
        case .flat: String(localized: "spin_flat")
        }
    }

    var tooltip: String {
        switch self {
        case .topspin: String(localized: "tooltip_spin_topspin")
        case .chop: String(localized: "tooltip_spin_chop")
        case .flat: String(localized: "tooltip_spin_flat")
        }
    }
}

nonisolated enum ServeType: String, CaseIterable, Identifiable, Sendable {
    case pendulumTopspin
    case pendulumSidespin
    case pendulumBackspin
    case revPendulumTopspin
    case revPendulumSidespin
    case revPendulumBackspin
    case topspin
    case backspin
    case flat

    var id: String { rawValue }

    static let spinThresholdRevPerSec: Float = 20.0
    static let heavySpinThresholdRevPerSec: Float = 40.0

    static func classify(topRevPerSec: Float, sideRevPerSec: Float) -> ServeType {
        let isPendulum = sideRevPerSec >= spinThresholdRevPerSec
        let isRevPendulum = sideRevPerSec <= -spinThresholdRevPerSec
        let isTopspin = topRevPerSec >= spinThresholdRevPerSec
        let isBackspin = topRevPerSec <= -spinThresholdRevPerSec

        if isPendulum, isTopspin { return .pendulumTopspin }
        if isPendulum, isBackspin { return .pendulumBackspin }
        if isPendulum { return .pendulumSidespin }
        if isRevPendulum, isTopspin { return .revPendulumTopspin }
        if isRevPendulum, isBackspin { return .revPendulumBackspin }
        if isRevPendulum { return .revPendulumSidespin }
        if isTopspin { return .topspin }
        if isBackspin { return .backspin }
        return .flat
    }

    var label: String {
        switch self {
        case .pendulumTopspin: String(localized: "serve_type_pendulum_topspin")
        case .pendulumSidespin: String(localized: "serve_type_pendulum_sidespin")
        case .pendulumBackspin: String(localized: "serve_type_pendulum_backspin")
        case .revPendulumTopspin: String(localized: "serve_type_rev_pendulum_topspin")
        case .revPendulumSidespin: String(localized: "serve_type_rev_pendulum_sidespin")
        case .revPendulumBackspin: String(localized: "serve_type_rev_pendulum_backspin")
        case .topspin: String(localized: "serve_type_topspin")
        case .backspin: String(localized: "serve_type_backspin")
        case .flat: String(localized: "serve_type_flat")
        }
    }

    var tooltip: String {
        switch self {
        case .pendulumTopspin: String(localized: "tooltip_serve_type_pendulum_topspin")
        case .pendulumSidespin: String(localized: "tooltip_serve_type_pendulum_sidespin")
        case .pendulumBackspin: String(localized: "tooltip_serve_type_pendulum_backspin")
        case .revPendulumTopspin: String(localized: "tooltip_serve_type_rev_pendulum_topspin")
        case .revPendulumSidespin: String(localized: "tooltip_serve_type_rev_pendulum_sidespin")
        case .revPendulumBackspin: String(localized: "tooltip_serve_type_rev_pendulum_backspin")
        case .topspin: String(localized: "tooltip_serve_type_topspin")
        case .backspin: String(localized: "tooltip_serve_type_backspin")
        case .flat: String(localized: "tooltip_serve_type_flat")
        }
    }
}

nonisolated enum ServeSpinTier: String, CaseIterable, Identifiable, Sendable {
    case heavy
    case light
    case flat

    var id: String { rawValue }

    static func classify(topRevPerSec: Float, sideRevPerSec: Float) -> ServeSpinTier {
        let absTop = abs(topRevPerSec)
        let absSide = abs(sideRevPerSec)
        if absTop >= ServeType.heavySpinThresholdRevPerSec || absSide >= ServeType.heavySpinThresholdRevPerSec {
            return .heavy
        }
        if absTop >= ServeType.spinThresholdRevPerSec || absSide >= ServeType.spinThresholdRevPerSec {
            return .light
        }
        return .flat
    }

    var label: String {
        switch self {
        case .heavy: String(localized: "serve_tier_heavy")
        case .light: String(localized: "serve_tier_light")
        case .flat: String(localized: "serve_tier_flat")
        }
    }

    var tooltip: String {
        switch self {
        case .heavy: String(localized: "tooltip_serve_tier_heavy")
        case .light: String(localized: "tooltip_serve_tier_light")
        case .flat: String(localized: "tooltip_serve_tier_flat")
        }
    }
}

nonisolated enum StrokeTier: String, CaseIterable, Identifiable, Sendable {
    case heavyLoop
    case lightTopspin
    case fastDrive
    case flatBlock
    case pushLightChop
    case heavyChop

    var id: String { rawValue }

    var label: String {
        switch self {
        case .heavyLoop: String(localized: "tier_heavy_loop")
        case .lightTopspin: String(localized: "tier_light_topspin")
        case .fastDrive: String(localized: "tier_fast_drive")
        case .flatBlock: String(localized: "tier_flat_block")
        case .pushLightChop: String(localized: "tier_push_light_chop")
        case .heavyChop: String(localized: "tier_heavy_chop")
        }
    }

    var tooltip: String {
        switch self {
        case .heavyLoop: String(localized: "tooltip_tier_heavy_loop")
        case .lightTopspin: String(localized: "tooltip_tier_light_topspin")
        case .fastDrive: String(localized: "tooltip_tier_fast_drive")
        case .flatBlock: String(localized: "tooltip_tier_flat_block")
        case .pushLightChop: String(localized: "tooltip_tier_push_light_chop")
        case .heavyChop: String(localized: "tooltip_tier_heavy_chop")
        }
    }
}

nonisolated enum GameState: Sendable, Equatable {
    case nullState
    case prePoint
    case postToss
    case potentialStrictFaultHeight
    case postServiceHit
    case postServiceBounce
    case postHit
    case postBounce
}

nonisolated enum PeriodGranularity: String, CaseIterable, Identifiable, Sendable {
    case day = "DAY"
    case week = "WEEK"
    case month = "MONTH"
    case year = "YEAR"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .day: String(localized: "granularity_day")
        case .week: String(localized: "granularity_week")
        case .month: String(localized: "granularity_month")
        case .year: String(localized: "granularity_year")
        }
    }
}

nonisolated enum ServerConnectionState: Equatable, Sendable {
    case idle
    case hostNotConfigured
    case localNetworkDenied(endpoint: String)
    case unreachable(reason: String, endpoint: String)
    case noLogsFound
    case syncing(currentFile: String, fileIndex: Int, totalFiles: Int)
    case synced(activeFileName: String, tableSide: TableSide, detectedHand: DominantHand?)
}

nonisolated struct Vec3: Sendable, Equatable {
    let x: Float
    let y: Float
    let z: Float

    func magnitude() -> Float {
        sqrt(x * x + y * y + z * z)
    }
}

nonisolated enum MainTab: String, CaseIterable, Identifiable, Sendable {
    case today
    case history

    var id: String { rawValue }

    var label: String {
        switch self {
        case .today: String(localized: "tab_today")
        case .history: String(localized: "tab_history")
        }
    }

    var systemImage: String {
        switch self {
        case .today: "calendar"
        case .history: "chart.bar.fill"
        }
    }
}

nonisolated enum WinRateDetailTab: String, CaseIterable, Identifiable, Sendable {
    case zoneSpin
    case serveTypes
    case strokeTiers
    case rallyLength

    var id: String { rawValue }

    var label: String {
        switch self {
        case .zoneSpin: String(localized: "winrate_tab_zone_spin")
        case .serveTypes: String(localized: "winrate_tab_serve")
        case .strokeTiers: String(localized: "winrate_tab_tier")
        case .rallyLength: String(localized: "winrate_tab_length")
        }
    }
}

nonisolated enum MatchPov: String, CaseIterable, Identifiable, Sendable {
    case you
    case opponent

    var id: String { rawValue }
}

nonisolated enum DayActivitySelection: Hashable, Sendable {
    case freePractice(localDate: String)
    case match(matchId: String)
}
