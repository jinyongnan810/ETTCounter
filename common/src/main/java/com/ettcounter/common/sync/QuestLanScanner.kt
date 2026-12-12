package com.ettcounter.common.sync

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.TimeUnit

// UI state describing the latest manual Wi-Fi scan for a Meta Quest ETT server.
sealed interface QuestDiscoveryState {
    // No manual scan has been run in this session (or state was reset).
    data object Idle : QuestDiscoveryState

    // A manual local Wi-Fi scan is currently probing port 8090 hosts.
    data object Scanning : QuestDiscoveryState

    // A manual scan discovered and saved a Quest endpoint.
    data class Found(val endpointDisplay: String) : QuestDiscoveryState

    // A manual scan finished without finding an active ETT FileShareManager server.
    data object NotFound : QuestDiscoveryState

    // The device has no active Wi-Fi / LAN IPv4 interface to scan.
    data object NoWifiNetwork : QuestDiscoveryState
}

// Outcome returned by QuestLanScanner after probing the local subnet.
sealed interface QuestDiscoveryResult {
    // An ETT FileShareManager host IP responded with a valid fingerprint.
    data class Found(val hostIp: String) : QuestDiscoveryResult

    // No host on the local subnet answered with an ETT FileShareManager fingerprint.
    data object NotFound : QuestDiscoveryResult

    // No usable non-loopback LAN IPv4 interface was available.
    data object NoWifiNetwork : QuestDiscoveryResult
}

// Snapshot of a local IPv4 network interface address and subnet prefix length.
data class LanInterfaceAddress(
    // System interface name (e.g., wlan0, eth0).
    val interfaceName: String,
    // 4-byte IPv4 address in network byte order.
    val ipBytes: ByteArray,
    // CIDR subnet prefix length (0..32).
    val prefixLength: Int
) {
    // Compares value equality by interface name, IPv4 bytes, and prefix length.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LanInterfaceAddress) return false
        return interfaceName == other.interfaceName &&
            ipBytes.contentEquals(other.ipBytes) &&
            prefixLength == other.prefixLength
    }

    // Computes a hash code consistent with content-based IPv4 byte comparison.
    override fun hashCode(): Int {
        var result = interfaceName.hashCode()
        result = 31 * result + ipBytes.contentHashCode()
        result = 31 * result + prefixLength
        return result
    }
}

// Computes deduplicated, prioritized IPv4 host candidates from local LAN interfaces.
object LanSubnetCalculator {
    // Cellular, VPN, and tunnel interface prefixes excluded from LAN scanning.
    private val ignoredInterfacePrefixes = listOf("rmnet", "ccmni", "pdp", "tun", "tap", "ppp", "lo")
    // Preferred wireless/wired LAN interface prefixes scanned first.
    private val preferredInterfacePrefixes = listOf("wlan", "eth", "ap", "en", "bridge")

    // Builds an ordered, deduplicated list of candidate IPv4 hosts from active LAN interfaces.
    fun buildCandidateIps(
        interfaces: List<LanInterfaceAddress>,
        priorityHost: String? = null
    ): List<String> {
        // Step 1: Filter out invalid, cellular/VPN, or non-private IPv4 interfaces and rank Wi-Fi first.
        val validLan = interfaces
            .filter { it.ipBytes.size == 4 && it.prefixLength in 1..30 }
            .filterNot { iface ->
                val lower = iface.interfaceName.lowercase()
                ignoredInterfacePrefixes.any { lower.startsWith(it) }
            }
            .sortedBy { iface ->
                val lower = iface.interfaceName.lowercase()
                val isPrivate = isPrivateIpv4(iface.ipBytes)
                val isPreferred = preferredInterfacePrefixes.any { lower.startsWith(it) }
                when {
                    isPreferred && isPrivate -> 0
                    isPrivate -> 1
                    isPreferred -> 2
                    else -> 3
                }
            }

        if (validLan.isEmpty()) {
            return emptyList()
        }

        // Step 2: Enumerate subnet hosts per interface, clamping wider masks to /24 (max 254 hosts).
        val candidates = LinkedHashSet<String>()
        val localIps = validLan.mapTo(HashSet()) { formatIpv4(it.ipBytes) }

        for (iface in validLan) {
            val localInt = bytesToInt(iface.ipBytes)
            val clampedPrefix = iface.prefixLength.coerceAtLeast(24).coerceAtMost(30)
            val hostBits = 32 - clampedPrefix
            val hostMask = (1 shl hostBits) - 1
            val networkInt = localInt and hostMask.inv()
            val broadcastInt = networkInt or hostMask

            for (addr in (networkInt + 1) until broadcastInt) {
                if (addr == localInt) continue
                val candidate = intToIpv4(addr)
                if (candidate !in localIps) {
                    candidates.add(candidate)
                }
            }
        }

        // Step 3: Place an already-known valid IPv4 address first if present in the candidate set.
        val normalizedPriority = priorityHost?.trim()?.takeIf { isBareIpv4(it) }
        if (normalizedPriority != null && candidates.remove(normalizedPriority)) {
            return listOf(normalizedPriority) + candidates
        }
        return candidates.toList()
    }

