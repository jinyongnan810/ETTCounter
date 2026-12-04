import SwiftUI

/// Pure helper functions for formatting chart labels, heat levels, and 7-bar pages.
nonisolated enum ChartHelpers {
    /// Number of period bars displayed per horizontal page.
    private static let barPageSize = 7
    /// Minimum number of 7-bar pages generated so swiping backward feels rich.
    private static let minSevenBarPages = 12

    /// Formats large shot counts compactly (e.g. 1250 -> "1.3K", 10400 -> "10K").
    static func formatCompactShotCount(_ count: Int) -> String {
        if count < 1000 { return "\(count)" }
        if count >= 9950 { return "\((count + 500) / 1000)K" }
        return String(format: "%.1fK", locale: Locale(identifier: "en_US_POSIX"), Double(count) / 1000.0)
    }

    /// Shortens a period key (`yyyy-MM-dd`, `yyyy-Www`, `yyyy-MM`, `yyyy`) for bar axis labels.
    static func shortPeriodLabel(_ key: String) -> String {
        if key.count == 10, key[key.index(key.startIndex, offsetBy: 4)] == "-" {
            let mStart = key.index(key.startIndex, offsetBy: 5)
            let mEnd = key.index(key.startIndex, offsetBy: 7)
            let dStart = key.index(key.startIndex, offsetBy: 8)
            let mStr = String(key[mStart ..< mEnd])
            let dStr = String(key[dStart...])
            let m = Int(mStr).map(String.init) ?? mStr
            let d = Int(dStr).map(String.init) ?? dStr
            return "\(m)/\(d)"
        }
        if let range = key.range(of: "-W") {
            return String(key[key.index(after: range.lowerBound)...])
        }
        if key.count == 7, key[key.index(key.startIndex, offsetBy: 4)] == "-" {
            return String(key.dropFirst(2))
        }
        return key
    }

    /// Maps a day's shot count into heat-map intensity level 0...3 relative to the month's peak.
    static func computeCalendarHeatLevel(shots: Int, maxMonthShots: Int) -> Int {
        if shots <= 0 || maxMonthShots <= 0 { return 0 }
        let ratio = Double(shots) / Double(maxMonthShots)
        if ratio <= 0.33 { return 1 }
        if ratio <= 0.66 { return 2 }
        return 3
    }

    /// Builds an inclusive chronological array of month-start Dates from `minMonthStart` to `maxMonthStart`.
    static func buildCalendarMonths(minMonthStart: Date, maxMonthStart: Date, calendar: Calendar) -> [Date] {
        guard maxMonthStart >= minMonthStart else { return [maxMonthStart] }
        var months: [Date] = []
        var cursor = minMonthStart
        while cursor <= maxMonthStart {
            months.append(cursor)
            guard let next = calendar.date(byAdding: .month, value: 1, to: cursor), next > cursor else { break }
            cursor = next
        }
        return months
    }

    /// Groups sparse period items into contiguous 7-bar pages ordered oldest-to-newest.
    static func buildSevenBarPages(
        granularity: PeriodGranularity,
        items: [PeriodCountStats],
        selectedKey: String?,
        referenceDate: Date = Date()
    ) -> [[PeriodCountStats]] {
        // Step 1: Determine the latest and earliest period keys to cover.
        let byKey = Dictionary(uniqueKeysWithValues: items.map { ($0.periodKey, $0) })
        let currentKey = TimeBucketFormatter.currentPeriodKey(granularity: granularity, today: referenceDate)
        let latestKey = ([currentKey, items.map(\.periodKey).max(), selectedKey].compactMap(\.self)).max() ?? currentKey
        let earliestCandidate = ([items.map(\.periodKey).min(), selectedKey].compactMap(\.self)).min() ?? latestKey

        var pagesNewestFirst: [[PeriodCountStats]] = []
        var pageEndKey = latestKey
        var pageCount = 0

        // Step 2: Walk backward in 7-period chunks, filling missing buckets with zero stats.
        while pageCount < minSevenBarPages || pageEndKey >= earliestCandidate {
            let pageKeys = (0 ..< barPageSize).compactMap { offset in
                TimeBucketFormatter.stepPeriodKey(
                    granularity: granularity,
                    currentKey: pageEndKey,
                    delta: -(barPageSize - 1 - offset)
                )
            }
            if pageKeys.isEmpty { break }
            pagesNewestFirst.append(pageKeys.map { byKey[$0] ?? .zero(periodKey: $0) })
            pageCount += 1
            guard let prevEnd = TimeBucketFormatter.stepPeriodKey(granularity: granularity, currentKey: pageKeys[0], delta: -1),
                  prevEnd < pageEndKey
            else { break }
            pageEndKey = prevEnd
            if pageCount >= 200 { break }
        }
        // Step 3: Reverse pages so page 0 is oldest and the last page is newest.
        return pagesNewestFirst.reversed()
    }
}

