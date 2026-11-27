package com.ettcounter.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.ettcounter.app.EttCounterApplication
import com.ettcounter.app.MainActivity
import com.ettcounter.app.R
import com.ettcounter.app.audio.FeedbackEngine
import com.ettcounter.app.model.LiveSessionSnapshot
import com.ettcounter.app.model.ServerConnectionState
import com.ettcounter.app.model.Wing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Singleton controller exposing live session state and commands to control monitoring service.
object MonitoringController {
    // Backing mutable state flow for the active live monitoring snapshot.
    private val _liveSnapshot = MutableStateFlow(LiveSessionSnapshot())
    // Read-only state flow observed by the UI to display live shot counts and connection status.
    val liveSnapshot: StateFlow<LiveSessionSnapshot> = _liveSnapshot.asStateFlow()

    // Atomically transforms the current live session snapshot.
    internal fun updateSnapshot(transform: (LiveSessionSnapshot) -> LiveSessionSnapshot) {
        _liveSnapshot.update(transform)
    }

    // Starts the foreground monitoring service to continuously poll ETT logs.
    fun startMonitoring(context: Context) {
        val intent = Intent(context, EttCounterMonitoringService::class.java).apply {
            action = EttCounterMonitoringService.ACTION_START
        }
        context.startForegroundService(intent)
    }

    // Requests the foreground monitoring service to stop polling and shut down.
    fun stopMonitoring(context: Context) {
        val intent = Intent(context, EttCounterMonitoringService::class.java).apply {
            action = EttCounterMonitoringService.ACTION_STOP
        }
        context.startService(intent)
    }

    // Triggers a one-off log synchronization pass via the monitoring service.
    fun syncOnceNow(context: Context) {
        val intent = Intent(context, EttCounterMonitoringService::class.java).apply {
            action = EttCounterMonitoringService.ACTION_SYNC_ONCE
        }
        context.startService(intent)
    }

    // Resets the in-memory live session counters without deleting persisted database history.
    fun resetLiveSession() {
        _liveSnapshot.update {
            it.copy(
                forehandCount = 0,
                backhandCount = 0,
                middleCount = 0,
                serveCount = 0,
                topspinCount = 0,
                chopCount = 0,
                flatCount = 0,
                currentRallyStreak = 0,
                bestRallyStreak = 0,
                lastShotWing = null,
                lastShotSpeedMps = null,
                lastShotSpinRevPerSec = null,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }
    }
}

// Foreground Android service that polls ETT logs, updates live counters, and plays audio cues.
class EttCounterMonitoringService : Service() {

    // Background IO coroutine scope for log polling loops.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Active coroutine job running the periodic sync polling loop, if monitoring.
    private var pollJob: Job? = null
    // Audio engine used to play chimes and TTS milestone announcements.
    private lateinit var feedbackEngine: FeedbackEngine

    // Initializes the audio feedback engine and registers the notification channel.
    override fun onCreate() {
        super.onCreate()
        feedbackEngine = FeedbackEngine(this)
        ensureNotificationChannel()
    }

