# iOS Directory & File Structure

This directory contains the native SwiftUI / SwiftData iOS & iPadOS project (`ETTCounter`) and App Store screenshot assets.

---

## Top-Level Layout

```text
ios/
├── readme.md                  # This file
├── ETTCounter/                # Xcode project root, source targets, tests, and build tooling
└── screenshots/               # App Store & promotional screenshots organized by device and locale
```

---

## `ios/ETTCounter/` — Xcode Project & Tooling

```text
ios/ETTCounter/
├── ETTCounter.xcodeproj/      # Xcode project (scheme: ETTCounter, deployment target: iOS 18.0)
├── Makefile                   # `make lint` target running SwiftFormat
├── .swiftformat               # SwiftFormat configuration (--swiftversion 6)
├── .gitignore                 # Xcode user-state and derived build ignores
├── AGENTS.md                  # Repository tooling rules (SwiftFormat & Xcode build conventions)
├── ETTCounter/                # Main application target sources and resources
├── ETTCounterTests/           # Swift Testing unit test target
└── ETTCounterUITests/         # XCUITest UI & launch performance test target
```

---

## `ios/ETTCounter/ETTCounter/` — Application Target

### Entry Point, Configuration & Resources

| File / Folder | Purpose |
| --- | --- |
| `ETTCounterApp.swift` | `@main` SwiftUI `App` entry point; initializes the SwiftData `ModelContainer` (`IngestedFileRecord`, `FreePracticeDayRecord`, `MatchRecord`) and injects `ETTCounterStore` into the environment. |
| `ContentView.swift` | Root view hosting the adaptive `TabView` (`Today` / `History`), triggering foreground/background sync via `scenePhase`, and presenting `SettingsSheet` and `WinRateHelpSheet`. |
| `Info.plist` | Enables `NSAllowsLocalNetworking` under `NSAppTransportSecurity` so the app can reach the Quest's local HTTP server (`http://<ip>:8090`). |
| `Localizable.xcstrings` | String catalog containing English and Japanese localizations for all UI labels, tooltips, diagnostics, and formats. |
| `Assets.xcassets/` | App icon (`AppIcon.appiconset`) and accent color (`AccentColor.colorset`). |

### `Models/` — Domain Enums, SwiftData Models & Statistics

| File | Purpose |
| --- | --- |
| `Models.swift` | Core domain enums (`DominantHand`, `TableSide`, `Wing`, `SpinType`, `ServeType`, `ServeSpinTier`, `StrokeTier`, `GameState`, `PeriodGranularity`, `ServerConnectionState`, `MainTab`, `WinRateDetailTab`, `MatchPov`, `DayActivitySelection`) and `Vec3`. |
| `PersistenceModels.swift` | SwiftData `@Model` entities persisted on-device: `IngestedFileRecord` (per-file byte/timestamp watermarks & resume metadata), `FreePracticeDayRecord` (daily free-practice `SessionStats`), and `MatchRecord` (match metadata plus JSON-encoded local/opponent stats and win rates). |
| `StatsModels.swift` | Statistical structs and aggregation helpers: `SessionStats`, `PointWinStats`, `ShotCategoryWinStats`, `PeriodCountStats`, `CategoryShareStat`, `SessionDistributionSummary`, `FreePracticeSummaryRow`, `ShotTypeWinRate`, `MatchShotWinRateSummary`, `MatchBatchUpdate`, `FreePracticeDayDelta`, `IngestedFileSnapshot`, plus `computeNormalizedPercentages` and `formatRatePctText`. |

### `Parser/` — Log Ingestion & Shot Classification

| File | Purpose |
| --- | --- |
| `EttLogParser.swift` | Stateful line-by-line parser for Eleven Table Tennis `ALL-*.log` files. Tracks `GameLogic` states, `MyCollision` / `postCollisionState` / `MPMatch` vectors, `Snapshot` `RoundScores`, `MatchCreated`/`MatchFinished` JSON, mirror/free-practice rally timeouts, and emits `ParserOutput` batches past the resume watermark. |
| `StrokeClassifier.swift` | Converts raw contact `(pos, vel, rRate)` vectors, `TableSide`, `DominantHand`, and `GameState` into `ClassifiedShot` (wing via `±0.10 m` deadzone, `SpinType`, 6-way `StrokeTier`, and serve `ServeType` / `ServeSpinTier`). |

### `Store/` — Observable State & Projections

| File | Purpose |
| --- | --- |
| `ETTCounterStore.swift` | `@MainActor @Observable` application store. Persists `UserDefaults` settings (`questHostInput` and banner dismissals), coordinates serialized sync tasks, commits parsed batches into SwiftData, and computes `Today` and `History` (`PeriodCountStats`, daily breakdowns, and period win rates) projections. |

### `Sync/` — Quest HTTP Client & Local Network Diagnostics

| File | Purpose |
| --- | --- |
| `HttpLogSyncManager.swift` | `actor` managing serialized incremental syncs (`/getListing?path=logs` and HTTP `Range` requests to `/downloadFile`), parser reuse across chunks, carried player hand/side state, and watermark persistence. |
| `HttpDirectoryParser.swift` | Parses `/getListing` JSON responses and extracts `ALL-*.log` start timestamps into sorted `RemoteLogFile` items. |
| `QuestLanScanner.swift` | Scans the local Wi-Fi IPv4 subnet on port `8090` (`LanSubnetCalculator` + `QuestLanScanner`) to manually discover ETT `FileShareManager` without requiring manual IP entry. |
| `QuestEndpointFormatter.swift` | Validates and normalizes Quest host/IP strings (defaulting to port `8090`) into display strings and `http://` base URLs. |
| `LocalNetworkAccessMonitor.swift` | `URLSessionTaskDelegate` (`ConnectivityWaitDelegate`) and `LocalNetworkDiagnostics` using `NWConnection` probes to distinguish iOS Local Network permission denials from general offline/unreachable errors. |

