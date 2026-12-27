import Foundation

/// Player's dominant paddle hand used to orient forehand vs backhand zones.
nonisolated enum DominantHand: String, Codable, Sendable, CaseIterable {
    /// Right-handed paddle grip.
    case right = "RIGHT"
    /// Left-handed paddle grip.
    case left = "LEFT"
}

/// Which side of the table the local player occupies in world coordinates.
nonisolated enum TableSide: String, Codable, Sendable, CaseIterable {
    /// Negative Z end of the table.
    case sideA = "SIDE_A"
    /// Positive Z end of the table.
    case sideB = "SIDE_B"
    /// Observer position outside active play.
    case spectator = "SPECTATOR"
}

/// Horizontal court zone / stroke wing classification for a rally shot.
nonisolated enum Wing: String, CaseIterable, Identifiable, Sendable {
    /// Forehand hitting zone on the player's dominant side.
    case forehand
    /// Backhand hitting zone on the non-dominant side.
    case backhand
    /// Center-table crossover hitting zone.
    case middle

    /// Stable identifier matching the enum raw value.
    var id: String { rawValue }

    /// Full localized display label for the wing.
    var label: String {
        switch self {
        case .forehand: String(localized: "wing_forehand")
        case .backhand: String(localized: "wing_backhand")
        case .middle: String(localized: "wing_middle")
        }
    }

    /// Abbreviated localized label for compact headers and pills.
    var shortLabel: String {
        switch self {
        case .forehand: String(localized: "wing_fh_short")
        case .backhand: String(localized: "wing_bh_short")
        case .middle: String(localized: "wing_mid_short")
        }
    }

    /// Ultra-compact localized label for narrow chart bars and badges.
    var tinyLabel: String {
        switch self {
        case .forehand: String(localized: "wing_fh_tiny")
        case .backhand: String(localized: "wing_bh_tiny")
        case .middle: String(localized: "wing_mid_tiny")
        }
    }

    /// Localized help text describing how the wing zone is defined.
    var tooltip: String {
        switch self {
        case .forehand: String(localized: "tooltip_wing_forehand")
        case .backhand: String(localized: "tooltip_wing_backhand")
        case .middle: String(localized: "tooltip_wing_middle")
        }
    }
}

/// Spin family classification for a rally shot.
nonisolated enum SpinType: String, CaseIterable, Identifiable, Sendable {
    /// Forward-rotating ball spin.
    case topspin
    /// Backward-rotating underspin or push.
    case chop
    /// Minimal spin drive or block.
    case flat

    /// Stable identifier matching the enum raw value.
    var id: String { rawValue }

    /// Localized display name for the spin type.
    var label: String {
        switch self {
        case .topspin: String(localized: "spin_topspin")
        case .chop: String(localized: "spin_chop_push")
        case .flat: String(localized: "spin_flat")
        }
    }

    /// Localized explanation of spin RPM thresholds for this category.
    var tooltip: String {
        switch self {
        case .topspin: String(localized: "tooltip_spin_topspin")
        case .chop: String(localized: "tooltip_spin_chop")
        case .flat: String(localized: "tooltip_spin_flat")
        }
    }
}

