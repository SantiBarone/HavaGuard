package com.timeguard.app.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import com.timeguard.app.R
import com.timeguard.app.data.model.BuiltInSound
import com.timeguard.app.data.model.SoundConfig
import java.io.File

class PenaltyAudioController(private val context: Context) {

    private val audioManager: AudioManager? =
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var penaltyPlayer: MediaPlayer? = null
    private var previewPlayer: MediaPlayer? = null
    private var savedPreviousVolume: Int? = null
    private var activeSoundSignature: String? = null

    val isPenaltyPlaying: Boolean
        get() = try {
            penaltyPlayer?.isPlaying == true
        } catch (_: IllegalStateException) {
            false
        }

    val isPreviewPlaying: Boolean
        get() = try {
            previewPlayer?.isPlaying == true
        } catch (_: IllegalStateException) {
            false
        }

    @Synchronized
    fun startOrUpdatePenalty(config: SoundConfig) {
        stopPreview()
        val signature = "${config.selectedSoundId}|${config.customSoundPath.orEmpty()}"

        if (isPenaltyPlaying && activeSoundSignature == signature) {
            if (config.forceMaxVolume) {
                enforceMaxVolume()
            }
            return
        }

        // Restart player cleanly if sound selection changed or player wasn't running
        releasePenaltyPlayerOnly()

        if (savedPreviousVolume == null && audioManager != null) {
            savedPreviousVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        }

        if (config.forceMaxVolume) {
            enforceMaxVolume()
        }

        val player = createMediaPlayer(config, looping = true) ?: return
        penaltyPlayer = player
        activeSoundSignature = signature
        try {
            player.start()
        } catch (_: Exception) {
            releasePenaltyPlayerOnly()
        }
    }

    @Synchronized
    fun enforceMaxVolume() {
        val am = audioManager ?: return
        try {
            val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val currentVol = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            if (currentVol < maxVol) {
                am.setStreamVolume(AudioManager.STREAM_MUSIC, maxVol, 0)
            }
        } catch (_: SecurityException) {
            // Respect OS Do-Not-Disturb / policy restrictions
        } catch (_: Exception) {
        }
    }

    @Synchronized
    fun stopPenalty(restoreVolume: Boolean) {
        releasePenaltyPlayerOnly()
        activeSoundSignature = null
        val prev = savedPreviousVolume
        savedPreviousVolume = null
        if (restoreVolume && prev != null && audioManager != null) {
            try {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, prev, 0)
            } catch (_: SecurityException) {
            } catch (_: Exception) {
            }
        }
    }

    @Synchronized
    fun startPreview(config: SoundConfig, onFinished: () -> Unit) {
        stopPreview()
        val player = createMediaPlayer(config, looping = false) ?: run {
            onFinished()
            return
        }
        previewPlayer = player
        player.setOnCompletionListener {
            stopPreview()
            onFinished()
        }
        try {
            player.start()
        } catch (_: Exception) {
            stopPreview()
            onFinished()
        }
    }

    @Synchronized
    fun stopPreview() {
        try {
            previewPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {
        } finally {
            previewPlayer = null
        }
    }

    @Synchronized
    fun releaseAll() {
        stopPreview()
        stopPenalty(restoreVolume = false)
    }

    private fun releasePenaltyPlayerOnly() {
        try {
            penaltyPlayer?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (_: Exception) {
        } finally {
            penaltyPlayer = null
        }
    }

    private fun createMediaPlayer(config: SoundConfig, looping: Boolean): MediaPlayer? {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

        // Try custom audio file first if selected
        if (config.selectedSoundId == BuiltInSound.CUSTOM_ID && !config.customSoundPath.isNullOrBlank()) {
            val file = File(config.customSoundPath)
            if (file.exists() && file.length() > 0L) {
                try {
                    return MediaPlayer().apply {
                        setAudioAttributes(attrs)
                        setDataSource(file.absolutePath)
                        isLooping = looping
                        prepare()
                    }
                } catch (_: Exception) {
                    // Fall back to default built-in sound below
                }
            }
        }

        val resId = BuiltInSound.fromId(config.selectedSoundId)?.rawResId ?: R.raw.hava_nagila
        return try {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                val afd = context.resources.openRawResourceFd(resId)
                setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
                isLooping = looping
                prepare()
            }
        } catch (_: Exception) {
            null
        }
    }
}