/// Legend explaining calendar heat intensity tiles and the selected-day outline.
struct CalendarLegend: View {
    /// Horizontal legend row with less-to-more green squares and a white selection swatch.
    var body: some View {
        HStack(spacing: 8) {
            HStack(spacing: 3) {
                Text(L10n.string("calendar_legend_less"))
                    .font(.caption2)
                    .foregroundStyle(EttColors.textSecondary)
                    .lineLimit(1)
                    .fixedSize()
                legendSquare(fill: EttColors.surfaceVariant, stroke: nil)
                legendSquare(fill: EttColors.forehand.opacity(0.20), stroke: EttColors.forehand.opacity(0.35))
                legendSquare(fill: EttColors.forehand.opacity(0.42), stroke: EttColors.forehand.opacity(0.55))
                legendSquare(fill: EttColors.forehand.opacity(0.68), stroke: EttColors.forehand.opacity(0.85))
                Text(L10n.string("calendar_legend_more"))
                    .font(.caption2)
                    .foregroundStyle(EttColors.textSecondary)
                    .lineLimit(1)
                    .fixedSize()
            }
            HStack(spacing: 4) {
                RoundedRectangle(cornerRadius: 2.5, style: .continuous)
                    .strokeBorder(Color.white, lineWidth: 1.5)
                    .frame(width: 9, height: 9)
                Text(L10n.string("calendar_legend_selected"))
                    .font(.caption2)
                    .foregroundStyle(EttColors.textSecondary)
                    .lineLimit(1)
                    .fixedSize()
            }
        }
    }

    /// Renders a single 9x9pt rounded swatch square for the calendar legend.
    private func legendSquare(fill: Color, stroke: Color?) -> some View {
        RoundedRectangle(cornerRadius: 2.5, style: .continuous)
            .fill(fill)
            .overlay(
                RoundedRectangle(cornerRadius: 2.5, style: .continuous)
                    .strokeBorder(stroke ?? .clear, lineWidth: 0.5)
            )
            .frame(width: 9, height: 9)
    }
}

/// Swipeable monthly calendar heat map for selecting active days in HistoryView.
struct MonthCalendarChart: View {
    /// Daily PeriodCountStats items used to color calendar day tiles.
    let items: [PeriodCountStats]
    /// Currently selected `yyyy-MM-dd` date key.
    let selectedKey: String?
    /// Callback invoked when the user taps an active day or today.
    let onSelectPeriod: (String) -> Void

    /// Index of the visible month page in the paged TabView.
    @State private var currentPageIndex: Int = 0

    /// Sunday-first Gregorian calendar in the user's current timezone.
    private static var gregorianCalendar: Calendar {
        var cal = Calendar(identifier: .gregorian)
        cal.firstWeekday = 1 // Sunday
        cal.timeZone = .current
        return cal
    }

    /// Normalizes a Date to the first day of its calendar month.
    private static func monthStart(for date: Date) -> Date {
        let cal = gregorianCalendar
        let comps = cal.dateComponents([.year, .month], from: date)
        return cal.date(from: comps) ?? date
    }

