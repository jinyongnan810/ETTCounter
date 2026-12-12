package com.ettcounter.common.sync

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.TimeUnit

// Unit tests verifying LAN subnet enumeration, priority ordering, and ETT FileShareManager fingerprinting.
class QuestLanScannerTest {

    @Test
    fun `buildCandidateIps excludes cellular and vpn interfaces and prioritizes wlan`() {
        val interfaces = listOf(
            LanInterfaceAddress("rmnet_data0", byteArrayOf(10, 20, 30, 40), 24),
            LanInterfaceAddress("tun0", byteArrayOf(10, 8, 0, 2), 24),
            LanInterfaceAddress("eth0", byteArrayOf(10, 0, 0, 5), 29),
            LanInterfaceAddress("wlan0", byteArrayOf(192.toByte(), 168.toByte(), 1, 10), 24)
        )

        val candidates = LanSubnetCalculator.buildCandidateIps(
            interfaces = interfaces,
            priorityHost = "192.168.1.45"
        )

        // Priority host comes first, followed by remaining wlan0 /24 hosts (excluding .10) then eth0 /29 hosts.
        assertEquals("192.168.1.45", candidates.first())
        assertFalse(candidates.contains("192.168.1.10"))
        assertFalse(candidates.contains("192.168.1.0"))
        assertFalse(candidates.contains("192.168.1.255"))
        assertFalse(candidates.any { it.startsWith("10.20.30.") })
        assertFalse(candidates.any { it.startsWith("10.8.0.") })
        assertTrue(candidates.contains("10.0.0.1"))
        assertFalse(candidates.contains("10.0.0.5"))
        assertEquals(253 + 5, candidates.size)
    }

    @Test
    fun `buildCandidateIps clamps wide masks to 24-bit host range`() {
        val interfaces = listOf(
            LanInterfaceAddress("wlan0", byteArrayOf(172.toByte(), 16, 42, 7), 16)
        )

        val candidates = LanSubnetCalculator.buildCandidateIps(interfaces)

        assertEquals(253, candidates.size)
        assertTrue(candidates.contains("172.16.42.1"))
        assertTrue(candidates.contains("172.16.42.254"))
        assertFalse(candidates.contains("172.16.42.7"))
    }

    @Test
    fun `discoverQuest returns NoWifiNetwork when no LAN interface is active`() = runTest {
        val scanner = QuestLanScanner(interfacesProvider = { emptyList() })
        val result = scanner.discoverQuest()
        assertEquals(QuestDiscoveryResult.NoWifiNetwork, result)
    }

    @Test
    fun `discoverFromHosts finds ETT server returning output JSON`() = runTest {
        val server = MockWebServer()
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"output":[]}"""))
            val scanner = QuestLanScanner(client = fastLocalClient())
            val result = scanner.discoverFromHosts(listOf("127.0.0.1"), port = server.port)
            assertEquals(QuestDiscoveryResult.Found("127.0.0.1"), result)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `isEttFileShareHost accepts 404 with Mono-HTTPAPI header or valid root listing`() = runTest {
        val monoServer = MockWebServer()
        monoServer.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            monoServer.enqueue(
                MockResponse()
                    .setResponseCode(404)
                    .addHeader("Server", "Mono-HTTPAPI/1.0")
            )
            val scanner = QuestLanScanner(client = fastLocalClient())
            assertTrue(scanner.isEttFileShareHost("127.0.0.1", monoServer.port))
        } finally {
            monoServer.shutdown()
        }

        val rootFallbackServer = MockWebServer()
        rootFallbackServer.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return when (request.path) {
                    "/getListing?path=logs" -> MockResponse().setResponseCode(404)
                    "/getListing?path=" -> MockResponse().setResponseCode(200).setBody("""{"output":[{"name":"logs","type":"dir"}]}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        rootFallbackServer.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val scanner = QuestLanScanner(client = fastLocalClient())
            assertTrue(scanner.isEttFileShareHost("127.0.0.1", rootFallbackServer.port))
        } finally {
            rootFallbackServer.shutdown()
        }
    }

    @Test
    fun `isEttFileShareHost rejects non-ETT HTTP servers`() = runTest {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return MockResponse().setResponseCode(200).setBody("""{"hello":"world"}""")
            }
        }
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        try {
            val scanner = QuestLanScanner(client = fastLocalClient())
            assertFalse(scanner.isEttFileShareHost("127.0.0.1", server.port))
        } finally {
            server.shutdown()
        }
    }

    private fun fastLocalClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(500, TimeUnit.MILLISECONDS)
        .readTimeout(500, TimeUnit.MILLISECONDS)
        .callTimeout(1000, TimeUnit.MILLISECONDS)
        .build()
}