    // Handles start, stop, and single-sync intent actions sent to the service.
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopPolling()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SYNC_ONCE -> {
                scope.launch { performSingleSync() }
                return START_NOT_STICKY
            }
            else -> {
                startForegroundWithNotification()
                startPolling()
                return START_STICKY
            }
        }
    }

    // Promotes the service to foreground with a persistent status notification.
    private fun startForegroundWithNotification() {
        val notification = buildNotification(MonitoringController.liveSnapshot.value)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    // Launches the continuous polling coroutine if not already active.
    private fun startPolling() {
        if (pollJob?.isActive == true) return
        MonitoringController.updateSnapshot { it.copy(isMonitoring = true) }

        pollJob = scope.launch {
            while (isActive) {
                val nextDelayMs = performSingleSync()
                delay(nextDelayMs)
            }
        }
    }

    // Cancels the active polling loop and resets monitoring state to Idle.
    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
        MonitoringController.updateSnapshot {
            it.copy(isMonitoring = false, connectionState = ServerConnectionState.Idle)
        }
    }

    // Executes one sync cycle, updates live counters/audio/notification, and returns next delay.
    private suspend fun performSingleSync(): Long {
        val app = application as EttCounterApplication
        val prefs = app.currentPreferences()
        val result = app.syncManager.syncOnce()

        var milestoneHit: Triple<Int, Int, Int>? = null
        var chimeWing: Wing? = null

        MonitoringController.updateSnapshot { prev ->
            var fh = prev.forehandCount
            var bh = prev.backhandCount
            var mid = prev.middleCount
            var srv = prev.serveCount
            var top = prev.topspinCount
            var chop = prev.chopCount
            var flat = prev.flatCount
            var lastWing = prev.lastShotWing
            var lastSpeed = prev.lastShotSpeedMps
            var lastSpin = prev.lastShotSpinRevPerSec

            if (result.isLiveTailEvents) {
                for (shot in result.newlyIngestedShots) {
                    val wing = runCatching { Wing.valueOf(shot.wing) }.getOrDefault(Wing.MIDDLE)
                    if (shot.isServe && prefs.countServesSeparately) {
                        srv += 1
                    } else {
                        if (shot.isServe) srv += 1
                        when (wing) {
                            Wing.FOREHAND -> fh += 1
                            Wing.BACKHAND -> bh += 1
                            Wing.MIDDLE -> mid += 1
                        }
                        when (shot.spinType) {
                            "TOPSPIN" -> top += 1
                            "CHOP" -> chop += 1
                            else -> flat += 1
                        }
                    }
                    lastWing = wing
                    lastSpeed = shot.speedMps
                    lastSpin = shot.totalRevPerSec
                    chimeWing = wing

                    val newTotal = fh + bh + mid
                    if (prefs.ttsMilestoneInterval > 0 && newTotal > 0 && newTotal % prefs.ttsMilestoneInterval == 0 && !shot.isServe) {
                        milestoneHit = Triple(newTotal, fh, bh)
                    }
                }
            }

            prev.copy(
                connectionState = result.connectionState,
                forehandCount = fh,
                backhandCount = bh,
                middleCount = mid,
                serveCount = srv,
                topspinCount = top,
                chopCount = chop,
                flatCount = flat,
                currentRallyStreak = result.latestRallyStreak,
                bestRallyStreak = maxOf(prev.bestRallyStreak, result.latestBestRallyStreak),
                currentOpponent = result.latestOpponent,
                currentOpponentElo = result.latestOpponentElo,
                lastShotWing = lastWing,
                lastShotSpeedMps = lastSpeed,
                lastShotSpinRevPerSec = lastSpin,
                lastUpdatedMs = System.currentTimeMillis()
            )
        }

        if (prefs.playShotChimes && chimeWing != null) {
            feedbackEngine.playShotChime(chimeWing!!)
        }
        milestoneHit?.let { (total, fh, bh) ->
            feedbackEngine.announceMilestone(total, fh, bh)
        }

        if (MonitoringController.liveSnapshot.value.isMonitoring) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildNotification(MonitoringController.liveSnapshot.value))
        }

        return when (result.connectionState) {
            is ServerConnectionState.Tailing -> 500L
            is ServerConnectionState.Backfilling -> 100L
            else -> 1500L
        }
    }

    // Creates the low-importance notification channel used by the foreground service.
    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    // Builds the ongoing status notification reflecting the current connection and shot counts.
    private fun buildNotification(snap: LiveSessionSnapshot): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val statusText = when (val st = snap.connectionState) {
            is ServerConnectionState.Tailing ->
                getString(
                    R.string.notif_status_tailing,
                    snap.forehandCount,
                    snap.backhandCount,
                    snap.totalRallyShots
                )
            is ServerConnectionState.Backfilling ->
                getString(
                    R.string.notif_status_backfilling,
                    st.fileIndex,
                    st.totalFiles,
                    st.currentFile
                )
            is ServerConnectionState.NoLogsFound ->
                getString(R.string.notif_status_no_logs)
            is ServerConnectionState.Unreachable ->
                getString(R.string.notif_status_unreachable)
            ServerConnectionState.Idle ->
                getString(R.string.notif_status_idle)
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    // Returns null because this service does not support client binding.
    override fun onBind(intent: Intent?): IBinder? = null

    // Cancels polling, cleans up coroutines, and releases audio resources on service teardown.
    override fun onDestroy() {
        pollJob?.cancel()
        scope.cancel()
        feedbackEngine.release()
        super.onDestroy()
    }

    // Service intent actions and notification identifier constants.
    companion object {
        // Intent action to start continuous foreground log monitoring.
        const val ACTION_START = "com.ettcounter.app.action.START"
        // Intent action to stop monitoring and remove the foreground notification.
        const val ACTION_STOP = "com.ettcounter.app.action.STOP"
        // Intent action to run a single background sync without continuous polling.
        const val ACTION_SYNC_ONCE = "com.ettcounter.app.action.SYNC_ONCE"
        // Notification channel ID for the foreground monitoring status notification.
        private const val CHANNEL_ID = "ett_monitoring_channel"
        // Fixed notification ID used to post and update the foreground notification.
        private const val NOTIFICATION_ID = 1001
    }
}
