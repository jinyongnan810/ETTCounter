import Foundation

/// Validates and normalizes user-entered Quest host/IP and port strings.
nonisolated enum QuestEndpointFormatter {
    /// Default HTTP file-share server port exposed by Eleven Table Tennis on Quest.
    static let defaultEttPort = 8090

    /// Outcome of parsing a raw Quest host/IP input string.
    enum EndpointParseResult: Equatable, Sendable {
        /// Input was blank after trimming whitespace.
        case empty
        /// Validated host/port with normalized display string and HTTP base URL.
        case valid(cleanedInput: String, displayHostPort: String, baseUrl: String)
        /// Input failed host, IPv4, IPv6, or port validation.
        case invalid
    }

    /// Parses and validates raw user input into an EndpointParseResult.
    static func parse(_ rawInput: String) -> EndpointParseResult {
        // Step 1: Trim input and reject whitespace, query/fragment delimiters, or non-http schemes.
        let trimmed = rawInput.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return .empty }

        if trimmed.contains(where: \.isWhitespace) || trimmed.contains("?") || trimmed.contains("#") {
            return .invalid
        }

        let lower = trimmed.lowercased()
        let afterScheme: String
        if lower.hasPrefix("http://") {
            afterScheme = String(trimmed.dropFirst(7))
        } else if trimmed.contains("://") {
            return .invalid
        } else {
            afterScheme = trimmed
        }

        // Step 2: Strip trailing slashes and reject unexpected path segments.
        var withoutTrailingSlash = afterScheme
        while withoutTrailingSlash.hasSuffix("/") {
            withoutTrailingSlash.removeLast()
        }
        if withoutTrailingSlash.isEmpty || withoutTrailingSlash.contains("/") {
            return .invalid
        }

        let host: String
        let port: Int

        // Step 3: Parse bracketed IPv6 or standard IPv4/hostname and optional `:port`.
        if withoutTrailingSlash.hasPrefix("[") {
            guard let closeIdx = withoutTrailingSlash.firstIndex(of: "]") else { return .invalid }
            let startIdx = withoutTrailingSlash.index(after: withoutTrailingSlash.startIndex)
            guard closeIdx > startIdx else { return .invalid }
            let ipv6Body = String(withoutTrailingSlash[startIdx ..< closeIdx])
            guard matchesRegex(ipv6Body, pattern: #"^[0-9a-fA-F:]+(?:%[a-zA-Z0-9._-]+)?$"#),
                  ipv6Body.contains(":")
            else { return .invalid }
            host = "[\(ipv6Body)]"
            let remainder = String(withoutTrailingSlash[withoutTrailingSlash.index(after: closeIdx)...])
            if remainder.isEmpty {
                port = defaultEttPort
            } else if remainder.hasPrefix(":") {
                guard let parsed = parsePort(String(remainder.dropFirst())) else { return .invalid }
                port = parsed
            } else {
                return .invalid
            }
        } else {
            let colonCount = withoutTrailingSlash.count { $0 == ":" }
            if colonCount > 1 { return .invalid }
            if colonCount == 1, let idx = withoutTrailingSlash.firstIndex(of: ":") {
                host = String(withoutTrailingSlash[..<idx])
                guard let parsed = parsePort(String(withoutTrailingSlash[withoutTrailingSlash.index(after: idx)...])) else {
                    return .invalid
                }
                port = parsed
            } else {
                host = withoutTrailingSlash
                port = defaultEttPort
            }
            if !isValidHostOrIpv4(host) { return .invalid }
        }

        // Step 4: Construct normalized cleaned input, display label, and HTTP base URL.
        let cleanedInput = port == defaultEttPort ? host : "\(host):\(port)"
        let displayHostPort = "\(host):\(port)"
        let baseUrl = "http://\(host):\(port)"
        return .valid(cleanedInput: cleanedInput, displayHostPort: displayHostPort, baseUrl: baseUrl)
    }

    /// Parses a TCP port string in the valid range 1...65535.
    private static func parsePort(_ rawPort: String) -> Int? {
        guard !rawPort.isEmpty, rawPort.allSatisfy(\.isNumber),
              let parsed = Int(rawPort), (1 ... 65535).contains(parsed)
        else { return nil }
        return parsed
    }

    /// Validates an IPv4 dotted-quad or RFC-style hostname without numeric TLD.
    private static func isValidHostOrIpv4(_ host: String) -> Bool {
        if host.isEmpty || host.count > 253 { return false }
        if matchesRegex(host, pattern: #"^\d+(?:\.\d+)*$"#) {
            let octets = host.split(separator: ".", omittingEmptySubsequences: false)
            if octets.count != 4 { return false }
            return octets.allSatisfy { part in
                guard !part.isEmpty, let num = Int(part) else { return false }
                return (0 ... 255).contains(num) && (part.count == 1 || !part.hasPrefix("0"))
            }
        }
        let labels = host.split(separator: ".", omittingEmptySubsequences: false).map(String.init)
        let labelPattern = #"^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$"#
        if labels.contains(where: { !matchesRegex($0, pattern: labelPattern) }) { return false }
        if let last = labels.last, last.allSatisfy(\.isNumber) { return false }
        return true
    }

    /// Convenience helper testing whether `text` matches a regular expression.
    private static func matchesRegex(_ text: String, pattern: String) -> Bool {
        text.range(of: pattern, options: .regularExpression) != nil
    }
}
