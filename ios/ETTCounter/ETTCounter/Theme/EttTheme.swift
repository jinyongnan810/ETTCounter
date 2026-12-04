import SwiftUI

/// Design-system color palette used across cards, charts, and semantic shot badges.
enum EttColors {
    /// Deep navy app canvas background.
    static let background = Color(hex: 0x0B1220)
    /// Primary elevated card surface color.
    static let surface = Color(hex: 0x131D33)
    /// Secondary nested surface color for inner panels and chips.
    static let surfaceVariant = Color(hex: 0x1C2942)
    /// Sheet and modal backdrop surface color.
    static let modalSurface = Color(hex: 0x162238)
    /// Subtle translucent white stroke for glass-like borders.
    static let glassBorder = Color.white.opacity(0.14)
    /// Standard divider and card outline color.
    static let border = Color(hex: 0x2B3B5E)

    /// Accent green for forehand shots and positive win rates.
    static let forehand = Color(hex: 0x22C55E)
    /// Accent amber for backhand shots.
    static let backhand = Color(hex: 0xF59E0B)
    /// Accent sky blue for middle-zone shots and interactive controls.
    static let middle = Color(hex: 0x38BDF8)

    /// Accent indigo for topspin shots and heavy/light loop tiers.
    static let topspin = Color(hex: 0x818CF8)
    /// Accent teal for chop/push shots and backspin serves.
    static let chop = Color(hex: 0x2DD4BF)
    /// Neutral slate for flat drives, blocks, and flat serves.
    static let flat = Color(hex: 0x94A3B8)

    /// Semantic red for errors, losses, and low win rates.
    static let error = Color(hex: 0xEF4444)
    /// Semantic gold for warnings and mid-range win rates.
    static let warning = Color(hex: 0xFBBF24)

    /// High-contrast primary foreground text color.
    static let textPrimary = Color(hex: 0xF8FAFC)
    /// Muted slate secondary label color.
    static let textSecondary = Color(hex: 0x94A3B8)
}

/// Hexadecimal color convenience initializer for SwiftUI Color.
extension Color {
    /// Creates an sRGB Color from a 24-bit hex integer and optional opacity.
    init(hex: UInt32, opacity: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: opacity)
    }
}

/// Pure helper functions mapping stats and shot categories to theme colors.
enum EttColorHelpers {
    /// Returns green (>=50%), amber (>=40%), red (<40%), or muted text when undecided.
    static func winRateColor(_ stats: ShotTypeWinRate) -> Color {
        if stats.decidedShots == 0 { return EttColors.textSecondary }
        if stats.winRatePct >= 50 { return EttColors.forehand }
        if stats.winRatePct >= 40 { return EttColors.warning }
        return EttColors.error
    }

    /// Maps a court wing to its designated accent color.
    static func wingAccentColor(_ wing: Wing) -> Color {
        switch wing {
        case .forehand: EttColors.forehand
        case .backhand: EttColors.backhand
        case .middle: EttColors.middle
        }
    }

    /// Maps a spin classification to its designated accent color.
    static func spinAccentColor(_ spin: SpinType) -> Color {
        switch spin {
        case .topspin: EttColors.topspin
        case .chop: EttColors.chop
        case .flat: EttColors.flat
        }
    }

    /// Maps a rally stroke tier to the color of its underlying spin family.
    static func strokeTierAccentColor(_ tier: StrokeTier) -> Color {
        switch tier {
        case .heavyLoop, .lightTopspin: EttColors.topspin
        case .fastDrive, .flatBlock: EttColors.flat
        case .pushLightChop, .heavyChop: EttColors.chop
        }
    }

    /// Maps a classified serve type to its primary spin accent color.
    static func serveTypeAccentColor(_ serveType: ServeType) -> Color {
        switch serveType {
        case .pendulumTopspin, .revPendulumTopspin, .topspin: EttColors.topspin
        case .pendulumSidespin, .revPendulumSidespin: EttColors.middle
        case .pendulumBackspin, .revPendulumBackspin, .backspin: EttColors.chop
        case .flat: EttColors.flat
        }
    }

    /// Maps a serve spin intensity tier to its highlight color.
    static func serveSpinTierAccentColor(_ tier: ServeSpinTier) -> Color {
        switch tier {
        case .heavy: EttColors.warning
        case .light: EttColors.middle
        case .flat: EttColors.flat
        }
    }
}
