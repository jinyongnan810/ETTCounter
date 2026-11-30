import Foundation

nonisolated struct TimeBuckets: Sendable, Equatable, Hashable {
    let localDate: String
    let localWeek: String
    let localMonth: String
}

nonisolated enum TimeBucketFormatter {
    private static func isoCalendar(timeZone: TimeZone = .current) -> Calendar {
        var cal = Calendar(identifier: .iso8601)
        cal.timeZone = timeZone
        cal.locale = Locale(identifier: "en_US_POSIX")
        return cal
    }

    private static func posixFormatter(_ format: String, timeZone: TimeZone = .current) -> DateFormatter {
        let fmt = DateFormatter()
        fmt.calendar = isoCalendar(timeZone: timeZone)
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = timeZone
        fmt.dateFormat = format
        return fmt
    }

    static func fromEpochMillis(_ timestampMs: Int64, timeZone: TimeZone = .current) -> TimeBuckets {
        let date = Date(timeIntervalSince1970: Double(timestampMs) / 1000.0)
        return fromDate(date, timeZone: timeZone)
    }

    static func fromDate(_ date: Date, timeZone: TimeZone = .current) -> TimeBuckets {
        let cal = isoCalendar(timeZone: timeZone)
        let comps = cal.dateComponents([.year, .month, .day, .yearForWeekOfYear, .weekOfYear], from: date)
        let year = comps.year ?? 1970
        let month = comps.month ?? 1
        let day = comps.day ?? 1
        let weekYear = comps.yearForWeekOfYear ?? year
        let weekNum = comps.weekOfYear ?? 1
        return TimeBuckets(
            localDate: String(format: "%04d-%02d-%02d", year, month, day),
            localWeek: String(format: "%04d-W%02d", weekYear, weekNum),
            localMonth: String(format: "%04d-%02d", year, month)
        )
    }

    static func parseLocalDate(_ key: String, timeZone: TimeZone = .current) -> Date? {
        let parts = key.split(separator: "-")
        guard parts.count == 3,
              let year = Int(parts[0]),
              let month = Int(parts[1]),
              let day = Int(parts[2])
        else { return nil }
        var comps = DateComponents()
        comps.year = year
        comps.month = month
        comps.day = day
        let cal = isoCalendar(timeZone: timeZone)
        guard let date = cal.date(from: comps) else { return nil }
        let check = cal.dateComponents([.year, .month, .day], from: date)
        guard check.year == year, check.month == month, check.day == day else { return nil }
        return date
    }

    static func parseIsoWeekMonday(_ weekKey: String, timeZone: TimeZone = .current) -> Date? {
        let parts = weekKey.components(separatedBy: "-W")
        guard parts.count == 2,
              let weekYear = Int(parts[0]),
              let weekNum = Int(parts[1]),
              weekYear >= 1,
              (1 ... 53).contains(weekNum)
        else { return nil }
        var comps = DateComponents()
        comps.yearForWeekOfYear = weekYear
        comps.weekOfYear = weekNum
        comps.weekday = 2 // Monday in Gregorian/ISO8601
        let cal = isoCalendar(timeZone: timeZone)
        guard let monday = cal.date(from: comps) else { return nil }
        let verify = cal.dateComponents([.yearForWeekOfYear, .weekOfYear], from: monday)
        guard verify.yearForWeekOfYear == weekYear, verify.weekOfYear == weekNum else { return nil }
        return monday
    }

    static func formatIsoWeekDateRange(_ weekKey: String, timeZone: TimeZone = .current) -> String? {
        guard let start = parseIsoWeekMonday(weekKey, timeZone: timeZone) else { return nil }
        let cal = isoCalendar(timeZone: timeZone)
        guard let end = cal.date(byAdding: .day, value: 6, to: start) else { return nil }
        let startYear = cal.component(.year, from: start)
        let endYear = cal.component(.year, from: end)
        if startYear == endYear {
            let fmt = posixFormatter("MM/dd", timeZone: timeZone)
            return "\(fmt.string(from: start)) – \(fmt.string(from: end))"
        } else {
            let fmt = posixFormatter("yyyy/MM/dd", timeZone: timeZone)
            return "\(fmt.string(from: start)) – \(fmt.string(from: end))"
        }
    }

    static func stepPeriodKey(
        granularity: PeriodGranularity,
        currentKey: String,
        delta: Int,
        timeZone: TimeZone = .current
    ) -> String? {
        let cal = isoCalendar(timeZone: timeZone)
        switch granularity {
        case .day:
            guard let date = parseLocalDate(currentKey, timeZone: timeZone),
                  let stepped = cal.date(byAdding: .day, value: delta, to: date)
            else { return nil }
            return fromDate(stepped, timeZone: timeZone).localDate
        case .week:
            guard let monday = parseIsoWeekMonday(currentKey, timeZone: timeZone),
                  let stepped = cal.date(byAdding: .weekOfYear, value: delta, to: monday)
            else { return nil }
            return fromDate(stepped, timeZone: timeZone).localWeek
        case .month:
            let parts = currentKey.split(separator: "-")
            guard parts.count == 2,
                  let year = Int(parts[0]),
                  let month = Int(parts[1]),
                  (1 ... 12).contains(month)
            else { return nil }
            var comps = DateComponents()
            comps.year = year
            comps.month = month
            comps.day = 1
            guard let date = cal.date(from: comps),
                  let stepped = cal.date(byAdding: .month, value: delta, to: date)
            else { return nil }
            return fromDate(stepped, timeZone: timeZone).localMonth
        case .year:
            guard let year = Int(currentKey) else { return nil }
            let nextYear = year + delta
            guard (1 ... 9999).contains(nextYear) else { return nil }
            return String(format: "%04d", nextYear)
        }
    }

    static func currentPeriodKey(
        granularity: PeriodGranularity,
        today: Date = Date(),
        timeZone: TimeZone = .current
    ) -> String {
        let buckets = fromDate(today, timeZone: timeZone)
        switch granularity {
        case .day: return buckets.localDate
        case .week: return buckets.localWeek
        case .month: return buckets.localMonth
        case .year:
            let year = isoCalendar(timeZone: timeZone).component(.year, from: today)
            return String(format: "%04d", year)
        }
    }
}

