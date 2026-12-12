# Meta Quest LAN Discovery Specification

This document specifies how **ETTCounter** on **Android** and **iOS** discovers the Meta Quest's local IP address for Eleven Table Tennis's (`ETT`) built-in `FileShareManager` HTTP server (port `8090`) without requiring manual IP entry.

This specification reflects the current implementation in [QuestLanScanner.kt](../../common/src/main/java/com/ettcounter/common/sync/QuestLanScanner.kt), [MainViewModel.kt](../../common/src/main/java/com/ettcounter/common/ui/MainViewModel.kt), [QuestLanScanner.swift](../../ios/ETTCounter/ETTCounter/Sync/QuestLanScanner.swift), and [ETTCounterStore.swift](../../ios/ETTCounter/ETTCounter/Store/ETTCounterStore.swift).

---

## 1. Background & Design Goals

- **No IP displayed in ETT:** Recent versions of Eleven Table Tennis hide the Meta Quest's IP address in the in-app File Sharing UI, making manual IP entry error-prone for users.
- **Why subnet HTTP probing instead of mDNS/UDP broadcast:**
  - ETT's `FileShareManager` (`Server: Mono-HTTPAPI/1.0` on TCP port `8090`) does not advertise an mDNS/Bonjour service, and Quest OS does not reliably resolve `.local` hostnames across consumer routers.
  - On iOS, direct TCP/HTTP connections to local IPv4 addresses work with `NSAllowsLocalNetworking = true` and the standard Local Network permission (`NSLocalNetworkUsageDescription`), without requiring Apple's restricted multicast entitlement (`com.apple.developer.networking.multicast`).
- **Manual-only scanning (retry isolation):**
  - Scanning all hosts on every foreground resume or sync retry wastes time and battery when ETT is closed or the Quest is asleep.
  - Therefore, **all automatic syncs, pull-to-refresh gestures, and Retry actions only hit the saved endpoint**. Full-subnet discovery runs strictly on explicit user taps (**Find Meta Quest**, **Re-scan**, or **Re-scan Wi-Fi**).

---

## 2. Platform Endpoint Resolution Summary

| Platform | Discovery Behavior | Endpoint Storage | Default Port |
| --- | --- | --- | --- |
| **Meta Quest** | Fixed loopback (`http://127.0.0.1:8090`, `requiresRemoteQuestHost = false`); no LAN scan | N/A | `8090` |
| **Android** | `QuestLanScanner` (`OkHttpClient` + `NetworkInterface`) triggered manually | `QuestEndpointStore` (`quest_host_input` in DataStore) | `8090` |
| **iOS** | `QuestLanScanner` (`URLSession` + Darwin `getifaddrs`) triggered manually | `UserDefaults` (`quest_host_input`) | `8090` |

---

## 3. End-to-End Discovery Flow

```mermaid
flowchart TD
    Tap["User taps Find Meta Quest / Re-scan"] --> Guard{"Scan already<br/>in progress?"}
    Guard -- Yes --> Ignore["Ignore duplicate tap"]
    Guard -- No --> CancelSync["Cancel any active sync<br/>Set discoveryState = Scanning"]
    CancelSync --> Enum["LanSubnetCalculator.buildCandidateIps()"]
    Enum --> Empty{"Candidates<br/>empty?"}
    Empty -- Yes --> NoWifi["Return NoWifiNetwork<br/>(preserve saved IP)"]
    Empty -- No --> Platform{"Platform?"}
    Platform -- iOS --> Preflight["NWConnection permission gate on non-gateway IP<br/>(skipping .1/.254 router)"]
    Preflight --> Denied{"Permission<br/>status?"}
    Denied -- Denied --> LNDenied["Set localNetworkDenied<br/>Show Open Settings card"]
    Denied -- Prompt dismissed --> ReProbe["Fresh NWConnection re-probe"]
    ReProbe --> Denied
    Denied -- Granted --> Sweep["Bounded parallel sweep (max 32)<br/>Cancel remaining on first match or LAN denial"]
    Platform -- Android --> Sweep
    Sweep --> Match{"ETT host<br/>matched?"}
    Match -- Yes --> Found["Persist IP, clear dismissals,<br/>set Found, run syncNow()"]
    Match -- No --> NotFound["Return NotFound<br/>(preserve saved IP)"]
```

