import SwiftUI

/// Detailed analytics screen for a calendar day's free-practice sessions.
struct FreePracticeDetailView: View {
    /// Shared app state store from the SwiftUI environment.
    @Environment(ETTCounterStore.self) private var store
    /// Calendar date key (`yyyy-MM-dd`) for the free-practice summary.
    let localDate: String
    /// Callback opening the Settings sheet.
    let onOpenSettings: () -> Void

    /// Reactive lookup of the day's free-practice summary row.
    private var freePractice: FreePracticeSummaryRow {
        store.freePracticeSummary(for: localDate)
    }

    /// Scrollable free-practice view with hero counts, shot profile, and category breakdown.
    var body: some View {
        GeometryReader { proxy in
            let contentWidth = min(max(proxy.size.width - 32, 0), 1160)

            ScrollView {
                VStack(spacing: 12) {
                    // Step 1: Show connection banner if applicable.
                    ConnectionStatusBanner(
                        containerWidth: contentWidth,
                        onOpenSettings: onOpenSettings
                    )

                    // Step 2: Render empty state or hero KPIs, shot profile, and tabbed breakdown card.
                    let fp = freePractice
                    if !fp.hasShots {
                        SectionCard(title: L10n.string("free_practice_title")) {
                            Text(L10n.string("empty_day_activity"))
                                .font(.caption)
                                .foregroundStyle(EttColors.textSecondary)
                        }
                    } else {
                        HeroZoneSummaryRow(
                            totalRally: fp.totalRallyShots,
                            serves: fp.serveCount,
                            forehand: fp.forehandCount,
                            middle: fp.middleCount,
                            backhand: fp.backhandCount,
                            ballMachine: fp.ballMachineCount,
                            containerWidth: contentWidth
                        )

                        let breakdownTitle = fp.ballMachineCount > 0
                            ? L10n.format("activity_breakdown_ball_machine_title", Int64(fp.totalRallyShots), Int64(fp.serveCount), Int64(fp.ballMachineCount))
                            : L10n.format("activity_breakdown_title", Int64(fp.totalRallyShots), Int64(fp.serveCount))

                        SectionCard(
                            title: breakdownTitle
                        ) {
                            ShotProfileContent(
                                forehandCount: fp.forehandCount,
                                middleCount: fp.middleCount,
                                backhandCount: fp.backhandCount,
                                topspinCount: fp.topspinCount,
                                chopCount: fp.chopCount,
                                flatCount: fp.flatCount,
                                avgSpeedMps: fp.avgSpeedMps,
                                maxSpeedMps: fp.maxSpeedMps,
                                maxTopRevPerSec: fp.maxTopRevPerSec,
                                maxBackRevPerSec: fp.maxBackRevPerSec,
                                maxSideRevPerSec: fp.maxSideRevPerSec,
                                showContactZoneBar: false,
                                containerWidth: contentWidth
                            )
                        }

                        FreePracticeBreakdownCard(
                            distribution: fp.distribution,
                            containerWidth: contentWidth
                        )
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
        .navigationTitle(L10n.string("free_practice_title"))
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(EttColors.surface, for: .navigationBar)
        .toolbarBackground(.visible, for: .navigationBar)
        .toolbar {
            ToolbarItem(placement: .principal) {
                VStack(spacing: 1) {
                    Text(L10n.string("free_practice_title"))
                        .font(.subheadline.weight(.bold))
                        .foregroundStyle(EttColors.textPrimary)
                    Text(localDate)
                        .font(.caption2)
                        .foregroundStyle(EttColors.textSecondary)
                }
            }
        }
    }
}
