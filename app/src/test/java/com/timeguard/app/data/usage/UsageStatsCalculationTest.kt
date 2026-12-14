package com.timeguard.app.data.usage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsageStatsCalculationTest {

    @Test
    fun `accumulates multiple open-close sessions and clamps midnight boundary`() {
        val startOfDay = 100_000L
        val now = 200_000L
        val events = listOf(
            // Session started before midnight: only portion >= startOfDay counts
            UsageEventSample("com.tiktok", UsageStatsTracker.TYPE_ACTIVITY_RESUMED, 80_000L),
            UsageEventSample("com.tiktok", UsageStatsTracker.TYPE_ACTIVITY_PAUSED, 110_000L), // +10_000
            // Another app opened briefly
            UsageEventSample("com.instagram", UsageStatsTracker.TYPE_ACTIVITY_RESUMED, 120_000L),
            UsageEventSample("com.instagram", UsageStatsTracker.TYPE_ACTIVITY_PAUSED, 135_000L), // +15_000
            // TikTok reopened and still in foreground at `now`
            UsageEventSample("com.tiktok", UsageStatsTracker.TYPE_ACTIVITY_RESUMED, 170_000L) // +30_000
        )

        val snapshot = UsageStatsTracker.computeUsageFromEvents(
            events = events,
            startOfDayMillis = startOfDay,
            nowMillis = now,
            dateKey = "2026-12-14",
            isScreenInteractive = true
        )

        assertEquals(40_000L, snapshot.usageByPackageMillis["com.tiktok"])
        assertEquals(15_000L, snapshot.usageByPackageMillis["com.instagram"])
        assertEquals("com.tiktok", snapshot.foregroundPackage)
    }

    @Test
    fun `stops counting when screen turns non-interactive`() {
        val startOfDay = 100_000L
        val now = 200_000L
        val events = listOf(
            UsageEventSample("com.youtube", UsageStatsTracker.TYPE_ACTIVITY_RESUMED, 110_000L),
            UsageEventSample("android", UsageStatsTracker.TYPE_SCREEN_NON_INTERACTIVE, 150_000L)
        )

        val snapshot = UsageStatsTracker.computeUsageFromEvents(
            events = events,
            startOfDayMillis = startOfDay,
            nowMillis = now,
            dateKey = "2026-12-14",
            isScreenInteractive = false
        )

        assertEquals(40_000L, snapshot.usageByPackageMillis["com.youtube"])
        assertNull(snapshot.foregroundPackage)
    }
}
