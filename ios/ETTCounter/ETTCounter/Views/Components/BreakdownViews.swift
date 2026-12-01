import SwiftUI

private struct MetricBarItem: Identifiable {
    let id = UUID()
    let label: String
    let accent: Color
    let primaryText: String
    let secondaryText: String
    let fraction: Double
    let primaryColor: Color
    let barColor: Color
    let tooltip: String

    static func winRate(
        label: String,
        accent: Color,
        stats: ShotTypeWinRate,
        tooltip: String,
        overrideBarColor: Color? = nil
    ) -> MetricBarItem {
        let barColor = stats.decidedShots > 0 ? (overrideBarColor ?? EttColorHelpers.winRateColor(stats)) : EttColors.textSecondary
        return MetricBarItem(
            label: label,
            accent: accent,
            primaryText: formatRatePctText(numerator: stats.wonShots, denominator: stats.decidedShots, pct: stats.winRatePct),
            secondaryText: "(\(stats.wonShots)/\(stats.decidedShots))",
            fraction: (stats.decidedShots > 0 && stats.wonShots > 0) ? min(max(Double(stats.winRatePct) / 100.0, 0), 1) : 0,
            primaryColor: stats.decidedShots > 0 ? barColor : EttColors.textSecondary,
            barColor: barColor,
            tooltip: tooltip
        )
    }

    static func shareRate(
        label: String,
        accent: Color,
        stats: CategoryShareStat,
        tooltip: String
    ) -> MetricBarItem {
        let color = stats.total > 0 ? accent : EttColors.textSecondary
        return MetricBarItem(
            label: label,
            accent: accent,
            primaryText: formatRatePctText(numerator: stats.count, denominator: stats.total, pct: stats.sharePct),
            secondaryText: "(\(stats.count)/\(stats.total))",
            fraction: (stats.total > 0 && stats.count > 0) ? min(max(Double(stats.sharePct) / 100.0, 0), 1) : 0,
            primaryColor: color,
            barColor: color,
            tooltip: tooltip
        )
    }
}

private struct MetricBarGroupView: View {
    let title: String
    let rows: [MetricBarItem]

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            if !title.isEmpty {
                Text(title)
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.textSecondary)
            } else {
                Spacer().frame(height: 16)
            }
            ForEach(rows) { item in
                StatTooltipWrapper(title: item.label, description: item.tooltip) {
                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 6) {
                            HStack(spacing: 6) {
                                Circle()
                                    .fill(item.accent)
                                    .frame(width: 7, height: 7)
                                Text(item.label)
                                    .font(.caption)
                                    .foregroundStyle(EttColors.textPrimary)
                                    .lineLimit(1)
                            }
                            Spacer(minLength: 8)
                            HStack(spacing: 4) {
                                Text(item.primaryText)
                                    .font(.caption.weight(.bold))
                                    .foregroundStyle(item.primaryColor)
                                Text(item.secondaryText)
                                    .font(.caption2)
                                    .foregroundStyle(EttColors.textSecondary)
                            }
                        }
                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Capsule()
                                    .fill(EttColors.surfaceVariant)
                                if item.fraction > 0 {
                                    Capsule()
                                        .fill(item.barColor)
                                        .frame(width: geo.size.width * item.fraction)
                                }
                            }
                        }
                        .frame(height: 5)
                    }
                    .padding(.vertical, 2)
                }
            }
        }
    }
}

struct MatchShotWinRatesCard: View {
    let winRates: MatchShotWinRateSummary
    let containerWidth: CGFloat
    var showOpponentServeFault: Bool = true
    let onShowHelp: () -> Void

    @State private var selectedTab: WinRateDetailTab = .zoneSpin

    private var hasData: Bool {
        winRates.totalMatchShots > 0 || winRates.receive.totalShots > 0
    }

    private var hasDecidedData: Bool {
        winRates.totalDecidedShots > 0 || winRates.receive.decidedShots > 0
    }

    private var isCompact: Bool { containerWidth < 560 }

