import SwiftUI

/// Simple list screen displaying user-starred matches with swipe-to-remove support.
struct CollectionView: View {
    /// Shared app state store from the SwiftUI environment.
    @Environment(ETTCounterStore.self) private var store
    /// Callback opening the Settings sheet.
    let onOpenSettings: () -> Void
    /// Callback opening the Win Rate Help guide sheet.
    let onShowWinRateHelp: () -> Void

    /// Active match selection pushed onto the NavigationStack when tapping a row.
    @State private var selectedActivity: DayActivitySelection?

    /// Collection list with pull-to-refresh, swipe-to-remove, and match detail navigation.
    var body: some View {
        NavigationStack {
            GeometryReader { proxy in
                let contentWidth = min(max(proxy.size.width - 32, 0), 1160)

                ZStack {
                    EttColors.background.ignoresSafeArea()

                    if store.collectionMatches.isEmpty {
                        // Step 1: Render scrollable empty state card when no matches are starred yet.
                        ScrollView {
                            VStack(spacing: 12) {
                                ConnectionStatusBanner(
                                    containerWidth: contentWidth,
                                    onOpenSettings: onOpenSettings
                                )

                                SectionCard(
                                    title: L10n.format("section_collection", Int64(0))
                                ) {
                                    Text(L10n.string("empty_collection"))
                                        .font(.caption)
                                        .foregroundStyle(EttColors.textSecondary)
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
                    } else {
                        // Step 2: Render native List for smooth swipe-to-remove on collected matches.
                        List {
                            if ConnectionStatusBanner.isVisible(for: store) {
                                ConnectionStatusBanner(
                                    containerWidth: contentWidth,
                                    onOpenSettings: onOpenSettings
                                )
                                .listRowBackground(Color.clear)
                                .listRowSeparator(.hidden)
                                .listRowInsets(EdgeInsets(top: 6, leading: 16, bottom: 0, trailing: 16))
                            }

                            Section {
                                ForEach(store.collectionMatches) { match in
                                    MatchCardRow(match: match, showDate: true)
                                        .contentShape(Rectangle())
                                        .onTapGesture {
                                            selectedActivity = .match(matchId: match.matchId)
                                        }
                                        .listRowBackground(Color.clear)
                                        .listRowSeparator(.hidden)
                                        .listRowInsets(EdgeInsets(top: 4, leading: 16, bottom: 4, trailing: 16))
                                        .swipeActions(edge: .trailing, allowsFullSwipe: true) {
                                            Button(role: .destructive) {
                                                store.setMatchCollection(matchId: match.matchId, isCollected: false)
                                            } label: {
                                                Label(L10n.string("action_remove_from_collection"), systemImage: "trash")
                                            }
                                        }
                                }
                            } header: {
                                Text(L10n.format("section_collection", Int64(store.collectionMatches.count)))
                                    .font(.headline.weight(.bold))
                                    .foregroundStyle(EttColors.textPrimary)
                                    .textCase(nil)
                                    .padding(.top, 4)
                            }
                        }
                        .listStyle(.plain)
                        .scrollContentBackground(.hidden)
                        .frame(maxWidth: 1160)
                        .frame(maxWidth: .infinity)
                        .refreshable {
                            await store.refreshNow()
                        }
                    }
                }
            }
            .navigationTitle(L10n.string("tab_collection"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbarBackground(EttColors.surface, for: .navigationBar)
            .toolbarBackground(.visible, for: .navigationBar)
            // Step 3: Wire toolbar status dot, settings action, and detail destination.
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
            .navigationDestination(item: $selectedActivity) { selection in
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
