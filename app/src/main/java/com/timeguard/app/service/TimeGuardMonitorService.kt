package com.timeguard.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.timeguard.app.MainActivity
import com.timeguard.app.R
import com.timeguard.app.TimeGuardApplication
import com.timeguard.app.data.local.MonitoredAppEntity
import com.timeguard.app.data.preferences.AppSettings
import com.timeguard.app.domain.LimitEvaluator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class TimeGuardMonitorService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var monitorJob: Job? = null

    private val app by lazy { application as TimeGuardApplication }
    private val repository by lazy { app.container.repository }
    private val audioController by lazy { app.container.audioController }

    private val latestApps = MutableStateFlow<List<MonitoredAppEntity>>(emptyList())
    private val latestSettings = MutableStateFlow(AppSettings())

    @Volatile
    private var isScreenInteractive: Boolean = true

    private var lastSyncedDbMillis: Long = 0L
    private var lastReportedForegroundPkg: String? = null
    private var lastReportedPenaltyPkg: String? = null
    private var lastDateKey: String = LimitEvaluator.localDateKey()

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    audioController.stopPenalty(latestSettings.value.soundConfig.restoreVolumeOnStop)
                    repository.updateLiveState {
                        it.copy(
                            foregroundPackage = null,
                            activePenaltyPackage = null,
                            activePenaltyAppName = null,
                            isPenaltyAudioPlaying = false
                        )
                    }
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    isScreenInteractive = true
                    serviceScope.launch { evaluateOnce() }
                }
                Intent.ACTION_DATE_CHANGED,
                Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED -> {
                    serviceScope.launch { evaluateOnce() }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()

        val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
        isScreenInteractive = powerManager?.isInteractive ?: true

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        registerReceiver(systemReceiver, filter)

        serviceScope.launch {
            combine(
                repository.monitoredAppsFlow,
                repository.settingsFlow
            ) { apps, settings -> apps to settings }
                .collect { (apps, settings) ->
                    latestApps.value = apps
                    latestSettings.value = settings
                    if (!settings.monitoringEnabled) {
                        audioController.stopPenalty(settings.soundConfig.restoreVolumeOnStop)
                    }
                }
        }

        startForegroundWithNotification(
            activePenaltyAppName = null,
            monitoredCount = 0
        )

        repository.updateLiveState { it.copy(isServiceRunning = true) }
        startMonitorLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                audioController.stopPenalty(latestSettings.value.soundConfig.restoreVolumeOnStop)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_SNOOZE_15_MIN -> {
                serviceScope.launch {
                    val until = System.currentTimeMillis() + 15 * 60_000L
                    repository.setSnoozeUntil(until)
                    audioController.stopPenalty(latestSettings.value.soundConfig.restoreVolumeOnStop)
                    evaluateOnce()
                }
            }
            ACTION_CANCEL_ACTIVE_SOUND -> {
                serviceScope.launch {
                    val activePkg = repository.liveState.value.activePenaltyPackage
                    if (activePkg != null) {
                        repository.muteAppForToday(activePkg, muted = true)
                    }
                    audioController.stopPenalty(latestSettings.value.soundConfig.restoreVolumeOnStop)
                    evaluateOnce()
                }
            }
            ACTION_EVALUATE_NOW -> {
                serviceScope.launch { evaluateOnce() }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(systemReceiver)
        } catch (_: Exception) {
        }
        monitorJob?.cancel()
        audioController.stopPenalty(latestSettings.value.soundConfig.restoreVolumeOnStop)
        repository.updateLiveState {
            it.copy(
                isServiceRunning = false,
                activePenaltyPackage = null,
                activePenaltyAppName = null,
                isPenaltyAudioPlaying = false
            )
        }
        serviceScope.cancel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                evaluateOnce()
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private suspend fun evaluateOnce() {
        val now = System.currentTimeMillis()
        val todayKey = LimitEvaluator.localDateKey(now)

        // Midnight rollover detection
        if (todayKey != lastDateKey) {
            lastDateKey = todayKey
            audioController.stopPenalty(latestSettings.value.soundConfig.restoreVolumeOnStop)
            repository.handleMidnightRolloverIfNeeded(todayKey)
        }

        val settings = latestSettings.value
        val apps = latestApps.value

        if (!settings.monitoringEnabled) {
            audioController.stopPenalty(settings.soundConfig.restoreVolumeOnStop)
            repository.updateLiveState {
                it.copy(
                    currentDateKey = todayKey,
                    activePenaltyPackage = null,
                    activePenaltyAppName = null,
                    isPenaltyAudioPlaying = false,
                    lastUpdatedMillis = now
                )
            }
            updateNotification(activePenaltyAppName = null, monitoredCount = apps.count { it.isEnabled })
            return
        }

        val snapshot = repository.usageStatsTracker.queryTodayUsage(
            nowMillis = now,
            isScreenInteractive = isScreenInteractive
        )

        val targets = apps.map {
            LimitEvaluator.MonitoredTarget(
                packageName = it.packageName,
                appName = it.appName,
                dailyLimitMinutes = it.dailyLimitMinutes,
                isEnabled = it.isEnabled,
                mutedDateKey = it.mutedDateKey
            )
        }

        val decision = LimitEvaluator.evaluatePenalty(
            foregroundPackage = snapshot.foregroundPackage,
            monitoredApps = targets,
            usageTodayMillis = snapshot.usageByPackageMillis,
            currentDateKey = todayKey,
            nowMillis = now,
            monitoringEnabled = settings.monitoringEnabled,
            soundEnabled = settings.soundConfig.isSoundEnabled,
            snoozeUntilMillis = settings.snoozeUntilMillis
        )

        if (decision.shouldPlayPenalty) {
            audioController.startOrUpdatePenalty(settings.soundConfig)
        } else {
            if (audioController.isPenaltyPlaying) {
                audioController.stopPenalty(settings.soundConfig.restoreVolumeOnStop)
            }
        }

        val isPlaying = audioController.isPenaltyPlaying

        repository.updateLiveState {
            it.copy(
                isServiceRunning = true,
                currentDateKey = todayKey,
                foregroundPackage = snapshot.foregroundPackage,
                activePenaltyPackage = if (decision.isCurrentAppExceeded) decision.triggeredPackageName else null,
                activePenaltyAppName = if (decision.isCurrentAppExceeded) decision.triggeredAppName else null,
                isPenaltyAudioPlaying = isPlaying,
                usageByPackageMillis = snapshot.usageByPackageMillis,
                lastUpdatedMillis = now
            )
        }

        val penaltyChanged = lastReportedPenaltyPkg != decision.triggeredPackageName
        val foregroundChanged = lastReportedForegroundPkg != snapshot.foregroundPackage
        if (penaltyChanged || foregroundChanged || now - lastSyncedDbMillis >= DB_SYNC_INTERVAL_MS) {
            lastSyncedDbMillis = now
            lastReportedForegroundPkg = snapshot.foregroundPackage
            lastReportedPenaltyPkg = decision.triggeredPackageName

            repository.syncDailyUsageSnapshot(
                dateKey = todayKey,
                monitoredApps = apps,
                usageByPackage = snapshot.usageByPackageMillis,
                triggeredPenaltyPkg = if (decision.shouldPlayPenalty) decision.triggeredPackageName else null
            )

            updateNotification(
                activePenaltyAppName = if (isPlaying) decision.triggeredAppName else null,
                monitoredCount = apps.count { it.isEnabled }
            )
        }
    }

    private fun startForegroundWithNotification(
        activePenaltyAppName: String?,
        monitoredCount: Int
    ) {
        val notification = buildNotification(activePenaltyAppName, monitoredCount)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(activePenaltyAppName: String?, monitoredCount: Int) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(activePenaltyAppName, monitoredCount))
    }

    private fun buildNotification(
        activePenaltyAppName: String?,
        monitoredCount: Int
    ): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val channelId = if (activePenaltyAppName != null) CHANNEL_PENALTY else CHANNEL_MONITOR
        val title = if (activePenaltyAppName != null) {
            "Límite superado: $activePenaltyAppName"
        } else {
            "TimeGuard activo"
        }
        val text = if (activePenaltyAppName != null) {
            "Cierra $activePenaltyAppName para detener el sonido."
        } else {
            if (monitoredCount == 1) "Vigilando 1 aplicación" else "Vigilando $monitoredCount aplicaciones"
        }

        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(
                if (activePenaltyAppName != null) NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_LOW
            )

        if (activePenaltyAppName != null) {
            val snoozeIntent = PendingIntent.getService(
                this,
                1,
                Intent(this, TimeGuardMonitorService::class.java).apply { action = ACTION_SNOOZE_15_MIN },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val cancelTodayIntent = PendingIntent.getService(
                this,
                2,
                Intent(this, TimeGuardMonitorService::class.java).apply { action = ACTION_CANCEL_ACTIVE_SOUND },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Silenciar 15m", snoozeIntent)
            builder.addAction(0, "Cancelar hoy", cancelTodayIntent)
        }

        return builder.build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val monitorChannel = NotificationChannel(
                CHANNEL_MONITOR,
                getString(R.string.notification_channel_monitor_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_monitor_desc)
                setShowBadge(false)
            }
            val penaltyChannel = NotificationChannel(
                CHANNEL_PENALTY,
                getString(R.string.notification_channel_penalty_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = getString(R.string.notification_channel_penalty_desc)
            }
            manager.createNotificationChannel(monitorChannel)
            manager.createNotificationChannel(penaltyChannel)
        }
    }

    companion object {
        private const val POLL_INTERVAL_MS = 1000L
        private const val DB_SYNC_INTERVAL_MS = 10_000L
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_MONITOR = "timeguard_monitor"
        private const val CHANNEL_PENALTY = "timeguard_penalty"

        const val ACTION_START = "com.timeguard.app.ACTION_START"
        const val ACTION_STOP_SERVICE = "com.timeguard.app.ACTION_STOP_SERVICE"
        const val ACTION_SNOOZE_15_MIN = "com.timeguard.app.ACTION_SNOOZE_15_MIN"
        const val ACTION_CANCEL_ACTIVE_SOUND = "com.timeguard.app.ACTION_CANCEL_ACTIVE_SOUND"
        const val ACTION_EVALUATE_NOW = "com.timeguard.app.ACTION_EVALUATE_NOW"

        fun start(context: Context, action: String = ACTION_START) {
            val intent = Intent(context, TimeGuardMonitorService::class.java).apply {
                this.action = action
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, TimeGuardMonitorService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            context.startService(intent)
        }
    }
}
