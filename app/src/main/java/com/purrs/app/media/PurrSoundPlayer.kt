package com.purrs.app.media

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.purrs.app.R
import java.io.File

/**
 * Lightweight SoundPool wrapper for playing the local paw-tap purr sound.
 * Checks for a user-selected file at filesDir/purr.mp3 first and falls back to res/raw/purr.mp3.
 * Uses USAGE_MEDIA / CONTENT_TYPE_SONIFICATION so playback respects the device's media volume.
 */
class PurrSoundPlayer(context: Context) {

    private val appContext: Context = context.applicationContext
    private val lock = Any()
    private var soundPool: SoundPool? = null
    private var soundId: Int = 0
    private var isLoaded: Boolean = false
    private var loadingFromCustomFile: Boolean = false
    private var pendingPlay: Boolean = false
    private var activeStreamId: Int = 0
    private var isReleased: Boolean = false

    init {
        runCatching {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val pool = SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(audioAttributes)
                .build()

            pool.setOnLoadCompleteListener { sp, sampleId, status ->
                synchronized(lock) {
                    if (isReleased || soundPool !== sp || sampleId != soundId) return@synchronized
                    if (status == 0) {
                        isLoaded = true
                        if (pendingPlay) {
                            pendingPlay = false
                            playLocked(sp)
                        }
                    } else if (loadingFromCustomFile) {
                        // Custom file failed to decode; safely fall back to bundled res/raw/purr.mp3
                        runCatching { sp.unload(sampleId) }
                        loadingFromCustomFile = false
                        isLoaded = false
                        soundId = runCatching { sp.load(appContext, R.raw.purr, 1) }.getOrDefault(0)
                        if (soundId == 0) {
                            pendingPlay = false
                        }
                    } else {
                        pendingPlay = false
                    }
                }
            }

            synchronized(lock) {
                soundPool = pool
                loadLocked(pool)
            }
        }
    }

    private fun loadLocked(pool: SoundPool) {
        val custom = customFile(appContext)
        if (custom.exists() && custom.isFile && custom.length() > 0L) {
            loadingFromCustomFile = true
            val customId = runCatching { pool.load(custom.absolutePath, 1) }.getOrDefault(0)
            if (customId != 0) {
                soundId = customId
                return
            }
        }
        loadingFromCustomFile = false
        soundId = runCatching { pool.load(appContext, R.raw.purr, 1) }.getOrDefault(0)
    }

    fun reload() {
        synchronized(lock) {
            val pool = soundPool
            if (isReleased || pool == null) return
            if (activeStreamId != 0) {
                runCatching { pool.stop(activeStreamId) }
                activeStreamId = 0
            }
            if (soundId != 0) {
                runCatching { pool.unload(soundId) }
                soundId = 0
            }
            isLoaded = false
            pendingPlay = false
            loadLocked(pool)
        }
    }

    fun play() {
        synchronized(lock) {
            val pool = soundPool
            if (isReleased || pool == null || soundId == 0) return
            if (!isLoaded) {
                pendingPlay = true
                return
            }
            playLocked(pool)
        }
    }

    private fun playLocked(pool: SoundPool) {
        runCatching {
            if (activeStreamId != 0) {
                pool.stop(activeStreamId)
                activeStreamId = 0
            }
            activeStreamId = pool.play(
                soundId,
                1f,
                1f,
                1,
                0,
                1f,
            )
        }
    }

    fun release() {
        synchronized(lock) {
            if (isReleased) return
            isReleased = true
            isLoaded = false
            loadingFromCustomFile = false
            pendingPlay = false
            val pool = soundPool
            soundPool = null
            soundId = 0
            val streamId = activeStreamId
            activeStreamId = 0
            runCatching {
                if (streamId != 0) {
                    pool?.stop(streamId)
                }
                pool?.setOnLoadCompleteListener(null)
                pool?.release()
            }
        }
    }

    companion object {
        const val CUSTOM_PURR_FILE_NAME = "purr.mp3"

        fun customFile(context: Context): File =
            File(context.applicationContext.filesDir, CUSTOM_PURR_FILE_NAME)
    }
}
