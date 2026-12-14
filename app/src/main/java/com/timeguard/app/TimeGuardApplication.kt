package com.timeguard.app

import android.app.Application
import android.content.Context
import com.timeguard.app.data.local.TimeGuardDatabase
import com.timeguard.app.data.preferences.SettingsRepository
import com.timeguard.app.data.repository.TimeGuardRepository
import com.timeguard.app.data.usage.InstalledAppsProvider
import com.timeguard.app.data.usage.UsageStatsTracker
import com.timeguard.app.service.PenaltyAudioController

class AppContainer(context: Context) {
    private val database = TimeGuardDatabase.getInstance(context)
    private val settingsRepository = SettingsRepository(context)
    val usageStatsTracker = UsageStatsTracker(context)
    val installedAppsProvider = InstalledAppsProvider(context)
    val audioController = PenaltyAudioController(context)
    val repository = TimeGuardRepository(
        context = context,
        dao = database.timeGuardDao(),
        settingsRepository = settingsRepository,
        usageStatsTracker = usageStatsTracker
    )
}

class TimeGuardApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
