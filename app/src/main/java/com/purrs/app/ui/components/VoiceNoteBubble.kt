package com.purrs.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.PurrsConstants
import com.purrs.app.media.VoicePlaybackState
import com.purrs.app.ui.theme.PurrsThemeTokens
import kotlin.math.roundToInt

@Composable
fun VoiceNoteBubble(
    message: ChatMessage,
    playbackState: VoicePlaybackState,
    onTogglePlay: () -> Unit,
    onSeek: (Float) -> Unit,
    onLongPress: () -> Unit = {},
) {
    val colors = PurrsThemeTokens.colors
    val isActive = playbackState.activeMessageId == message.id
    val isLoading = isActive && playbackState.isLoading
    val isPlaying = isActive && playbackState.isPlaying

    var dragging by remember(message.id) { mutableStateOf(false) }
    var dragFraction by remember(message.id) { mutableFloatStateOf(0f) }
    var waveformWidthPx by remember(message.id) { mutableFloatStateOf(1f) }

    val displayProgress = when {
        dragging -> dragFraction
        isActive -> playbackState.progress
        else -> 0f
    }

    val totalSec = if (isActive && playbackState.durationMs > 0L) {
        (playbackState.durationMs / 1000.0).roundToInt().coerceAtLeast(1)
    } else {
        message.durationSec.coerceAtLeast(1)
    }

    val displaySec = if (dragging) {
        (totalSec * dragFraction).roundToInt()
    } else if (isActive && (isPlaying || playbackState.positionMs > 0L)) {
        (playbackState.positionMs / 1000.0).roundToInt()
    } else {
        totalSec
    }

    Row(
        modifier = Modifier.widthIn(min = 196.dp, max = 236.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(colors.accent)
                .clickable(onClick = onTogglePlay),
            contentAlignment = Alignment.Center,
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.accentFg,
                )
            } else {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause voice note" else "Play voice note",
                    tint = colors.accentFg,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // Interactive scrubbable waveform matching Purrs VOICE_WAVE_HEIGHTS
        Row(
            modifier = Modifier
                .weight(1f)
                .height(28.dp)
                .onSizeChanged { waveformWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(message.id) {
                    detectTapGestures(
                        onLongPress = { onLongPress() },
                        onTap = { offset ->
                            val frac = (offset.x / waveformWidthPx).coerceIn(0f, 1f)
                            onSeek(frac)
                        },
                    )
                }
                .pointerInput(message.id) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            dragging = true
                            dragFraction = (offset.x / waveformWidthPx).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            dragFraction = (change.position.x / waveformWidthPx).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            val target = dragFraction
                            dragging = false
                            onSeek(target)
                        },
                        onDragCancel = {
                            dragging = false
                        },
                    )
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val bars = PurrsConstants.VOICE_WAVE_HEIGHTS
            val activeCount = (displayProgress * bars.size).roundToInt()
            bars.forEachIndexed { idx, ratio ->
                val filled = idx < activeCount
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .fillMaxHeight(ratio.coerceIn(0.25f, 1f))
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (filled) colors.accent else colors.borderStrong),
                )
            }
        }

        Text(
            text = formatVoiceSeconds(displaySec),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.5.sp,
                fontFeatureSettings = "tnum",
            ),
            color = colors.textMuted,
        )
    }
}

fun formatVoiceSeconds(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return "$mins:${secs.toString().padStart(2, '0')}"
}
