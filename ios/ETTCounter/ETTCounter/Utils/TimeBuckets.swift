import Foundation

/// Day, ISO week, and month bucket keys derived from a timestamp.
nonisolated struct TimeBuckets: Sendable, Equatable, Hashable {
    /// Calendar day key formatted as `yyyy-MM-dd`.
    let localDate: String
    /// ISO 8601 week key formatted as `yyyy-Www`.
    let localWeek: String
    /// Calendar month key formatted as `yyyy-MM`.
    let localMonth: String
}

/// Converts timestamps and dates into period bucket keys and steps between periods.
nonisolated enum TimeBucketFormatter {
    /// Builds an ISO 8601 calendar configured with POSIX locale and the target timezone.
    private static func isoCalendar(timeZone: TimeZone = .current) -> Calendar {
        var cal = Calendar(identifier: .iso8601)
        cal.timeZone = timeZone
        cal.locale = Locale(identifier: "en_US_POSIX")
        return cal
    }

    /// Builds a fixed-locale DateFormatter using ISO 8601 calendar rules.
    private static func posixFormatter(_ format: String, timeZone: TimeZone = .current) -> DateFormatter {
        let fmt = DateFormatter()
        fmt.calendar = isoCalendar(timeZone: timeZone)
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = timeZone
        fmt.dateFormat = format
        return fmt
    }

    /// Computes day, week, and month bucket keys from epoch milliseconds.
    static func fromEpochMillis(_ timestampMs: Int64, timeZone: TimeZone = .current) -> TimeBuckets {
        let date = Date(timeIntervalSince1970: Double(timestampMs) / 1000.0)
        return fromDate(date, timeZone: timeZone)
    }

    /// Computes day, week, and month bucket keys from a Date.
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

    /// Parses a `yyyy-MM-dd` key into a Date after validating calendar round-trip.
    static func parseLocalDate(_ key: String, timeZone: TimeZone = .current) -> Date? {
        // Step 1: Split and parse numeric year, month, and day tokens.
        let parts = key.split(separator: "-")
        guard parts.count == 3,
              let year = Int(parts[0]),
              let month = Int(parts[1]),
              let day = Int(parts[2])
        else { return nil }
        // Step 2: Construct the date and verify no calendar overflow occurred.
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

    /// Parses an ISO week key (`yyyy-Www`) into its Monday Date.
    static func parseIsoWeekMonday(_ weekKey: String, timeZone: TimeZone = .current) -> Date? {
        // Step 1: Validate the `yyyy-Www` format and ISO week number bounds.
        let parts = weekKey.components(separatedBy: "-W")
        guard parts.count == 2,
              let weekYear = Int(parts[0]),
              let weekNum = Int(parts[1]),
              weekYear >= 1,
              (1 ... 53).contains(weekNum)
        else { return nil }
        // Step 2: Resolve Monday of that ISO week and confirm round-trip components match.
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

    /// Formats an ISO week key as a human-readable Monday–Sunday date range.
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

    /// Shifts a period key forward or backward by `delta` units of `granularity`.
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
            // Step 1: Parse yyyy-MM components and validate month bounds.
            let parts = currentKey.split(separator: "-")
            guard parts.count == 2,
                  let year = Int(parts[0]),
                  let month = Int(parts[1]),
                  (1 ... 12).contains(month)
            else { return nil }
            // Step 2: Add delta months from the first of the month and reformat.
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

    /// Returns the period key representing `today` for the requested granularity.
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

/// Resolves active period keys and previous/next navigation bounds for HistoryView.
nonisolated enum HistoryPeriodSelector {
    /// Picks the active period key from an explicit request, available list, or today's key.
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

    /// Determines whether previous and next period buttons should be enabled.
    static func computeStepBounds(
        granularity: PeriodGranularity,
        list: [PeriodCountStats],
        activeKey: String?,
        todayKey: String
    ) -> (canPrevious: Bool, canNext: Bool) {
        guard let activeKey else { return (false, false) }
        // Step 1: Day granularity navigates only across recorded active days or today.
        if granularity == .day {
            let canPrev = stepPreviousPeriodKey(granularity: granularity, list: list, activeKey: activeKey) != nil
            let canNext = stepNextPeriodKey(granularity: granularity, list: list, activeKey: activeKey, todayKey: todayKey) != nil
            return (canPrev, canNext)
        }
        // Step 2: Week/month/year granularities clamp between 2020 (or earliest data) and today.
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

    /// Returns the previous period key, skipping empty days when in day mode.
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

    /// Returns the next period key, jumping across empty days up to today in day mode.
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

    /// Derives the current period key from a `yyyy-MM-dd` todayKey string.
    private static func currentPeriodKey(for granularity: PeriodGranularity, todayKey: String) -> String {
        let date = TimeBucketFormatter.parseLocalDate(todayKey) ?? Date()
        return TimeBucketFormatter.currentPeriodKey(granularity: granularity, today: date)
    }
}
