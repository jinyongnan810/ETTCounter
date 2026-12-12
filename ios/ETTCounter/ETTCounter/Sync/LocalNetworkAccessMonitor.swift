import Foundation
import Network
import os
#if canImport(UIKit)
    import UIKit
#endif

/// Typed fetch failure distinguishing Local Network permission denial from cancellation and transport errors.
nonisolated enum SyncFetchError: Error, Equatable, Sendable {
    /// Local network access permission was denied by iOS privacy policy.
    case localNetworkDenied
    /// Request was cancelled intentionally (e.g., backgrounding or endpoint change).
    case cancelled
    /// Target host was unreachable for the given reason.
    case unreachable(String)
}

/// Network framework helpers for detecting iOS Local Network permission denials.
nonisolated enum LocalNetworkDiagnostics {
    /// Converts a URL into an NWEndpoint host-port pair.
    static func endpoint(for url: URL) -> NWEndpoint? {
        guard let host = url.host(percentEncoded: false), !host.isEmpty else { return nil }
        let rawPort = url.port ?? (url.scheme?.lowercased() == "https" ? 443 : 80)
        guard (1 ... 65535).contains(rawPort), let port = NWEndpoint.Port(rawValue: UInt16(rawPort)) else {
            return nil
        }
        return .hostPort(host: NWEndpoint.Host(host), port: port)
    }

    /// Walks the NSError underlying chain to detect `_NSURLErrorNWPathKey` local-network denial messages.
    static func isLocalNetworkDeniedError(_ error: Error) -> Bool {
        var current: NSError? = error as NSError
        var depth = 0
        while let nsError = current, depth < 5 {
            if let nwPathObj = nsError.userInfo["_NSURLErrorNWPathKey"] {
                let desc = String(describing: nwPathObj).lowercased()
                if desc.contains("local network prohibited") || desc.contains("local network denied") {
                    return true
                }
            }
            current = nsError.userInfo[NSUnderlyingErrorKey] as? NSError
            depth += 1
        }
        return false
    }

    /// Checks whether an NWError corresponds to Apple's DNS policy denial code (`kDNSServiceErr_PolicyDenied`).
    static func isPolicyDeniedError(_ error: NWError) -> Bool {
        if case let .dns(code) = error, code == -65570 {
            return true
        }
        return false
    }

    /// Performs a short TCP probe via NWConnection to check if Local Network permission is denied.
    static func probeIsLocalNetworkDenied(for url: URL) async -> Bool {
        guard let endpoint = endpoint(for: url) else { return false }

        // Step 1: Set up an atomic one-shot continuation guard and TCP NWConnection probe.
        return await withCheckedContinuation { continuation in
            let connection = NWConnection(to: endpoint, using: .tcp)
            let queue = DispatchQueue(label: "com.ettcounter.localnetwork.fallback-probe")
            let settled = OSAllocatedUnfairLock(initialState: false)

            /// Completes the continuation once and tears down the probe connection.
            @Sendable func finish(_ denied: Bool) {
                let shouldResume = settled.withLock { alreadySettled -> Bool in
                    if alreadySettled { return false }
                    alreadySettled = true
                    return true
                }
                guard shouldResume else { return }
                connection.stateUpdateHandler = nil
                connection.cancel()
                continuation.resume(returning: denied)
            }

            // Step 2: Observe path unsatisfied reason or policy error when entering `.waiting`.
            connection.stateUpdateHandler = { state in
                switch state {
                case let .waiting(nwError):
                    let denied = connection.currentPath?.unsatisfiedReason == .localNetworkDenied ||
                        isPolicyDeniedError(nwError)
                    finish(denied)
                case .preparing, .ready, .failed, .cancelled:
                    finish(false)
                case .setup:
                    break
                @unknown default:
                    break
                }
            }

            // Step 3: Start the probe with a 400ms timeout fallback.
            connection.start(queue: queue)
            queue.asyncAfter(deadline: .now() + 0.4) {
                finish(false)
            }
        }
    }
}

/// Reason a waiting URLSessionTask was proactively cancelled by ConnectivityWaitDelegate.
nonisolated enum ConnectivityCancellationReason: Equatable, Sendable {
    /// Local network permission remained denied while app was active.
    case localNetworkDenied
    /// Wi-Fi/network path was unavailable for the error message.
    case networkUnavailable(String)
}

