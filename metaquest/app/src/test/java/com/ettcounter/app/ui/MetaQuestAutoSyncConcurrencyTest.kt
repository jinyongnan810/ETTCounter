package com.ettcounter.app.ui

import android.os.Looper
import com.ettcounter.common.CommonEttCounterApplication
import com.ettcounter.common.model.ServerConnectionState
import com.ettcounter.common.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

// Robolectric concurrency tests for MetaQuest 15-second auto-sync, overlap skipping, backgrounding, and toggle-off.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = MetaQuestAutoSyncConcurrencyTest.TestQuestApplication::class)
class MetaQuestAutoSyncConcurrencyTest {

    // Test Application pointing local MetaQuest sync requests at a per-test MockWebServer.
    class TestQuestApplication : CommonEttCounterApplication(requiresRemoteQuestHost = false) {
        @Volatile
        var testBaseUrl: String? = null

        override fun resolveActiveBaseUrl(): String? = testBaseUrl ?: super.resolveActiveBaseUrl()
    }

    private lateinit var app: TestQuestApplication
    private lateinit var server: MockWebServer
    private lateinit var viewModel: MainViewModel
    private val listingCount = AtomicInteger(0)

    @Before
    fun setup() {
        app = RuntimeEnvironment.getApplication() as TestQuestApplication
        server = MockWebServer()
        server.start()
        app.testBaseUrl = server.url("/").toString()
        listingCount.set(0)
        viewModel = MainViewModel(app, autoSyncIntervalMs = 60L)
    }

    @After
    fun tearDown() {
        viewModel.onBackground()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        app.testBaseUrl = null
        server.shutdown()
    }

    // Verifies auto-sync ticks skip when a manual sync is already in flight instead of overlapping.
    @Test
    fun autoSyncSkipsWhileManualSyncIsInProgress() {
        val requestStarted = CountDownLatch(1)
        val allowResponse = CountDownLatch(1)
        configureMockServer(onListing = {
            listingCount.incrementAndGet()
            requestStarted.countDown()
            allowResponse.await(5, TimeUnit.SECONDS)
        })

        viewModel.setAutoSyncEnabled(true)
        viewModel.onForeground()
        pumpLooperUntil(message = { "Initial foreground sync did not start" }) {
            requestStarted.count == 0L
        }
        assertTrue(viewModel.isSyncing.value)

        // Advance past multiple 60ms auto-sync intervals while the manual sync is still blocked.
        pumpLooperFor(240L)
        assertEquals("Auto-sync must skip while manual sync is running", 1, listingCount.get())

        allowResponse.countDown()
        pumpLooperUntil(
            message = { "Sync did not settle: isSyncing=${viewModel.isSyncing.value}, state=${viewModel.connectionState.value}" }
        ) {
            !viewModel.isSyncing.value && viewModel.connectionState.value is ServerConnectionState.Synced
        }

        // Once idle, subsequent auto-sync ticks run quietly without setting isSyncing.
        pumpLooperUntil(message = { "Auto-sync did not tick after manual sync finished (count=${listingCount.get()})" }) {
            listingCount.get() >= 2
        }
        assertFalse(viewModel.isSyncing.value)
    }

    // Verifies onBackground cancels both the auto-sync timer and any in-flight quiet sync, and stops further ticks.
    @Test
    fun backgroundCancelsAutoSyncLoopAndInFlightQuietSync() {
        val secondRequestStarted = CountDownLatch(1)
        val blockSecondRequest = CountDownLatch(1)
        configureMockServer(onListing = {
            val count = listingCount.incrementAndGet()
            if (count == 2) {
                secondRequestStarted.countDown()
                blockSecondRequest.await(5, TimeUnit.SECONDS)
            }
        })

        viewModel.setAutoSyncEnabled(true)
        viewModel.onForeground()
        pumpLooperUntil(message = { "Quiet auto-sync did not start (count=${listingCount.get()})" }) {
            secondRequestStarted.count == 0L
        }

        viewModel.onBackground()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val countAtBackground = listingCount.get()

        pumpLooperFor(240L)
        assertEquals("No auto-syncs should run while in background", countAtBackground, listingCount.get())
        assertFalse(viewModel.isSyncing.value)
        blockSecondRequest.countDown()

        // Returning to foreground resumes syncing cleanly.
        viewModel.onForeground()
        pumpLooperUntil(message = { "Sync did not resume on foreground (count=${listingCount.get()})" }) {
            listingCount.get() > countAtBackground
        }
    }

