import SwiftUI

enum EttColors {
    static let background = Color(hex: 0x0B1220)
    static let surface = Color(hex: 0x131D33)
    static let surfaceVariant = Color(hex: 0x1C2942)
    static let modalSurface = Color(hex: 0x162238)
    static let glassBorder = Color.white.opacity(0.14)
    static let border = Color(hex: 0x2B3B5E)

    static let forehand = Color(hex: 0x22C55E)
    static let backhand = Color(hex: 0xF59E0B)
    static let middle = Color(hex: 0x38BDF8)

    static let topspin = Color(hex: 0x818CF8)
    static let chop = Color(hex: 0x2DD4BF)
    static let flat = Color(hex: 0x94A3B8)

    static let error = Color(hex: 0xEF4444)
    static let warning = Color(hex: 0xFBBF24)

    static let textPrimary = Color(hex: 0xF8FAFC)
    static let textSecondary = Color(hex: 0x94A3B8)
}

extension Color {
    init(hex: UInt32, opacity: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: opacity)
    }
}

enum EttColorHelpers {
    static func winRateColor(_ stats: ShotTypeWinRate) -> Color {
        if stats.decidedShots == 0 { return EttColors.textSecondary }
        if stats.winRatePct >= 50 { return EttColors.forehand }
        if stats.winRatePct >= 40 { return EttColors.warning }
        return EttColors.error
    }

    static func wingAccentColor(_ wing: Wing) -> Color {
        switch wing {
        case .forehand: EttColors.forehand
        case .backhand: EttColors.backhand
        case .middle: EttColors.middle
        }
    }

    static func spinAccentColor(_ spin: SpinType) -> Color {
        switch spin {
        case .topspin: EttColors.topspin
        case .chop: EttColors.chop
        case .flat: EttColors.flat
        }
    }

    static func strokeTierAccentColor(_ tier: StrokeTier) -> Color {
        switch tier {
        case .heavyLoop, .lightTopspin: EttColors.topspin
        case .fastDrive, .flatBlock: EttColors.flat
        case .pushLightChop, .heavyChop: EttColors.chop
        }
    }

    static func serveTypeAccentColor(_ serveType: ServeType) -> Color {
        switch serveType {
        case .pendulumTopspin, .revPendulumTopspin, .topspin: EttColors.topspin
        case .pendulumSidespin, .revPendulumSidespin: EttColors.middle
        case .pendulumBackspin, .revPendulumBackspin, .backspin: EttColors.chop
        case .flat: EttColors.flat
        }
    }

    static func serveSpinTierAccentColor(_ tier: ServeSpinTier) -> Color {
        switch tier {
        case .heavy: EttColors.warning
        case .light: EttColors.middle
        case .flat: EttColors.flat
        }
    }
}