    // Collects active non-loopback IPv4 interface addresses from the local Android host.
    fun readActiveLanInterfaces(): List<LanInterfaceAddress> {
        val result = mutableListOf<LanInterfaceAddress>()
        val netInterfaces = runCatching { NetworkInterface.getNetworkInterfaces() }.getOrNull() ?: return emptyList()
        while (netInterfaces.hasMoreElements()) {
            val netIf = netInterfaces.nextElement()
            val isUp = runCatching { netIf.isUp && !netIf.isLoopback && !netIf.isVirtual }.getOrDefault(false)
            if (!isUp) continue
            for (ifAddr in netIf.interfaceAddresses) {
                val ipv4 = ifAddr.address as? Inet4Address ?: continue
                if (ipv4.isLoopbackAddress || ipv4.isLinkLocalAddress) continue
                val prefix = ifAddr.networkPrefixLength.toInt()
                if (prefix in 1..30) {
                    result.add(
                        LanInterfaceAddress(
                            interfaceName = netIf.name.orEmpty(),
                            ipBytes = ipv4.address,
                            prefixLength = prefix
                        )
                    )
                }
            }
        }
        return result
    }

    // Returns true if the 4-byte IPv4 address falls inside RFC 1918 private address space.
    private fun isPrivateIpv4(bytes: ByteArray): Boolean {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        return b0 == 10 ||
            (b0 == 172 && b1 in 16..31) ||
            (b0 == 192 && b1 == 168)
    }

    // Checks whether a string is a bare dotted-quad IPv4 literal.
    private fun isBareIpv4(host: String): Boolean {
        val parts = host.split('.')
        if (parts.size != 4) return false
        return parts.all { part ->
            val num = part.toIntOrNull() ?: return@all false
            num in 0..255 && (part.length == 1 || !part.startsWith('0'))
        }
    }

    // Packs 4 network-order IPv4 bytes into a 32-bit integer.
    private fun bytesToInt(bytes: ByteArray): Int =
        ((bytes[0].toInt() and 0xFF) shl 24) or
            ((bytes[1].toInt() and 0xFF) shl 16) or
            ((bytes[2].toInt() and 0xFF) shl 8) or
            (bytes[3].toInt() and 0xFF)

    // Formats a 4-byte IPv4 address as dotted-quad text.
    private fun formatIpv4(bytes: ByteArray): String =
        "${bytes[0].toInt() and 0xFF}.${bytes[1].toInt() and 0xFF}.${bytes[2].toInt() and 0xFF}.${bytes[3].toInt() and 0xFF}"

    // Formats a 32-bit IPv4 integer as dotted-quad text.
    private fun intToIpv4(ip: Int): String =
        "${(ip ushr 24) and 0xFF}.${(ip ushr 16) and 0xFF}.${(ip ushr 8) and 0xFF}.${ip and 0xFF}"
}

