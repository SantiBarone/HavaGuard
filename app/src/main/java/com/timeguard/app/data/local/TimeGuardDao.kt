package com.timeguard.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TimeGuardDao {

    @Query("SELECT * FROM monitored_apps ORDER BY appName COLLATE NOCASE ASC")
    fun observeMonitoredApps(): Flow<List<MonitoredAppEntity>>

    @Query("SELECT * FROM monitored_apps")
    suspend fun getMonitoredAppsSync(): List<MonitoredAppEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMonitoredApp(app: MonitoredAppEntity)

    @Query("UPDATE monitored_apps SET dailyLimitMinutes = :limitMinutes WHERE packageName = :packageName")
    suspend fun updateDailyLimit(packageName: String, limitMinutes: Int)

    @Query("UPDATE monitored_apps SET isEnabled = :enabled WHERE packageName = :packageName")
    suspend fun updateAppEnabled(packageName: String, enabled: Boolean)

    @Query("UPDATE monitored_apps SET mutedDateKey = :dateKey WHERE packageName = :packageName")
    suspend fun updateAppMutedDate(packageName: String, dateKey: String?)

    @Query("UPDATE monitored_apps SET mutedDateKey = NULL")
    suspend fun clearAllMutedDates()

    @Query("DELETE FROM monitored_apps WHERE packageName = :packageName")
    suspend fun deleteMonitoredApp(packageName: String)

    @Query("SELECT * FROM daily_usage WHERE dateKey = :dateKey ORDER BY usedMillis DESC")
    fun observeDailyUsage(dateKey: String): Flow<List<DailyUsageEntity>>

    @Query("SELECT * FROM daily_usage WHERE dateKey >= :fromDateKey ORDER BY dateKey DESC, usedMillis DESC")
    fun observeUsageSince(fromDateKey: String): Flow<List<DailyUsageEntity>>

    @Query("SELECT * FROM daily_usage WHERE dateKey = :dateKey AND packageName = :packageName LIMIT 1")
    suspend fun getDailyUsageRecord(dateKey: String, packageName: String): DailyUsageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyUsage(record: DailyUsageEntity)

    @Query("DELETE FROM daily_usage WHERE dateKey = :dateKey")
    suspend fun deleteUsageForDate(dateKey: String)

    @Query("DELETE FROM daily_usage")
    suspend fun deleteAllUsageHistory()
}
