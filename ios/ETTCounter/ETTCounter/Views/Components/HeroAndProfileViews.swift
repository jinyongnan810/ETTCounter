import SwiftUI

/// Responsive four-card hero row summarizing total serves/rallies and FH/Mid/BH counts.
struct HeroZoneSummaryRow: View {
    /// Total rally shots count.
    let totalRally: Int
    /// Total serves count.
    let serves: Int
    /// Forehand rally shot count.
    let forehand: Int
    /// Middle-zone rally shot count.
    let middle: Int
    /// Backhand rally shot count.
    let backhand: Int
    /// Optional match count chip shown on dashboard summaries.
    var matchesCount: Int?
    /// Match wins displayed alongside `matchesCount`.
    var wins: Int = 0
    /// Match losses displayed alongside `matchesCount`.
    var losses: Int = 0
    /// Optional ball machine return count shown when positive.
    var ballMachine: Int = 0
    /// Available container width driving 4-column vs 2x2 grid layout.
    let containerWidth: CGFloat

    /// Total non-serve shots (rally shots plus ball machine returns).
    private var nonServeTotal: Int { totalRally + ballMachine }
    /// Safe non-zero denominator for progress bar ratios.
    private var denom: Int { max(nonServeTotal, 1) }
    /// Combined serves, rally shots, and ball machine returns headline count.
    private var totalShots: Int { serves + nonServeTotal }
    /// True when the viewport is wide enough to fit all 4 hero cards in one row.
    private var isWide: Bool { containerWidth >= 560 }

    /// Adaptive 1x4 row or 2x2 grid of hero counter cards.
    var body: some View {
        if isWide {
            HStack(alignment: .top, spacing: 10) {
                servesRalliesCard
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                forehandCard
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                middleCard
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                backhandCard
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            .fixedSize(horizontal: false, vertical: true)
        } else {
            VStack(spacing: 10) {
                HStack(spacing: 10) {
                    servesRalliesCard
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                    forehandCard
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .fixedSize(horizontal: false, vertical: true)

                HStack(spacing: 10) {
                    middleCard
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                    backhandCard
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        }
    }

    /// Primary card showing total shots with serve, rally, and optional match chips.
    private var servesRalliesCard: some View {
        HeroCounterCard(
            title: L10n.string("card_serves_rallies_title"),
            count: totalShots,
            pct: nil,
            accent: EttColors.textPrimary,
            tooltip: L10n.string("tooltip_serves_rallies"),
            progress: nil
        ) {
            FlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                StatCountChip(label: L10n.string("period_badge_serves"), valueText: "\(serves)")
                StatCountChip(label: L10n.string("period_badge_rallies"), valueText: "\(totalRally)")
                if ballMachine > 0 {
                    StatCountChip(label: L10n.string("period_badge_ball_machine"), valueText: "\(ballMachine)")
                }
                if let matchesCount {
                    let matchVal = (wins + losses > 0)
                        ? L10n.format("period_badge_matches_record_value", Int64(matchesCount), Int64(wins), Int64(losses))
                        : "\(matchesCount)"
                    StatCountChip(label: L10n.string("period_badge_matches"), valueText: matchVal)
                }
            }
        }
    }

    /// Normalized integer percentages for [forehand, middle, backhand] summing to 100.
    private var wingPcts: [Int] {
        computeNormalizedPercentages([forehand, middle, backhand])
    }

    /// Hero card for forehand rally shots.
    private var forehandCard: some View {
        HeroCounterCard(
            title: L10n.string("card_forehand_title"),
            count: forehand,
            pct: Double(wingPcts[0]),
            accent: EttColors.forehand,
            tooltip: Wing.forehand.tooltip,
            progress: nonServeTotal > 0 ? Double(forehand) / Double(denom) : 0
        ) { EmptyView() }
    }

    /// Hero card for middle-zone rally shots.
    private var middleCard: some View {
        HeroCounterCard(
            title: L10n.string("card_middle_title"),
            count: middle,
            pct: Double(wingPcts[1]),
            accent: EttColors.middle,
            tooltip: Wing.middle.tooltip,
            progress: nonServeTotal > 0 ? Double(middle) / Double(denom) : 0
        ) { EmptyView() }
    }

    /// Hero card for backhand rally shots.
    private var backhandCard: some View {
        HeroCounterCard(
            title: L10n.string("card_backhand_title"),
            count: backhand,
            pct: Double(wingPcts[2]),
            accent: EttColors.backhand,
            tooltip: Wing.backhand.tooltip,
            progress: nonServeTotal > 0 ? Double(backhand) / Double(denom) : 0
        ) { EmptyView() }
    }
}

/// Reusable KPI card displaying a large counter, optional percentage, progress bar, and tooltip.
struct HeroCounterCard<Subtitle: View>: View {
    /// Uppercase card header title.
    let title: String
    /// Primary integer metric displayed prominently.
    let count: Int
    /// Optional share percentage displayed beside the count.
    let pct: Double?
    /// Accent color for title, percentage, progress fill, and border.
    let accent: Color
    /// Tooltip description shown on tap.
    let tooltip: String
    /// Optional 0...1 fill fraction for the bottom progress bar.
    let progress: Double?
    /// Custom subtitle content placed below the headline count.
    @ViewBuilder let subtitleContent: () -> Subtitle

    /// Tooltip-wrapped metric card with rounded numeric typography and progress indicator.
    var body: some View {
        StatTooltipWrapper(title: title, description: tooltip) {
            VStack(alignment: .leading, spacing: 6) {
                Text(title)
                    .font(.caption.weight(.bold))
                    .foregroundStyle(accent == EttColors.textPrimary ? EttColors.textSecondary : accent)
                    .tracking(0.6)
                    .lineLimit(1)

                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text("\(count)")
                        .font(.system(size: 28, weight: .heavy, design: .rounded))
                        .foregroundStyle(EttColors.textPrimary)
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)

                    Spacer(minLength: 4)

                    if let pct {
                        Text(String(format: "%.0f%%", pct))
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(accent)
                            .lineLimit(1)
                    }
                }

                subtitleContent()

                if let progress {
                    GeometryReader { geo in
                        ZStack(alignment: .leading) {
                            Capsule()
                                .fill(EttColors.surfaceVariant)
                            Capsule()
                                .fill(accent)
                                .frame(width: geo.size.width * min(max(progress, 0), 1))
                        }
                    }
                    .frame(height: 5)
                    .padding(.top, 2)
                }

                Spacer(minLength: 0)
            }
            .padding(14)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .background(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .fill(EttColors.surface)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(
                        accent == EttColors.textPrimary ? EttColors.border : accent.opacity(0.45),
                        lineWidth: 1
                    )
            )
        }
    }
}

/// Content inside the History period summary card showing headline totals, chips, and shot profile.
struct PeriodSummaryCardContent: View {
    /// Period aggregate statistics to display.
    let stats: PeriodCountStats
    /// Available container width for responsive speed/spin layout.
    let containerWidth: CGFloat

