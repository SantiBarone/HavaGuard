package com.timeguard.app.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.timeguard.app.data.model.BuiltInSound
import com.timeguard.app.data.model.SoundConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "timeguard_settings")

data class AppSettings(
    val monitoringEnabled: Boolean = true,
    val soundConfig: SoundConfig = SoundConfig(),
    val autoStartOnBoot: Boolean = true,
    val snoozeUntilMillis: Long = 0L,
    val lastActiveDateKey: String = ""
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MONITORING_ENABLED = booleanPreferencesKey("monitoring_enabled")
        val SOUND_ENABLED = booleanPreferencesKey("sound_enabled")
        val SELECTED_SOUND_ID = stringPreferencesKey("selected_sound_id")
        val CUSTOM_SOUND_NAME = stringPreferencesKey("custom_sound_name")
        val CUSTOM_SOUND_PATH = stringPreferencesKey("custom_sound_path")
        val FORCE_MAX_VOLUME = booleanPreferencesKey("force_max_volume")
        val RESTORE_VOLUME_ON_STOP = booleanPreferencesKey("restore_volume_on_stop")
        val AUTO_START_ON_BOOT = booleanPreferencesKey("auto_start_on_boot")
        val SNOOZE_UNTIL_MILLIS = longPreferencesKey("snooze_until_millis")
        val LAST_ACTIVE_DATE_KEY = stringPreferencesKey("last_active_date_key")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            monitoringEnabled = prefs[Keys.MONITORING_ENABLED] ?: true,
            soundConfig = SoundConfig(
                selectedSoundId = prefs[Keys.SELECTED_SOUND_ID] ?: BuiltInSound.HAVA_NAGILA.id,
                customSoundName = prefs[Keys.CUSTOM_SOUND_NAME],
                customSoundPath = prefs[Keys.CUSTOM_SOUND_PATH],
                isSoundEnabled = prefs[Keys.SOUND_ENABLED] ?: true,
                forceMaxVolume = prefs[Keys.FORCE_MAX_VOLUME] ?: true,
                restoreVolumeOnStop = prefs[Keys.RESTORE_VOLUME_ON_STOP] ?: true
            ),
            autoStartOnBoot = prefs[Keys.AUTO_START_ON_BOOT] ?: true,
            snoozeUntilMillis = prefs[Keys.SNOOZE_UNTIL_MILLIS] ?: 0L,
            lastActiveDateKey = prefs[Keys.LAST_ACTIVE_DATE_KEY] ?: ""
        )
    }

    suspend fun setMonitoringEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.MONITORING_ENABLED] = enabled }
    }

    suspend fun setSoundEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SOUND_ENABLED] = enabled }
    }

    suspend fun setBuiltInSound(sound: BuiltInSound) {
        context.dataStore.edit { it[Keys.SELECTED_SOUND_ID] = sound.id }
    }

    suspend fun setCustomSound(name: String, filePath: String) {
        context.dataStore.edit {
            it[Keys.SELECTED_SOUND_ID] = BuiltInSound.CUSTOM_ID
            it[Keys.CUSTOM_SOUND_NAME] = name
            it[Keys.CUSTOM_SOUND_PATH] = filePath
        }
    }

    suspend fun setForceMaxVolume(force: Boolean) {
        context.dataStore.edit { it[Keys.FORCE_MAX_VOLUME] = force }
    }

    suspend fun setRestoreVolumeOnStop(restore: Boolean) {
        context.dataStore.edit { it[Keys.RESTORE_VOLUME_ON_STOP] = restore }
    }

    suspend fun setAutoStartOnBoot(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_START_ON_BOOT] = enabled }
    }

    suspend fun setSnoozeUntil(untilMillis: Long) {
        context.dataStore.edit { it[Keys.SNOOZE_UNTIL_MILLIS] = untilMillis }
    }

    suspend fun setLastActiveDateKey(dateKey: String) {
        context.dataStore.edit { it[Keys.LAST_ACTIVE_DATE_KEY] = dateKey }
    }
}
