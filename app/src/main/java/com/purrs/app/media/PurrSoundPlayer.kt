package com.purrs.app.media

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.purrs.app.R
import java.io.File

/**
 * Lightweight, lazily initialized SoundPool wrapper for playing the local paw-tap purr sound.
 * Checks for a user-selected file at filesDir/purr.mp3 first and falls back to res/raw/purr.mp3.
 * Uses USAGE_MEDIA / CONTENT_TYPE_SONIFICATION so playback respects the device's media volume.
 *
 * No audio resources are allocated during construction; SoundPool creation and sample loading
 * happen only on the first explicit user-triggered [play] call, and all audio operations are
 * guarded with `try/catch (e: Throwable)` so missing resources or codec/audio issues fail silently.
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

    private fun ensureInitializedLocked(): SoundPool? {
        if (isReleased) return null
        soundPool?.let { return it }

        return try {
            val audioAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val pool = SoundPool.Builder()
                .setMaxStreams(2)
                .setAudioAttributes(audioAttributes)
                .build()

            pool.setOnLoadCompleteListener { sp, sampleId, status ->
                try {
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
                            try {
                                sp.unload(sampleId)
                            } catch (_: Throwable) {
                            }
                            loadingFromCustomFile = false
                            isLoaded = false
                            soundId = try {
                                sp.load(appContext, R.raw.purr, 1)
                            } catch (_: Throwable) {
                                0
                            }
                            if (soundId == 0) {
                                pendingPlay = false
                            }
                        } else {
                            pendingPlay = false
                        }
                    }
                } catch (_: Throwable) {
                }
            }

            soundPool = pool
            loadLocked(pool)
            pool
        } catch (_: Throwable) {
            soundPool = null
            soundId = 0
            isLoaded = false
            pendingPlay = false
            null
        }
    }

    private fun loadLocked(pool: SoundPool) {
        try {
            val custom = customFile(appContext)
            if (custom.exists() && custom.isFile && custom.length() > 0L) {
                loadingFromCustomFile = true
                val customId = try {
                    pool.load(custom.absolutePath, 1)
                } catch (_: Throwable) {
                    0
                }
                if (customId != 0) {
                    soundId = customId
                    return
                }
            }
            loadingFromCustomFile = false
            soundId = try {
                pool.load(appContext, R.raw.purr, 1)
            } catch (_: Throwable) {
                0
            }
        } catch (_: Throwable) {
            loadingFromCustomFile = false
            soundId = 0
        }
    }

    fun reload() {
        try {
            synchronized(lock) {
                val pool = soundPool
                // Stay lazy if SoundPool has not been initialized yet; next play() will load the new file.
                if (isReleased || pool == null) return
                if (activeStreamId != 0) {
                    try {
                        pool.stop(activeStreamId)
                    } catch (_: Throwable) {
                    }
                    activeStreamId = 0
                }
                if (soundId != 0) {
                    try {
                        pool.unload(soundId)
                    } catch (_: Throwable) {
                    }
                    soundId = 0
                }
                isLoaded = false
                pendingPlay = false
                loadLocked(pool)
            }
        } catch (_: Throwable) {
        }
    }

    fun play() {
        try {
            synchronized(lock) {
                if (isReleased) return
                val pool = ensureInitializedLocked() ?: return
                if (soundId == 0) {
                    loadLocked(pool)
                }
                if (soundId == 0) return
                if (!isLoaded) {
                    pendingPlay = true
                    return
                }
                playLocked(pool)
            }
        } catch (_: Throwable) {
        }
    }

    private fun playLocked(pool: SoundPool) {
        try {
            if (activeStreamId != 0) {
                try {
                    pool.stop(activeStreamId)
                } catch (_: Throwable) {
                }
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
        } catch (_: Throwable) {
            activeStreamId = 0
        }
    }

    fun release() {
        try {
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
                if (pool != null) {
                    try {
                        if (streamId != 0) {
                            pool.stop(streamId)
                        }
                    } catch (_: Throwable) {
                    }
                    try {
                        pool.setOnLoadCompleteListener(null)
                    } catch (_: Throwable) {
                    }
                    try {
                        pool.release()
                    } catch (_: Throwable) {
                    }
                }
            }
        } catch (_: Throwable) {
        }
    }

    companion object {
        const val CUSTOM_PURR_FILE_NAME = "purr.mp3"

        fun customFile(context: Context): File =
            File(context.applicationContext.filesDir, CUSTOM_PURR_FILE_NAME)
    }
}