    var body: some View {
        SectionCard(
            title: L10n.string("section_match_winrates"),
            titleAccessory: {
                Button(action: onShowHelp) {
                    Image(systemName: "questionmark.circle")
                        .font(.subheadline)
                        .foregroundStyle(EttColors.textSecondary)
                }
                .accessibilityLabel(L10n.string("cd_winrate_help"))
            },
            trailing: {
                if hasDecidedData {
                    let overallStats = winRates.pointOverall
                    let overallColor = EttColorHelpers.winRateColor(overallStats)
                    StatTooltipWrapper(
                        title: L10n.string("section_match_winrates"),
                        description: L10n.string("tooltip_overall_point_win")
                    ) {
                        Text(L10n.format("match_winrate_overall_badge", Double(overallStats.winRatePct)))
                            .font(.caption.weight(.bold))
                            .foregroundStyle(overallColor)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(Capsule().fill(overallColor.opacity(0.14)))
                            .overlay(Capsule().strokeBorder(overallColor.opacity(0.45), lineWidth: 1))
                    }
                }
            }
        ) {
            if !hasData {
                Text(L10n.string("empty_match_winrates"))
                    .font(.caption)
                    .foregroundStyle(EttColors.textSecondary)
            } else if !hasDecidedData {
                Text(L10n.format("empty_match_winrates_undecided", Int64(winRates.totalMatchShots)))
                    .font(.caption)
                    .foregroundStyle(EttColors.textSecondary)
            } else {
                VStack(spacing: 12) {
                    kpiGrid

                    VStack(alignment: .leading, spacing: 12) {
                        Picker("", selection: $selectedTab) {
                            ForEach(WinRateDetailTab.allCases) { tab in
                                Text(tab.label).tag(tab)
                            }
                        }
                        .pickerStyle(.segmented)

                        detailContent
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .fill(EttColors.background.opacity(0.55))
                    )
                    .overlay(
                        RoundedRectangle(cornerRadius: 12, style: .continuous)
                            .strokeBorder(EttColors.border, lineWidth: 1)
                    )
                }
            }
        }
    }

