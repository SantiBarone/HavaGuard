package com.timeguard.app.data.local

import androidx.room.Entity

@Entity(
    tableName = "daily_usage",
    primaryKeys = ["dateKey", "packageName"]
)
data class DailyUsageEntity(
    val dateKey: String,
    val packageName: String,
    val appName: String,
    val usedMillis: Long,
    val limitMillis: Long,
    val exceededAtMillis: Long? = null,
    val penaltyTriggersCount: Int = 0,
    val lastUpdatedMillis: Long = System.currentTimeMillis()
)
