package com.timeguard.app.data.usage

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import com.timeguard.app.domain.LimitEvaluator

data class UsageSnapshot(
    val dateKey: String,
    val usageByPackageMillis: Map<String, Long>,
    val foregroundPackage: String?,
    val capturedAtMillis: Long
)

data class UsageEventSample(
    val packageName: String,
    val eventType: Int,
    val timestampMillis: Long
)

class UsageStatsTracker(private val context: Context) {

    private val usageStatsManager: UsageStatsManager? =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    fun hasUsageAccessPermission(): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun queryTodayUsage(
        nowMillis: Long = System.currentTimeMillis(),
        isScreenInteractive: Boolean = true
    ): UsageSnapshot {
        val dateKey = LimitEvaluator.localDateKey(nowMillis)
        val startOfDay = LimitEvaluator.startOfLocalDayMillis(dateKey)

        if (!hasUsageAccessPermission() || usageStatsManager == null) {
            return UsageSnapshot(
                dateKey = dateKey,
                usageByPackageMillis = emptyMap(),
                foregroundPackage = null,
                capturedAtMillis = nowMillis
            )
        }

        // Look back slightly before midnight to capture sessions that started before 00:00
        val lookbackStart = startOfDay - LOOKBACK_BEFORE_MIDNIGHT_MS
        val events = usageStatsManager.queryEvents(lookbackStart, nowMillis)
        val samples = mutableListOf<UsageEventSample>()
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            samples.add(
                UsageEventSample(
                    packageName = pkg,
                    eventType = event.eventType,
                    timestampMillis = event.timeStamp
                )
            )
        }

        return computeUsageFromEvents(
            events = samples,
            startOfDayMillis = startOfDay,
            nowMillis = nowMillis,
            dateKey = dateKey,
            isScreenInteractive = isScreenInteractive
        )
    }

    companion object {
        private const val LOOKBACK_BEFORE_MIDNIGHT_MS = 6 * 60 * 60 * 1000L // 6 hours

        // UsageEvents.Event constants
        const val TYPE_ACTIVITY_RESUMED = 1 // MOVE_TO_FOREGROUND
        const val TYPE_ACTIVITY_PAUSED = 2  // MOVE_TO_BACKGROUND
        const val TYPE_SCREEN_NON_INTERACTIVE = 16
        const val TYPE_DEVICE_SHUTDOWN = 26

        /**
         * Pure function that calculates per-package usage strictly inside [startOfDayMillis, nowMillis]
         * and determines the current foreground package.
         */
        fun computeUsageFromEvents(
            events: List<UsageEventSample>,
            startOfDayMillis: Long,
            nowMillis: Long,
            dateKey: String,
            isScreenInteractive: Boolean
        ): UsageSnapshot {
            val usageMap = mutableMapOf<String, Long>()
            var activePkg: String? = null
            var activeStartMillis: Long = 0L

            fun closeActive(endMillis: Long) {
                val pkg = activePkg ?: return
                val clampedStart = maxOf(activeStartMillis, startOfDayMillis)
                val clampedEnd = minOf(endMillis, nowMillis)
                if (clampedEnd > clampedStart) {
                    usageMap[pkg] = (usageMap[pkg] ?: 0L) + (clampedEnd - clampedStart)
                }
                activePkg = null
                activeStartMillis = 0L
            }

            for (ev in events) {
                when (ev.eventType) {
                    TYPE_ACTIVITY_RESUMED -> {
                        if (activePkg != null && activePkg != ev.packageName) {
                            closeActive(ev.timestampMillis)
                        }
                        if (activePkg != ev.packageName) {
                            activePkg = ev.packageName
                            activeStartMillis = ev.timestampMillis
                        }
                    }

                    TYPE_ACTIVITY_PAUSED -> {
                        if (activePkg == ev.packageName) {
                            closeActive(ev.timestampMillis)
                        }
                    }

                    TYPE_SCREEN_NON_INTERACTIVE,
                    TYPE_DEVICE_SHUTDOWN -> {
                        closeActive(ev.timestampMillis)
                    }
                }
            }

            val currentForeground = if (isScreenInteractive) activePkg else null
            if (isScreenInteractive && activePkg != null) {
                val pkg = activePkg!!
                val clampedStart = maxOf(activeStartMillis, startOfDayMillis)
                if (nowMillis > clampedStart) {
                    usageMap[pkg] = (usageMap[pkg] ?: 0L) + (nowMillis - clampedStart)
                }
            }

            return UsageSnapshot(
                dateKey = dateKey,
                usageByPackageMillis = usageMap,
                foregroundPackage = currentForeground,
                capturedAtMillis = nowMillis
            )
        }
    }
}