    @ViewBuilder
    private var kpiGrid: some View {
        let serveTile = WinRateKpiTile(
            label: L10n.string("winrate_kpi_serve"),
            stats: winRates.serve,
            tooltip: L10n.string("tooltip_serve")
        ) {
            if winRates.serve.decidedShots > 0 {
                KpiTwoStatSubtitle(
                    firstText: L10n.format("winrate_kpi_serve_unreturned_count", Int64(winRates.serveUnreturned.wonShots)),
                    firstColor: winRates.serveUnreturned.wonShots > 0 ? EttColors.forehand : EttColors.textSecondary,
                    secondText: L10n.format("winrate_kpi_serve_fault_count", Int64(winRates.serveFault.wonShots)),
                    secondColor: winRates.serveFault.wonShots > 0 ? EttColors.error : EttColors.textSecondary
                )
            }
        }

        let receiveTile = WinRateKpiTile(
            label: L10n.string("winrate_kpi_receive"),
            stats: winRates.receive,
            tooltip: L10n.string("tooltip_receive")
        ) {
            if winRates.receive.decidedShots > 0 {
                let errorText = L10n.format("winrate_kpi_receive_error_count", Int64(winRates.receiveError.wonShots))
                let errorColor = winRates.receiveError.wonShots > 0 ? EttColors.error : EttColors.textSecondary
                if showOpponentServeFault {
                    KpiTwoStatSubtitle(
                        firstText: errorText,
                        firstColor: errorColor,
                        secondText: L10n.format("winrate_kpi_receive_opp_fault_count", Int64(winRates.receiveOpponentFault.wonShots)),
                        secondColor: winRates.receiveOpponentFault.wonShots > 0 ? EttColors.forehand : EttColors.textSecondary
                    )
                } else {
                    Text(errorText)
                        .font(.caption2)
                        .foregroundStyle(errorColor)
                        .lineLimit(1)
                }
            }
        }

        let shortTile = WinRateKpiTile(
            label: L10n.string("winrate_kpi_short_rally"),
            stats: winRates.within3Shots,
            tooltip: L10n.string("tooltip_within_3")
        ) { EmptyView() }

        let zoneTile = ZoneWinRateKpiTile(
            fh: winRates.byWing[.forehand] ?? .zero,
            mid: winRates.byWing[.middle] ?? .zero,
            bh: winRates.byWing[.backhand] ?? .zero,
            useTinyLabels: isCompact
        )

        if isCompact {
            VStack(spacing: 10) {
                HStack(spacing: 10) {
                    serveTile
                    receiveTile
                }
                .fixedSize(horizontal: false, vertical: true)

                HStack(spacing: 10) {
                    shortTile
                    zoneTile
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        } else {
            HStack(spacing: 10) {
                serveTile
                receiveTile
                shortTile
                zoneTile
                    .frame(maxWidth: .infinity)
            }
            .fixedSize(horizontal: false, vertical: true)
        }
    }

    @ViewBuilder
    private var detailContent: some View {
        switch selectedTab {
        case .zoneSpin:
            let wingGroup = MetricBarGroupView(
                title: L10n.string("winrate_group_wing"),
                rows: Wing.allCases.map { wing in
                    .winRate(
                        label: wing.label,
                        accent: EttColorHelpers.wingAccentColor(wing),
                        stats: winRates.byWing[wing] ?? .zero,
                        tooltip: wing.tooltip
                    )
                }
            )
            let spinGroup = MetricBarGroupView(
                title: L10n.string("winrate_group_spin"),
                rows: SpinType.allCases.map { spin in
                    .winRate(
                        label: spin.label,
                        accent: EttColorHelpers.spinAccentColor(spin),
                        stats: winRates.bySpin[spin] ?? .zero,
                        tooltip: spin.tooltip
                    )
                }
            )
            if isCompact {
                VStack(spacing: 12) {
                    wingGroup
                    spinGroup
                }
            } else {
                HStack(alignment: .top, spacing: 16) {
                    wingGroup.frame(maxWidth: .infinity)
                    spinGroup.frame(maxWidth: .infinity)
                }
            }

        case .serveTypes:
            let pendulumGroup = MetricBarGroupView(
                title: L10n.string("winrate_subgroup_pendulum"),
                rows: [.pendulumTopspin, .pendulumSidespin, .pendulumBackspin].map(serveRateItem)
            )
            let revPendulumGroup = MetricBarGroupView(
                title: L10n.string("winrate_subgroup_rev_pendulum"),
                rows: [.revPendulumTopspin, .revPendulumSidespin, .revPendulumBackspin].map(serveRateItem)
            )
            let straightGroup = MetricBarGroupView(
                title: L10n.string("winrate_subgroup_straight"),
                rows: [.topspin, .backspin, .flat].map(serveRateItem)
            )
            VStack(alignment: .leading, spacing: 10) {
                Text(L10n.string("winrate_group_serve_type"))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.textSecondary)

                if isCompact {
                    VStack(spacing: 12) {
                        pendulumGroup
                        revPendulumGroup
                        straightGroup
                    }
                } else {
                    HStack(alignment: .top, spacing: 14) {
                        pendulumGroup.frame(maxWidth: .infinity)
                        revPendulumGroup.frame(maxWidth: .infinity)
                        straightGroup.frame(maxWidth: .infinity)
                    }
                }

                Divider().overlay(EttColors.border)

                Text(L10n.string("winrate_group_serve_tier"))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.textSecondary)

                if isCompact {
                    VStack(spacing: 6) {
                        ForEach(ServeSpinTier.allCases) { tier in
                            MetricBarGroupView(title: "", rows: [serveTierItem(tier)])
                        }
                    }
                } else {
                    HStack(alignment: .top, spacing: 14) {
                        ForEach(ServeSpinTier.allCases) { tier in
                            MetricBarGroupView(title: "", rows: [serveTierItem(tier)])
                                .frame(maxWidth: .infinity)
                        }
                    }
                }
            }

        case .strokeTiers:
            let allTierItems = StrokeTier.allCases.map { tier in
                MetricBarItem.winRate(
                    label: tier.label,
                    accent: EttColorHelpers.strokeTierAccentColor(tier),
                    stats: winRates.byStrokeTier[tier] ?? .zero,
                    tooltip: tier.tooltip
                )
            }
            if isCompact {
                MetricBarGroupView(title: L10n.string("winrate_group_tier"), rows: allTierItems)
            } else {
                HStack(alignment: .top, spacing: 16) {
                    MetricBarGroupView(title: L10n.string("winrate_group_tier"), rows: Array(allTierItems.prefix(3)))
                        .frame(maxWidth: .infinity)
                    MetricBarGroupView(title: "", rows: Array(allTierItems.dropFirst(3)))
                        .frame(maxWidth: .infinity)
                }
            }

        case .rallyLength:
            let phaseRows: [MetricBarItem] = [
                .winRate(label: L10n.string("winrate_label_serve"), accent: EttColors.middle, stats: winRates.serve, tooltip: L10n.string("tooltip_serve")),
                .winRate(label: L10n.string("winrate_label_receive"), accent: EttColors.backhand, stats: winRates.receive, tooltip: L10n.string("tooltip_receive")),
                .winRate(label: L10n.string("winrate_label_rally"), accent: EttColors.textPrimary, stats: winRates.rally, tooltip: L10n.string("tooltip_rally")),
            ]
            let outcomeRows: [MetricBarItem] = {
                var rows: [MetricBarItem] = [
                    .winRate(label: L10n.string("winrate_label_serve_unreturned"), accent: EttColors.forehand, stats: winRates.serveUnreturned, tooltip: L10n.string("tooltip_serve_unreturned"), overrideBarColor: EttColors.forehand),
                ]
                if showOpponentServeFault {
                    rows.append(.winRate(label: L10n.string("winrate_label_receive_opp_fault"), accent: EttColors.forehand, stats: winRates.receiveOpponentFault, tooltip: L10n.string("tooltip_receive_opp_fault"), overrideBarColor: EttColors.forehand))
                }
                rows.append(.winRate(label: L10n.string("winrate_label_serve_fault"), accent: EttColors.error, stats: winRates.serveFault, tooltip: L10n.string("tooltip_serve_fault"), overrideBarColor: winRates.serveFault.wonShots > 0 ? EttColors.error : EttColors.textSecondary))
                rows.append(.winRate(label: L10n.string("winrate_label_receive_error"), accent: EttColors.error, stats: winRates.receiveError, tooltip: L10n.string("tooltip_receive_error"), overrideBarColor: winRates.receiveError.wonShots > 0 ? EttColors.error : EttColors.textSecondary))
                return rows
            }()
            let phaseGroup = VStack(spacing: 12) {
                MetricBarGroupView(
                    title: L10n.string("winrate_group_phase"),
                    rows: phaseRows
                )
                MetricBarGroupView(
                    title: L10n.string("winrate_group_serve_receive_outcomes"),
                    rows: outcomeRows
                )
            }
            let lengthGroup = MetricBarGroupView(
                title: L10n.string("winrate_group_rally_length"),
                rows: [
                    .winRate(label: L10n.string("winrate_label_within_3"), accent: EttColors.middle, stats: winRates.within3Shots, tooltip: L10n.string("tooltip_within_3")),
                    .winRate(label: L10n.string("winrate_label_within_5"), accent: EttColors.topspin, stats: winRates.within5Shots, tooltip: L10n.string("tooltip_within_5")),
                    .winRate(label: L10n.string("winrate_label_6_to_9"), accent: EttColors.warning, stats: winRates.sixToNineShots, tooltip: L10n.string("tooltip_6_to_9")),
                    .winRate(label: L10n.string("winrate_label_10_plus"), accent: EttColors.chop, stats: winRates.tenPlusShots, tooltip: L10n.string("tooltip_10_plus")),
                ]
            )
            if isCompact {
                VStack(spacing: 12) {
                    phaseGroup
                    lengthGroup
                }
            } else {
                HStack(alignment: .top, spacing: 16) {
                    phaseGroup.frame(maxWidth: .infinity)
                    lengthGroup.frame(maxWidth: .infinity)
                }
            }
        }
    }

