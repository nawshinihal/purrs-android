package com.purrs.app.media

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import com.purrs.app.data.PurrsConstants
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class RecordedVoiceNote(
    val file: File,
    val mimeType: String,
    val durationSec: Int,
)

/**
 * Native MediaRecorder wrapper supporting AAC (audio/mp4) for universal Android/iOS/Web playback
 * and optional Opus (audio/ogg) on Android 10+.
 */
class VoiceRecorderManager(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var activeMimeType: String = "audio/mp4"
    private var startedAtMs: Long = 0L

    val isRecording: Boolean
        get() = recorder != null

    fun start(useOpus: Boolean = false) {
        cancel()

        val shouldUseOpus = useOpus && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        val extension = if (shouldUseOpus) "ogg" else "m4a"
        activeMimeType = if (shouldUseOpus) "audio/ogg" else "audio/mp4"

        val outFile = File(context.cacheDir, "purrs_voice_${System.currentTimeMillis()}.$extension")
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        try {
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            if (shouldUseOpus && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                mr.setOutputFormat(MediaRecorder.OutputFormat.OGG)
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.OPUS)
                mr.setAudioSamplingRate(48_000)
                mr.setAudioEncodingBitRate(48_000)
            } else {
                mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                mr.setAudioSamplingRate(44_100)
                mr.setAudioEncodingBitRate(64_000)
            }
            mr.setAudioChannels(1)
            mr.setMaxDuration(PurrsConstants.MAX_VOICE_SECONDS * 1000)
            mr.setOutputFile(outFile.absolutePath)
            mr.prepare()
            mr.start()

            recorder = mr
            outputFile = outFile
            startedAtMs = System.currentTimeMillis()
        } catch (t: Throwable) {
            runCatching { mr.release() }
            runCatching { outFile.delete() }
            recorder = null
            outputFile = null
            throw t
        }
    }

    fun stopAndFinalize(): RecordedVoiceNote? {
        val mr = recorder ?: return null
        val file = outputFile
        val elapsedSec = max(
            1,
            min(
                PurrsConstants.MAX_VOICE_SECONDS,
                ((System.currentTimeMillis() - startedAtMs) / 1000.0).roundToInt(),
            ),
        )

        recorder = null
        outputFile = null

        val stoppedCleanly = runCatching { mr.stop() }.isSuccess
        runCatching { mr.reset() }
        runCatching { mr.release() }

        if (!stoppedCleanly || file == null || !file.exists() || file.length() == 0L) {
            runCatching { file?.delete() }
            return null
        }

        return RecordedVoiceNote(
            file = file,
            mimeType = activeMimeType,
            durationSec = elapsedSec,
        )
    }

    fun cancel() {
        val mr = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        if (mr != null) {
            runCatching { mr.stop() }
            runCatching { mr.reset() }
            runCatching { mr.release() }
        }
        runCatching { file?.delete() }
    }
}