### `Views/` — Screens & Modal Sheets

| File | Purpose |
| --- | --- |
| `TodayView.swift` | Today tab showing connection banners, `HeroZoneSummaryRow`, today's `ShotProfileContent`, and `DayActivityListCard` with navigation to detail screens. |
| `HistoryView.swift` | History tab with `PeriodGranularity` picker (`Day`/`Week`/`Month`/`Year`), period stepper, `MonthCalendarChart` or `PeriodStackedBarChart`, period summary, `MatchShotWinRatesCard`, and collapsible period/day lists. |
| `MatchDetailView.swift` | Single-match analytics screen featuring `You` / `Opponent` POV switching, hero zone row, shot profile, `MatchShotWinRatesCard`, and toolbar `MatchResultCapsuleButton` opening `MatchScoreSheet`. |
| `FreePracticeDetailView.swift` | Single-day free-practice analytics screen displaying hero zone counts, `ShotProfileContent`, and `FreePracticeBreakdownCard`. |
| `SettingsSheet.swift` | Settings modal (`SettingsSheet`) for manual Wi-Fi Quest re-scanning and clearing SwiftData history, plus `ConnectionHelpSheet`, `AboutAppSheet`, `WinRateHelpSheet`, and `MatchScoreSheet`. |

### `Views/Components/` — Reusable UI Components

| File | Purpose |
| --- | --- |
| `SharedComponents.swift` | Shared primitives and banners: `FlowLayout`, `SectionCard`, `StatTooltipWrapper`, `ConnectionStatusDot`, `ConnectionStatusBanner`, `StepPill`, `ConnectionStepPills`, `QuestDiscoverySetupCard`, `SetupDiagnosticsCard`, `LocalNetworkDeniedCard`, `StackedRatioBar`, `MiniZoneBar`, `StatCountChip`, and `CompactSegmentedControl`. |
| `HeroAndProfileViews.swift` | Shot summary and profile cards: `HeroZoneSummaryRow`, `HeroCounterCard`, `PeriodSummaryCardContent`, `ShotProfileContent`, and `SpeedSpinMetricsRow`. |
| `ChartsViews.swift` | History visualizations and helpers: `ChartHelpers`, `CalendarLegend`, `MonthCalendarChart`, and `PeriodStackedBarChart`. |
| `BreakdownViews.swift` | Tabbed metric breakdown cards (`MatchShotWinRatesCard`, `FreePracticeBreakdownCard`) and internal bar/KPI tile views (`MetricBarGroupView`, `WinRateKpiTile`, `ZoneWinRateKpiTile`, `ShareKpiTile`, `ZoneShareKpiTile`). |
| `ActivityRowViews.swift` | Session and period list rows: `DayActivityListCard`, `FreePracticeCardRow`, `MatchCardRow`, `PeriodSummaryRow`, and `DayInPeriodCardRow`. |

### `Theme/` & `Utils/`

| File | Purpose |
| --- | --- |
| `Theme/EttTheme.swift` | `EttColors` hex palette, `Color(hex:opacity:)` extension, and `EttColorHelpers` mapping win rates, wings, spins, stroke tiers, and serve types to semantic colors. |
| `Utils/TimeBuckets.swift` | `TimeBuckets`, `TimeBucketFormatter` (epoch ms/Date to `yyyy-MM-dd`, ISO `yyyy-Www`, `yyyy-MM`, plus period stepping), and `HistoryPeriodSelector` (active key resolution and prev/next bounds). |
| `Utils/LocalizationHelper.swift` | `L10n` helper for localized string lookup and locale-aware string formatting. |

---

## Tests

| File | Purpose |
| --- | --- |
| `ETTCounterTests/ETTCounterTests.swift` | Swift Testing unit tests covering touched-miss serve/receive point stats, `EttLogParser` response rollback & vertical-spawner filtering, `ChartHelpers` month range generation, and `MatchShotWinRateSummary` calculations. |
| `ETTCounterUITests/ETTCounterUITests.swift` | XCUITest launch verification and `XCTApplicationLaunchMetric` launch performance test. |

---

## `ios/screenshots/`

App Store and preview screenshots stored by device form factor and language (`en/`, `jp/`):

- `iPhone18Pro/` (`en/`, `jp/`): 6 screens (`01_today_dashboard.png` through `06_settings_modal.png`)
- `iPhone14Plus/` (`en/`, `jp/`): 6 screens
- `iPhoneDuo/` (`en/`, `jp/`): 6 screens
- `iPad/` (`en/`, `jp/`): 6 screens
- `ett_header_search_5244x2950.png`: Banner graphic

---

## Build & Lint

```sh
# Format & lint Swift files
cd ios/ETTCounter
make lint
```

Open `ios/ETTCounter/ETTCounter.xcodeproj` in Xcode (scheme `ETTCounter`) to build and run on simulator or device.

---

## Related Docs

- [Root README (English)](../readme-en.md) / [日本語 README](../readme.md)
- [Log Parsing Specification](../docs/specs/log-mapping.md)
- [Quest LAN Discovery Specification](../docs/specs/quest-lan-discovery.md)
- [ADR 0001: Pre-Aggregated Session Statistics](../docs/decisions/0001-pre-aggregated-session-statistics.md)