    private func serveRateItem(_ serveType: ServeType) -> MetricBarItem {
        .winRate(
            label: serveType.label,
            accent: EttColorHelpers.serveTypeAccentColor(serveType),
            stats: winRates.byServeType[serveType] ?? .zero,
            tooltip: serveType.tooltip
        )
    }

    private func serveTierItem(_ tier: ServeSpinTier) -> MetricBarItem {
        .winRate(
            label: tier.label,
            accent: EttColorHelpers.serveSpinTierAccentColor(tier),
            stats: winRates.byServeSpinTier[tier] ?? .zero,
            tooltip: tier.tooltip
        )
    }
}

private struct KpiTwoStatSubtitle: View {
    let firstText: String
    let firstColor: Color
    let secondText: String
    let secondColor: Color

    var body: some View {
        HStack(spacing: 4) {
            Text(firstText)
                .font(.caption2)
                .foregroundStyle(firstColor)
                .lineLimit(1)
            Text("·")
                .font(.caption2)
                .foregroundStyle(EttColors.textSecondary)
            Text(secondText)
                .font(.caption2)
                .foregroundStyle(secondColor)
                .lineLimit(1)
        }
    }
}

private struct WinRateKpiTile<Subtitle: View>: View {
    let label: String
    let stats: ShotTypeWinRate
    let tooltip: String
    @ViewBuilder let subtitleContent: () -> Subtitle

