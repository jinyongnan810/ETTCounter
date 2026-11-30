import SwiftData
import SwiftUI

@main
struct ETTCounterApp: App {
    private let sharedModelContainer: ModelContainer
    @State private var store: ETTCounterStore

    init() {
        let schema = Schema([
            IngestedFileRecord.self,
            FreePracticeDayRecord.self,
            MatchRecord.self,
        ])
        let modelConfiguration = ModelConfiguration(
            schema: schema,
            isStoredInMemoryOnly: false,
            cloudKitDatabase: .none
        )

        do {
            let container = try ModelContainer(for: schema, configurations: [modelConfiguration])
            sharedModelContainer = container
            _store = State(initialValue: ETTCounterStore(modelContext: container.mainContext))
        } catch {
            fatalError("Could not create ModelContainer: \(error)")
        }
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environment(store)
                .preferredColorScheme(.dark)
        }
        .modelContainer(sharedModelContainer)
    }
}
