package com.timeguard.app.data.repository

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.timeguard.app.data.local.DailyUsageEntity
import com.timeguard.app.data.local.MonitoredAppEntity
import com.timeguard.app.data.local.TimeGuardDao
import com.timeguard.app.data.model.BuiltInSound
import com.timeguard.app.data.preferences.AppSettings
import com.timeguard.app.data.preferences.SettingsRepository
import com.timeguard.app.data.usage.UsageStatsTracker
import com.timeguard.app.domain.LimitEvaluator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

data class LiveMonitorState(
    val isServiceRunning: Boolean = false,
    val currentDateKey: String = LimitEvaluator.localDateKey(),
    val foregroundPackage: String? = null,
    val activePenaltyPackage: String? = null,
    val activePenaltyAppName: String? = null,
    val isPenaltyAudioPlaying: Boolean = false,
    val isPreviewPlaying: Boolean = false,
    val usageByPackageMillis: Map<String, Long> = emptyMap(),
    val lastUpdatedMillis: Long = 0L
)

class TimeGuardRepository(
    private val context: Context,
    private val dao: TimeGuardDao,
    private val settingsRepository: SettingsRepository,
    val usageStatsTracker: UsageStatsTracker
) {
    private val _liveState = MutableStateFlow(LiveMonitorState())
    val liveState: StateFlow<LiveMonitorState> = _liveState.asStateFlow()

    val monitoredAppsFlow: Flow<List<MonitoredAppEntity>> = dao.observeMonitoredApps()
    val settingsFlow: Flow<AppSettings> = settingsRepository.settingsFlow

    fun observeTodayUsage(): Flow<List<DailyUsageEntity>> =
        dao.observeDailyUsage(LimitEvaluator.localDateKey())

    fun observeLast7DaysUsage(): Flow<List<DailyUsageEntity>> {
        val fromDate = LocalDate.now().minusDays(6).toString()
        return dao.observeUsageSince(fromDate)
    }

    suspend fun getMonitoredAppsSync(): List<MonitoredAppEntity> = dao.getMonitoredAppsSync()

    suspend fun addOrUpdateMonitoredApp(
        packageName: String,
        appName: String,
        dailyLimitMinutes: Int
    ) {
        dao.upsertMonitoredApp(
            MonitoredAppEntity(
                packageName = packageName,
                appName = appName,
                dailyLimitMinutes = dailyLimitMinutes.coerceIn(1, 1440),
                isEnabled = true
            )
        )
    }

    suspend fun updateDailyLimit(packageName: String, dailyLimitMinutes: Int) {
        dao.updateDailyLimit(packageName, dailyLimitMinutes.coerceIn(1, 1440))
    }

    suspend fun setAppEnabled(packageName: String, enabled: Boolean) {
        dao.updateAppEnabled(packageName, enabled)
    }

    suspend fun muteAppForToday(packageName: String, muted: Boolean) {
        val dateKey = if (muted) LimitEvaluator.localDateKey() else null
        dao.updateAppMutedDate(packageName, dateKey)
    }

    suspend fun removeMonitoredApp(packageName: String) {
        dao.deleteMonitoredApp(packageName)
    }

    suspend fun syncDailyUsageSnapshot(
        dateKey: String,
        monitoredApps: List<MonitoredAppEntity>,
        usageByPackage: Map<String, Long>,
        triggeredPenaltyPkg: String?
    ) {
        val now = System.currentTimeMillis()
        for (app in monitoredApps) {
            val used = usageByPackage[app.packageName] ?: 0L
            val limit = app.dailyLimitMinutes.coerceAtLeast(1) * 60_000L
            val existing = dao.getDailyUsageRecord(dateKey, app.packageName)
            val exceededAt = existing?.exceededAtMillis ?: if (used >= limit) now else null
            val triggers = (existing?.penaltyTriggersCount ?: 0) +
                if (triggeredPenaltyPkg == app.packageName && existing?.exceededAtMillis == null) 1 else 0

            dao.upsertDailyUsage(
                DailyUsageEntity(
                    dateKey = dateKey,
                    packageName = app.packageName,
                    appName = app.appName,
                    usedMillis = used,
                    limitMillis = limit,
                    exceededAtMillis = exceededAt,
                    penaltyTriggersCount = triggers,
                    lastUpdatedMillis = now
                )
            )
        }
    }

    suspend fun handleMidnightRolloverIfNeeded(newDateKey: String) {
        dao.clearAllMutedDates()
        settingsRepository.setSnoozeUntil(0L)
        settingsRepository.setLastActiveDateKey(newDateKey)
    }

    suspend fun clearTodayCounters() {
        val today = LimitEvaluator.localDateKey()
        dao.deleteUsageForDate(today)
        dao.clearAllMutedDates()
        settingsRepository.setSnoozeUntil(0L)
    }

    suspend fun clearAllHistory() {
        dao.deleteAllUsageHistory()
    }

    // Settings delegations
    suspend fun setMonitoringEnabled(enabled: Boolean) = settingsRepository.setMonitoringEnabled(enabled)
    suspend fun setSoundEnabled(enabled: Boolean) = settingsRepository.setSoundEnabled(enabled)
    suspend fun setBuiltInSound(sound: BuiltInSound) = settingsRepository.setBuiltInSound(sound)
    suspend fun setForceMaxVolume(force: Boolean) = settingsRepository.setForceMaxVolume(force)
    suspend fun setRestoreVolumeOnStop(restore: Boolean) = settingsRepository.setRestoreVolumeOnStop(restore)
    suspend fun setAutoStartOnBoot(enabled: Boolean) = settingsRepository.setAutoStartOnBoot(enabled)
    suspend fun setSnoozeUntil(untilMillis: Long) = settingsRepository.setSnoozeUntil(untilMillis)

    /**
     * Copies a user-selected audio file into app-internal storage so playback works reliably offline
     * and across reboots without SAF URI permission expiration.
     */
    suspend fun importCustomAudioFromUri(uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "Audio personalizado"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        displayName = cursor.getString(idx) ?: displayName
                    }
                }
            }

            val destDir = File(context.filesDir, "sounds").apply { mkdirs() }
            val destFile = File(destDir, "custom_penalty_audio")
            resolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: error("No se pudo abrir el archivo de audio seleccionado.")

            settingsRepository.setCustomSound(displayName, destFile.absolutePath)
            displayName
        }
    }

    fun updateLiveState(transform: (LiveMonitorState) -> LiveMonitorState) {
        _liveState.update(transform)
    }
}
