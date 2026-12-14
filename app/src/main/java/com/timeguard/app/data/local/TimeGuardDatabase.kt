package com.timeguard.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [MonitoredAppEntity::class, DailyUsageEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TimeGuardDatabase : RoomDatabase() {
    abstract fun timeGuardDao(): TimeGuardDao

    companion object {
        @Volatile
        private var INSTANCE: TimeGuardDatabase? = null

        fun getInstance(context: Context): TimeGuardDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TimeGuardDatabase::class.java,
                    "timeguard.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
