import SwiftUI

struct ContentView: View {
    @Environment(ETTCounterStore.self) private var store
    @Environment(\.scenePhase) private var scenePhase

    @State private var showSettings: Bool = false
    @State private var showWinRateHelp: Bool = false

    var body: some View {
        @Bindable var bindableStore = store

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
        }
        .tabViewStyle(.sidebarAdaptable)
        .tint(EttColors.middle)
        .task {
            store.onForeground()
        }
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
        .sheet(isPresented: $showSettings) {
            SettingsSheet()
        }
        .sheet(isPresented: $showWinRateHelp) {
            WinRateHelpSheet()
        }
    }
}
