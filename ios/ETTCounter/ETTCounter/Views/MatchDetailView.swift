import SwiftUI

/// Detailed analytics screen for a single match with You/Opponent POV switching and score sheet.
struct MatchDetailView: View {
    /// Shared app state store from the SwiftUI environment.
    @Environment(ETTCounterStore.self) private var store
    /// Unique identifier of the match being inspected.
    let matchId: String
    /// Callback opening the Settings sheet.
    let onOpenSettings: () -> Void
    /// Callback opening the Win Rate Help guide sheet.
    let onShowWinRateHelp: () -> Void

    /// Active perspective toggle (local player vs opponent).
    @State private var selectedPov: MatchPov = .you
    /// Active player ID selected in the 4-way doubles POV switcher.
    @State private var selectedDoublesPlayerId: String?
    /// Controls presentation of the per-set score breakdown sheet.
    @State private var showScoreSheet: Bool = false

    /// Reactive lookup of the match summary row from the store.
    private var match: MatchSummaryRow? {
        store.matchSummary(for: matchId)
    }

    /// Formats the navigation title showing opponent name and optional ELO.
    private func opponentTitle(_ match: MatchSummaryRow) -> String {
        if let elo = match.opponentElo, !elo.isEmpty {
            return L10n.format("match_vs_with_elo", match.opponentName, elo)
        }
        return L10n.format("match_vs_no_elo", match.opponentName)
    }

    /// Formats the match start timestamp and ranked/casual mode subtitle.
    private func dateSubtitle(_ match: MatchSummaryRow) -> String {
        let fmt = DateFormatter()
        fmt.locale = Locale.current
        fmt.dateFormat = L10n.string("match_detail_date_format")
        let dateStr = fmt.string(from: Date(timeIntervalSince1970: Double(match.startedAtMs) / 1000.0))
        let baseMode = L10n.string(match.isRanked ? "match_ranked_badge" : "match_casual_badge")
        let modeBadge = match.isDoubles ? "\(baseMode) · \(L10n.string("match_doubles_badge"))" : baseMode
        return "\(dateStr) · \(modeBadge)"
    }

    /// Formats the opponent POV picker segment label with optional detected paddle hand.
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

    /// Formats a doubles player switcher segment label with role prefix and optional detected paddle hand.
    private func doublesPlayerLabel(_ player: DoublesPlayerStats) -> String {
        let handBadge: String? = switch player.hand {
        case DominantHand.right.rawValue: L10n.string("hand_right_short")
        case DominantHand.left.rawValue: L10n.string("hand_left_short")
        default: nil
        }
        let base: String = switch player.role {
        case .local: L10n.string("match_pov_you")
        case .partner: "\(L10n.string("match_role_partner")): \(player.playerName)"
        case .opponent1: "\(L10n.string("match_role_opponent_1")): \(player.playerName)"
        case .opponent2: "\(L10n.string("match_role_opponent_2")): \(player.playerName)"
        }
        if let handBadge, player.role != .local {
            return "\(base) (\(handBadge))"
        }
        return base
    }

