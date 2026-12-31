package com.purrs.app.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.view.TextureView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.isMediaExpiredError
import com.purrs.app.ui.theme.PurrsThemeTokens
import com.purrs.app.ui.viewmodel.MediaSaveState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

internal object VideoThumbCache {
    private val cache = object : LruCache<String, Bitmap>(24) {}

    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }
}

internal fun extractVideoFrame(file: File): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.absolutePath)
        val raw = retriever.getFrameAtTime(200_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.getFrameAtTime()
        if (raw != null && (raw.width > 640 || raw.height > 640)) {
            val scale = 640f / maxOf(raw.width, raw.height).toFloat()
            val scaled = Bitmap.createScaledBitmap(
                raw,
                (raw.width * scale).toInt().coerceAtLeast(1),
                (raw.height * scale).toInt().coerceAtLeast(1),
                true,
            )
            if (scaled !== raw) raw.recycle()
            scaled
        } else {
            raw
        }
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

fun formatFileSizeLabel(bytes: Long): String {
    if (bytes <= 0L) return ""
    return when {
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    }
}

fun formatMediaDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

/**
 * Inline video message bubble:
 * - Decrypts & caches a frame thumbnail cleanly via MediaMetadataRetriever
 * - Tapping plays inline inside the chat bubble via Media3 ExoPlayer + TextureView
 * - Includes play/pause, progress bar, mute toggle, and fullscreen expand button
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoMessageBubble(
    message: ChatMessage,
    resolveMediaFile: suspend (ChatMessage) -> File,
    mediaExpiryDays: Int = 7,
    onOpenFullscreen: () -> Unit,
    onLongPress: () -> Unit = {},
    onDoubleTap: () -> Unit = {},
) {
    val colors = PurrsThemeTokens.colors
    val scope = rememberCoroutineScope()
    val cacheKey = message.mediaKey ?: message.localMediaPath ?: message.id

    var videoFile by remember(message.id, message.localMediaPath, message.mediaKey) {
        mutableStateOf(
            try {
                message.localMediaPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
            } catch (_: Throwable) {
                null
            }
        )
    }
    var thumbnail by remember(cacheKey) { mutableStateOf(VideoThumbCache.get(cacheKey)) }
    var isLoading by remember(message.id) { mutableStateOf(false) }
    var loadError by remember(message.id) { mutableStateOf<String?>(null) }
    var fetchReportedExpired by remember(message.id, message.isMediaExpired) {
        mutableStateOf(message.isMediaExpired)
    }
    var isInlinePlaying by remember(message.id) { mutableStateOf(false) }

    val expiredOnServer = remember(
        message.id,
        message.mediaKey,
        message.ts,
        message.isMediaExpired,
        fetchReportedExpired,
        mediaExpiryDays,
    ) {
        fetchReportedExpired || isExpiringMediaExpiredOnServer(message, mediaExpiryDays)
    }

    // Lazily fetch decrypted video and extract its thumbnail once per video
    LaunchedEffect(message.id, message.mediaKey, message.localMediaPath) {
        if (videoFile != null && thumbnail != null) return@LaunchedEffect
        if (videoFile == null && expiredOnServer && !message.isOptimistic) return@LaunchedEffect
        if (message.mediaKey == null && message.localMediaPath == null) return@LaunchedEffect
        isLoading = true
        loadError = null
        try {
            val resolved = withContext(Dispatchers.IO) {
                videoFile ?: resolveMediaFile(message)
            }
            videoFile = resolved
            val existingThumb = VideoThumbCache.get(cacheKey)
            if (existingThumb != null) {
                thumbnail = existingThumb
            } else {
                val frame = withContext(Dispatchers.IO) { extractVideoFrame(resolved) }
                if (frame != null) {
                    VideoThumbCache.put(cacheKey, frame)
                    thumbnail = frame
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            if (t.isMediaExpiredError()) {
                fetchReportedExpired = true
                loadError = null
            } else if (!message.isOptimistic) {
                loadError = "Unable to load video"
            }
        } finally {
            isLoading = false
        }
    }

    val currentFile = videoFile
    if (currentFile == null && expiredOnServer && !message.isOptimistic) {
        ExpiredMediaCard(
            expiryDays = mediaExpiryDays,
            modifier = Modifier
                .combinedClickable(
                    onClick = {},
                    onDoubleClick = onDoubleTap,
                    onLongClick = onLongPress,
                ),
        )
    } else {
        val aspectRatio = remember(thumbnail) {
            val bmp = thumbnail
            if (bmp != null && bmp.width > 0 && bmp.height > 0) {
                (bmp.width.toFloat() / bmp.height.toFloat()).coerceIn(0.75f, 1.78f)
            } else {
                16f / 10f
            }
        }

        Column {
            Box(
                modifier = Modifier
                    .width(244.dp)
                    .aspectRatio(aspectRatio)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF141413)),
                contentAlignment = Alignment.Center,
            ) {
                if (isInlinePlaying && currentFile != null) {
                    InlineExoVideoPlayer(
                        file = currentFile,
                        onCloseInline = { isInlinePlaying = false },
                        onOpenFullscreen = {
                            isInlinePlaying = false
                            onOpenFullscreen()
                        },
                        onLongPress = onLongPress,
                        onDoubleTap = onDoubleTap,
                    )
                } else {
                    val bmp = thumbnail
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .combinedClickable(
                                enabled = !isLoading,
                                onClick = {
                                    if (currentFile != null) {
                                        isInlinePlaying = true
                                    } else {
                                        scope.launch {
                                            isLoading = true
                                            loadError = null
                                            try {
                                                val resolved = withContext(Dispatchers.IO) { resolveMediaFile(message) }
                                                videoFile = resolved
                                                isInlinePlaying = true
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (t: Throwable) {
                                                if (t.isMediaExpiredError()) {
                                                    fetchReportedExpired = true
                                                    loadError = null
                                                } else {
                                                    loadError = "Unable to play video"
                                                }
                                            } finally {
                                                isLoading = false
                                            }
                                        }
                                    }
                                },
                                onDoubleClick = onDoubleTap,
                                onLongClick = onLongPress,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Video thumbnail",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.22f)),
                            )
                        }

                        // Center play button or spinner
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.62f))
                                .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isLoading || message.isOptimistic) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    strokeWidth = 2.2.dp,
                                    color = Color.White,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Play video",
                                    tint = Color.White,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }

                        // Single clean bottom-left pill: duration · size
                        val metaPill = remember(message.durationSec, message.fileSize, currentFile) {
                            val dur = if (message.durationSec > 0) formatMediaDuration(message.durationSec) else ""
                            val sz = formatFileSizeLabel(
                                if (message.fileSize > 0L) message.fileSize else currentFile?.length() ?: 0L
                            )
                            listOf(dur, sz).filter { it.isNotEmpty() }.joinToString(" · ")
                        }
                        if (metaPill.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color.Black.copy(alpha = 0.58f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = metaPill,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = Color.White,
                                )
                            }
                        }

                        if (loadError != null && !message.isOptimistic) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(8.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(colors.error.copy(alpha = 0.85f))
                                    .padding(horizontal = 6.dp, vertical = 3.dp),
                            ) {
                                Text(
                                    text = "Tap to retry",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = Color.White,
                                )
                            }
                        }
                    }
                }
            }
            if (currentFile != null && expiredOnServer && !message.isOptimistic) {
                Text(
                    text = "Saved on device",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = colors.textMuted,
                    modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InlineExoVideoPlayer(
    file: File,
    onCloseInline: () -> Unit,
    onOpenFullscreen: () -> Unit,
    onLongPress: () -> Unit = {},
    onDoubleTap: () -> Unit = {},
) {
    val context = LocalContext.current
    val appContext = context.applicationContext

    var isPlaying by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

    val exoPlayer = remember(file.absolutePath) {
        ExoPlayer.Builder(appContext).build().apply {
            setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
            prepare()
            playWhenReady = true
        }
    }

    var textureViewRef by remember(file.absolutePath) { mutableStateOf<TextureView?>(null) }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val d = exoPlayer.duration
                    if (d > 0L) durationMs = d
                } else if (playbackState == Player.STATE_ENDED) {
                    exoPlayer.seekTo(0L)
                    exoPlayer.pause()
                    onCloseInline()
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            textureViewRef?.let { exoPlayer.clearVideoTextureView(it) }
            exoPlayer.release()
        }
    }

    LaunchedEffect(exoPlayer, isPlaying) {
        while (isActive && isPlaying) {
            positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            val d = exoPlayer.duration
            if (d > 0L) durationMs = d
            delay(100L)
        }
    }

    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .combinedClickable(
                onClick = {
                    if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                },
                onDoubleClick = onDoubleTap,
                onLongClick = onLongPress,
            ),
    ) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    textureViewRef = tv
                    exoPlayer.setVideoTextureView(tv)
                }
            },
            modifier = Modifier.fillMaxSize(),
        )

        // Centered pause/play badge when paused
        if (!isPlaying) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PlayArrow,
                    contentDescription = "Resume",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
        }

        // Top controls: mute & fullscreen
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable {
                        isMuted = !isMuted
                        exoPlayer.volume = if (isMuted) 0f else 1f
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = if (isMuted) "Unmute" else "Mute",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f))
                    .clickable(onClick = onOpenFullscreen),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Fullscreen,
                    contentDescription = "Fullscreen",
                    tint = Color.White,
                    modifier = Modifier.size(17.dp),
                )
            }
        }

        // Bottom live progress bar + timestamp
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.48f))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.28f),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = formatMediaDuration((positionMs / 1000L).toInt()),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontFeatureSettings = "tnum"),
                    color = Color.White,
                )
                if (durationMs > 0L) {
                    Text(
                        text = formatMediaDuration((durationMs / 1000L).toInt()),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontFeatureSettings = "tnum"),
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }
            }
        }
    }
}

/**
 * Full-screen video player dialog with scrub slider, mute toggle, and Save to Gallery action.
 */
@Composable
fun FullscreenVideoDialog(
    message: ChatMessage,
    resolveMediaFile: suspend (ChatMessage) -> File,
    saveState: MediaSaveState = MediaSaveState.Idle,
    onSaveToGallery: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val appContext = context.applicationContext

    var file by remember(message.id) {
        mutableStateOf(
            message.localMediaPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        )
    }
    var errorMsg by remember(message.id) { mutableStateOf<String?>(null) }
    var inlineBanner by remember(message.id) { mutableStateOf<Pair<String, Boolean>?>(null) }

    LaunchedEffect(message.id, saveState) {
        when (saveState) {
            is MediaSaveState.Saved -> {
                inlineBanner = "Video saved to Gallery" to false
                delay(2000L)
                inlineBanner = null
            }
            is MediaSaveState.Failed -> {
                inlineBanner = saveState.message to true
                delay(3500L)
                inlineBanner = null
            }
            else -> {}
        }
    }

    LaunchedEffect(message.id) {
        if (file != null) return@LaunchedEffect
        try {
            file = withContext(Dispatchers.IO) { resolveMediaFile(message) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            errorMsg = t.message ?: "Unable to load video"
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFA0E0E0D)),
        ) {
            val resolvedFile = file
            if (resolvedFile != null) {
                var isPlaying by remember { mutableStateOf(true) }
                var isMuted by remember { mutableStateOf(false) }
                var positionMs by remember { mutableLongStateOf(0L) }
                var durationMs by remember { mutableLongStateOf(0L) }
                var videoAspect by remember { mutableFloatStateOf(16f / 9f) }

                val exoPlayer = remember(resolvedFile.absolutePath) {
                    ExoPlayer.Builder(appContext).build().apply {
                        setMediaItem(MediaItem.fromUri(Uri.fromFile(resolvedFile)))
                        prepare()
                        playWhenReady = true
                    }
                }

                var textureViewRef by remember(resolvedFile.absolutePath) { mutableStateOf<TextureView?>(null) }

                DisposableEffect(exoPlayer) {
                    val listener = object : Player.Listener {
                        override fun onIsPlayingChanged(playing: Boolean) {
                            isPlaying = playing
                        }

                        override fun onPlaybackStateChanged(playbackState: Int) {
                            if (playbackState == Player.STATE_READY) {
                                val d = exoPlayer.duration
                                if (d > 0L) durationMs = d
                            } else if (playbackState == Player.STATE_ENDED) {
                                exoPlayer.seekTo(0L)
                                exoPlayer.pause()
                            }
                        }

                        override fun onVideoSizeChanged(videoSize: VideoSize) {
                            if (videoSize.width > 0 && videoSize.height > 0) {
                                videoAspect = (videoSize.width.toFloat() / videoSize.height.toFloat())
                                    .coerceIn(0.45f, 2.4f)
                            }
                        }
                    }
                    exoPlayer.addListener(listener)
                    onDispose {
                        exoPlayer.removeListener(listener)
                        textureViewRef?.let { exoPlayer.clearVideoTextureView(it) }
                        exoPlayer.release()
                    }
                }

                LaunchedEffect(exoPlayer, isPlaying) {
                    while (isActive && isPlaying) {
                        positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                        val d = exoPlayer.duration
                        if (d > 0L) durationMs = d
                        delay(80L)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable {
                            if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    AndroidView(
                        factory = { ctx ->
                            TextureView(ctx).also { tv ->
                                textureViewRef = tv
                                exoPlayer.setVideoTextureView(tv)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(videoAspect),
                    )
                }

                // Bottom scrubber & playback controls
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.58f))
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    val safeDuration = durationMs.coerceAtLeast(1L)
                    Slider(
                        value = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f),
                        onValueChange = { frac ->
                            val target = (safeDuration * frac).toLong()
                            positionMs = target
                            exoPlayer.seekTo(target)
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.White,
                            inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.16f))
                                    .clickable {
                                        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) "Pause" else "Play",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Text(
                                text = "${formatMediaDuration((positionMs / 1000L).toInt())} / ${formatMediaDuration((durationMs / 1000L).toInt())}",
                                style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                                color = Color.White,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable {
                                    isMuted = !isMuted
                                    exoPlayer.volume = if (isMuted) 0f else 1f
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            } else if (errorMsg != null) {
                Text(
                    text = errorMsg ?: "Unable to load video",
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            // Top bar: Save & Close
            val isSaving = saveState is MediaSaveState.Saving
            val isSaved = saveState is MediaSaveState.Saved
            val isFailed = saveState is MediaSaveState.Failed
            Row(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            when {
                                isSaved -> Color(0xCC2E5E42)
                                isFailed -> Color(0xCC8F3D36)
                                else -> Color(0x88000000)
                            }
                        )
                        .clickable(enabled = !isSaving && !isSaved, onClick = onSaveToGallery)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    when {
                        isSaving -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 1.8.dp,
                                color = Color.White,
                            )
                            Text(
                                text = "Saving…",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = Color.White,
                            )
                        }
                        isSaved -> {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "Saved",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Saved",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = Color.White,
                            )
                        }
                        isFailed -> {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Retry save",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = Color.White,
                            )
                        }
                        else -> {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Save video",
                                tint = Color.White,
                                modifier = Modifier.size(17.dp),
                            )
                            Text(
                                text = "Save",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                color = Color.White,
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x88000000))
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close video",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            inlineBanner?.let { (msg, isErr) ->
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 60.dp, start = 20.dp, end = 20.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (isErr) Color(0xE68F3D36) else Color(0xE6262522))
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

/**
 * WhatsApp-style document card rendered inline in chat bubbles.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DocumentMessageBubble(
    message: ChatMessage,
    isOpening: Boolean,
    onOpenDocument: () -> Unit,
    onLongPress: () -> Unit = {},
    onDoubleTap: () -> Unit = {},
) {
    val colors = PurrsThemeTokens.colors
    val displayName = remember(message.fileName, message.mimeType) {
        message.fileName?.takeIf { it.isNotBlank() } ?: "Document"
    }
    val ext = remember(displayName, message.mimeType) {
        val fromName = displayName.substringAfterLast('.', "").uppercase(Locale.US)
        when {
            fromName.length in 1..5 && displayName.contains('.') -> fromName
            message.mimeType?.contains("pdf", ignoreCase = true) == true -> "PDF"
            message.mimeType?.contains("word", ignoreCase = true) == true -> "DOC"
            message.mimeType?.contains("sheet", ignoreCase = true) == true -> "XLS"
            message.mimeType?.contains("zip", ignoreCase = true) == true -> "ZIP"
            message.mimeType?.contains("text", ignoreCase = true) == true -> "TXT"
            else -> "FILE"
        }
    }
    val badgeColor = remember(ext) {
        when (ext) {
            "PDF" -> Color(0xFFD94A4A)
            "DOC", "DOCX" -> Color(0xFF3A7BD5)
            "XLS", "XLSX", "CSV" -> Color(0xFF2B9348)
            "PPT", "PPTX" -> Color(0xFFD97736)
            "ZIP", "RAR", "7Z", "TAR", "GZ" -> Color(0xFFB5832A)
            "MP3", "WAV", "M4A", "OGG" -> Color(0xFF7B61FF)
            else -> Color(0xFF5C6B73)
        }
    }
    val subtitle = remember(message.fileSize, ext) {
        val sizeText = formatFileSizeLabel(message.fileSize)
        if (sizeText.isNotEmpty()) "$sizeText · $ext" else ext
    }

    Row(
        modifier = Modifier
            .widthIn(min = 210.dp, max = 264.dp)
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(
                onClick = {
                    if (!message.isOptimistic && !isOpening) {
                        onOpenDocument()
                    }
                },
                onDoubleClick = onDoubleTap,
                onLongClick = onLongPress,
            )
            .padding(horizontal = 2.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(badgeColor),
            contentAlignment = Alignment.Center,
        ) {
            if (ext == "FILE") {
                Icon(
                    imageVector = Icons.Rounded.Description,
                    contentDescription = "Document",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp),
                )
            } else {
                Text(
                    text = ext.take(4),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (message.isOptimistic) "Encrypting & uploading…" else subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textMuted,
                maxLines = 1,
            )
        }

        if (message.isOptimistic || isOpening) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = colors.accent,
            )
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = "Open document",
                tint = colors.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
