package com.purrs.app.media

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.purrs.app.R

/**
 * Lightweight SoundPool wrapper for playing the local paw-tap purr sound.
 * Uses USAGE_MEDIA / CONTENT_TYPE_SONIFICATION so playback respects the device's media volume.
 */
class PurrSoundPlayer(context: Context) {

    private val lock = Any()
    private var soundPool: SoundPool? = null
    private var soundId: Int = 0
    private var isLoaded: Boolean = false
    private var pendingPlay: Boolean = false
    private var activeStreamId: Int = 0
    private var isReleased: Boolean = false

    init {
        val appContext = context.applicationContext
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
                    } else {
                        pendingPlay = false
                    }
                }
            }

            synchronized(lock) {
                soundPool = pool
                soundId = pool.load(appContext, R.raw.purr, 1)
            }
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
}