    var body: some View {
        let color = EttColorHelpers.winRateColor(stats)
        StatTooltipWrapper(title: label, description: tooltip) {
            VStack(alignment: .leading, spacing: 3) {
                Text(label)
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(EttColors.textSecondary)
                    .lineLimit(1)

                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(stats.decidedShots > 0 ? "\(Int(stats.winRatePct.rounded()))%" : "—")
                        .font(.system(size: 22, weight: .heavy, design: .rounded))
                        .foregroundStyle(stats.decidedShots > 0 ? color : EttColors.textSecondary)
                    Text(L10n.format("winrate_kpi_ratio", Int64(stats.wonShots), Int64(stats.decidedShots)))
                        .font(.caption2)
                        .foregroundStyle(EttColors.textSecondary)
                }

                subtitleContent()
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .background(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(EttColors.surfaceVariant.opacity(0.7))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(EttColors.border, lineWidth: 1)
            )
        }
    }
}

private struct ZoneWinRateKpiTile: View {
    let fh: ShotTypeWinRate
    let mid: ShotTypeWinRate
    let bh: ShotTypeWinRate
    let useTinyLabels: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(L10n.string("winrate_kpi_zones"))
                .font(.caption2.weight(.semibold))
                .foregroundStyle(EttColors.textSecondary)
                .lineLimit(1)