// Manually scans the local Wi-Fi IPv4 subnet on port 8090 for an ETT FileShareManager server.
class QuestLanScanner(
    // Short-timeout OkHttpClient configured for fast parallel LAN probing.
    private val client: OkHttpClient = defaultProbeClient(),
    // Provider returning active local IPv4 interfaces for subnet enumeration.
    private val interfacesProvider: () -> List<LanInterfaceAddress> = LanSubnetCalculator::readActiveLanInterfaces,
    // Maximum number of concurrent host probes during a subnet scan.
    private val maxConcurrency: Int = DEFAULT_CONCURRENCY
) {
    // Scans the local Wi-Fi subnet once and returns the first verified ETT FileShareManager IP.
    suspend fun discoverQuest(
        port: Int = QuestEndpointFormatter.DEFAULT_ETT_PORT,
        priorityHost: String? = null
    ): QuestDiscoveryResult = withContext(Dispatchers.IO) {
        val candidates = LanSubnetCalculator.buildCandidateIps(
            interfaces = interfacesProvider(),
            priorityHost = priorityHost
        )
        if (candidates.isEmpty()) {
            Log.i(TAG, "Quest LAN scan aborted: no active Wi-Fi/LAN IPv4 interface")
            return@withContext QuestDiscoveryResult.NoWifiNetwork
        }
        Log.i(
            TAG,
            "Starting Quest LAN scan across ${candidates.size} IP(s) on port $port (priority=${priorityHost?.ifBlank { null } ?: "none"})"
        )
        discoverFromHosts(candidates = candidates, port = port)
    }

    // Probes an explicit list of candidate hosts in bounded parallel batches, cancelling once found.
    suspend fun discoverFromHosts(
        candidates: List<String>,
        port: Int = QuestEndpointFormatter.DEFAULT_ETT_PORT
    ): QuestDiscoveryResult = withContext(Dispatchers.IO) {
        if (candidates.isEmpty()) {
            return@withContext QuestDiscoveryResult.NotFound
        }

        // Step 1: Prepare bounded concurrency and a shared first-match completion gate.
        val semaphore = Semaphore(maxConcurrency.coerceAtLeast(1))
        val winner = CompletableDeferred<String?>()

        // Step 2: Launch worker coroutines and cancel remaining probes immediately when a Quest responds.
        coroutineScope {
            val scanJob = launch {
                val jobs = candidates.map { host ->
                    async {
                        semaphore.withPermit {
                            currentCoroutineContext().ensureActive()
                            if (winner.isCompleted) return@withPermit
                            Log.i(TAG, "Scanning Quest IP: $host:$port")
                            if (isEttFileShareHost(host, port)) {
                                winner.complete(host)
                            }
                        }
                    }
                }
                jobs.awaitAll()
                winner.complete(null)
            }

            val foundHost = winner.await()
            if (foundHost != null) {
                scanJob.cancel()
                Log.i(TAG, "Quest ETT server found at $foundHost:$port")
                return@coroutineScope QuestDiscoveryResult.Found(foundHost)
            }
            Log.i(TAG, "Quest LAN scan finished: no ETT server found across ${candidates.size} IP(s)")
            QuestDiscoveryResult.NotFound
        }
    }

    // Fingerprints a single host:port by querying ETT FileShareManager's `/getListing` endpoints.
    internal suspend fun isEttFileShareHost(host: String, port: Int): Boolean {
        val logsListing = probeListingUrl("http://$host:$port/getListing?path=logs")
        when (logsListing) {
            ProbeResponse.ValidEttJson -> return true
            ProbeResponse.NotFoundWithMonoHeader -> return true
            ProbeResponse.NotFoundGeneric -> {
                val rootListing = probeListingUrl("http://$host:$port/getListing?path=")
                return rootListing == ProbeResponse.ValidEttJson ||
                    rootListing == ProbeResponse.NotFoundWithMonoHeader
            }
            ProbeResponse.Unmatched -> return false
        }
    }

    // Executes a single cancellable HTTP GET probe and classifies the ETT server fingerprint.
    private suspend fun probeListingUrl(url: String): ProbeResponse {
        currentCoroutineContext().ensureActive()
        val request = Request.Builder().url(url).get().build()
        val call = client.newCall(request)
        val completionHandle = currentCoroutineContext()[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                call.cancel()
            }
        }
        return try {
            call.execute().use { response ->
                val serverHeader = response.header("Server").orEmpty()
                when {
                    response.isSuccessful -> {
                        val body = response.body?.string().orEmpty()
                        if (isEttListingPayload(body)) {
                            ProbeResponse.ValidEttJson
                        } else {
                            ProbeResponse.Unmatched
                        }
                    }
                    response.code == 404 -> {
                        if (serverHeader.contains("Mono-HTTPAPI", ignoreCase = true)) {
                            ProbeResponse.NotFoundWithMonoHeader
                        } else {
                            ProbeResponse.NotFoundGeneric
                        }
                    }
                    else -> ProbeResponse.Unmatched
                }
            }
        } catch (ce: CancellationException) {
            call.cancel()
            throw ce
        } catch (_: IOException) {
            ProbeResponse.Unmatched
        } finally {
            completionHandle?.dispose()
        }
    }

    // Verifies that an HTTP 200 body matches ETT FileShareManager's `{"output": [...]}` JSON schema.
    private fun isEttListingPayload(body: String): Boolean {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return false
        return root.optJSONArray("output") != null
    }

    // Internal classification of a single `/getListing` HTTP probe response.
    private enum class ProbeResponse {
        ValidEttJson,
        NotFoundWithMonoHeader,
        NotFoundGeneric,
        Unmatched
    }

    companion object {
        // Logcat tag for Quest LAN discovery diagnostics.
        private const val TAG = "QuestLanScanner"
        // TCP connect timeout per LAN IP probe in milliseconds.
        private const val DEFAULT_CONNECT_TIMEOUT_MS = 500L
        // Socket read timeout per LAN IP probe in milliseconds.
        private const val DEFAULT_READ_TIMEOUT_MS = 700L
        // Overall call timeout per LAN IP probe in milliseconds.
        private const val DEFAULT_CALL_TIMEOUT_MS = 1000L
        // Maximum parallel HTTP probes during a manual subnet scan.
        private const val DEFAULT_CONCURRENCY = 32

        // Builds the default short-timeout OkHttpClient used for local subnet probing.
        fun defaultProbeClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(DEFAULT_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .readTimeout(DEFAULT_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .callTimeout(DEFAULT_CALL_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }
}