nonisolated enum HistoryPeriodSelector {
    static func resolveActivePeriodKey(
        granularity: PeriodGranularity,
        list: [PeriodCountStats],
        requestedKey: String?,
        todayKey: String
    ) -> String? {
        if granularity == .day {
            if let requestedKey, requestedKey == todayKey || list.contains(where: { $0.periodKey == requestedKey }) {
                return requestedKey
            }
            return todayKey
        }
        return requestedKey ?? list.first?.periodKey ?? currentPeriodKey(for: granularity, todayKey: todayKey)
    }

    static func computeStepBounds(
        granularity: PeriodGranularity,
        list: [PeriodCountStats],
        activeKey: String?,
        todayKey: String
    ) -> (canPrevious: Bool, canNext: Bool) {
        guard let activeKey else { return (false, false) }
        if granularity == .day {
            let canPrev = stepPreviousPeriodKey(granularity: granularity, list: list, activeKey: activeKey) != nil
            let canNext = stepNextPeriodKey(granularity: granularity, list: list, activeKey: activeKey, todayKey: todayKey) != nil
            return (canPrev, canNext)
        }
        let minBase = switch granularity {
        case .week: "2020-W01"
        case .month: "2020-01"
        case .year: "2020"
        case .day: ""
        }
        let earliestData = list.last?.periodKey
        let minKey = if let earliestData, earliestData < minBase { earliestData } else { minBase }
        let currentKey = currentPeriodKey(for: granularity, todayKey: todayKey)
        let latestData = list.first?.periodKey
        let maxKey = if let latestData, latestData > currentKey { latestData } else { currentKey }
        return (activeKey > minKey, activeKey < maxKey)
    }

    static func stepPreviousPeriodKey(
        granularity: PeriodGranularity,
        list: [PeriodCountStats],
        activeKey: String?
    ) -> String? {
        guard let activeKey else { return nil }
        if granularity == .day {
            return list.map(\.periodKey).filter { $0 < activeKey }.max()
        }
        return TimeBucketFormatter.stepPeriodKey(granularity: granularity, currentKey: activeKey, delta: -1)
    }

    static func stepNextPeriodKey(
        granularity: PeriodGranularity,
        list: [PeriodCountStats],
        activeKey: String?,
        todayKey: String
    ) -> String? {
        guard let activeKey else { return nil }
        if granularity == .day {
            let nextActive = list.map(\.periodKey).filter { $0 > activeKey }.min()
            if let nextActive, activeKey >= todayKey || nextActive <= todayKey {
                return nextActive
            }
            if activeKey < todayKey {
                return todayKey
            }
            return nil
        }
        return TimeBucketFormatter.stepPeriodKey(granularity: granularity, currentKey: activeKey, delta: 1)
    }

    private static func currentPeriodKey(for granularity: PeriodGranularity, todayKey: String) -> String {
        let date = TimeBucketFormatter.parseLocalDate(todayKey) ?? Date()
        return TimeBucketFormatter.currentPeriodKey(granularity: granularity, today: date)
    }
}