    /// Lookup table mapping `yyyy-MM-dd` keys to daily PeriodCountStats.
    private var statsByDateKey: [String: PeriodCountStats] {
        Dictionary(uniqueKeysWithValues: items.map { ($0.periodKey, $0) })
    }

    /// Today's `yyyy-MM-dd` bucket key.
    private var todayKey: String {
        TimeBucketFormatter.fromDate(Date()).localDate
    }

    /// Earliest navigable month (January 2020).
    private var minAllowedMonthStart: Date {
        var comps = DateComponents()
        comps.year = 2020
        comps.month = 1
        comps.day = 1
        return Self.gregorianCalendar.date(from: comps) ?? Date()
    }

    /// Latest navigable month (current month or latest recorded data month).
    private var maxAllowedMonthStart: Date {
        let currentMonth = Self.monthStart(for: Date())
        if let maxKey = items.map(\.periodKey).max(),
           let latestDate = TimeBucketFormatter.parseLocalDate(maxKey)
        {
            let latestMonth = Self.monthStart(for: latestDate)
            return max(currentMonth, latestMonth)
        }
        return currentMonth
    }

    /// Full ordered array of month-start Dates shown in the pager.
    private var months: [Date] {
        ChartHelpers.buildCalendarMonths(
            minMonthStart: minAllowedMonthStart,
            maxMonthStart: maxAllowedMonthStart,
            calendar: Self.gregorianCalendar
        )
    }

    /// Page index corresponding to `selectedKey` (or the latest month if none).
    private var targetPageIndex: Int {
        let allMonths = months
        guard !allMonths.isEmpty else { return 0 }
        let targetMonth: Date = if let selectedKey, let selectedDate = TimeBucketFormatter.parseLocalDate(selectedKey) {
            Self.monthStart(for: selectedDate)
        } else {
            maxAllowedMonthStart
        }
        return allMonths.firstIndex(of: targetMonth) ?? max(allMonths.count - 1, 0)
    }

    /// Month-start Date currently visible in the pager.
    private var displayedMonthStart: Date {
        let allMonths = months
        guard !allMonths.isEmpty else { return maxAllowedMonthStart }
        let safeIndex = min(max(currentPageIndex, 0), allMonths.count - 1)
        return allMonths[safeIndex]
    }

    /// Localized month and year title for the header bar.
    private var monthHeaderTitle: String {
        let fmt = DateFormatter()
        fmt.locale = Locale.current
        fmt.calendar = Self.gregorianCalendar
        fmt.dateFormat = L10n.string("calendar_month_format")
        return fmt.string(from: displayedMonthStart)
    }

    /// Localized short weekday header labels (Sun...Sat).
    private var weekdays: [String] {
        L10n.string("calendar_weekdays_csv").split(separator: ",").map(String.init)
    }

    /// Computes grid padding, day count, and row count for a given month.
    private func monthGridInfo(for monthStart: Date) -> (leadingEmpty: Int, daysInMonth: Int, weekCount: Int, year: Int, month: Int) {
        let cal = Self.gregorianCalendar
        let comps = cal.dateComponents([.year, .month], from: monthStart)
        let year = comps.year ?? 2026
        let month = comps.month ?? 1
        let weekday = cal.component(.weekday, from: monthStart) // 1 = Sun ... 7 = Sat
        let leadingEmpty = weekday - 1
        let daysInMonth = cal.range(of: .day, in: .month, for: monthStart)?.count ?? 30
        let weekCount = (leadingEmpty + daysInMonth + 6) / 7
        return (leadingEmpty, daysInMonth, weekCount, year, month)
    }

    /// Finds the maximum shot count within a month to scale relative heat levels.
    private func maxMonthShots(for info: (leadingEmpty: Int, daysInMonth: Int, weekCount: Int, year: Int, month: Int)) -> Int {
        var maxShots = 0
        for day in 1 ... info.daysInMonth {
            let key = String(format: "%04d-%02d-%02d", info.year, info.month, day)
            maxShots = max(maxShots, statsByDateKey[key]?.totalShots ?? 0)
        }
        return maxShots
    }

