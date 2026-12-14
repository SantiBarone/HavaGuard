package com.timeguard.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LimitEvaluatorTest {

    private val apps = listOf(
        LimitEvaluator.MonitoredTarget(
            packageName = "com.zhiliaoapp.musically",
            appName = "TikTok",
            dailyLimitMinutes = 60,
            isEnabled = true,
            mutedDateKey = null
        ),
        LimitEvaluator.MonitoredTarget(
            packageName = "com.instagram.android",
            appName = "Instagram",
            dailyLimitMinutes = 90,
            isEnabled = true,
            mutedDateKey = null
        ),
        LimitEvaluator.MonitoredTarget(
            packageName = "com.google.android.youtube",
            appName = "YouTube",
            dailyLimitMinutes = 120,
            isEnabled = false,
            mutedDateKey = null
        )
    )

    @Test
    fun `does not trigger when foreground app is under limit`() {
        val decision = LimitEvaluator.evaluatePenalty(
            foregroundPackage = "com.zhiliaoapp.musically",
            monitoredApps = apps,
            usageTodayMillis = mapOf("com.zhiliaoapp.musically" to 59 * 60_000L),
            currentDateKey = "2026-12-14",
            nowMillis = 1_000_000L,
            monitoringEnabled = true,
            soundEnabled = true,
            snoozeUntilMillis = 0L
        )
        assertFalse(decision.shouldPlayPenalty)
        assertFalse(decision.isCurrentAppExceeded)
        assertNull(decision.triggeredPackageName)
    }

    @Test
    fun `triggers immediately when foreground app reaches or exceeds daily limit`() {
        val decision = LimitEvaluator.evaluatePenalty(
            foregroundPackage = "com.zhiliaoapp.musically",
            monitoredApps = apps,
            usageTodayMillis = mapOf("com.zhiliaoapp.musically" to 60 * 60_000L),
            currentDateKey = "2026-12-14",
            nowMillis = 1_000_000L,
            monitoringEnabled = true,
            soundEnabled = true,
            snoozeUntilMillis = 0L
        )
        assertTrue(decision.shouldPlayPenalty)
        assertTrue(decision.isCurrentAppExceeded)
        assertEquals("com.zhiliaoapp.musically", decision.triggeredPackageName)
        assertEquals("TikTok", decision.triggeredAppName)
    }

    @Test
    fun `stops when user switches to non-monitored or non-exceeded app`() {
        val decision = LimitEvaluator.evaluatePenalty(
            foregroundPackage = "com.instagram.android",
            monitoredApps = apps,
            usageTodayMillis = mapOf(
                "com.zhiliaoapp.musically" to 75 * 60_000L,
                "com.instagram.android" to 20 * 60_000L
            ),
            currentDateKey = "2026-12-14",
            nowMillis = 1_000_000L,
            monitoringEnabled = true,
            soundEnabled = true,
            snoozeUntilMillis = 0L
        )
        assertFalse(decision.shouldPlayPenalty)
        assertFalse(decision.isCurrentAppExceeded)
    }

    @Test
    fun `re-triggers when opening any exceeded monitored app`() {
        val decision = LimitEvaluator.evaluatePenalty(
            foregroundPackage = "com.instagram.android",
            monitoredApps = apps,
            usageTodayMillis = mapOf(
                "com.zhiliaoapp.musically" to 75 * 60_000L,
                "com.instagram.android" to 95 * 60_000L
            ),
            currentDateKey = "2026-12-14",
            nowMillis = 1_000_000L,
            monitoringEnabled = true,
            soundEnabled = true,
            snoozeUntilMillis = 0L
        )
        assertTrue(decision.shouldPlayPenalty)
        assertEquals("Instagram", decision.triggeredAppName)
    }

    @Test
    fun `respects snooze and mutedDateKey for cancelling sound`() {
        val snoozed = LimitEvaluator.evaluatePenalty(
            foregroundPackage = "com.zhiliaoapp.musically",
            monitoredApps = apps,
            usageTodayMillis = mapOf("com.zhiliaoapp.musically" to 80 * 60_000L),
            currentDateKey = "2026-12-14",
            nowMillis = 1_000_000L,
            monitoringEnabled = true,
            soundEnabled = true,
            snoozeUntilMillis = 2_000_000L
        )
        assertFalse(snoozed.shouldPlayPenalty)
        assertTrue(snoozed.isCurrentAppExceeded)

        val mutedApps = apps.map {
            if (it.packageName == "com.zhiliaoapp.musically") it.copy(mutedDateKey = "2026-12-14") else it
        }
        val mutedToday = LimitEvaluator.evaluatePenalty(
            foregroundPackage = "com.zhiliaoapp.musically",
            monitoredApps = mutedApps,
            usageTodayMillis = mapOf("com.zhiliaoapp.musically" to 80 * 60_000L),
            currentDateKey = "2026-12-14",
            nowMillis = 3_000_000L,
            monitoringEnabled = true,
            soundEnabled = true,
            snoozeUntilMillis = 0L
        )
        assertFalse(mutedToday.shouldPlayPenalty)

        // Next day after midnight rollover: mute no longer applies
        val nextDay = LimitEvaluator.evaluatePenalty(
            foregroundPackage = "com.zhiliaoapp.musically",
            monitoredApps = mutedApps,
            usageTodayMillis = mapOf("com.zhiliaoapp.musically" to 80 * 60_000L),
            currentDateKey = "2026-12-15",
            nowMillis = 3_000_000L,
            monitoringEnabled = true,
            soundEnabled = true,
            snoozeUntilMillis = 0L
        )
        assertTrue(nextDay.shouldPlayPenalty)
    }
}
