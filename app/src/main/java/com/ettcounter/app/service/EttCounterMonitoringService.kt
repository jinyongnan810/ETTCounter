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

object MonitoringController {
    private val _liveSnapshot = MutableStateFlow(LiveSessionSnapshot())
    val liveSnapshot: StateFlow<LiveSessionSnapshot> = _liveSnapshot.asStateFlow()

    internal fun updateSnapshot(transform: (LiveSessionSnapshot) -> LiveSessionSnapshot) {
        _liveSnapshot.update(transform)
    }

    fun startMonitoring(context: Context) {
        val intent = Intent(context, EttCounterMonitoringService::class.java).apply {
            action = EttCounterMonitoringService.ACTION_START
        }
        context.startForegroundService(intent)
    }

    fun stopMonitoring(context: Context) {
        val intent = Intent(context, EttCounterMonitoringService::class.java).apply {
            action = EttCounterMonitoringService.ACTION_STOP
        }
        context.startService(intent)
    }

    fun syncOnceNow(context: Context) {
        val intent = Intent(context, EttCounterMonitoringService::class.java).apply {
            action = EttCounterMonitoringService.ACTION_SYNC_ONCE
        }
        context.startService(intent)
    }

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

class EttCounterMonitoringService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private lateinit var feedbackEngine: FeedbackEngine

    override fun onCreate() {
        super.onCreate()
        feedbackEngine = FeedbackEngine(this)
        ensureNotificationChannel()
    }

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

    private fun stopPolling() {
        pollJob?.cancel()
        pollJob = null
        MonitoringController.updateSnapshot {
            it.copy(isMonitoring = false, connectionState = ServerConnectionState.Idle)
        }
    }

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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        pollJob?.cancel()
        scope.cancel()
        feedbackEngine.release()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.ettcounter.app.action.START"
        const val ACTION_STOP = "com.ettcounter.app.action.STOP"
        const val ACTION_SYNC_ONCE = "com.ettcounter.app.action.SYNC_ONCE"
        private const val CHANNEL_ID = "ett_monitoring_channel"
        private const val NOTIFICATION_ID = 1001
    }
}
