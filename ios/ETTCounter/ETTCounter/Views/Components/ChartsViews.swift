import SwiftUI

nonisolated enum ChartHelpers {
    private static let barPageSize = 7
    private static let minSevenBarPages = 12

    static func formatCompactShotCount(_ count: Int) -> String {
        if count < 1000 { return "\(count)" }
        if count >= 9950 { return "\((count + 500) / 1000)K" }
        return String(format: "%.1fK", locale: Locale(identifier: "en_US_POSIX"), Double(count) / 1000.0)
    }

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

    static func computeCalendarHeatLevel(shots: Int, maxMonthShots: Int) -> Int {
        if shots <= 0 || maxMonthShots <= 0 { return 0 }
        let ratio = Double(shots) / Double(maxMonthShots)
        if ratio <= 0.33 { return 1 }
        if ratio <= 0.66 { return 2 }
        return 3
    }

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

    static func buildSevenBarPages(
        granularity: PeriodGranularity,
        items: [PeriodCountStats],
        selectedKey: String?,
        referenceDate: Date = Date()
    ) -> [[PeriodCountStats]] {
        let byKey = Dictionary(uniqueKeysWithValues: items.map { ($0.periodKey, $0) })
        let currentKey = TimeBucketFormatter.currentPeriodKey(granularity: granularity, today: referenceDate)
        let latestKey = ([currentKey, items.map(\.periodKey).max(), selectedKey].compactMap(\.self)).max() ?? currentKey
        let earliestCandidate = ([items.map(\.periodKey).min(), selectedKey].compactMap(\.self)).min() ?? latestKey

        var pagesNewestFirst: [[PeriodCountStats]] = []
        var pageEndKey = latestKey
        var pageCount = 0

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
        return pagesNewestFirst.reversed()
    }
}

struct CalendarLegend: View {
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

struct MonthCalendarChart: View {
    let items: [PeriodCountStats]
    let selectedKey: String?
    let onSelectPeriod: (String) -> Void

    @State private var currentPageIndex: Int = 0

    private static var gregorianCalendar: Calendar {
        var cal = Calendar(identifier: .gregorian)
        cal.firstWeekday = 1 // Sunday
        cal.timeZone = .current
        return cal
    }

    private static func monthStart(for date: Date) -> Date {
        let cal = gregorianCalendar
        let comps = cal.dateComponents([.year, .month], from: date)
        return cal.date(from: comps) ?? date
    }

    private var statsByDateKey: [String: PeriodCountStats] {
        Dictionary(uniqueKeysWithValues: items.map { ($0.periodKey, $0) })
    }

    private var todayKey: String {
        TimeBucketFormatter.fromDate(Date()).localDate
    }

    private var minAllowedMonthStart: Date {
        var comps = DateComponents()
        comps.year = 2020
        comps.month = 1
        comps.day = 1
        return Self.gregorianCalendar.date(from: comps) ?? Date()
    }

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

    private var months: [Date] {
        ChartHelpers.buildCalendarMonths(
            minMonthStart: minAllowedMonthStart,
            maxMonthStart: maxAllowedMonthStart,
            calendar: Self.gregorianCalendar
        )
    }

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

    private var displayedMonthStart: Date {
        let allMonths = months
        guard !allMonths.isEmpty else { return maxAllowedMonthStart }
        let safeIndex = min(max(currentPageIndex, 0), allMonths.count - 1)
        return allMonths[safeIndex]
    }

    private var monthHeaderTitle: String {
        let fmt = DateFormatter()
        fmt.locale = Locale.current
        fmt.calendar = Self.gregorianCalendar
        fmt.dateFormat = L10n.string("calendar_month_format")
        return fmt.string(from: displayedMonthStart)
    }

    private var weekdays: [String] {
        L10n.string("calendar_weekdays_csv").split(separator: ",").map(String.init)
    }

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

    private func maxMonthShots(for info: (leadingEmpty: Int, daysInMonth: Int, weekCount: Int, year: Int, month: Int)) -> Int {
        var maxShots = 0
        for day in 1 ... info.daysInMonth {
            let key = String(format: "%04d-%02d-%02d", info.year, info.month, day)
            maxShots = max(maxShots, statsByDateKey[key]?.totalShots ?? 0)
        }
        return maxShots
    }

    var body: some View {
        let allMonths = months
        let canGoPrev = currentPageIndex > 0
        let canGoNext = currentPageIndex < max(allMonths.count - 1, 0)

        VStack(spacing: 8) {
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

            HStack(spacing: 4) {
                ForEach(Array(weekdays.enumerated()), id: \.offset) { _, dayName in
                    Text(dayName)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(EttColors.textSecondary)
                        .frame(maxWidth: .infinity)
                }
            }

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

private struct CalendarDayTile: View {
    let dayNumber: Int
    let heatLevel: Int
    let isSelected: Bool
    let isToday: Bool
    let isEnabled: Bool
    let onTap: () -> Void

    private var bgColor: Color {
        switch heatLevel {
        case 1: EttColors.forehand.opacity(0.20)
        case 2: EttColors.forehand.opacity(0.42)
        case 3...: EttColors.forehand.opacity(0.68)
        default: .clear
        }
    }

    private var borderColor: Color? {
        if isSelected { return .white }
        switch heatLevel {
        case 1: return EttColors.forehand.opacity(0.35)
        case 2: return EttColors.forehand.opacity(0.55)
        case 3...: return EttColors.forehand.opacity(0.85)
        default: return isToday ? EttColors.border : nil
        }
    }

    private var textColor: Color {
        if isSelected || heatLevel > 0 || isToday {
            return EttColors.textPrimary
        }
        return EttColors.textSecondary.opacity(0.5)
    }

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

struct PeriodStackedBarChart: View {
    let granularity: PeriodGranularity
    let items: [PeriodCountStats]
    let selectedKey: String?
    let onSelectPeriod: (String) -> Void

    @State private var activePageIndex: Int = 0

    private var pages: [[PeriodCountStats]] {
        ChartHelpers.buildSevenBarPages(
            granularity: granularity,
            items: items,
            selectedKey: selectedKey
        )
    }

    private var maxTotal: Int {
        max(items.map(\.totalShots).max() ?? 0, 1)
    }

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

    var body: some View {
        let currentPages = pages
        VStack(alignment: .leading, spacing: 6) {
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

            FlowLayout(horizontalSpacing: 12, verticalSpacing: 4) {
                legendChip(label: Wing.forehand.shortLabel, color: EttColors.forehand)
                legendChip(label: Wing.middle.shortLabel, color: EttColors.middle)
                legendChip(label: Wing.backhand.shortLabel, color: EttColors.backhand)
                legendChip(label: L10n.string("period_badge_serves"), color: EttColors.flat)
            }
        }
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
