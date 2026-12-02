import SwiftUI

struct FreePracticeDetailView: View {
    @Environment(ETTCounterStore.self) private var store
    let localDate: String
    let onOpenSettings: () -> Void

    private var freePractice: FreePracticeSummaryRow {
        store.freePracticeSummary(for: localDate)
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
                            containerWidth: contentWidth
                        )

                        SectionCard(
                            title: L10n.format("activity_breakdown_title", Int64(fp.totalRallyShots), Int64(fp.serveCount))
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
