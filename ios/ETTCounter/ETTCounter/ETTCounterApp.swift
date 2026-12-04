import SwiftData
import SwiftUI

/// Application entry point configuring SwiftData storage and root state.
@main
struct ETTCounterApp: App {
    /// Persistent SwiftData container storing parsed matches and practice logs.
    private let sharedModelContainer: ModelContainer
    /// Shared observable application state injected into the SwiftUI hierarchy.
    @State private var store: ETTCounterStore

    /// Initializes the SwiftData model container and constructs the main store.
    init() {
        // Step 1: Register all persisted SwiftData model types in the schema.
        let schema = Schema([
            IngestedFileRecord.self,
            FreePracticeDayRecord.self,
            MatchRecord.self,
        ])
        // Step 2: Configure on-disk local persistence without CloudKit sync.
        let modelConfiguration = ModelConfiguration(
            schema: schema,
            isStoredInMemoryOnly: false,
            cloudKitDatabase: .none
        )

        // Step 3: Create the ModelContainer and initialize ETTCounterStore on the main context.
        do {
            let container = try ModelContainer(for: schema, configurations: [modelConfiguration])
            sharedModelContainer = container
            _store = State(initialValue: ETTCounterStore(modelContext: container.mainContext))
        } catch {
            fatalError("Could not create ModelContainer: \(error)")
        }
    }

    /// Root window scene presenting ContentView in dark mode.
    var body: some Scene {
        WindowGroup {
            ContentView()
                .environment(store)
                .preferredColorScheme(.dark)
        }
        .modelContainer(sharedModelContainer)
    }
}
