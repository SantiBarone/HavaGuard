package com.timeguard.app.data.model

import androidx.annotation.RawRes
import com.timeguard.app.R

enum class BuiltInSound(
    val id: String,
    val displayName: String,
    val description: String,
    @RawRes val rawResId: Int
) {
    HAVA_NAGILA(
        id = "hava_nagila",
        displayName = "Hava Nagila",
        description = "Melodía festiva persistente (por defecto)",
        rawResId = R.raw.hava_nagila
    ),
    SIREN_ALERT(
        id = "siren_alert",
        displayName = "Sirena de Alerta",
        description = "Tono oscilante continuo de alta urgencia",
        rawResId = R.raw.siren_alert
    ),
    DIGITAL_ALARM(
        id = "digital_alarm",
        displayName = "Alarma Digital",
        description = "Pitido rítmico clásico de despertador",
        rawResId = R.raw.digital_alarm
    );

    companion object {
        const val CUSTOM_ID = "custom_audio"

        fun fromId(id: String): BuiltInSound? = entries.find { it.id == id }
    }
}

data class SoundConfig(
    val selectedSoundId: String = BuiltInSound.HAVA_NAGILA.id,
    val customSoundName: String? = null,
    val customSoundPath: String? = null,
    val isSoundEnabled: Boolean = true,
    val forceMaxVolume: Boolean = true,
    val restoreVolumeOnStop: Boolean = true
) {
    val activeSoundDisplayName: String
        get() = if (selectedSoundId == BuiltInSound.CUSTOM_ID && !customSoundName.isNullOrBlank()) {
            customSoundName
        } else {
            BuiltInSound.fromId(selectedSoundId)?.displayName ?: BuiltInSound.HAVA_NAGILA.displayName
        }
}

data class InstalledAppInfo(
    val packageName: String,
    val appName: String
)

data class MonitoredAppWithUsage(
    val packageName: String,
    val appName: String,
    val dailyLimitMinutes: Int,
    val usedMillisToday: Long,
    val isEnabled: Boolean,
    val isMutedToday: Boolean,
    val isForegroundNow: Boolean,
    val isPenaltyPlayingForThisApp: Boolean
) {
    val dailyLimitMillis: Long
        get() = dailyLimitMinutes.coerceAtLeast(1) * 60_000L

    val isExceeded: Boolean
        get() = usedMillisToday >= dailyLimitMillis

    val progressFraction: Float
        get() = (usedMillisToday.toFloat() / dailyLimitMillis.toFloat()).coerceIn(0f, 1.5f)

    val remainingMillis: Long
        get() = (dailyLimitMillis - usedMillisToday).coerceAtLeast(0L)

    val exceededByMillis: Long
        get() = (usedMillisToday - dailyLimitMillis).coerceAtLeast(0L)
}
