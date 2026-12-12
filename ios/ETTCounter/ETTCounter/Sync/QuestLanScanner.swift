import Darwin
import Foundation
import Network
import os
#if canImport(UIKit)
    import UIKit
#endif

/// UI state describing the latest manual Wi-Fi scan for a Meta Quest ETT server.
nonisolated enum QuestDiscoveryState: Equatable, Sendable {
    /// No manual scan has been run in this session (or state was reset).
    case idle
    /// A manual local Wi-Fi scan is currently probing port 8090 hosts.
    case scanning
    /// A manual scan discovered and saved a Quest endpoint.
    case found(endpointDisplay: String)
    /// A manual scan finished without finding an active ETT FileShareManager server.
    case notFound
    /// The device has no active Wi-Fi / LAN IPv4 interface to scan.
    case noWifiNetwork
    /// iOS Local Network permission was denied by the user.
    case localNetworkDenied
}

/// Outcome returned by QuestLanScanner after probing the local subnet.
nonisolated enum QuestDiscoveryResult: Equatable, Sendable {
    /// An ETT FileShareManager host IP responded with a valid fingerprint.
    case found(hostIp: String)
    /// No host on the local subnet answered with an ETT FileShareManager fingerprint.
    case notFound
    /// No usable non-loopback LAN IPv4 interface was available.
    case noWifiNetwork
    /// iOS Local Network permission was denied.
    case localNetworkDenied
}

/// Snapshot of a local IPv4 network interface address and subnet prefix length.
nonisolated struct LanInterfaceAddress: Equatable, Sendable {
    /// System interface name (e.g., en0, bridge100).
    let interfaceName: String
    /// 32-bit IPv4 address in host byte order.
    let ipHostOrder: UInt32
    /// CIDR subnet prefix length (0...32).
    let prefixLength: Int
}

