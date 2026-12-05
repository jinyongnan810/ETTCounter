import SwiftUI

/// Root tabbed container managing navigation, foreground sync lifecycle, and modal sheets.
struct ContentView: View {
    /// Shared app state store from the SwiftUI environment.
    @Environment(ETTCounterStore.self) private var store
    /// Current app lifecycle phase used to trigger sync on foreground/background changes.
    @Environment(\.scenePhase) private var scenePhase

    /// Controls presentation of the Settings sheet.
    @State private var showSettings: Bool = false
    /// Controls presentation of the Win Rate Help guide sheet.
    @State private var showWinRateHelp: Bool = false

    /// Main adaptable tab view with Today and History tabs plus lifecycle hooks and sheets.
    var body: some View {
        @Bindable var bindableStore = store

        // Step 1: Render the adaptive Today and History tabs.
        TabView(selection: $bindableStore.selectedTab) {
            Tab(MainTab.today.label, systemImage: MainTab.today.systemImage, value: MainTab.today) {
                TodayView(
                    onOpenSettings: { showSettings = true },
                    onShowWinRateHelp: { showWinRateHelp = true }
                )
            }

            Tab(MainTab.history.label, systemImage: MainTab.history.systemImage, value: MainTab.history) {
                HistoryView(
                    onOpenSettings: { showSettings = true },
                    onShowWinRateHelp: { showWinRateHelp = true }
                )
            }

            Tab(MainTab.collection.label, systemImage: MainTab.collection.systemImage, value: MainTab.collection) {
                CollectionView(
                    onOpenSettings: { showSettings = true },
                    onShowWinRateHelp: { showWinRateHelp = true }
                )
            }
        }
        .tabViewStyle(.sidebarAdaptable)
        .tint(EttColors.middle)
        // Step 2: Start syncing immediately when the view appears.
        .task {
            store.onForeground()
        }
        // Step 3: Pause or resume background polling when scenePhase changes.
        .onChange(of: scenePhase) { _, newPhase in
            switch newPhase {
            case .active:
                store.onForeground()
            case .background:
                store.onBackground()
            default:
                break
            }
        }
        // Step 4: Attach Settings and Win Rate Help modal sheets.
        .sheet(isPresented: $showSettings) {
            SettingsSheet()
        }
        .sheet(isPresented: $showWinRateHelp) {
            WinRateHelpSheet()
        }
    }
}