            HStack(spacing: useTinyLabels ? 6 : 8) {
                zoneMiniStat(label: useTinyLabels ? Wing.forehand.tinyLabel : Wing.forehand.shortLabel, stats: fh, accent: EttColors.forehand)
                zoneMiniStat(label: useTinyLabels ? Wing.middle.tinyLabel : Wing.middle.shortLabel, stats: mid, accent: EttColors.middle)
                zoneMiniStat(label: useTinyLabels ? Wing.backhand.tinyLabel : Wing.backhand.shortLabel, stats: bh, accent: EttColors.backhand)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(EttColors.surfaceVariant.opacity(0.7))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(EttColors.border, lineWidth: 1)
        )
    }

    private func zoneMiniStat(label: String, stats: ShotTypeWinRate, accent: Color) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(label)
                .font(.caption2.weight(.bold))
                .foregroundStyle(accent)
                .lineLimit(1)
            Text(stats.decidedShots > 0 ? "\(Int(stats.winRatePct.rounded()))%" : "—")
                .font(.subheadline.weight(.heavy))
                .foregroundStyle(stats.decidedShots > 0 ? EttColorHelpers.winRateColor(stats) : EttColors.textSecondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct FreePracticeBreakdownCard: View {
    let distribution: SessionDistributionSummary
    let containerWidth: CGFloat

    @State private var selectedTab: WinRateDetailTab = .zoneSpin

    private var totalStrokes: Int {
        distribution.totalRallyShots + distribution.serveCount
    }

    private var isCompact: Bool { containerWidth < 560 }

    var body: some View {
        SectionCard(
            title: L10n.string("section_practice_breakdown"),
            trailing: {
                Text(L10n.format("practice_total_strokes_badge", Int64(totalStrokes)))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.middle)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(Capsule().fill(EttColors.middle.opacity(0.14)))
                    .overlay(Capsule().strokeBorder(EttColors.middle.opacity(0.45), lineWidth: 1))
            }
        ) {
            VStack(spacing: 12) {
                kpiGrid

                VStack(alignment: .leading, spacing: 12) {
                    Picker("", selection: $selectedTab) {
                        ForEach(WinRateDetailTab.allCases) { tab in
                            Text(tab.label).tag(tab)
                        }
                    }
                    .pickerStyle(.segmented)

                    detailContent
                }
                .padding(12)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(EttColors.background.opacity(0.55))
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(EttColors.border, lineWidth: 1)
                )
            }
        }
    }

    @ViewBuilder
    private var kpiGrid: some View {
        let heavyServeShare = distribution.byServeSpinTier[.heavy] ?? CategoryShareStat(count: 0, total: 0)
        let servesTile = ShareKpiTile(
            label: L10n.string("practice_kpi_serves"),
            headline: "\(distribution.serveCount)",
            ratioText: nil,
            subtitle: distribution.serveCount > 0 ? L10n.format("practice_kpi_serves_sub", Double(heavyServeShare.sharePct)) : nil,
            accent: EttColors.middle,
            tooltip: L10n.string("tooltip_practice_serves")
        )
        let ralliesTile = ShareKpiTile(
            label: L10n.string("practice_kpi_rallies"),
            headline: distribution.totalRallies > 0 ? "\(distribution.totalRallies)" : "—",
            ratioText: nil,
            subtitle: nil,
            accent: distribution.totalRallies > 0 ? EttColors.textPrimary : EttColors.textSecondary,
            tooltip: L10n.string("tooltip_practice_rallies")
        )
        let shortTile = ShareKpiTile(
            label: L10n.string("practice_kpi_short_rally"),
            headline: distribution.within3Rallies.total > 0 ? "\(Int(distribution.within3Rallies.sharePct.rounded()))%" : "—",
            ratioText: L10n.format("practice_kpi_rallies_unit", Int64(distribution.within3Rallies.count)),
            subtitle: nil,
            accent: distribution.within3Rallies.total > 0 ? EttColors.topspin : EttColors.textSecondary,
            tooltip: L10n.string("tooltip_practice_within_3")
        )
        let zoneTile = ZoneShareKpiTile(
            fh: distribution.byWing[.forehand] ?? CategoryShareStat(count: 0, total: 0),
            mid: distribution.byWing[.middle] ?? CategoryShareStat(count: 0, total: 0),
            bh: distribution.byWing[.backhand] ?? CategoryShareStat(count: 0, total: 0),
            useTinyLabels: isCompact
        )

        if isCompact {
            VStack(spacing: 10) {
                HStack(spacing: 10) {
                    servesTile
                    ralliesTile
                }
                .fixedSize(horizontal: false, vertical: true)

                HStack(spacing: 10) {
                    shortTile
                    zoneTile
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        } else {
            HStack(spacing: 10) {
                servesTile
                ralliesTile
                shortTile
                zoneTile
                    .frame(maxWidth: .infinity)
            }
            .fixedSize(horizontal: false, vertical: true)
        }
    }

    @ViewBuilder
    private var detailContent: some View {
        switch selectedTab {
        case .zoneSpin:
            let wingGroup = MetricBarGroupView(
                title: L10n.string("winrate_group_wing"),
                rows: Wing.allCases.map { wing in
                    .shareRate(
                        label: wing.label,
                        accent: EttColorHelpers.wingAccentColor(wing),
                        stats: distribution.byWing[wing] ?? CategoryShareStat(count: 0, total: 0),
                        tooltip: wing.tooltip
                    )
                }
            )
            let spinGroup = MetricBarGroupView(
                title: L10n.string("winrate_group_spin"),
                rows: SpinType.allCases.map { spin in
                    .shareRate(
                        label: spin.label,
                        accent: EttColorHelpers.spinAccentColor(spin),
                        stats: distribution.bySpin[spin] ?? CategoryShareStat(count: 0, total: 0),
                        tooltip: spin.tooltip
                    )
                }
            )
            if isCompact {
                VStack(spacing: 12) {
                    wingGroup
                    spinGroup
                }
            } else {
                HStack(alignment: .top, spacing: 16) {
                    wingGroup.frame(maxWidth: .infinity)
                    spinGroup.frame(maxWidth: .infinity)
                }
            }

        case .serveTypes:
            let pendulumGroup = MetricBarGroupView(
                title: L10n.string("winrate_subgroup_pendulum"),
                rows: [.pendulumTopspin, .pendulumSidespin, .pendulumBackspin].map(serveShareItem)
            )
            let revPendulumGroup = MetricBarGroupView(
                title: L10n.string("winrate_subgroup_rev_pendulum"),
                rows: [.revPendulumTopspin, .revPendulumSidespin, .revPendulumBackspin].map(serveShareItem)
            )
            let straightGroup = MetricBarGroupView(
                title: L10n.string("winrate_subgroup_straight"),
                rows: [.topspin, .backspin, .flat].map(serveShareItem)
            )
            VStack(alignment: .leading, spacing: 10) {
                Text(L10n.string("winrate_group_serve_type"))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.textSecondary)

                if isCompact {
                    VStack(spacing: 12) {
                        pendulumGroup
                        revPendulumGroup
                        straightGroup
                    }
                } else {
                    HStack(alignment: .top, spacing: 14) {
                        pendulumGroup.frame(maxWidth: .infinity)
                        revPendulumGroup.frame(maxWidth: .infinity)
                        straightGroup.frame(maxWidth: .infinity)
                    }
                }

                Divider().overlay(EttColors.border)

                Text(L10n.string("winrate_group_serve_tier"))
                    .font(.caption.weight(.bold))
                    .foregroundStyle(EttColors.textSecondary)

                if isCompact {
                    VStack(spacing: 6) {
                        ForEach(ServeSpinTier.allCases) { tier in
                            MetricBarGroupView(title: "", rows: [serveTierShareItem(tier)])
                        }
                    }
                } else {
                    HStack(alignment: .top, spacing: 14) {
                        ForEach(ServeSpinTier.allCases) { tier in
                            MetricBarGroupView(title: "", rows: [serveTierShareItem(tier)])
                                .frame(maxWidth: .infinity)
                        }
                    }
                }
            }

        case .strokeTiers:
            let allTierItems = StrokeTier.allCases.map { tier in
                MetricBarItem.shareRate(
                    label: tier.label,
                    accent: EttColorHelpers.strokeTierAccentColor(tier),
                    stats: distribution.byStrokeTier[tier] ?? CategoryShareStat(count: 0, total: 0),
                    tooltip: tier.tooltip
                )
            }
            if isCompact {
                MetricBarGroupView(title: L10n.string("winrate_group_tier"), rows: allTierItems)
            } else {
                HStack(alignment: .top, spacing: 16) {
                    MetricBarGroupView(title: L10n.string("winrate_group_tier"), rows: Array(allTierItems.prefix(3)))
                        .frame(maxWidth: .infinity)
                    MetricBarGroupView(title: "", rows: Array(allTierItems.dropFirst(3)))
                        .frame(maxWidth: .infinity)
                }
            }

        case .rallyLength:
            let volumeGroup = MetricBarGroupView(
                title: L10n.string("practice_group_volume"),
                rows: [
                    .shareRate(
                        label: L10n.string("winrate_label_serve"),
                        accent: EttColors.middle,
                        stats: CategoryShareStat(count: distribution.serveCount, total: totalStrokes),
                        tooltip: L10n.string("tooltip_practice_serves")
                    ),
                    .shareRate(
                        label: L10n.string("winrate_label_rally"),
                        accent: EttColors.textPrimary,
                        stats: CategoryShareStat(count: distribution.totalRallyShots, total: totalStrokes),
                        tooltip: L10n.string("tooltip_rally")
                    ),
                ]
            )
            let rallyLengthView = if distribution.totalRallies == 0 {
                AnyView(
                    VStack(alignment: .leading, spacing: 6) {
                        Text(L10n.string("practice_group_rally_length"))
                            .font(.caption.weight(.bold))
                            .foregroundStyle(EttColors.textSecondary)
                        Text(L10n.string("practice_empty_rallies"))
                            .font(.caption)
                            .foregroundStyle(EttColors.textSecondary)
                    }
                )
            } else {
                AnyView(
                    MetricBarGroupView(
                        title: L10n.string("practice_group_rally_length"),
                        rows: [
                            .shareRate(label: L10n.string("practice_label_1_to_3"), accent: EttColors.middle, stats: distribution.within3Rallies, tooltip: L10n.string("tooltip_practice_within_3")),
                            .shareRate(label: L10n.string("practice_label_4_to_5"), accent: EttColors.topspin, stats: distribution.fourToFiveRallies, tooltip: L10n.string("tooltip_practice_4_to_5")),
                            .shareRate(label: L10n.string("winrate_label_6_to_9"), accent: EttColors.warning, stats: distribution.sixToNineRallies, tooltip: L10n.string("tooltip_practice_6_to_9")),
                            .shareRate(label: L10n.string("winrate_label_10_plus"), accent: EttColors.chop, stats: distribution.tenPlusRallies, tooltip: L10n.string("tooltip_practice_10_plus")),
                        ]
                    )
                )
            }

            if isCompact {
                VStack(alignment: .leading, spacing: 12) {
                    volumeGroup
                    rallyLengthView
                }
            } else {
                HStack(alignment: .top, spacing: 16) {
                    volumeGroup.frame(maxWidth: .infinity)
                    rallyLengthView.frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
    }

    private func serveShareItem(_ serveType: ServeType) -> MetricBarItem {
        .shareRate(
            label: serveType.label,
            accent: EttColorHelpers.serveTypeAccentColor(serveType),
            stats: distribution.byServeType[serveType] ?? CategoryShareStat(count: 0, total: 0),
            tooltip: serveType.tooltip
        )
    }

    private func serveTierShareItem(_ tier: ServeSpinTier) -> MetricBarItem {
        .shareRate(
            label: tier.label,
            accent: EttColorHelpers.serveSpinTierAccentColor(tier),
            stats: distribution.byServeSpinTier[tier] ?? CategoryShareStat(count: 0, total: 0),
            tooltip: tier.tooltip
        )
    }
}

private struct ShareKpiTile: View {
    let label: String
    let headline: String
    let ratioText: String?
    let subtitle: String?
    let accent: Color
    let tooltip: String

    var body: some View {
        StatTooltipWrapper(title: label, description: tooltip) {
            VStack(alignment: .leading, spacing: 3) {
                Text(label)
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(EttColors.textSecondary)
                    .lineLimit(1)

                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(headline)
                        .font(.system(size: 22, weight: .heavy, design: .rounded))
                        .foregroundStyle(accent)
                    if let ratioText {
                        Text(ratioText)
                            .font(.caption2)
                            .foregroundStyle(EttColors.textSecondary)
                    }
                }

                if let subtitle {
                    Text(subtitle)
                        .font(.caption2)
                        .foregroundStyle(EttColors.middle)
                        .lineLimit(1)
                }

                Spacer(minLength: 0)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 10)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .background(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .fill(EttColors.surfaceVariant.opacity(0.7))
            )
            .overlay(
                RoundedRectangle(cornerRadius: 10, style: .continuous)
                    .strokeBorder(EttColors.border, lineWidth: 1)
            )
        }
    }
}

private struct ZoneShareKpiTile: View {
    let fh: CategoryShareStat
    let mid: CategoryShareStat
    let bh: CategoryShareStat
    let useTinyLabels: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(L10n.string("practice_kpi_zones"))
                .font(.caption2.weight(.semibold))
                .foregroundStyle(EttColors.textSecondary)
                .lineLimit(1)

            let zonePcts = computeNormalizedPercentages([fh.count, mid.count, bh.count])
            HStack(spacing: useTinyLabels ? 6 : 8) {
                miniShare(label: useTinyLabels ? Wing.forehand.tinyLabel : Wing.forehand.shortLabel, stat: fh, pct: zonePcts[0], accent: EttColors.forehand)
                miniShare(label: useTinyLabels ? Wing.middle.tinyLabel : Wing.middle.shortLabel, stat: mid, pct: zonePcts[1], accent: EttColors.middle)
                miniShare(label: useTinyLabels ? Wing.backhand.tinyLabel : Wing.backhand.shortLabel, stat: bh, pct: zonePcts[2], accent: EttColors.backhand)
            }
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .background(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(EttColors.surfaceVariant.opacity(0.7))
        )
        .overlay(
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .strokeBorder(EttColors.border, lineWidth: 1)
        )
    }

    private func miniShare(label: String, stat: CategoryShareStat, pct: Int, accent: Color) -> some View {
        VStack(alignment: .leading, spacing: 1) {
            Text(label)
                .font(.caption2.weight(.bold))
                .foregroundStyle(accent)
                .lineLimit(1)
            Text(stat.total > 0 ? "\(pct)%" : "—")
                .font(.subheadline.weight(.heavy))
                .foregroundStyle(stat.total > 0 ? accent : EttColors.textSecondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