/// Computes deduplicated, prioritized IPv4 host candidates from local LAN interfaces.
nonisolated enum LanSubnetCalculator {
    /// Cellular, VPN, and tunnel interface prefixes excluded from LAN scanning.
    private static let ignoredInterfacePrefixes = ["pdp_ip", "utun", "ipsec", "ppp", "lo", "awdl", "llw"]
    /// Preferred wireless/wired LAN interface prefixes scanned first.
    private static let preferredInterfacePrefixes = ["en0", "en", "bridge", "ap"]

    /// Builds an ordered, deduplicated list of candidate IPv4 hosts from active LAN interfaces.
    static func buildCandidateIps(
        interfaces: [LanInterfaceAddress],
        priorityHost: String? = nil
    ) -> [String] {
        // Step 1: Filter out invalid, cellular/VPN, or non-private interfaces and rank en0/Wi-Fi first.
        let validLan = interfaces
            .filter { $0.prefixLength >= 1 && $0.prefixLength <= 30 }
            .filter { iface in
                let lower = iface.interfaceName.lowercased()
                return !ignoredInterfacePrefixes.contains(where: { lower.hasPrefix($0) })
            }
            .sorted { lhs, rhs in
                rankInterface(lhs) < rankInterface(rhs)
            }

        guard !validLan.isEmpty else { return [] }

        // Step 2: Enumerate subnet hosts per interface, clamping wider masks to /24 (max 254 hosts).
        var orderedCandidates: [String] = []
        var seen = Set<String>()
        let localIps = Set(validLan.map { formatIpv4($0.ipHostOrder) })

        for iface in validLan {
            let localInt = iface.ipHostOrder
            let clampedPrefix = min(max(iface.prefixLength, 24), 30)
            let hostBits = 32 - clampedPrefix
            let hostMask: UInt32 = (1 << hostBits) - 1
            let networkInt = localInt & ~hostMask
            let broadcastInt = networkInt | hostMask

            var addr = networkInt &+ 1
            while addr < broadcastInt {
                if addr != localInt {
                    let candidate = formatIpv4(addr)
                    if !localIps.contains(candidate), seen.insert(candidate).inserted {
                        orderedCandidates.append(candidate)
                    }
                }
                addr &+= 1
            }
        }

        // Step 3: Place an already-known valid IPv4 address first if present in the candidate set.
        let trimmedPriority = priorityHost?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if isBareIpv4(trimmedPriority), let idx = orderedCandidates.firstIndex(of: trimmedPriority) {
            orderedCandidates.remove(at: idx)
            orderedCandidates.insert(trimmedPriority, at: 0)
        }
        return orderedCandidates
    }

    /// Collects active non-loopback IPv4 interface addresses from Darwin `getifaddrs`.
    static func readActiveLanInterfaces() -> [LanInterfaceAddress] {
        var ifaddrPointer: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&ifaddrPointer) == 0, let firstAddr = ifaddrPointer else {
            return []
        }
        defer { freeifaddrs(firstAddr) }

        var result: [LanInterfaceAddress] = []
        var cursor: UnsafeMutablePointer<ifaddrs>? = firstAddr
        while let current = cursor {
            let interface = current.pointee
            cursor = interface.ifa_next

            let flags = Int32(interface.ifa_flags)
            let isUpAndRunning = (flags & (IFF_UP | IFF_RUNNING)) == (IFF_UP | IFF_RUNNING)
            let isLoopback = (flags & IFF_LOOPBACK) != 0
            guard isUpAndRunning, !isLoopback,
                  let addrPtr = interface.ifa_addr,
                  addrPtr.pointee.sa_family == UInt8(AF_INET),
                  let maskPtr = interface.ifa_netmask
            else { continue }

            let sinAddr = addrPtr.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { $0.pointee.sin_addr }
            let sinMask = maskPtr.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { $0.pointee.sin_addr }

            let ipHostOrder = UInt32(bigEndian: sinAddr.s_addr)
            let maskHostOrder = UInt32(bigEndian: sinMask.s_addr)
            let topOctet = (ipHostOrder >> 24) & 0xFF
            let secondOctet = (ipHostOrder >> 16) & 0xFF
            // Skip loopback (127.x) and link-local (169.254.x) addresses.
            if topOctet == 127 || (topOctet == 169 && secondOctet == 254) {
                continue
            }

            let prefixLength = maskHostOrder.nonzeroBitCount
            if (1 ... 30).contains(prefixLength) {
                let name = String(cString: interface.ifa_name)
                result.append(
                    LanInterfaceAddress(
                        interfaceName: name,
                        ipHostOrder: ipHostOrder,
                        prefixLength: prefixLength
                    )
                )
            }
        }
        return result
    }

    /// Verifies that an HTTP 200 payload matches ETT FileShareManager's `{"output": [...]}` JSON schema.
    static func isEttListingPayload(_ data: Data) -> Bool {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return false
        }
        return object["output"] is [Any]
    }

    /// Computes a sort priority favoring `en0` / private RFC 1918 LAN interfaces.
    private static func rankInterface(_ iface: LanInterfaceAddress) -> Int {
        let lower = iface.interfaceName.lowercased()
        let isPrivate = isPrivateIpv4(iface.ipHostOrder)
        let isEn0 = lower == "en0"
        let isPreferred = preferredInterfacePrefixes.contains(where: { lower.hasPrefix($0) })
        switch (isEn0, isPreferred, isPrivate) {
        case (true, _, true): return 0
        case (false, true, true): return 1
        case (_, false, true): return 2
        case (true, _, false): return 3
        case (_, true, false): return 4
        default: return 5
        }
    }

    /// Returns true if the 32-bit host-order IPv4 address is in RFC 1918 private space.
    private static func isPrivateIpv4(_ ip: UInt32) -> Bool {
        let b0 = (ip >> 24) & 0xFF
        let b1 = (ip >> 16) & 0xFF
        return b0 == 10 ||
            (b0 == 172 && (16 ... 31).contains(b1)) ||
            (b0 == 192 && b1 == 168)
    }

    /// Checks whether a string is a bare dotted-quad IPv4 literal.
    private static func isBareIpv4(_ host: String) -> Bool {
        let parts = host.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count == 4 else { return false }
        return parts.allSatisfy { part in
            guard !part.isEmpty, let num = Int(part) else { return false }
            return (0 ... 255).contains(num) && (part.count == 1 || !part.hasPrefix("0"))
        }
    }

    /// Formats a 32-bit host-order IPv4 integer as dotted-quad text.
    private static func formatIpv4(_ ip: UInt32) -> String {
        "\((ip >> 24) & 0xFF).\((ip >> 16) & 0xFF).\((ip >> 8) & 0xFF).\(ip & 0xFF)"
    }
}

