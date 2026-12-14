package com.timeguard.app.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.PowerManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.timeguard.app.TimeGuardApplication
import com.timeguard.app.data.local.DailyUsageEntity
import com.timeguard.app.data.model.BuiltInSound
import com.timeguard.app.data.model.InstalledAppInfo
import com.timeguard.app.data.model.MonitoredAppWithUsage
import com.timeguard.app.data.preferences.AppSettings
import com.timeguard.app.data.repository.LiveMonitorState
import com.timeguard.app.domain.LimitEvaluator
import com.timeguard.app.service.TimeGuardMonitorService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PermissionStatus(
    val hasUsageAccess: Boolean = false,
    val hasNotifications: Boolean = true,
    val isBatteryOptimizationIgnored: Boolean = false
)

data class DashboardUiState(
    val permissions: PermissionStatus = PermissionStatus(),
    val settings: AppSettings = AppSettings(),
    val liveState: LiveMonitorState = LiveMonitorState(),
    val monitoredApps: List<MonitoredAppWithUsage> = emptyList(),
    val todayUsageRecords: List<DailyUsageEntity> = emptyList(),
    val historyRecords: List<DailyUsageEntity> = emptyList(),
    val installedApps: List<InstalledAppInfo> = emptyList(),
    val isLoadingInstalledApps: Boolean = false,
    val isPreviewPlaying: Boolean = false,
    val statusMessage: String? = null
) {
    val totalUsedMillisToday: Long
        get() = monitoredApps.sumOf { it.usedMillisToday }

    val exceededAppsCount: Int
        get() = monitoredApps.count { it.isEnabled && it.isExceeded }

    val isSnoozedNow: Boolean
        get() = settings.snoozeUntilMillis > System.currentTimeMillis()
}

class TimeGuardViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as TimeGuardApplication
    private val container = app.container
    private val repository = container.repository
    private val audioController = container.audioController

    private val permissionStatus = MutableStateFlow(PermissionStatus())
    private val installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    private val isLoadingApps = MutableStateFlow(false)
    private val isPreviewPlaying = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val baseDataFlow = combine(
        permissionStatus,
        repository.settingsFlow,
        repository.liveState,
        repository.monitoredAppsFlow
    ) { perms, settings, live, apps ->
        Quad(perms, settings, live, apps)
    }

    private val extraDataFlow = combine(
        repository.observeTodayUsage(),
        repository.observeLast7DaysUsage(),
        installedApps,
        isLoadingApps,
        isPreviewPlaying
    ) { todayUsage, history, installed, loading, preview ->
        Penta(todayUsage, history, installed, loading, preview)
    }

    val uiState: StateFlow<DashboardUiState> = combine(
        baseDataFlow,
        extraDataFlow,
        statusMessage
    ) { base, extra, message ->
        val todayKey = base.third.currentDateKey.ifBlank { LimitEvaluator.localDateKey() }
        val liveUsage = base.third.usageByPackageMillis
        val dbUsageMap = extra.first.associateBy { it.packageName }

        val enrichedApps = base.fourth.map { entity ->
            val used = liveUsage[entity.packageName]
                ?: dbUsageMap[entity.packageName]?.usedMillis
                ?: 0L
            MonitoredAppWithUsage(
                packageName = entity.packageName,
                appName = entity.appName,
                dailyLimitMinutes = entity.dailyLimitMinutes,
                usedMillisToday = used,
                isEnabled = entity.isEnabled,
                isMutedToday = entity.mutedDateKey == todayKey,
                isForegroundNow = base.third.foregroundPackage == entity.packageName,
                isPenaltyPlayingForThisApp = base.third.isPenaltyAudioPlaying &&
                    base.third.activePenaltyPackage == entity.packageName
            )
        }

        DashboardUiState(
            permissions = base.first,
            settings = base.second,
            liveState = base.third,
            monitoredApps = enrichedApps,
            todayUsageRecords = extra.first,
            historyRecords = extra.second,
            installedApps = extra.third,
            isLoadingInstalledApps = extra.fourth,
            isPreviewPlaying = extra.fifth,
            statusMessage = message
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = DashboardUiState()
    )

    fun refreshPermissionsAndUsage(hasNotificationPermission: Boolean) {
        val context = app.applicationContext
        val hasUsage = container.usageStatsTracker.hasUsageAccessPermission()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val batteryIgnored = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false

        permissionStatus.value = PermissionStatus(
            hasUsageAccess = hasUsage,
            hasNotifications = hasNotificationPermission,
            isBatteryOptimizationIgnored = batteryIgnored
        )

        if (hasUsage) {
            val snapshot = container.usageStatsTracker.queryTodayUsage()
            repository.updateLiveState {
                it.copy(
                    currentDateKey = snapshot.dateKey,
                    usageByPackageMillis = snapshot.usageByPackageMillis,
                    foregroundPackage = snapshot.foregroundPackage ?: it.foregroundPackage,
                    lastUpdatedMillis = snapshot.capturedAtMillis
                )
            }
            if (uiState.value.settings.monitoringEnabled) {
                TimeGuardMonitorService.start(context)
            }
        }
    }

    fun loadInstalledApps() {
        if (isLoadingApps.value) return
        viewModelScope.launch {
            isLoadingApps.value = true
            try {
                installedApps.value = container.installedAppsProvider.getLaunchableApps()
            } finally {
                isLoadingApps.value = false
            }
        }
    }

    fun addOrUpdateApp(packageName: String, appName: String, limitMinutes: Int) {
        viewModelScope.launch {
            repository.addOrUpdateMonitoredApp(packageName, appName, limitMinutes)
            triggerServiceEvaluation()
        }
    }

    fun updateLimitMinutes(packageName: String, limitMinutes: Int) {
        viewModelScope.launch {
            repository.updateDailyLimit(packageName, limitMinutes)
            triggerServiceEvaluation()
        }
    }

    fun adjustLimitBy(packageName: String, deltaMinutes: Int, currentMinutes: Int) {
        val updated = (currentMinutes + deltaMinutes).coerceIn(1, 1440)
        updateLimitMinutes(packageName, updated)
    }

    fun setAppEnabled(packageName: String, enabled: Boolean) {
        viewModelScope.launch {
            repository.setAppEnabled(packageName, enabled)
            triggerServiceEvaluation()
        }
    }

    fun toggleAppMutedToday(packageName: String, muted: Boolean) {
        viewModelScope.launch {
            repository.muteAppForToday(packageName, muted)
            triggerServiceEvaluation()
        }
    }

    fun removeApp(packageName: String) {
        viewModelScope.launch {
            repository.removeMonitoredApp(packageName)
            triggerServiceEvaluation()
        }
    }

    fun setMonitoringEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setMonitoringEnabled(enabled)
            if (enabled && permissionStatus.value.hasUsageAccess) {
                TimeGuardMonitorService.start(app)
            } else if (!enabled) {
                audioController.stopPenalty(uiState.value.settings.soundConfig.restoreVolumeOnStop)
                TimeGuardMonitorService.stop(app)
            }
        }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setSoundEnabled(enabled)
            if (!enabled) {
                audioController.stopPenalty(uiState.value.settings.soundConfig.restoreVolumeOnStop)
            }
            triggerServiceEvaluation()
        }
    }

    fun selectBuiltInSound(sound: BuiltInSound) {
        viewModelScope.launch {
            repository.setBuiltInSound(sound)
            triggerServiceEvaluation()
            statusMessage.value = "Sonido cambiado a ${sound.displayName}"
        }
    }

    fun importCustomAudio(uri: Uri) {
        viewModelScope.launch {
            val result = repository.importCustomAudioFromUri(uri)
            result.onSuccess { name ->
                triggerServiceEvaluation()
                statusMessage.value = "Audio personalizado guardado: $name"
            }.onFailure { err ->
                statusMessage.value = err.message ?: "Error al cargar el audio"
            }
        }
    }

    fun togglePreviewSound() {
        if (audioController.isPreviewPlaying) {
            audioController.stopPreview()
            isPreviewPlaying.value = false
        } else {
            isPreviewPlaying.value = true
            audioController.startPreview(uiState.value.settings.soundConfig) {
                isPreviewPlaying.value = false
            }
        }
    }

    fun stopPreviewIfPlaying() {
        if (audioController.isPreviewPlaying) {
            audioController.stopPreview()
            isPreviewPlaying.value = false
        }
    }

    fun cancelActiveSoundAndSnooze(minutes: Int = 15) {
        viewModelScope.launch {
            val until = System.currentTimeMillis() + minutes * 60_000L
            repository.setSnoozeUntil(until)
            audioController.stopPenalty(uiState.value.settings.soundConfig.restoreVolumeOnStop)
            triggerServiceEvaluation()
            statusMessage.value = "Sonido silenciado por $minutes minutos"
        }
    }

    fun cancelSoundForActiveAppToday() {
        viewModelScope.launch {
            val activePkg = uiState.value.liveState.activePenaltyPackage
            if (activePkg != null) {
                repository.muteAppForToday(activePkg, true)
                audioController.stopPenalty(uiState.value.settings.soundConfig.restoreVolumeOnStop)
                triggerServiceEvaluation()
                statusMessage.value = "Sonido cancelado por hoy para esa aplicación"
            } else {
                audioController.stopPenalty(uiState.value.settings.soundConfig.restoreVolumeOnStop)
            }
        }
    }

    fun clearSnooze() {
        viewModelScope.launch {
            repository.setSnoozeUntil(0L)
            triggerServiceEvaluation()
            statusMessage.value = "Penalización sonora reactivada"
        }
    }

    fun setForceMaxVolume(force: Boolean) {
        viewModelScope.launch { repository.setForceMaxVolume(force) }
    }

    fun setRestoreVolumeOnStop(restore: Boolean) {
        viewModelScope.launch { repository.setRestoreVolumeOnStop(restore) }
    }

    fun setAutoStartOnBoot(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoStartOnBoot(enabled) }
    }

    fun clearTodayCounters() {
        viewModelScope.launch {
            repository.clearTodayCounters()
            triggerServiceEvaluation()
            statusMessage.value = "Contadores de alertas reiniciados"
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            repository.clearAllHistory()
            statusMessage.value = "Historial local eliminado"
        }
    }

    fun consumeStatusMessage() {
        statusMessage.value = null
    }

    private fun triggerServiceEvaluation() {
        if (permissionStatus.value.hasUsageAccess && uiState.value.settings.monitoringEnabled) {
            TimeGuardMonitorService.start(app, TimeGuardMonitorService.ACTION_EVALUATE_NOW)
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
    private data class Penta<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )
}