    // Verifies disabling auto-sync cancels an in-flight quiet sync and stops further ticks, without cancelling manual syncs.
    @Test
    fun disablingAutoSyncStopsQuietSyncButPreservesManualSync() {
        val quietStarted = CountDownLatch(1)
        val blockQuiet = CountDownLatch(1)
        configureMockServer(onListing = {
            val count = listingCount.incrementAndGet()
            if (count == 2) {
                quietStarted.countDown()
                blockQuiet.await(5, TimeUnit.SECONDS)
            }
        })

        viewModel.setAutoSyncEnabled(true)
        viewModel.onForeground()
        pumpLooperUntil(message = { "Quiet auto-sync did not start (count=${listingCount.get()})" }) {
            quietStarted.count == 0L
        }

        // Turning auto-sync off mid-quiet-sync stops future ticks and cancels the quiet sync.
        viewModel.setAutoSyncEnabled(false)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        blockQuiet.countDown()
        val countAfterDisable = listingCount.get()
        pumpLooperFor(240L)
        assertEquals("No further auto-syncs should fire after disabling", countAfterDisable, listingCount.get())
        assertFalse(viewModel.autoSyncEnabled.value)

        // Wait until the cancelled job fully unwinds before starting the manual test.
        pumpLooperFor(40L)

        // Now enable auto-sync, start a slow manual sync, and disable auto-sync while the manual sync is running.
        val manualStarted = CountDownLatch(1)
        val allowManualFinish = CountDownLatch(1)
        configureMockServer(onListing = {
            listingCount.incrementAndGet()
            manualStarted.countDown()
            allowManualFinish.await(5, TimeUnit.SECONDS)
        })
        viewModel.setAutoSyncEnabled(true)
        viewModel.syncNow()
        pumpLooperUntil(message = { "Manual sync did not start" }) {
            manualStarted.count == 0L
        }

        viewModel.setAutoSyncEnabled(false)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue("Manual sync must not be cancelled when disabling auto-sync", viewModel.isSyncing.value)

        allowManualFinish.countDown()
        pumpLooperUntil(message = { "Manual sync did not finish" }) {
            !viewModel.isSyncing.value
        }
    }

    // Verifies rapid ON/OFF toggling converges to the final value in both StateFlow and DataStore.
    @Test
    fun rapidToggleConvergesInStateFlowAndDataStore() = runBlocking {
        configureMockServer(onListing = { listingCount.incrementAndGet() })
        viewModel.setAutoSyncEnabled(true)
        viewModel.setAutoSyncEnabled(false)
        viewModel.setAutoSyncEnabled(true)
        viewModel.setAutoSyncEnabled(false)

        assertFalse(viewModel.autoSyncEnabled.value)
        pumpLooperUntil(message = { "DataStore did not converge to false" }) {
            runBlocking(Dispatchers.IO) { !app.endpointStore.autoSyncEnabledFlow.first() }
        }
        assertFalse(app.endpointStore.autoSyncEnabledFlow.first())
    }

    private fun configureMockServer(onListing: () -> Unit) {
        val fileName = "ALL-12.02.2026.7.20.40.PM.log"
        val content = """
            [12/02/2026 19:20:40]Beginning of log "ALL" Full filename: $fileName -- application version -- 0.444.2
            [12/02/2026 19:24:08][207231,23639][RoomPosition]calling MoveUserIntoPosition(TableSideA)
            [12/02/2026 19:24:15][214430,24483][MPMatch]Sending ball hit to opponent: p:(0.35,0.95,-1.50)  v:(0.0,1.9,6.0)  r:(8000,0,0)
        """.trimIndent() + "\n"
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path ?: ""
                return when {
                    path == "/getListing?path=logs" -> {
                        onListing()
                        MockResponse().setResponseCode(200).setBody(
                            """{"output":[{"name":"$fileName","path":"logs/$fileName","type":"file","size":"${content.toByteArray().size}"}]}"""
                        )
                    }
                    path.startsWith("/downloadFile?path=") -> MockResponse().setResponseCode(200).setBody(content)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
    }

    private fun pumpLooperFor(durationMs: Long) {
        val steps = (durationMs / 15L).toInt().coerceAtLeast(1)
        repeat(steps) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(15, TimeUnit.MILLISECONDS)
            Thread.sleep(15)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun pumpLooperUntil(
        timeoutMs: Long = 3_000L,
        message: () -> String = { "Condition not met within ${timeoutMs}ms" },
        predicate: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(15, TimeUnit.MILLISECONDS)
            if (predicate()) return
            Thread.sleep(15)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertTrue(message(), predicate())
    }
}
