import SwiftUI

struct HeroZoneSummaryRow: View {
    let totalRally: Int
    let serves: Int
    let forehand: Int
    let middle: Int
    let backhand: Int
    var matchesCount: Int?
    var wins: Int = 0
    var losses: Int = 0
    let containerWidth: CGFloat

    private var denom: Int { max(totalRally, 1) }
    private var totalShots: Int { serves + totalRally }
    private var isWide: Bool { containerWidth >= 560 }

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
                if let matchesCount {
                    let matchVal = (wins + losses > 0)
                        ? L10n.format("period_badge_matches_record_value", Int64(matchesCount), Int64(wins), Int64(losses))
                        : "\(matchesCount)"
                    StatCountChip(label: L10n.string("period_badge_matches"), valueText: matchVal)
                }
            }
        }
    }

    private var wingPcts: [Int] {
        computeNormalizedPercentages([forehand, middle, backhand])
    }

    private var forehandCard: some View {
        HeroCounterCard(
            title: L10n.string("card_forehand_title"),
            count: forehand,
            pct: Double(wingPcts[0]),
            accent: EttColors.forehand,
            tooltip: Wing.forehand.tooltip,
            progress: totalRally > 0 ? Double(forehand) / Double(denom) : 0
        ) { EmptyView() }
    }

    private var middleCard: some View {
        HeroCounterCard(
            title: L10n.string("card_middle_title"),
            count: middle,
            pct: Double(wingPcts[1]),
            accent: EttColors.middle,
            tooltip: Wing.middle.tooltip,
            progress: totalRally > 0 ? Double(middle) / Double(denom) : 0
        ) { EmptyView() }
    }

    private var backhandCard: some View {
        HeroCounterCard(
            title: L10n.string("card_backhand_title"),
            count: backhand,
            pct: Double(wingPcts[2]),
            accent: EttColors.backhand,
            tooltip: Wing.backhand.tooltip,
            progress: totalRally > 0 ? Double(backhand) / Double(denom) : 0
        ) { EmptyView() }
    }
}

struct HeroCounterCard<Subtitle: View>: View {
    let title: String
    let count: Int
    let pct: Double?
    let accent: Color
    let tooltip: String
    let progress: Double?
    @ViewBuilder let subtitleContent: () -> Subtitle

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

struct PeriodSummaryCardContent: View {
    let stats: PeriodCountStats
    let containerWidth: CGFloat

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text(L10n.format("period_summary_total_headline", Int64(stats.serveCount + stats.totalRallyShots)))
                .font(.headline.weight(.heavy))
                .foregroundStyle(EttColors.textPrimary)

            FlowLayout(horizontalSpacing: 6, verticalSpacing: 6) {
                StatCountChip(label: L10n.string("period_badge_serves"), valueText: "\(stats.serveCount)")
                StatCountChip(label: L10n.string("period_badge_rallies"), valueText: "\(stats.totalRallyShots)")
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

struct ShotProfileContent: View {
    let forehandCount: Int
    let middleCount: Int
    let backhandCount: Int
    let topspinCount: Int
    let chopCount: Int
    let flatCount: Int
    let avgSpeedMps: Float
    let maxSpeedMps: Float
    let maxTopRevPerSec: Float
    let maxBackRevPerSec: Float
    let maxSideRevPerSec: Float
    var showContactZoneBar: Bool = true
    let containerWidth: CGFloat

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

struct SpeedSpinMetricsRow: View {
    let avgSpeedMps: Float
    let maxSpeedMps: Float
    let maxTopRevPerSec: Float
    let maxBackRevPerSec: Float
    let maxSideRevPerSec: Float
    let containerWidth: CGFloat

    private var isCompact: Bool { containerWidth < 520 }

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