---

## 4. Subnet Candidate Enumeration (`LanSubnetCalculator`)

Both Android (`LanSubnetCalculator.readActiveLanInterfaces`) and iOS (`LanSubnetCalculator.readActiveLanInterfaces`) enumerate active non-loopback IPv4 interfaces and build an ordered list of probe targets in `buildCandidateIps(interfaces, priorityHost)`:

1. **Interface filtering & ranking:**
   - Excludes loopback, link-local (`169.254.x.x`), and virtual/cellular/VPN interfaces:
     - **Android:** skips prefixes `rmnet`, `ccmni`, `pdp`, `tun`, `tap`, `ppp`, `lo`; ranks `wlan`, `eth`, `ap`, `en`, `bridge` with RFC 1918 private IPv4 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`) first.
     - **iOS:** requires `IFF_UP | IFF_RUNNING` (excluding `IFF_LOOPBACK`), skips prefixes `pdp_ip`, `utun`, `ipsec`, `ppp`, `lo`, `awdl`, `llw`; ranks `en0` (then `en*`, `bridge*`, `ap*`) with RFC 1918 private IPv4 first.
   - Only interfaces with CIDR prefix lengths in `1..30` are considered. If no usable interface remains, discovery immediately returns `NoWifiNetwork`.
2. **Subnet clamping:**
   - Effective scan prefix length is clamped to `[24, 30]` (`max(prefixLength, 24)` capped at `30`).
   - Standard `/24` networks scan 254 host addresses (`.1`–`.254`), while wider masks (e.g., `/16` or `/22`) are clamped to the device's local `/24` block so a scan never stalls probing thousands of addresses.
   - Network address, broadcast address, and the device's own local IP(s) are excluded, and duplicates across interfaces are removed while preserving order.
3. **Priority host placement:**
   - If `priorityHost` (the previously saved IPv4 address) is a valid dotted-quad IPv4 literal present in the candidate list, it is moved to index `0` so previously paired setups probe their known IP first.

---

## 5. Probe Execution, Timeouts, and Early Cancellation

| Parameter | Android (`QuestLanScanner.kt`) | iOS (`QuestLanScanner.swift`) |
| --- | --- | --- |
| **HTTP client** | `OkHttpClient` (`retryOnConnectionFailure = false`) | Ephemeral `URLSession` (`sweepSession`) + direct `NWConnection` permission gate |
| **Permission gate** | Not needed (no LAN permission dialog) | Direct `NWConnection` to a non-gateway candidate (skipping `.1`/`.254`, e.g., `.2`) before sweeping |
| **Sweep timeouts** | `500ms` connect / `700ms` read / `1000ms` call | `1.2s` request / `1.5s` resource (`waitsForConnectivity = false`, `httpMaximumConnectionsPerHost = 2`) |
| **Max concurrency** | `32` (`Semaphore(32)` on `Dispatchers.IO`) | `32` (`TaskGroup` bounded sliding window) |
| **Early termination** | `CompletableDeferred` + `scanJob.cancel()` on first match | `group.cancelAll()` on first match or `localNetworkDenied` error |

### iOS Local Network Permission Handling

On iOS, default gateway/router IPs (such as `192.168.11.1`) are reachable even when Local Network permission is undecided or denied (`Path is satisfied`), so probing `.1` would bypass the Local Network prompt and let the subsequent 32-way `sweepSession` fail silently with `NSURLErrorDomain Code=-1009 (Local network prohibited)`.

To handle fresh installs cleanly in a single scan tap, `checkLocalNetworkPermission` in [QuestLanScanner.swift](../../ios/ETTCounter/ETTCounter/Sync/QuestLanScanner.swift) and `ETTCounterStore` coordinate as follows:

- Selects a non-gateway candidate (skipping `.1` and `.254`, e.g., `192.168.11.2`) and starts a direct `NWConnection` so iOS presents the **Local Network** prompt immediately without treating `.preparing` as granted.
- Until `hasPromptedLocalNetwork` is recorded as `true` (`expectSystemPrompt`), `checkLocalNetworkPermission` re-probes up to 5 windows (`1.8s` active denial window each, plus one unknown-state recheck on the first attempt, pausing indefinitely whenever `UIApplication.shared.applicationState != .active`) so SpringBoard alert presentation delays never flash `LocalNetworkDeniedCard` behind the dialog or prematurely trigger the HTTP sweep.
- `ETTCounterStore.onForeground()` preserves any in-flight `activeScanTask` (and existing `.localNetworkDenied` state) when returning to `.active` after dismissing the permission alert, rather than resetting to `.hostNotConfigured`.
- Immediately re-probes with a fresh `NWConnection` when the alert dismisses (`promptDismissed`): if **Allow** was tapped, it settles as `.granted` and proceeds into the 32-way sweep in the same tap; if **Don't Allow** was tapped, it returns `.localNetworkDenied` and surfaces `LocalNetworkDeniedCard` (**Open Settings** + **Retry**).
- Additionally inspects `sweepSession` errors via `LocalNetworkDiagnostics.isLocalNetworkDeniedError` so any `Local network prohibited` (`-1009`) error during sweeping immediately stops the scan and surfaces `.localNetworkDenied`.

---

## 6. ETT `FileShareManager` Fingerprinting

To avoid connecting to unrelated LAN services listening on port `8090`, each responding host is verified via `isEttFileShareHost(host, port)`:

1. Send `GET http://<host>:8090/getListing?path=logs`.
2. Classify the HTTP response:
   - **`200–299` with JSON object containing `"output"` array** (matching ETT's `{"output": [...]}` schema) → **Match** (`ValidEttJson`).
   - **`404` with `Server` header containing `Mono-HTTPAPI`** (case-insensitive) → **Match** (`NotFoundWithMonoHeader`). ETT returns `404` when File Sharing is enabled before any `logs/` directory exists.
   - **`404` without `Mono-HTTPAPI` header** (`NotFoundGeneric`) → send fallback `GET http://<host>:8090/getListing?path=`; accept only if it returns `200–299` with an `"output"` JSON array or `404` with `Mono-HTTPAPI`.
   - **Any other status, HTML/arbitrary JSON, or I/O error** → **Unmatched**.

---

## 7. State Machine & Lifecycle Rules

### Discovery States (`QuestDiscoveryState`)

| State | Trigger | UI Representation |
| --- | --- | --- |
| `Idle` | Initial state, after background cancellation, or after `clearAllHistory()` | **Find Meta Quest** (if unconfigured) or **Re-scan Wi-Fi** (if saved) |
| `Scanning` | Explicit user tap on **Find Meta Quest**, **Re-scan**, or **Re-scan Wi-Fi** | Disabled button (**Scanning Wi-Fi…**) or top banner (**Scanning Wi-Fi for Meta Quest…**) |
| `Found(endpointDisplay)` | Probe confirms an ETT `FileShareManager` host | Saves IP, closes onboarding/Settings modal, clears dismissals, triggers `syncNow()` |
| `NotFound` | Scan finished with no matching host | Inline error message (`discovery_not_found`); button updates to **Re-scan** |
| `NoWifiNetwork` | No active LAN IPv4 interface available | Inline error message (`discovery_no_wifi`); button updates to **Re-scan** |
| `LocalNetworkDenied` *(iOS)* | Local Network permission denied during preflight | Switches to `LocalNetworkDeniedCard` (`Open Settings` + `Retry`) |

### Strict Invariants

1. **No scan on retry or resume:** `onForeground()`, `syncNow()`, `refreshNow()`, and **Retry** never call `scanForQuest()`.
2. **Preserve existing saved IP on failed re-scan:** If a user taps **Re-scan** or **Re-scan Wi-Fi** while Quest/ETT is temporarily offline (`NotFound` / `NoWifiNetwork` / `LocalNetworkDenied`), the previously saved `questHostInput` is **kept intact** so tapping **Retry** later still works once ETT is reopened.
3. **Cancellation on lifecycle changes:** `onBackground()` and `clearAllHistory()` cancel any active scan job/task and reset `Scanning` back to `Idle` so buttons are never left disabled on return.
4. **Migration compatibility:** Existing installations upgrading with a stored `quest_host_input` continue syncing immediately using the persisted endpoint without forcing a scan.
