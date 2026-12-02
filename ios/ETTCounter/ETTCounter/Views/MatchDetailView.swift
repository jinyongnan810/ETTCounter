import SwiftUI

struct MatchDetailView: View {
    @Environment(ETTCounterStore.self) private var store
    let matchId: String
    let onOpenSettings: () -> Void
    let onShowWinRateHelp: () -> Void

    @State private var selectedPov: MatchPov = .you
    @State private var showScoreSheet: Bool = false

    private var match: MatchSummaryRow? {
        store.matchSummary(for: matchId)
    }

    private func opponentTitle(_ match: MatchSummaryRow) -> String {
        if let elo = match.opponentElo, !elo.isEmpty {
            return L10n.format("match_vs_with_elo", match.opponentName, elo)
        }
        return L10n.format("match_vs_no_elo", match.opponentName)
    }

    private func dateSubtitle(_ match: MatchSummaryRow) -> String {
        let fmt = DateFormatter()
        fmt.locale = Locale.current
        fmt.dateFormat = L10n.string("match_detail_date_format")
        let dateStr = fmt.string(from: Date(timeIntervalSince1970: Double(match.startedAtMs) / 1000.0))
        let modeBadge = L10n.string(match.isRanked ? "match_ranked_badge" : "match_casual_badge")
        return "\(dateStr) · \(modeBadge)"
    }

    private func opponentPovLabel(_ match: MatchSummaryRow) -> String {
        let handBadge: String? = switch match.opponentHand {
        case DominantHand.right.rawValue: L10n.string("hand_right_short")
        case DominantHand.left.rawValue: L10n.string("hand_left_short")
        default: nil
        }
        if let handBadge {
            return L10n.format("match_pov_opponent_hand", match.opponentName, handBadge)
        }
        return L10n.format("match_pov_opponent", match.opponentName)
    }

    var body: some View {
        GeometryReader { proxy in
            let contentWidth = min(max(proxy.size.width - 32, 0), 1160)

            ScrollView {
                VStack(spacing: 12) {
                    ConnectionStatusBanner(
                        containerWidth: contentWidth,
                        onOpenSettings: onOpenSettings
                    )

                    if let match {
                        Picker("", selection: $selectedPov) {
                            Text(L10n.string("match_pov_you")).tag(MatchPov.you)
                            Text(opponentPovLabel(match)).tag(MatchPov.opponent)
                        }
                        .pickerStyle(.segmented)

                        let activeStats = selectedPov == .you ? match.stats : match.opponentStats
                        let activeWinRates = selectedPov == .you ? match.localWinRates : match.opponentWinRates

                        HeroZoneSummaryRow(
                            totalRally: activeStats.totalRallyShots,
                            serves: activeStats.serveCount,
                            forehand: activeStats.forehandCount,
                            middle: activeStats.middleCount,
                            backhand: activeStats.backhandCount,
                            containerWidth: contentWidth
                        )

                        SectionCard(
                            title: L10n.format("activity_breakdown_title", Int64(activeStats.totalRallyShots), Int64(activeStats.serveCount))
                        ) {
                            ShotProfileContent(
                                forehandCount: activeStats.forehandCount,
                                middleCount: activeStats.middleCount,
                                backhandCount: activeStats.backhandCount,
                                topspinCount: activeStats.topspinCount,
                                chopCount: activeStats.chopCount,
                                flatCount: activeStats.flatCount,
                                avgSpeedMps: activeStats.avgSpeedMps,
                                maxSpeedMps: activeStats.maxSpeedMps,
                                maxTopRevPerSec: activeStats.maxTopRevPerSec,
                                maxBackRevPerSec: activeStats.maxBackRevPerSec,
                                maxSideRevPerSec: activeStats.maxSideRevPerSec,
                                showContactZoneBar: false,
                                containerWidth: contentWidth
                            )
                        }

                        MatchShotWinRatesCard(
                            winRates: activeWinRates,
                            containerWidth: contentWidth,
                            showOpponentServeFault: true,
                            onShowHelp: onShowWinRateHelp
                        )
                    } else {
                        SectionCard(title: L10n.string("label_no_data")) {
                            Text(L10n.string("empty_day_activity"))
                                .font(.caption)
                                .foregroundStyle(EttColors.textSecondary)
                        }
                    }
                }
                .frame(maxWidth: 1160)
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .frame(maxWidth: .infinity)
            }
            .refreshable {
                await store.refreshNow()
            }
        }
        .background(EttColors.background.ignoresSafeArea())
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(EttColors.surface, for: .navigationBar)
        .toolbarBackground(.visible, for: .navigationBar)
        .toolbar {
            ToolbarItem(placement: .principal) {
                if let match {
                    VStack(spacing: 1) {
                        Text(opponentTitle(match))
                            .font(.subheadline.weight(.bold))
                            .foregroundStyle(EttColors.textPrimary)
                            .lineLimit(1)
                        Text(dateSubtitle(match))
                            .font(.caption2)
                            .foregroundStyle(EttColors.textSecondary)
                            .lineLimit(1)
                    }
                }
            }
            if let match {
                if #available(iOS 26.0, *) {
                    ToolbarItem(placement: .topBarTrailing) {
                        MatchResultCapsuleButton(match: match) {
                            showScoreSheet = true
                        }
                    }
                    .sharedBackgroundVisibility(.hidden)
                } else {
                    ToolbarItem(placement: .topBarTrailing) {
                        MatchResultCapsuleButton(match: match) {
                            showScoreSheet = true
                        }
                    }
                }
            }
        }
        .sheet(isPresented: $showScoreSheet) {
            if let match {
                MatchScoreSheet(match: match)
            }
        }
    }
}

private struct MatchResultCapsuleButton: View {
    let match: MatchSummaryRow
    let onTap: () -> Void

    private var resultInfo: (tag: String, color: Color) {
        let hasSets = match.localSetsWon > 0 || match.opponentSetsWon > 0
        switch match.isWinner {
        case true:
            let tag = hasSets
                ? L10n.format("match_result_win_sets", Int64(match.localSetsWon), Int64(match.opponentSetsWon))
                : L10n.string("match_result_win")
            return (tag, EttColors.forehand)
        case false:
            let tag = hasSets
                ? L10n.format("match_result_loss_sets", Int64(match.localSetsWon), Int64(match.opponentSetsWon))
                : L10n.string("match_result_loss")
            return (tag, EttColors.error)
        case nil:
            return (L10n.string("match_result_incomplete"), EttColors.warning)
        }
    }

    var body: some View {
        Button(action: onTap) {
            Text(resultInfo.tag)
                .font(.caption.weight(.heavy))
                .foregroundStyle(resultInfo.color)
                .padding(.horizontal, 10)
                .padding(.vertical, 4)
                .background(Capsule().fill(resultInfo.color.opacity(0.16)))
                .overlay(Capsule().strokeBorder(resultInfo.color.opacity(0.5), lineWidth: 1))
        }
        .buttonStyle(.plain)
    }
}