    /// Month navigation header, weekday strip, and swipeable paged calendar grid.
    var body: some View {
        let allMonths = months
        let canGoPrev = currentPageIndex > 0
        let canGoNext = currentPageIndex < max(allMonths.count - 1, 0)

        VStack(spacing: 8) {
            // Step 1: Render month title with previous/next month buttons.
            HStack {
                Button {
                    withAnimation {
                        currentPageIndex = max(currentPageIndex - 1, 0)
                    }
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(canGoPrev ? EttColors.textPrimary : EttColors.textSecondary.opacity(0.4))
                        .frame(width: 28, height: 28)
                        .background(Circle().fill(EttColors.surfaceVariant))
                }
                .disabled(!canGoPrev)
                .accessibilityLabel(L10n.string("cd_previous_month"))

                Spacer()

                Text(monthHeaderTitle)
                    .font(.subheadline.weight(.bold))
                    .foregroundStyle(EttColors.textPrimary)

                Spacer()

                Button {
                    withAnimation {
                        currentPageIndex = min(currentPageIndex + 1, max(allMonths.count - 1, 0))
                    }
                } label: {
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.bold))
                        .foregroundStyle(canGoNext ? EttColors.textPrimary : EttColors.textSecondary.opacity(0.4))
                        .frame(width: 28, height: 28)
                        .background(Circle().fill(EttColors.surfaceVariant))
                }
                .disabled(!canGoNext)
                .accessibilityLabel(L10n.string("cd_next_month"))
            }

            // Step 2: Render weekday column headers.
            HStack(spacing: 4) {
                ForEach(Array(weekdays.enumerated()), id: \.offset) { _, dayName in
                    Text(dayName)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(EttColors.textSecondary)
                        .frame(maxWidth: .infinity)
                }
            }

