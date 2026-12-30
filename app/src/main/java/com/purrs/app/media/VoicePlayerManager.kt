package com.purrs.app.media

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.MediaRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class VoicePlaybackState(
    val activeMessageId: String? = null,
    val isLoading: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
) {
    val progress: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Media3 ExoPlayer controller for instant voice note playback and smooth waveform scrubbing.
 */
class VoicePlayerManager(
    context: Context,
    private val mediaRepository: MediaRepository,
    private val scope: CoroutineScope,
) {
    private val player: ExoPlayer = ExoPlayer.Builder(context.applicationContext).build()

    private val _state = MutableStateFlow(VoicePlaybackState())
    val state: StateFlow<VoicePlaybackState> = _state.asStateFlow()

    private var loadJob: Job? = null
    private var progressJob: Job? = null
    private var pendingSeekFraction: Float? = null

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startProgressTicker()
            } else {
                progressJob?.cancel()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    val actualDur = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
                    _state.update { it.copy(isLoading = false, durationMs = actualDur) }
                    val seekFrac = pendingSeekFraction
                    if (seekFrac != null && actualDur > 0L) {
                        pendingSeekFraction = null
                        val targetMs = (actualDur * seekFrac.coerceIn(0f, 1f)).toLong()
                        player.seekTo(targetMs)
                        _state.update { it.copy(positionMs = targetMs) }
                    }
                }
                Player.STATE_ENDED -> {
                    progressJob?.cancel()
                    player.pause()
                    player.seekTo(0L)
                    _state.update {
                        VoicePlaybackState()
                    }
                }
                else -> Unit
            }
        }
    }

    init {
        player.addListener(listener)
    }

    fun toggleOrPlay(message: ChatMessage, onError: (String) -> Unit = {}) {
        val current = _state.value
        if (current.activeMessageId == message.id && !current.isLoading) {
            if (player.isPlaying) {
                player.pause()
            } else {
                player.play()
            }
            return
        }
        playMessage(message = message, initialSeekFraction = null, onError = onError)
    }

    fun seekTo(message: ChatMessage, fraction: Float, onError: (String) -> Unit = {}) {
        val clamped = fraction.coerceIn(0f, 1f)
        val current = _state.value
        if (current.activeMessageId == message.id && !current.isLoading) {
            val dur = player.duration.takeIf { it > 0L }
                ?: current.durationMs.takeIf { it > 0L }
                ?: (message.durationSec * 1000L)
            if (dur > 0L) {
                val targetMs = (dur * clamped).toLong()
                player.seekTo(targetMs)
                _state.update { it.copy(positionMs = targetMs, durationMs = dur) }
            }
            if (!player.isPlaying) {
                player.play()
            }
            return
        }
        playMessage(message = message, initialSeekFraction = clamped, onError = onError)
    }

    private fun playMessage(
        message: ChatMessage,
        initialSeekFraction: Float?,
        onError: (String) -> Unit,
    ) {
        loadJob?.cancel()
        progressJob?.cancel()
        player.stop()

        val fallbackDurationMs = (message.durationSec * 1000L).coerceAtLeast(1000L)
        pendingSeekFraction = initialSeekFraction
        _state.value = VoicePlaybackState(
            activeMessageId = message.id,
            isLoading = true,
            isPlaying = false,
            positionMs = if (initialSeekFraction != null) (fallbackDurationMs * initialSeekFraction).toLong() else 0L,
            durationMs = fallbackDurationMs,
        )

        loadJob = scope.launch(Dispatchers.Main) {
            try {
                val file = resolveAudioFile(message)
                player.setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                player.prepare()
                player.play()
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                _state.value = VoicePlaybackState()
                pendingSeekFraction = null
                onError(t.message ?: "Unable to play voice note")
            }
        }
    }

    private suspend fun resolveAudioFile(message: ChatMessage): File {
        val localPath = message.localMediaPath
        if (!localPath.isNullOrEmpty()) {
            val localFile = File(localPath)
            if (localFile.exists() && localFile.length() > 0L) return localFile
        }
        val mediaKey = message.mediaKey ?: throw IllegalStateException("Missing voice media key")
        return mediaRepository.getOrFetchDecryptedFile(mediaKey, message.iv)
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch(Dispatchers.Main) {
            while (isActive && player.isPlaying) {
                val dur = player.duration.takeIf { it > 0L } ?: _state.value.durationMs
                val pos = player.currentPosition.coerceAtLeast(0L)
                _state.update { it.copy(positionMs = pos, durationMs = dur) }
                delay(50L)
            }
        }
    }

    fun stop() {
        loadJob?.cancel()
        progressJob?.cancel()
        pendingSeekFraction = null
        player.stop()
        _state.value = VoicePlaybackState()
    }

    fun release() {
        stop()
        player.removeListener(listener)
        player.release()
    }
}
