import Foundation

/// Metadata for a single `ALL-*.log` file returned by the Quest file-share server.
nonisolated struct RemoteLogFile: Sendable, Equatable {
    /// Filename (e.g. `ALL-11.28.2026.11.40.55.AM.log`).
    let fileName: String
    /// Relative path passed to `/downloadFile?path=...`.
    let remotePath: String
    /// Parsed start timestamp (epoch ms) from the filename, or 0 if unparseable.
    let fileStartTimeMs: Int64
    /// File byte size reported by the directory listing, if present.
    let sizeBytes: Int64?
    /// Last modification timestamp in milliseconds, if present.
    let lastModifiedMs: Int64?
}

/// Parses directory JSON responses and log-filename timestamps from the Quest HTTP server.
nonisolated enum HttpDirectoryParser {
    /// Builds a DateFormatter matching the `MM.dd.yyyy.h.mm.ss.a` log filename timestamp pattern.
    private static func fileTimeFormatter(timeZone: TimeZone) -> DateFormatter {
        let fmt = DateFormatter()
        fmt.calendar = Calendar(identifier: .gregorian)
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = timeZone
        fmt.dateFormat = "MM.dd.yyyy.h.mm.ss.a"
        return fmt
    }

    /// Parses `/getListing?path=logs` JSON into chronologically sorted RemoteLogFile entries.
    static func parseFileShareListingJson(_ jsonBody: String, timeZone: TimeZone = .current) -> [RemoteLogFile] {
        // Step 1: Decode JSON root object and locate the `output` file list array.
        guard let data = jsonBody.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let output = root["output"] as? [[String: Any]]
        else { return [] }

        // Step 2: Filter for `ALL-*.log` file entries and parse their metadata.
        var files: [RemoteLogFile] = []
        for item in output {
            let type = item["type"] as? String ?? ""
            guard type == "file" else { continue }
            let name = item["name"] as? String ?? ""
            let lowerName = name.lowercased()
            guard lowerName.hasPrefix("all-"), lowerName.hasSuffix(".log") else { continue }
            let rawPath = (item["path"] as? String ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let path = rawPath.isEmpty ? "logs/\(name)" : rawPath
            let size = parseInt64(item["size"])
            let lastMod = parseInt64(item["lastModified"])
            files.append(
                RemoteLogFile(
                    fileName: name,
                    remotePath: path,
                    fileStartTimeMs: parseFileStartTimeMillis(name, timeZone: timeZone),
                    sizeBytes: size,
                    lastModifiedMs: lastMod
                )
            )
        }

        // Step 3: Sort chronologically by parsed start time, then lexicographically by name.
        return files.sorted {
            if $0.fileStartTimeMs != $1.fileStartTimeMs {
                return $0.fileStartTimeMs < $1.fileStartTimeMs
            }
            return $0.fileName < $1.fileName
        }
    }

    /// Extracts the start timestamp (epoch ms) embedded in an `ALL-*.log` filename.
    static func parseFileStartTimeMillis(_ fileName: String, timeZone: TimeZone = .current) -> Int64 {
        let pattern = #"ALL-(\d{2}\.\d{2}\.\d{4}\.\d{1,2}\.\d{2}\.\d{2}\.(?:AM|PM))\.log"#
        guard let regex = try? NSRegularExpression(pattern: pattern, options: [.caseInsensitive]) else {
            return 0
        }
        let range = NSRange(fileName.startIndex ..< fileName.endIndex, in: fileName)
        guard let match = regex.firstMatch(in: fileName, range: range),
              match.numberOfRanges >= 2,
              let timeRange = Range(match.range(at: 1), in: fileName)
        else { return 0 }

        let timePart = String(fileName[timeRange]).uppercased()
        guard let date = fileTimeFormatter(timeZone: timeZone).date(from: timePart) else { return 0 }
        return Int64(date.timeIntervalSince1970 * 1000.0)
    }

    /// Converts a non-negative JSON string or number into Int64.
    private static func parseInt64(_ raw: Any?) -> Int64? {
        if let str = raw as? String, let val = Int64(str) { return val >= 0 ? val : nil }
        if let num = raw as? NSNumber {
            let val = num.int64Value
            return val >= 0 ? val : nil
        }
        return nil
    }
}
