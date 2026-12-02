import SwiftUI

struct TodayView: View {
    @Environment(ETTCounterStore.self) private var store
    let onOpenSettings: () -> Void
    let onShowWinRateHelp: () -> Void

    var body: some View {
        NavigationStack {
            GeometryReader { proxy in
                let contentWidth = min(max(proxy.size.width - 32, 0), 1160)
                let isExpanded = proxy.size.width >= 820

                ScrollView {
                    VStack(spacing: 12) {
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
                        let matchesCount = ts?.matchCount ?? 0
                        let wins = store.todayMatches.count { $0.isWinner == true }
                        let losses = store.todayMatches.count { $0.isWinner == false }

                        HeroZoneSummaryRow(
                            totalRally: totalRally,
                            serves: serves,
                            forehand: forehand,
                            middle: middle,
                            backhand: backhand,
                            matchesCount: matchesCount,
                            wins: wins,
                            losses: losses,
                            containerWidth: contentWidth
                        )

                        let shotProfileCard = SectionCard(title: L10n.string("section_today_breakdown")) {
                            if let ts, totalRally > 0 || serves > 0 {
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