            // Step 3: Render swipeable paged month grids with heat-colored day tiles.
            TabView(selection: $currentPageIndex) {
                ForEach(Array(allMonths.enumerated()), id: \.offset) { pageIdx, monthStart in
                    let info = monthGridInfo(for: monthStart)
                    let maxShots = maxMonthShots(for: info)
                    VStack(spacing: 4) {
                        ForEach(0 ..< info.weekCount, id: \.self) { week in
                            HStack(spacing: 4) {
                                ForEach(0 ..< 7, id: \.self) { dow in
                                    let cellIndex = week * 7 + dow
                                    let dayNum = cellIndex - info.leadingEmpty + 1
                                    if dayNum < 1 || dayNum > info.daysInMonth {
                                        Color.clear
                                            .frame(maxWidth: .infinity)
                                            .frame(height: 28)
                                    } else {
                                        let dateKey = String(format: "%04d-%02d-%02d", info.year, info.month, dayNum)
                                        let dayStats = statsByDateKey[dateKey]
                                        let isSelected = selectedKey == dateKey
                                        let isToday = todayKey == dateKey
                                        let heatLevel = ChartHelpers.computeCalendarHeatLevel(
                                            shots: dayStats?.totalShots ?? 0,
                                            maxMonthShots: maxShots
                                        )
                                        CalendarDayTile(
                                            dayNumber: dayNum,
                                            heatLevel: heatLevel,
                                            isSelected: isSelected,
                                            isToday: isToday,
                                            isEnabled: dayStats != nil || isToday
                                        ) {
                                            onSelectPeriod(dateKey)
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(minLength: 0)
                    }
                    .tag(pageIdx)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: 188)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 10)
        .background(
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(EttColors.surfaceVariant.opacity(0.55))
        )
        // Step 4: Keep visible page synchronized with `selectedKey`.
        .onAppear {
            currentPageIndex = targetPageIndex
        }
        .onChange(of: selectedKey) { _, _ in
            withAnimation {
                currentPageIndex = targetPageIndex
            }
        }
    }
}

/// Single day cell inside MonthCalendarChart styled by heat level and selection state.
private struct CalendarDayTile: View {
    /// Day of month (1...31).
    let dayNumber: Int
    /// Relative shot volume heat level (0...3).
    let heatLevel: Int
    /// Whether this date is currently selected in HistoryView.
    let isSelected: Bool
    /// Whether this tile represents today's date.
    let isToday: Bool
    /// Enables tapping when the day has recorded shots or is today.
    let isEnabled: Bool
    /// Callback invoked when the tile is tapped.
    let onTap: () -> Void

    /// Background fill tint determined by `heatLevel`.
    private var bgColor: Color {
        switch heatLevel {
        case 1: EttColors.forehand.opacity(0.20)
        case 2: EttColors.forehand.opacity(0.42)
        case 3...: EttColors.forehand.opacity(0.68)
        default: .clear
        }
    }

    /// Stroke color highlighting selection, heat intensity, or today's border.
    private var borderColor: Color? {
        if isSelected { return .white }
        switch heatLevel {
        case 1: return EttColors.forehand.opacity(0.35)
        case 2: return EttColors.forehand.opacity(0.55)
        case 3...: return EttColors.forehand.opacity(0.85)
        default: return isToday ? EttColors.border : nil
        }
    }

    /// Foreground text contrast color for the day number.
    private var textColor: Color {
        if isSelected || heatLevel > 0 || isToday {
            return EttColors.textPrimary
        }
        return EttColors.textSecondary.opacity(0.5)
    }

    /// Rounded clickable day number tile.
    var body: some View {
        Button(action: onTap) {
            Text("\(dayNumber)")
                .font(.caption.weight(isSelected ? .heavy : (heatLevel > 0 ? .bold : .medium)))
                .foregroundStyle(textColor)
                .frame(maxWidth: .infinity)
                .frame(height: 28)
                .background(
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .fill(bgColor)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                        .strokeBorder(borderColor ?? .clear, lineWidth: isSelected ? 1.5 : 1)
                )
        }
        .buttonStyle(.plain)
        .disabled(!isEnabled)
    }
}

/// Swipeable 7-column stacked bar chart comparing FH/Mid/BH and Serve counts across periods.
struct PeriodStackedBarChart: View {
    /// Active period granularity (week, month, or year).
    let granularity: PeriodGranularity
    /// Chronological period stats items.
    let items: [PeriodCountStats]
    /// Currently selected period bucket key.
    let selectedKey: String?
    /// Callback invoked when the user taps a bar column.
    let onSelectPeriod: (String) -> Void

    /// Index of the visible 7-bar page in the TabView pager.
    @State private var activePageIndex: Int = 0

    /// Contiguous 7-bar pages ordered oldest-to-newest.
    private var pages: [[PeriodCountStats]] {
        ChartHelpers.buildSevenBarPages(
            granularity: granularity,
            items: items,
            selectedKey: selectedKey
        )
    }

    /// Global maximum shot count across all items to normalize bar heights consistently.
    private var maxTotal: Int {
        max(items.map(\.totalShots).max() ?? 0, 1)
    }

    /// Page index containing `selectedKey`, defaulting to the newest page.
    private var targetPageIndex: Int {
        let currentPages = pages
        guard !currentPages.isEmpty else { return 0 }
        if let selectedKey,
           let found = currentPages.firstIndex(where: { page in page.contains { $0.periodKey == selectedKey } })
        {
            return found
        }
        return max(currentPages.count - 1, 0)
    }

    /// Paged stacked bar chart paired with color legend chips.
    var body: some View {
        let currentPages = pages
        VStack(alignment: .leading, spacing: 6) {
            // Step 1: Render swipeable 7-column stacked bar pages.
            TabView(selection: $activePageIndex) {
                ForEach(Array(currentPages.enumerated()), id: \.offset) { pageIdx, displayItems in
                    HStack(alignment: .bottom, spacing: 6) {
                        ForEach(displayItems) { item in
                            let isSelected = item.periodKey == selectedKey
                            let hasShots = item.totalShots > 0
                            Button {
                                onSelectPeriod(item.periodKey)
                            } label: {
                                VStack(spacing: 4) {
                                    Text(ChartHelpers.formatCompactShotCount(item.totalShots))
                                        .font(.caption2)
                                        .foregroundStyle(
                                            isSelected ? EttColors.textPrimary : (hasShots ? EttColors.textSecondary : EttColors.textSecondary.opacity(0.55))
                                        )
                                        .lineLimit(1)

                                    GeometryReader { geo in
                                        VStack(spacing: 0) {
                                            Spacer(minLength: 0)
                                            if !hasShots {
                                                RoundedRectangle(cornerRadius: 2, style: .continuous)
                                                    .fill(EttColors.border)
                                                    .frame(width: geo.size.width * 0.7, height: 3)
                                            } else {
                                                let ratio = CGFloat(item.totalShots) / CGFloat(maxTotal)
                                                let totalBarH = max(geo.size.height * ratio, 4)
                                                let denom = CGFloat(item.totalShots)
                                                let serveH = totalBarH * (CGFloat(item.serveCount) / denom)
                                                let fhH = totalBarH * (CGFloat(item.forehandCount) / denom)
                                                let bhH = totalBarH * (CGFloat(item.backhandCount) / denom)
                                                let midH = max(totalBarH - serveH - fhH - bhH, 0)

                                                VStack(spacing: 0) {
                                                    if serveH > 0 {
                                                        Rectangle().fill(EttColors.flat).frame(height: serveH)
                                                    }
                                                    if bhH > 0 {
                                                        Rectangle().fill(EttColors.backhand).frame(height: bhH)
                                                    }
                                                    if midH > 0 {
                                                        Rectangle().fill(EttColors.middle).frame(height: midH)
                                                    }
                                                    if fhH > 0 {
                                                        Rectangle().fill(EttColors.forehand).frame(height: fhH)
                                                    }
                                                }
                                                .frame(width: geo.size.width * 0.7, height: totalBarH)
                                                .clipShape(RoundedRectangle(cornerRadius: 3, style: .continuous))
                                            }
                                        }
                                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                                    }

                                    Text(ChartHelpers.shortPeriodLabel(item.periodKey))
                                        .font(.system(size: 11))
                                        .foregroundStyle(
                                            isSelected ? EttColors.middle : (hasShots ? EttColors.textSecondary : EttColors.textSecondary.opacity(0.65))
                                        )
                                        .lineLimit(1)
                                }
                                .padding(.horizontal, 2)
                                .padding(.vertical, 4)
                                .frame(maxWidth: .infinity, maxHeight: .infinity)
                                .background(
                                    RoundedRectangle(cornerRadius: 6, style: .continuous)
                                        .fill(isSelected ? EttColors.middle.opacity(0.14) : .clear)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .tag(pageIdx)
                }
            }
            .tabViewStyle(.page(indexDisplayMode: .never))
            .frame(height: 172)
            .background(
                RoundedRectangle(cornerRadius: 12, style: .continuous)
                    .fill(EttColors.surfaceVariant.opacity(0.65))
            )

            // Step 2: Render stacked bar color legend below the chart.
            FlowLayout(horizontalSpacing: 12, verticalSpacing: 4) {
                legendChip(label: Wing.forehand.shortLabel, color: EttColors.forehand)
                legendChip(label: Wing.middle.shortLabel, color: EttColors.middle)
                legendChip(label: Wing.backhand.shortLabel, color: EttColors.backhand)
                legendChip(label: L10n.string("period_badge_serves"), color: EttColors.flat)
            }
        }
        // Step 3: Auto-scroll to the page containing `selectedKey` on changes.
        .onAppear {
            activePageIndex = targetPageIndex
        }
        .onChange(of: selectedKey) { _, _ in
            withAnimation {
                activePageIndex = targetPageIndex
            }
        }
        .onChange(of: granularity) { _, _ in
            activePageIndex = targetPageIndex
        }
    }

    /// Renders a colored dot and label chip for the bar chart legend.
    private func legendChip(label: String, color: Color) -> some View {
        HStack(spacing: 5) {
            Circle()
                .fill(color)
                .frame(width: 8, height: 8)
            Text(label)
                .font(.caption2)
                .foregroundStyle(EttColors.textSecondary)
        }
    }
}
