package com.timeguard.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class PenaltyDecision(
    val shouldPlayPenalty: Boolean,
    val triggeredPackageName: String?,
    val triggeredAppName: String?,
    val isCurrentAppExceeded: Boolean
)

object LimitEvaluator {

    fun localDateKey(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        return Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate().toString()
    }

    fun startOfLocalDayMillis(
        dateKey: String,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val date = LocalDate.parse(dateKey)
        return date.atStartOfDay(zoneId).toInstant().toEpochMilli()
    }

    fun startOfLocalDayMillis(
        nowMillis: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val date = Instant.ofEpochMilli(nowMillis).atZone(zoneId).toLocalDate()
        return date.atStartOfDay(zoneId).toInstant().toEpochMilli()
    }

    data class MonitoredTarget(
        val packageName: String,
        val appName: String,
        val dailyLimitMinutes: Int,
        val isEnabled: Boolean,
        val mutedDateKey: String?
    )

    /**
     * Evaluates whether the foreground app should trigger the sound penalty.
     *
     * Rules from specification:
     * - Only selected & enabled apps are subject to penalties.
     * - Triggered when today's accumulated usage >= daily limit.
     * - Plays only while a penalized app remains in foreground.
     * - Stops immediately when user leaves/closes the penalized app or switches to another app.
     * - Respects temporary snooze, per-app mute-today, and global sound toggle.
     */
    fun evaluatePenalty(
        foregroundPackage: String?,
        monitoredApps: List<MonitoredTarget>,
        usageTodayMillis: Map<String, Long>,
        currentDateKey: String,
        nowMillis: Long,
        monitoringEnabled: Boolean,
        soundEnabled: Boolean,
        snoozeUntilMillis: Long
    ): PenaltyDecision {
        if (!monitoringEnabled || foregroundPackage.isNullOrBlank()) {
            return PenaltyDecision(
                shouldPlayPenalty = false,
                triggeredPackageName = null,
                triggeredAppName = null,
                isCurrentAppExceeded = false
            )
        }

        val target = monitoredApps.firstOrNull {
            it.packageName == foregroundPackage && it.isEnabled
        } ?: return PenaltyDecision(
            shouldPlayPenalty = false,
            triggeredPackageName = null,
            triggeredAppName = null,
            isCurrentAppExceeded = false
        )

        val usedMillis = usageTodayMillis[target.packageName] ?: 0L
        val limitMillis = target.dailyLimitMinutes.coerceAtLeast(1) * 60_000L
        val exceeded = usedMillis >= limitMillis

        if (!exceeded) {
            return PenaltyDecision(
                shouldPlayPenalty = false,
                triggeredPackageName = null,
                triggeredAppName = null,
                isCurrentAppExceeded = false
            )
        }

        val isSnoozed = snoozeUntilMillis > nowMillis
        val isMutedToday = target.mutedDateKey == currentDateKey
        val shouldPlay = soundEnabled && !isSnoozed && !isMutedToday

        return PenaltyDecision(
            shouldPlayPenalty = shouldPlay,
            triggeredPackageName = target.packageName,
            triggeredAppName = target.appName,
            isCurrentAppExceeded = true
        )
    }
}