/// Manually scans the local Wi-Fi IPv4 subnet on port 8090 for an ETT FileShareManager server.
actor QuestLanScanner {
    /// Unified logger emitting scanned Quest IPs with public privacy for Console/Xcode diagnostics.
    private static let logger = Logger(subsystem: "com.kinn.ETTCounter", category: "QuestLanScanner")
    /// Maximum number of concurrent host probes during the parallel subnet sweep.
    private static let maxConcurrency = 32
    /// Per-probe request timeout in seconds for the parallel sweep.
    private static let probeTimeoutSeconds: TimeInterval = 1.2

    /// Short-timeout URLSession used for the bounded parallel subnet sweep.
    private let sweepSession: URLSession
    /// Provider returning active local IPv4 interfaces for subnet enumeration.
    private let interfacesProvider: @Sendable () -> [LanInterfaceAddress]

    /// Creates a QuestLanScanner with a bounded-sweep URLSession.
    init(
        interfacesProvider: @escaping @Sendable () -> [LanInterfaceAddress] = {
            LanSubnetCalculator.readActiveLanInterfaces()
        }
    ) {
        let sweepConfig = URLSessionConfiguration.ephemeral
        sweepConfig.urlCache = nil
        sweepConfig.requestCachePolicy = .reloadIgnoringLocalCacheData
        sweepConfig.timeoutIntervalForRequest = Self.probeTimeoutSeconds
        sweepConfig.timeoutIntervalForResource = Self.probeTimeoutSeconds + 0.3
        sweepConfig.waitsForConnectivity = false
        sweepConfig.httpMaximumConnectionsPerHost = 2
        sweepSession = URLSession(configuration: sweepConfig)

        self.interfacesProvider = interfacesProvider
    }

    /// Scans the local Wi-Fi subnet once and returns the first verified ETT FileShareManager IP.
    func discoverQuest(
        port: Int = QuestEndpointFormatter.defaultEttPort,
        priorityHost: String? = nil,
        expectSystemPrompt: Bool = true
    ) async -> QuestDiscoveryResult {
        let interfaces = interfacesProvider()
        let candidates = LanSubnetCalculator.buildCandidateIps(
            interfaces: interfaces,
            priorityHost: priorityHost
        )
        guard !candidates.isEmpty else {
            Self.logger.info("Quest LAN scan aborted: no active Wi-Fi/LAN IPv4 interface (raw count=\(interfaces.count, privacy: .public))")
            return .noWifiNetwork
        }
        let priorityLabel = (priorityHost?.isEmpty == false) ? (priorityHost ?? "none") : "none"
        Self.logger.info("Starting Quest LAN scan across \(candidates.count, privacy: .public) IP(s) on port \(port, privacy: .public) (priority=\(priorityLabel, privacy: .public))")
        return await discoverFromHosts(
            candidates: candidates,
            port: port,
            expectSystemPrompt: expectSystemPrompt
        )
    }

    /// Probes candidate hosts after checking iOS Local Network permission immediately via NWConnection.
    func discoverFromHosts(
        candidates: [String],
        port: Int = QuestEndpointFormatter.defaultEttPort,
        expectSystemPrompt: Bool = true
    ) async -> QuestDiscoveryResult {
        guard let firstHost = candidates.first else {
            return .notFound
        }

        // Step 1: Trigger and verify iOS Local Network permission using a non-gateway LAN IP (routers at .1/.254 bypass LAN privacy).
        let permissionProbeHost = candidates.first { !$0.hasSuffix(".1") && !$0.hasSuffix(".254") }
            ?? candidates.first { !$0.hasSuffix(".1") }
            ?? firstHost
        Self.logger.info("Checking iOS Local Network permission via \(permissionProbeHost, privacy: .public):\(port, privacy: .public)")
        switch await checkLocalNetworkPermission(
            host: permissionProbeHost,
            port: port,
            expectSystemPrompt: expectSystemPrompt
        ) {
        case .granted:
            break
        case .denied:
            Self.logger.info("Quest LAN scan stopped: iOS Local Network permission denied")
            return .localNetworkDenied
        case .networkUnavailable:
            Self.logger.info("Quest LAN scan stopped: Wi-Fi network unavailable")
            return .noWifiNetwork
        case .cancelled:
            Self.logger.info("Quest LAN scan cancelled during Local Network permission check")
            return .notFound
        }

        // Step 2: Sweep all subnet candidates in bounded parallel batches, cancelling on first match or LAN denial.
        return await withTaskGroup(of: SweepHostOutcome.self, returning: QuestDiscoveryResult.self) { group in
            var nextIndex = 0
            let initialBatch = min(Self.maxConcurrency, candidates.count)
            for _ in 0 ..< initialBatch {
                let host = candidates[nextIndex]
                nextIndex += 1
                group.addTask { [self] in
                    await probeCandidateForSweep(host: host, port: port)
                }
            }

            while let outcome = await group.next() {
                if Task.isCancelled {
                    group.cancelAll()
                    return .notFound
                }
                switch outcome {
                case let .matched(foundHost):
                    group.cancelAll()
                    Self.logger.info("Quest ETT server found at \(foundHost, privacy: .public):\(port, privacy: .public)")
                    return .found(hostIp: foundHost)
                case .localNetworkDenied:
                    group.cancelAll()
                    Self.logger.info("Quest LAN scan stopped: iOS Local Network permission denied during sweep")
                    return .localNetworkDenied
                case .unmatched:
                    if nextIndex < candidates.count {
                        let host = candidates[nextIndex]
                        nextIndex += 1
                        group.addTask { [self] in
                            await probeCandidateForSweep(host: host, port: port)
                        }
                    }
                }
            }

            Self.logger.info("Quest LAN scan finished: no ETT server found across \(candidates.count, privacy: .public) IP(s)")
            return .notFound
        }
    }

    /// Probes a single host during the parallel sweep, distinguishing ETT match, denial, and miss.
    private func probeCandidateForSweep(host: String, port: Int) async -> SweepHostOutcome {
        guard !Task.isCancelled else { return .unmatched }
        Self.logger.info("Scanning Quest IP: \(host, privacy: .public):\(port, privacy: .public)")
        do {
            let matched = try await isEttFileShareHost(host, port: port)
            return matched ? .matched(host) : .unmatched
        } catch SyncFetchError.localNetworkDenied {
            return .localNetworkDenied
        } catch {
            return .unmatched
        }
    }

    /// Fingerprints a single host:port by querying ETT FileShareManager's `/getListing` endpoints.
    func isEttFileShareHost(
        _ host: String,
        port: Int
    ) async throws -> Bool {
        let logsResult = try await probeListingUrl("http://\(host):\(port)/getListing?path=logs")
        switch logsResult {
        case .validEttJson, .notFoundWithMonoHeader:
            return true
        case .notFoundGeneric:
            let rootResult = try await probeListingUrl("http://\(host):\(port)/getListing?path=")
            return rootResult == .validEttJson || rootResult == .notFoundWithMonoHeader
        case .unmatched:
            return false
        }
    }

    /// Executes a single HTTP GET probe and classifies the ETT server fingerprint.
    private func probeListingUrl(_ urlString: String) async throws -> ProbeResponse {
        try Task.checkCancellation()
        guard let url = URL(string: urlString) else { return .unmatched }

        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.timeoutInterval = Self.probeTimeoutSeconds

        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await sweepSession.data(for: request)
        } catch {
            if LocalNetworkDiagnostics.isLocalNetworkDeniedError(error) {
                throw SyncFetchError.localNetworkDenied
            }
            throw error
        }
        guard let httpResp = response as? HTTPURLResponse else {
            return .unmatched
        }
        if (200 ..< 300).contains(httpResp.statusCode) {
            return LanSubnetCalculator.isEttListingPayload(data) ? .validEttJson : .unmatched
        }
        if httpResp.statusCode == 404 {
            let serverHeader = httpResp.value(forHTTPHeaderField: "Server") ?? ""
            if serverHeader.localizedCaseInsensitiveContains("Mono-HTTPAPI") {
                return .notFoundWithMonoHeader
            }
            return .notFoundGeneric
        }
        return .unmatched
    }

    /// Ensures iOS Local Network permission is resolved before starting the parallel HTTP sweep.
    private func checkLocalNetworkPermission(
        host: String,
        port: Int,
        expectSystemPrompt: Bool
    ) async -> LocalNetworkPermissionStatus {
        guard (1 ... 65535).contains(port),
              let nwPort = NWEndpoint.Port(rawValue: UInt16(port))
        else {
            return .granted
        }
        let endpoint = NWEndpoint.hostPort(host: NWEndpoint.Host(host), port: nwPort)

        // Step 1: On the first prompt attempt, re-probe across short windows so the UI never flashes denied while the dialog is appearing.
        let maxAttempts = expectSystemPrompt ? 5 : 1
        for attempt in 0 ..< maxAttempts {
            let isLastAttempt = attempt == maxAttempts - 1
            let outcome = await probePermissionOnce(
                endpoint: endpoint,
                maxActiveTimeoutSeconds: expectSystemPrompt ? 1.8 : 0.8,
                recheckDeniedOnTimeout: !isLastAttempt,
                recheckUnknownOnTimeout: expectSystemPrompt && attempt == 0
            )
            Self.logger.info("iOS Local Network probe attempt \(attempt + 1, privacy: .public)/\(maxAttempts, privacy: .public) outcome: \(outcome.logLabel, privacy: .public)")
            switch outcome {
            case .granted:
                return .granted
            case .denied:
                return .denied
            case .networkUnavailable:
                return .networkUnavailable
            case .cancelled:
                return .cancelled
            case .recheckNeeded:
                continue
            case .promptDismissed:
                // Wait briefly so nehelper commits the user's Allow/Don't Allow choice before re-probing and sweeping.
                try? await Task.sleep(for: .milliseconds(250))
                if Task.isCancelled { return .cancelled }

                // Step 2: Re-probe with a fresh NWConnection after the prompt closes so Allowed continues in the same scan.
                let postPrompt = await probePermissionOnce(
                    endpoint: endpoint,
                    maxActiveTimeoutSeconds: 0.6,
                    recheckDeniedOnTimeout: false,
                    recheckUnknownOnTimeout: false
                )
                Self.logger.info("iOS Local Network post-prompt probe outcome: \(postPrompt.logLabel, privacy: .public)")
                switch postPrompt {
                case .granted:
                    return .granted
                case .denied, .promptDismissed, .recheckNeeded:
                    return .denied
                case .networkUnavailable:
                    return .networkUnavailable
                case .cancelled:
                    return .cancelled
                }
            }
        }
        return .denied
    }

    /// Runs a single NWConnection permission probe, pausing denial timers while the system alert is active.
    private func probePermissionOnce(
        endpoint: NWEndpoint,
        maxActiveTimeoutSeconds: TimeInterval,
        recheckDeniedOnTimeout: Bool,
        recheckUnknownOnTimeout: Bool
    ) async -> PermissionProbeOutcome {
        let connection = NWConnection(to: endpoint, using: .tcp)
        let queue = DispatchQueue(label: "com.ettcounter.lan-permission-probe")
        let settled = OSAllocatedUnfairLock(initialState: false)
        let pathState = OSAllocatedUnfairLock(initialState: (sawDenied: false, sawUnavailable: false))
        let monitorHandle = OSAllocatedUnfairLock<Task<Void, Never>?>(initialState: nil)

        return await withTaskCancellationHandler {
            await withCheckedContinuation { continuation in
                @Sendable func finish(_ outcome: PermissionProbeOutcome) {
                    let shouldResume = settled.withLock { already -> Bool in
                        if already { return false }
                        already = true
                        return true
                    }
                    guard shouldResume else { return }
                    monitorHandle.withLock { task -> Task<Void, Never>? in
                        let current = task
                        task = nil
                        return current
                    }?.cancel()
                    connection.pathUpdateHandler = nil
                    connection.stateUpdateHandler = nil
                    connection.cancel()
                    continuation.resume(returning: outcome)
                }

                connection.pathUpdateHandler = { currentPath in
                    let reason = currentPath.unsatisfiedReason
                    let isDenied = currentPath.status != .satisfied && reason == .localNetworkDenied
                    let isUnavailable = currentPath.status != .satisfied &&
                        (reason == .wifiDenied || reason == .cellularDenied || reason == .notAvailable)
                    pathState.withLock { state in
                        state.sawDenied = isDenied
                        state.sawUnavailable = !isDenied && isUnavailable
                    }
                }

                connection.stateUpdateHandler = { nwState in
                    switch nwState {
                    case .ready:
                        finish(.granted)
                    case let .failed(nwError):
                        let currentPath = connection.currentPath
                        let denied = (currentPath?.status != .satisfied && currentPath?.unsatisfiedReason == .localNetworkDenied) ||
                            LocalNetworkDiagnostics.isPolicyDeniedError(nwError)
                        if denied {
                            pathState.withLock { $0.sawDenied = true }
                        } else {
                            finish(.granted)
                        }
                    case let .waiting(nwError):
                        let currentPath = connection.currentPath
                        let reason = currentPath?.unsatisfiedReason
                        let isDenied = (currentPath?.status != .satisfied && reason == .localNetworkDenied) ||
                            LocalNetworkDiagnostics.isPolicyDeniedError(nwError)
                        if currentPath?.status == .satisfied, !isDenied {
                            finish(.granted)
                            return
                        }
                        let isUnavailable = currentPath?.status != .satisfied &&
                            (reason == .wifiDenied || reason == .cellularDenied || reason == .notAvailable)
                        pathState.withLock { state in
                            state.sawDenied = isDenied
                            state.sawUnavailable = !isDenied && isUnavailable
                        }
                    case .setup, .preparing, .cancelled:
                        // Do not treat `.preparing` as `.granted`: iOS emits `.preparing` before blocking local network sockets or presenting the prompt.
                        break
                    @unknown default:
                        break
                    }
                }

                connection.start(queue: queue)

                let monitorTask = Task.detached {
                    var sawInactive = false
                    var activeDeniedSeconds: TimeInterval = 0
                    var activeUnavailableSeconds: TimeInterval = 0
                    var totalUnknownSeconds: TimeInterval = 0
                    let step: TimeInterval = 0.1

                    while !Task.isCancelled, !settled.withLock({ $0 }) {
                        try? await Task.sleep(for: .milliseconds(100))
                        if Task.isCancelled || settled.withLock({ $0 }) { break }

                        let active = await Self.isAppActive()
                        if !active {
                            sawInactive = true
                            activeDeniedSeconds = 0
                            activeUnavailableSeconds = 0
                            continue
                        }
                        if sawInactive {
                            finish(.promptDismissed)
                            return
                        }

                        let flags = pathState.withLock { $0 }
                        if flags.sawDenied {
                            activeDeniedSeconds += step
                            activeUnavailableSeconds = 0
                            totalUnknownSeconds = 0
                            if activeDeniedSeconds >= maxActiveTimeoutSeconds {
                                finish(recheckDeniedOnTimeout ? .recheckNeeded : .denied)
                                return
                            }
                        } else if flags.sawUnavailable {
                            activeUnavailableSeconds += step
                            activeDeniedSeconds = 0
                            totalUnknownSeconds = 0
                            if activeUnavailableSeconds >= 0.8 {
                                finish(.networkUnavailable)
                                return
                            }
                        } else {
                            totalUnknownSeconds += step
                            let unknownLimit = recheckUnknownOnTimeout ? maxActiveTimeoutSeconds : min(maxActiveTimeoutSeconds, 0.8)
                            if totalUnknownSeconds >= unknownLimit {
                                // Only recheck once on unknown state so already-granted upgrades do not stall across multiple windows.
                                finish(recheckUnknownOnTimeout ? .recheckNeeded : .granted)
                                return
                            }
                        }
                    }
                    if Task.isCancelled {
                        finish(.cancelled)
                    }
                }
                let alreadyDone = settled.withLock { $0 }
                if alreadyDone {
                    monitorTask.cancel()
                } else {
                    monitorHandle.withLock { $0 = monitorTask }
                }
            }
        } onCancel: {
            monitorHandle.withLock { task -> Task<Void, Never>? in
                let current = task
                task = nil
                return current
            }?.cancel()
        }
    }

    /// Checks on the main actor whether the app is currently active (not covered by a system alert).
    private static func isAppActive() async -> Bool {
        #if canImport(UIKit)
            await MainActor.run {
                UIApplication.shared.applicationState == .active
            }
        #else
            true
        #endif
    }

    /// Internal outcome of probing a single host in the parallel subnet sweep.
    private enum SweepHostOutcome: Sendable {
        case matched(String)
        case unmatched
        case localNetworkDenied
    }

    /// Result of checking iOS Local Network permission before sweeping the subnet.
    private enum LocalNetworkPermissionStatus {
        case granted
        case denied
        case networkUnavailable
        case cancelled
    }

    /// Internal single-attempt outcome of an NWConnection Local Network permission probe.
    private enum PermissionProbeOutcome {
        case granted
        case denied
        case recheckNeeded
        case promptDismissed
        case networkUnavailable
        case cancelled

        /// Human-readable label for Xcode/Console diagnostics.
        var logLabel: String {
            switch self {
            case .granted: "granted"
            case .denied: "denied"
            case .recheckNeeded: "recheckNeeded"
            case .promptDismissed: "promptDismissed"
            case .networkUnavailable: "networkUnavailable"
            case .cancelled: "cancelled"
            }
        }
    }

    /// Internal classification of a single `/getListing` HTTP probe response.
    private enum ProbeResponse {
        case validEttJson
        case notFoundWithMonoHeader
        case notFoundGeneric
        case unmatched
    }
}