    /// Scrollable match analytics body with POV switcher, hero KPIs, shot profile, and win rates.
    var body: some View {
        GeometryReader { proxy in
            let contentWidth = min(max(proxy.size.width - 32, 0), 1160)

            ScrollView {
                VStack(spacing: 12) {
                    // Step 1: Render connection status banner when relevant.
                    ConnectionStatusBanner(
                        containerWidth: contentWidth,
                        onOpenSettings: onOpenSettings
                    )

                    if let match {
                        let isDoublesWithPlayers = match.isDoubles && !match.doublesPlayers.isEmpty
                        let activeDoublesPlayer: DoublesPlayerStats? = if isDoublesWithPlayers {
                            match.doublesPlayers.first(where: { $0.playerId == selectedDoublesPlayerId })
                                ?? match.doublesPlayers.first(where: { $0.role == .local })
                                ?? match.doublesPlayers.first
                        } else {
                            nil
                        }

                        // Step 2: Render 4-player switcher for doubles or You vs Opponent toggle for singles.
                        if isDoublesWithPlayers, let current = activeDoublesPlayer {
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 6) {
                                    ForEach(match.doublesPlayers) { player in
                                        let isSelected = player.playerId == current.playerId
                                        Button {
                                            selectedDoublesPlayerId = player.playerId
                                        } label: {
                                            Text(doublesPlayerLabel(player))
                                                .font(.caption.weight(isSelected ? .bold : .medium))
                                                .foregroundStyle(isSelected ? EttColors.textPrimary : EttColors.textSecondary)
                                                .padding(.horizontal, 12)
                                                .padding(.vertical, 7)
                                                .background(
                                                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                        .fill(isSelected ? EttColors.surface : EttColors.surfaceVariant)
                                                )
                                                .overlay(
                                                    RoundedRectangle(cornerRadius: 8, style: .continuous)
                                                        .strokeBorder(isSelected ? EttColors.middle.opacity(0.6) : .clear, lineWidth: 1)
                                                )
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                                .padding(3)
                                .background(
                                    RoundedRectangle(cornerRadius: 10, style: .continuous)
                                        .fill(EttColors.surfaceVariant.opacity(0.7))
                                )
                            }
                        } else {
                            Picker("", selection: $selectedPov) {
                                Text(L10n.string("match_pov_you")).tag(MatchPov.you)
                                Text(opponentPovLabel(match)).tag(MatchPov.opponent)
                            }
                            .pickerStyle(.segmented)
                        }

                        let activeStats = activeDoublesPlayer?.stats ?? (selectedPov == .you ? match.stats : match.opponentStats)
                        let activeWinRates = activeDoublesPlayer?.winRates ?? (selectedPov == .you ? match.localWinRates : match.opponentWinRates)

                        // Step 3: Display hero shot count and zone distribution for the selected POV.
                        HeroZoneSummaryRow(
                            totalRally: activeStats.totalRallyShots,
                            serves: activeStats.serveCount,
                            forehand: activeStats.forehandCount,
                            middle: activeStats.middleCount,
                            backhand: activeStats.backhandCount,
                            containerWidth: contentWidth
                        )

                        // Step 4: Display spin, speed, and peak RPM profile card.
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

                        // Step 5: Display full shot and point win-rate breakdown card.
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
                            .truncationMode(.tail)
                        Text(dateSubtitle(match))
                            .font(.caption2)
                            .foregroundStyle(EttColors.textSecondary)
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }
                    .layoutPriority(-1)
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
                    ToolbarItem(placement: .topBarTrailing) {
                        Button {
                            store.toggleMatchCollection(matchId: match.matchId)
                        } label: {
                            Image(systemName: match.isCollected ? "star.fill" : "star")
                                .foregroundStyle(match.isCollected ? EttColors.warning : EttColors.textSecondary)
                        }
                        .accessibilityLabel(
                            L10n.string(match.isCollected ? "cd_remove_from_collection" : "cd_add_to_collection")
                        )
                    }
                } else {
                    ToolbarItem(placement: .topBarTrailing) {
                        MatchResultCapsuleButton(match: match) {
                            showScoreSheet = true
                        }
                    }
                    ToolbarItem(placement: .topBarTrailing) {
                        Button {
                            store.toggleMatchCollection(matchId: match.matchId)
                        } label: {
                            Image(systemName: match.isCollected ? "star.fill" : "star")
                                .foregroundStyle(match.isCollected ? EttColors.warning : EttColors.textSecondary)
                        }
                        .accessibilityLabel(
                            L10n.string(match.isCollected ? "cd_remove_from_collection" : "cd_add_to_collection")
                        )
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

/// Tappable toolbar capsule showing match W/L set score and opening MatchScoreSheet.
private struct MatchResultCapsuleButton: View {
    /// Match whose W/L outcome and set count are displayed.
    let match: MatchSummaryRow
    /// Action invoked when the user taps the result pill.
    let onTap: () -> Void

    /// Formatted result label and semantic accent color.
    private var resultInfo: (tag: String, color: Color) {
        match.resultBadgeInfo
    }

    /// Styled capsule button rendering the match result badge.
    var body: some View {
        Button(action: onTap) {
            Text(resultInfo.tag)
                .font(.caption.weight(.heavy))
                .foregroundStyle(resultInfo.color)
                .lineLimit(1)
                .fixedSize()
                .padding(.horizontal, 10)
                .padding(.vertical, 4)
                .background(Capsule().fill(resultInfo.color.opacity(0.16)))
                .overlay(Capsule().strokeBorder(resultInfo.color.opacity(0.5), lineWidth: 1))
        }
        .buttonStyle(.plain)
        .fixedSize()
    }
}