    /// Vertical stack of headline count, stat chips, and ShotProfileContent.
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L10n.format("period_summary_total_headline", Int64(stats.totalShots)))
                .font(.headline.weight(.heavy))
                .foregroundStyle(EttColors.textPrimary)

            FlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                StatCountChip(label: L10n.string("period_badge_serves"), valueText: "\(stats.serveCount)")
                StatCountChip(label: L10n.string("period_badge_rallies"), valueText: "\(stats.totalRallyShots)")
                if stats.ballMachineCount > 0 {
                    StatCountChip(label: L10n.string("period_badge_ball_machine"), valueText: "\(stats.ballMachineCount)")
                }
                let matchesVal = (stats.matchWins + stats.matchLosses > 0)
                    ? L10n.format("period_badge_matches_record_value", Int64(stats.matchCount), Int64(stats.matchWins), Int64(stats.matchLosses))
                    : "\(stats.matchCount)"
                StatCountChip(label: L10n.string("period_badge_matches"), valueText: matchesVal)
            }

            ShotProfileContent(
                forehandCount: stats.forehandCount,
                middleCount: stats.middleCount,
                backhandCount: stats.backhandCount,
                topspinCount: stats.topspinCount,
                chopCount: stats.chopCount,
                flatCount: stats.flatCount,
                avgSpeedMps: stats.avgSpeedMps,
                maxSpeedMps: stats.maxSpeedMps,
                maxTopRevPerSec: stats.maxTopRevPerSec,
                maxBackRevPerSec: stats.maxBackRevPerSec,
                maxSideRevPerSec: stats.maxSideRevPerSec,
                containerWidth: containerWidth
            )
        }
    }
}

/// Reusable shot profile block displaying contact zone bar, spin profile bar, and speed/spin metrics.
struct ShotProfileContent: View {
    /// Forehand rally shot count.
    let forehandCount: Int
    /// Middle-zone rally shot count.
    let middleCount: Int
    /// Backhand rally shot count.
    let backhandCount: Int
    /// Topspin rally shot count.
    let topspinCount: Int
    /// Chop/push rally shot count.
    let chopCount: Int
    /// Flat rally shot count.
    let flatCount: Int
    /// Average rally speed in m/s.
    let avgSpeedMps: Float
    /// Peak rally speed in m/s.
    let maxSpeedMps: Float
    /// Peak topspin rate in rev/s.
    let maxTopRevPerSec: Float
    /// Peak backspin rate in rev/s.
    let maxBackRevPerSec: Float
    /// Peak sidespin rate in rev/s.
    let maxSideRevPerSec: Float
    /// Whether to include the FH/Mid/BH stacked bar (omitted when hero cards already show it).
    var showContactZoneBar: Bool = true
    /// Container width for responsive speed/spin metric tile layout.
    let containerWidth: CGFloat

