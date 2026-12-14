package com.timeguard.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.timeguard.app.TimeGuardApplication
import com.timeguard.app.domain.LimitEvaluator
import com.timeguard.app.service.TimeGuardMonitorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SystemEventReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val app = context.applicationContext as? TimeGuardApplication ?: return
        val pendingResult = goAsync()

        CoroutineScope(Dispatchers.Default).launch {
            try {
                val repo = app.container.repository
                val settings = repo.settingsFlow.first()

                when (action) {
                    Intent.ACTION_DATE_CHANGED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> {
                        val today = LimitEvaluator.localDateKey()
                        if (settings.lastActiveDateKey != today) {
                            repo.handleMidnightRolloverIfNeeded(today)
                        }
                        if (settings.monitoringEnabled && repo.usageStatsTracker.hasUsageAccessPermission()) {
                            TimeGuardMonitorService.start(context, TimeGuardMonitorService.ACTION_EVALUATE_NOW)
                        }
                    }

                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        if (settings.monitoringEnabled &&
                            settings.autoStartOnBoot &&
                            repo.usageStatsTracker.hasUsageAccessPermission()
                        ) {
                            TimeGuardMonitorService.start(context)
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
