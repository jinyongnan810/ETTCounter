import SwiftUI

/// Primary dashboard displaying today's shot counts, profile breakdown, and recent sessions.
struct TodayView: View {
    /// Shared app state store from the SwiftUI environment.
    @Environment(ETTCounterStore.self) private var store
    /// Callback opening the Settings sheet.
    let onOpenSettings: () -> Void
    /// Callback opening the Win Rate Help guide sheet.
    let onShowWinRateHelp: () -> Void

    /// Responsive scroll dashboard with connection banner, hero KPIs, shot profile, and activity list.
    var body: some View {
        NavigationStack {
            GeometryReader { proxy in
                let contentWidth = min(max(proxy.size.width - 32, 0), 1160)
                let isExpanded = proxy.size.width >= 820

                // Step 1: Render scrollable dashboard cards with pull-to-refresh support.
                ScrollView {
                    VStack(spacing: 12) {
                        // Step 2: Show connection setup, unreachable diagnostics, or Local Network denial banners.
                        ConnectionStatusBanner(
                            containerWidth: contentWidth,
                            onOpenSettings: onOpenSettings
                        )

                        let ts = store.todayStats
                        let forehand = ts?.forehandCount ?? 0
                        let middle = ts?.middleCount ?? 0
                        let backhand = ts?.backhandCount ?? 0
                        let totalRally = ts?.totalRallyShots ?? 0
                        let serves = ts?.serveCount ?? 0
                        let ballMachine = ts?.ballMachineCount ?? 0
                        let matchesCount = ts?.matchCount ?? 0
                        let wins = ts?.matchWins ?? store.todayMatches.count { !$0.isInvalid && $0.isWinner == true }
                        let losses = ts?.matchLosses ?? store.todayMatches.count { !$0.isInvalid && $0.isWinner == false }

                        // Step 3: Render hero shot count, W/L record, and contact zone bar.
                        HeroZoneSummaryRow(
                            totalRally: totalRally,
                            serves: serves,
                            forehand: forehand,
                            middle: middle,
                            backhand: backhand,
                            matchesCount: matchesCount,
                            wins: wins,
                            losses: losses,
                            ballMachine: ballMachine,
                            containerWidth: contentWidth
                        )

                        // Step 4: Build shot profile breakdown and today's session list cards.
                        let shotProfileCard = SectionCard(title: L10n.string("section_today_breakdown")) {
                            if let ts, totalRally > 0 || serves > 0 || ballMachine > 0 {
                                ShotProfileContent(
                                    forehandCount: forehand,
                                    middleCount: middle,
                                    backhandCount: backhand,
                                    topspinCount: ts.topspinCount,
                                    chopCount: ts.chopCount,
                                    flatCount: ts.flatCount,
                                    avgSpeedMps: ts.avgSpeedMps,
                                    maxSpeedMps: ts.maxSpeedMps,
                                    maxTopRevPerSec: ts.maxTopRevPerSec,
                                    maxBackRevPerSec: ts.maxBackRevPerSec,
                                    maxSideRevPerSec: ts.maxSideRevPerSec,
                                    containerWidth: isExpanded ? contentWidth * 0.45 : contentWidth
                                )
                            } else {
                                Text(L10n.string("empty_today_shots"))
                                    .font(.caption)
                                    .foregroundStyle(EttColors.textSecondary)
                            }
                        }

                        let activityCard = DayActivityListCard(
                            freePractice: store.todayFreePractice,
                            matches: store.todayMatches,
                            emptyText: L10n.string("empty_today_activity")
                        )

                        // Step 5: Place profile and activity cards side-by-side on wide screens or stacked on phones.
                        if isExpanded {
                            HStack(alignment: .top, spacing: 12) {
                                shotProfileCard.frame(maxWidth: .infinity)
                                activityCard.frame(maxWidth: .infinity)
                            }
                        } else {
                            shotProfileCard
                            activityCard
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
            .navigationTitle(L10n.string("app_name"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(EttColors.surface, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            // Step 6: Configure toolbar status dot, settings button, and detail navigation destinations.
            .toolbar {
                if #available(iOS 26.0, *) {
                    ToolbarItem(placement: .topBarLeading) {
                        ConnectionStatusDot(
                            state: store.connectionState,
                            endpointDisplay: store.resolvedEndpointDisplay,
                            onTap: onOpenSettings
                        )
                    }
                    .sharedBackgroundVisibility(.hidden)
                } else {
                    ToolbarItem(placement: .topBarLeading) {
                        ConnectionStatusDot(
                            state: store.connectionState,
                            endpointDisplay: store.resolvedEndpointDisplay,
                            onTap: onOpenSettings
                        )
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button(action: onOpenSettings) {
                        Image(systemName: "gearshape.fill")
                            .foregroundStyle(EttColors.textPrimary)
                    }
                    .accessibilityLabel(L10n.string("cd_settings"))
                }
            }
            .navigationDestination(for: DayActivitySelection.self) { selection in
                switch selection {
                case let .freePractice(localDate):
                    FreePracticeDetailView(
                        localDate: localDate,
                        onOpenSettings: onOpenSettings
                    )
                case let .match(matchId):
                    MatchDetailView(
                        matchId: matchId,
                        onOpenSettings: onOpenSettings,
                        onShowWinRateHelp: onShowWinRateHelp
                    )
                }
            }
        }
    }
}