/// URLSessionTaskDelegate that monitors `waitsForConnectivity` stalls to surface Local Network denial promptly.
final nonisolated class ConnectivityWaitDelegate: NSObject, URLSessionTaskDelegate, @unchecked Sendable {
    /// Thread-safe mutable state protected by `OSAllocatedUnfairLock`.
    private struct State {
        /// Waiting URLSessionTask being monitored.
        weak var task: URLSessionTask?
        /// Detached polling task checking waiting thresholds.
        var monitorTask: Task<Void, Never>?
        /// Auxiliary NWConnection used to inspect `NWPath.UnsatisfiedReason`.
        var connection: NWConnection?
        /// Most recent unsatisfied path reason observed by the probe.
        var latestUnsatisfiedReason: NWPath.UnsatisfiedReason?
        /// True if `.localNetworkDenied` was observed at any point.
        var sawLocalNetworkDenied: Bool = false
        /// True if the probe moved past waiting (permission granted or route appeared).
        var connectionLeftWaiting: Bool = false
        /// Reason set when `monitorWaitingTask` cancels the stalled request.
        var cancellationReason: ConnectivityCancellationReason?
        /// True once cleaned up or cancelled so callbacks become no-ops.
        var isFinished: Bool = false
    }

    /// Synchronizes access to `State` across Network, URLSession, and Task threads.
    private let lock = OSAllocatedUnfairLock(initialState: State())

    /// Reason the request was cancelled, if cancelled by this delegate.
    var cancellationReason: ConnectivityCancellationReason? {
        lock.withLock { $0.cancellationReason }
    }

    /// Whether `.localNetworkDenied` was observed while waiting for connectivity.
    var sawLocalNetworkDenied: Bool {
        lock.withLock { $0.sawLocalNetworkDenied }
    }

    /// Starts an NWConnection probe and monitor loop when URLSession pauses for connectivity.
    func urlSession(_: URLSession, taskIsWaitingForConnectivity task: URLSessionTask) {
        // Step 1: Resolve target NWEndpoint and atomically register the task if not already finished.
        guard let url = task.originalRequest?.url ?? task.currentRequest?.url,
              let endpoint = LocalNetworkDiagnostics.endpoint(for: url)
        else {
            return
        }

        let probeConnection = NWConnection(to: endpoint, using: .tcp)
        let shouldStart = lock.withLock { state -> Bool in
            if state.isFinished || state.monitorTask != nil {
                return false
            }
            state.task = task
            state.connection = probeConnection
            return true
        }
        guard shouldStart else { return }

        // Step 2: Watch probe connection state transitions for local-network policy denial.
        probeConnection.stateUpdateHandler = { [weak self, weak probeConnection] nwState in
            guard let self, let probeConnection else { return }
            let shouldCancelProbe = lock.withLock { state -> Bool in
                guard !state.isFinished else { return false }
                switch nwState {
                case let .waiting(nwError):
                    let currentPath = probeConnection.currentPath
                    let reason: NWPath.UnsatisfiedReason? = currentPath?.status == .satisfied
                        ? nil
                        : currentPath?.unsatisfiedReason
                    let resolvedReason: NWPath.UnsatisfiedReason? = if reason == .localNetworkDenied ||
                        LocalNetworkDiagnostics.isPolicyDeniedError(nwError)
                    {
                        .localNetworkDenied
                    } else {
                        reason
                    }
                    state.latestUnsatisfiedReason = resolvedReason
                    state.connectionLeftWaiting = false
                    if resolvedReason == .localNetworkDenied {
                        state.sawLocalNetworkDenied = true
                    }
                    return false
                case .preparing:
                    state.connectionLeftWaiting = true
                    state.latestUnsatisfiedReason = nil
                    state.sawLocalNetworkDenied = false
                    return false
                case .ready, .failed:
                    state.connectionLeftWaiting = true
                    state.latestUnsatisfiedReason = nil
                    state.sawLocalNetworkDenied = false
                    return true
                case .setup, .cancelled:
                    return false
                @unknown default:
                    return false
                }
            }
            if shouldCancelProbe {
                probeConnection.stateUpdateHandler = nil
                probeConnection.cancel()
            }
        }

        let probeQueue = DispatchQueue(label: "com.ettcounter.localnetwork.wait-probe")
        probeConnection.start(queue: probeQueue)

        // Step 3: Launch the periodic monitor task to cancel prolonged denials after prompt dismissal.
        let taskHandle = Task.detached { [weak self] in
            guard let self else { return }
            await monitorWaitingTask()
        }
        let cancelledEarly = lock.withLock { state -> Bool in
            if state.isFinished {
                return true
            }
            state.monitorTask = taskHandle
            return false
        }
        if cancelledEarly {
            taskHandle.cancel()
        }
    }

    /// Cleans up probe and monitor resources when the URLSessionTask completes.
    func urlSession(_: URLSession, task _: URLSessionTask, didCompleteWithError _: (any Error)?) {
        cleanup()
    }

    /// Cancels monitor task and probe connection and marks state as finished.
    func cleanup() {
        let resources = lock.withLock { state -> (Task<Void, Never>?, NWConnection?) in
            state.isFinished = true
            state.task = nil
            let monitor = state.monitorTask
            let conn = state.connection
            state.monitorTask = nil
            state.connection = nil
            return (monitor, conn)
        }
        resources.0?.cancel()
        resources.1?.stateUpdateHandler = nil
        resources.1?.cancel()
    }

    /// Polls waiting state every 150ms, cancelling the URLSessionTask after persistent denial or offline state.
    private func monitorWaitingTask() async {
        var sawInactive = false
        var deniedActiveSeconds: TimeInterval = 0
        var unavailableSeconds: TimeInterval = 0
        var unknownSeconds: TimeInterval = 0
        let pollInterval: TimeInterval = 0.15

        // Step 1: Poll until the task finishes, leaves waiting, or hits a cancellation threshold.
        while !Task.isCancelled {
            try? await Task.sleep(for: .milliseconds(150))
            if Task.isCancelled { return }

            let snapshot = lock.withLock { state in
                (state.isFinished, state.connectionLeftWaiting, state.latestUnsatisfiedReason)
            }
            if snapshot.0 || snapshot.1 {
                return
            }

            // Step 2: Evaluate unsatisfied reason, pausing denial timer while the system permission alert is visible.
            switch snapshot.2 {
            case .localNetworkDenied:
                unavailableSeconds = 0
                unknownSeconds = 0
                let active = await isAppActive()
                if active {
                    deniedActiveSeconds += pollInterval
                    let threshold = sawInactive ? 0.5 : 1.2
                    if deniedActiveSeconds >= threshold {
                        cancelWaitingTask(with: .localNetworkDenied)
                        return
                    }
                } else {
                    sawInactive = true
                    deniedActiveSeconds = 0
                }
            case .wifiDenied, .cellularDenied, .notAvailable:
                deniedActiveSeconds = 0
                unknownSeconds = 0
                unavailableSeconds += pollInterval
                if unavailableSeconds >= 0.6 {
                    cancelWaitingTask(with: .networkUnavailable(URLError(.notConnectedToInternet).localizedDescription))
                    return
                }
            default:
                deniedActiveSeconds = 0
                unavailableSeconds = 0
                unknownSeconds += pollInterval
                if unknownSeconds >= 5.0 {
                    return
                }
            }
        }
    }

    /// Records the cancellation reason and cancels both the probe connection and URLSessionTask.
    private func cancelWaitingTask(with reason: ConnectivityCancellationReason) {
        let target = lock.withLock { state -> (URLSessionTask?, NWConnection?) in
            guard !state.isFinished else { return (nil, nil) }
            state.isFinished = true
            state.cancellationReason = reason
            let task = state.task
            let conn = state.connection
            state.task = nil
            state.connection = nil
            state.monitorTask = nil
            return (task, conn)
        }
        target.1?.stateUpdateHandler = nil
        target.1?.cancel()
        target.0?.cancel()
    }

    /// Checks on the main actor whether the app is currently active (not interrupted by a system prompt).
    private func isAppActive() async -> Bool {
        #if canImport(UIKit)
            await MainActor.run {
                UIApplication.shared.applicationState == .active
            }
        #else
            true
        #endif
    }
}