    /// Vertical stack of stacked ratio bars and speed/spin tiles.
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if showContactZoneBar {
                VStack(alignment: .leading, spacing: 4) {
                    Text(L10n.string("section_contact_zone"))
                        .font(.caption.weight(.bold))
                        .foregroundStyle(EttColors.textSecondary)
                    StackedRatioBar(segments: [
                        RatioSegment(
                            name: Wing.forehand.shortLabel,
                            count: forehandCount,
                            color: EttColors.forehand,
                            tooltip: Wing.forehand.tooltip
                        ),
                        RatioSegment(
                            name: Wing.middle.shortLabel,
                            count: middleCount,
                            color: EttColors.middle,
                            tooltip: Wing.middle.tooltip
                        ),
                        RatioSegment(
                            name: Wing.backhand.shortLabel,
                            count: backhandCount,
                            color: EttColors.backhand,
                            tooltip: Wing.backhand.tooltip
                        ),
                    ])
                }
            }

            VStack(alignment: .leading, spacing: 4) {
                Text(L10n.string("section_spin_profile"))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.textSecondary)
                StackedRatioBar(segments: [
                    RatioSegment(
                        name: SpinType.topspin.label,
                        count: topspinCount,
                        color: EttColors.topspin,
                        tooltip: SpinType.topspin.tooltip
                    ),
                    RatioSegment(
                        name: SpinType.chop.label,
                        count: chopCount,
                        color: EttColors.chop,
                        tooltip: SpinType.chop.tooltip
                    ),
                    RatioSegment(
                        name: SpinType.flat.label,
                        count: flatCount,
                        color: EttColors.flat,
                        tooltip: SpinType.flat.tooltip
                    ),
                ])
            }

            SpeedSpinMetricsRow(
                avgSpeedMps: avgSpeedMps,
                maxSpeedMps: maxSpeedMps,
                maxTopRevPerSec: maxTopRevPerSec,
                maxBackRevPerSec: maxBackRevPerSec,
                maxSideRevPerSec: maxSideRevPerSec,
                containerWidth: containerWidth
            )
        }
    }
}

/// Pair of metric tiles showing average/peak ball speed and peak topspin/backspin/sidespin RPMs.
struct SpeedSpinMetricsRow: View {
    /// Average rally ball speed (m/s).
    let avgSpeedMps: Float
    /// Peak rally ball speed (m/s).
    let maxSpeedMps: Float
    /// Peak topspin rotation rate (rev/s).
    let maxTopRevPerSec: Float
    /// Peak backspin rotation rate (rev/s).
    let maxBackRevPerSec: Float
    /// Peak sidespin rotation rate (rev/s).
    let maxSideRevPerSec: Float
    /// Available container width controlling stacked vs side-by-side arrangement.
    let containerWidth: CGFloat

    /// True when the container is too narrow for side-by-side speed and spin tiles.
    private var isCompact: Bool { containerWidth < 520 }

    /// Tooltip-wrapped speed and peak-spin tiles.
    var body: some View {
        StatTooltipWrapper(
            title: L10n.string("tooltip_speed_spin_title"),
            description: L10n.string("tooltip_speed_spin_desc")
        ) {
            if isCompact {
                VStack(spacing: 8) {
                    speedTile
                    spinTile
                }
            } else {
                HStack(spacing: 10) {
                    speedTile
                    spinTile
                }
            }
        }
    }

    /// Tile displaying average and maximum rally shot velocity in m/s.
    private var speedTile: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(L10n.string("metric_speed_label"))
                .font(.caption2)
                .foregroundStyle(EttColors.textSecondary)
            Text(L10n.format("metric_speed_value", Double(avgSpeedMps), Double(maxSpeedMps)))
                .font(.caption.weight(.bold))
                .foregroundStyle(EttColors.textPrimary)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(EttColors.surfaceVariant.opacity(0.65))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(EttColors.border, lineWidth: 1)
        )
    }

    /// Tile displaying peak topspin, backspin, and sidespin rates in rev/s.
    private var spinTile: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(L10n.string("metric_spin_label"))
                .font(.caption2)
                .foregroundStyle(EttColors.textSecondary)
            HStack(spacing: 10) {
                Text(L10n.format("metric_spin_top", Double(maxTopRevPerSec)))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.topspin)
                Text(L10n.format("metric_spin_back", Double(maxBackRevPerSec)))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.chop)
                Text(L10n.format("metric_spin_side", Double(maxSideRevPerSec)))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.middle)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(EttColors.surfaceVariant.opacity(0.65))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(EttColors.border, lineWidth: 1)
        )
    }
}
