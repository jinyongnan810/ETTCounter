import Foundation

nonisolated struct RemoteLogFile: Sendable, Equatable {
    let fileName: String
    let remotePath: String
    let fileStartTimeMs: Int64
    let sizeBytes: Int64?
    let lastModifiedMs: Int64?
}

nonisolated enum HttpDirectoryParser {
    private static func fileTimeFormatter(timeZone: TimeZone) -> DateFormatter {
        let fmt = DateFormatter()
        fmt.calendar = Calendar(identifier: .gregorian)
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = timeZone
        fmt.dateFormat = "MM.dd.yyyy.h.mm.ss.a"
        return fmt
    }

    static func parseFileShareListingJson(_ jsonBody: String, timeZone: TimeZone = .current) -> [RemoteLogFile] {
        guard let data = jsonBody.data(using: .utf8),
              let root = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let output = root["output"] as? [[String: Any]]
        else { return [] }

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

        return files.sorted {
            if $0.fileStartTimeMs != $1.fileStartTimeMs {
                return $0.fileStartTimeMs < $1.fileStartTimeMs
            }
            return $0.fileName < $1.fileName
        }
    }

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

    private static func parseInt64(_ raw: Any?) -> Int64? {
        if let str = raw as? String, let val = Int64(str) { return val >= 0 ? val : nil }
        if let num = raw as? NSNumber {
            let val = num.int64Value
            return val >= 0 ? val : nil
        }
        return nil
    }
}