/// Nine-way serve classification combining sidespin direction and topspin/backspin axis.
nonisolated enum ServeType: String, CaseIterable, Identifiable, Sendable {
    /// Pendulum sidespin combined with topspin.
    case pendulumTopspin
    /// Pure pendulum sidespin serve.
    case pendulumSidespin
    /// Pendulum sidespin combined with backspin.
    case pendulumBackspin
    /// Reverse pendulum sidespin combined with topspin.
    case revPendulumTopspin
    /// Pure reverse pendulum sidespin serve.
    case revPendulumSidespin
    /// Reverse pendulum sidespin combined with backspin.
    case revPendulumBackspin
    /// Straight topspin serve without significant sidespin.
    case topspin
    /// Straight backspin serve without significant sidespin.
    case backspin
    /// Low-spin or no-spin flat serve.
    case flat

    /// Stable identifier matching the enum raw value.
    var id: String { rawValue }

    /// Minimum spin rate (rev/s) required to classify non-flat serve spin.
    static let spinThresholdRevPerSec: Float = 20.0
    /// Spin rate threshold (rev/s) separating heavy serves from light serves.
    static let heavySpinThresholdRevPerSec: Float = 40.0

    /// Classifies a serve into one of 9 spin combinations from top and side rev/s.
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

    /// Localized label for this serve type.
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

    /// Localized help text explaining this serve type.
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

/// Intensity tier for serve spin magnitude regardless of direction.
nonisolated enum ServeSpinTier: String, CaseIterable, Identifiable, Sendable {
    /// Serve exceeding the heavy spin threshold (>= 40 rev/s).
    case heavy
    /// Serve with moderate spin (20..<40 rev/s).
    case light
    /// Serve below the spin threshold (< 20 rev/s).
    case flat

    /// Stable identifier matching the enum raw value.
    var id: String { rawValue }

    /// Categorizes serve spin intensity from absolute top and side rev/s peaks.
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

    /// Localized label for the serve spin tier.
    var label: String {
        switch self {
        case .heavy: String(localized: "serve_tier_heavy")
        case .light: String(localized: "serve_tier_light")
        case .flat: String(localized: "serve_tier_flat")
        }
    }

    /// Localized help text explaining the tier's rev/s criteria.
    var tooltip: String {
        switch self {
        case .heavy: String(localized: "tooltip_serve_tier_heavy")
        case .light: String(localized: "tooltip_serve_tier_light")
        case .flat: String(localized: "tooltip_serve_tier_flat")
        }
    }
}

/// Detailed 6-tier stroke classification combining spin intensity and ball speed.
nonisolated enum StrokeTier: String, CaseIterable, Identifiable, Sendable {
    /// High-RPM topspin loop.
    case heavyLoop
    /// Moderate-RPM topspin shot.
    case lightTopspin
    /// High-speed flat drive or smash.
    case fastDrive
    /// Lower-speed flat block or control shot.
    case flatBlock
    /// Moderate-RPM push or light chop.
    case pushLightChop
    /// High-RPM heavy underspin chop.
    case heavyChop

    /// Stable identifier matching the enum raw value.
    var id: String { rawValue }

    /// Localized display name for the stroke tier.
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

    /// Localized tooltip explaining speed and spin thresholds for this stroke tier.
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

/// Eleven Table Tennis GameLogic point-lifecycle state machine values.
nonisolated enum GameState: Sendable, Equatable {
    /// Initial or unknown state before any transition is logged.
    case nullState
    /// Waiting between points before the ball is tossed.
    case prePoint
    /// Server has tossed the ball prior to contact.
    case postToss
    /// Strict serve height fault check state.
    case potentialStrictFaultHeight
    /// Serve has been struck by the server.
    case postServiceHit
    /// Serve has bounced on the receiver's side of the table.
    case postServiceBounce
    /// Rally shot has been hit over the net.
    case postHit
    /// Rally shot has bounced on the opponent's table half.
    case postBounce
}

/// Time aggregation granularity for the History tab.
nonisolated enum PeriodGranularity: String, CaseIterable, Identifiable, Sendable {
    /// Daily breakdown with heatmap and session list.
    case day = "DAY"
    /// ISO week aggregation.
    case week = "WEEK"
    /// Calendar month aggregation.
    case month = "MONTH"
    /// Calendar year aggregation.
    case year = "YEAR"

    /// Stable identifier matching the enum raw value.
    var id: String { rawValue }

    /// Localized display label for the granularity selector.
    var label: String {
        switch self {
        case .day: String(localized: "granularity_day")
        case .week: String(localized: "granularity_week")
        case .month: String(localized: "granularity_month")
        case .year: String(localized: "granularity_year")
        }
    }
}

/// Live connection and log-sync state with the Quest HTTP log server.
nonisolated enum ServerConnectionState: Equatable, Sendable {
    /// Initial idle state prior to the first sync attempt.
    case idle
    /// User has not entered a Quest server host or IP yet.
    case hostNotConfigured
    /// iOS Local Network permission was denied for LAN access.
    case localNetworkDenied(endpoint: String)
    /// HTTP request to the Quest log server failed or timed out.
    case unreachable(reason: String, endpoint: String)
    /// Server responded but no ETT log files were present in the directory listing.
    case noLogsFound
    /// Actively downloading and parsing a specific log file, with progress relative to files needing sync in this pass.
    case syncing(currentFile: String, fileIndex: Int, totalFiles: Int)
    /// Successfully caught up with the latest log file on the server.
    case synced(activeFileName: String, tableSide: TableSide, detectedHand: DominantHand?)
}

/// Three-dimensional vector used for ball position, velocity, and angular spin.
nonisolated struct Vec3: Sendable, Equatable {
    /// Lateral axis component (across table width).
    let x: Float
    /// Vertical axis component (height above floor/table).
    let y: Float
    /// Longitudinal axis component (along table length).
    let z: Float

    /// Returns the Euclidean length of the vector.
    func magnitude() -> Float {
        sqrt(x * x + y * y + z * z)
    }
}

/// Top-level navigation tabs in the app.
nonisolated enum MainTab: String, CaseIterable, Identifiable, Sendable {
    /// Today's live dashboard and current-day sessions.
    case today
    /// Historical trends, calendar heatmap, and multi-period stats.
    case history
    /// Simple list of user-starred matches saved to the collection.
    case collection

    /// Stable identifier matching the enum raw value.
    var id: String { rawValue }

    /// Localized tab title.
    var label: String {
        switch self {
        case .today: String(localized: "tab_today")
        case .history: String(localized: "tab_history")
        case .collection: String(localized: "tab_collection")
        }
    }

    /// SF Symbol icon name for the tab bar/sidebar item.
    var systemImage: String {
        switch self {
        case .today: "calendar"
        case .history: "chart.bar.fill"
        case .collection: "star.fill"
        }
    }
}

/// Sub-tabs inside the match shot win-rate breakdown card.
nonisolated enum WinRateDetailTab: String, CaseIterable, Identifiable, Sendable {
    /// Win rates grouped by court wing and spin type.
    case zoneSpin
    /// Win rates grouped by serve type and spin tier.
    case serveTypes
    /// Win rates grouped by 6-tier stroke classification.
    case strokeTiers
    /// Win rates grouped by rally length bucket.
    case rallyLength

    /// Stable identifier matching the enum raw value.
    var id: String { rawValue }

    /// Localized segmented tab title.
    var label: String {
        switch self {
        case .zoneSpin: String(localized: "winrate_tab_zone_spin")
        case .serveTypes: String(localized: "winrate_tab_serve")
        case .strokeTiers: String(localized: "winrate_tab_tier")
        case .rallyLength: String(localized: "winrate_tab_length")
        }
    }
}

/// Role of a participant in a doubles match relative to the local player.
nonisolated enum DoublesPlayerRole: String, Codable, CaseIterable, Sendable {
    /// Local player viewing the log.
    case local = "LOCAL"
    /// Local player's teammate.
    case partner = "PARTNER"
    /// Opposing team's primary (seat 1) player.
    case opponent1 = "OPPONENT_1"
    /// Opposing team's secondary (seat 2) player.
    case opponent2 = "OPPONENT_2"

    /// Display sort order matching the 4-way segmented switcher.
    var sortOrder: Int {
        switch self {
        case .local: 0
        case .partner: 1
        case .opponent1: 2
        case .opponent2: 3
        }
    }
}

/// Perspective toggle in MatchDetailView for inspecting local player vs opponent stats.
nonisolated enum MatchPov: String, CaseIterable, Identifiable, Sendable {
    /// View stats from the local player's perspective.
    case you
    /// View stats from the opponent's perspective.
    case opponent

    /// Stable identifier matching the enum raw value.
    var id: String { rawValue }
}

/// Selection target when opening a day's free practice or match detail screen.
nonisolated enum DayActivitySelection: Hashable, Sendable {
    /// Free practice aggregate for a specific `yyyy-MM-dd` date.
    case freePractice(localDate: String)
    /// Specific match identified by its unique match ID.
    case match(matchId: String)
}
