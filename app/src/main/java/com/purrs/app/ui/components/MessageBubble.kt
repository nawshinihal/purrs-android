package com.purrs.app.ui.components

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.rounded.Brush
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.ReplySnapshot
import com.purrs.app.data.isMediaExpiredError
import com.purrs.app.media.EncryptedMediaRequest
import com.purrs.app.media.VoicePlaybackState
import com.purrs.app.ui.theme.PurrsThemeTokens
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MessageRow(
    message: ChatMessage,
    activeSender: String,
    nicknames: Map<String, String>,
    isOutgoing: Boolean,
    isGroupedWithPrev: Boolean,
    showMeta: Boolean,
    isSeen: Boolean,
    isHighlighted: Boolean,
    showSenderName: Boolean,
    compactMode: Boolean,
    mediaExpiryDays: Int,
    voicePlayback: VoicePlaybackState,
    onLongPress: () -> Unit,
    onDoubleTap: () -> Unit,
    onSwipeReply: () -> Unit,
    onJumpToMessage: (String) -> Unit,
    onImageClick: () -> Unit,
    onDrawOnTopDoodle: () -> Unit,
    onRetrySend: () -> Unit,
    onOpenVideoFullscreen: () -> Unit,
    onOpenDocument: () -> Unit,
    openingDocumentId: String?,
    resolveMediaFile: suspend (ChatMessage) -> File,
    onToggleVoice: () -> Unit,
    onSeekVoice: (Float) -> Unit,
    onPlayTttCell: (Int) -> Unit,
    onResetTtt: () -> Unit,
    onPlayRpsChoice: (String) -> Unit,
    onResetRps: () -> Unit,
    onPlayC4Column: (Int) -> Unit,
    onResetC4: () -> Unit,
    onSubmitGmaAnswer: (String) -> Unit,
    onNextGmaPrompt: () -> Unit,
    onQueensSolved: (Long) -> Unit,
    onNewQueensBoard: () -> Unit,
    onSetHangmanWord: (String, String) -> Unit,
    onGuessHangmanLetter: (Char) -> Unit,
    onNextHangmanRound: () -> Unit,
    onTangoSolved: (Long) -> Unit,
    onNewTangoBoard: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 54.dp.toPx() }
    val maxSwipePx = with(density) { 76.dp.toPx() }

    var rawDragX by remember(message.id) { mutableFloatStateOf(0f) }
    var isDragging by remember(message.id) { mutableStateOf(false) }
    var hapticFired by remember(message.id) { mutableStateOf(false) }

    val animatedOffsetX by animateFloatAsState(
        targetValue = if (isDragging) rawDragX else 0f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 500f),
        label = "swipe_reply_offset",
    )
    val swipeProgress = (animatedOffsetX / swipeThresholdPx).coerceIn(0f, 1f)

    val highlightColor by animateColorAsState(
        targetValue = if (isHighlighted) colors.accent.copy(alpha = 0.16f) else Color.Transparent,
        animationSpec = tween(320),
        label = "jump_highlight",
    )

    val topPadding = when {
        isGroupedWithPrev && compactMode -> 2.dp
        isGroupedWithPrev -> 3.dp
        compactMode -> 6.dp
        else -> 10.dp
    }

    val isEmojiSticker = message.type == "sticker" && message.mediaKey == null && message.localMediaPath == null
    val isImageSticker = message.type == "sticker" && (message.mediaKey != null || message.localMediaPath != null)
    val isPhoto = message.type == "image" || message.type == "gif-mood"
    val isDoodle = message.type == "doodle"
    val isVoice = message.type == "voice"
    val isVideo = message.type == "video"
    val isDocument = message.type == "file"
    val isGame = message.type == "game"

    val bubbleShape = RoundedCornerShape(
        topStart = if (!isOutgoing && isGroupedWithPrev) 6.dp else 16.dp,
        topEnd = if (isOutgoing && isGroupedWithPrev) 6.dp else 16.dp,
        bottomStart = 16.dp,
        bottomEnd = 16.dp,
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topPadding)
            .clip(RoundedCornerShape(12.dp))
            .background(highlightColor)
            .draggable(
                orientation = Orientation.Horizontal,
                state = rememberDraggableState { delta ->
                    isDragging = true
                    val next = (rawDragX + delta).coerceIn(0f, maxSwipePx)
                    rawDragX = next
                    if (next >= swipeThresholdPx && !hapticFired) {
                        hapticFired = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    } else if (next < swipeThresholdPx * 0.7f && hapticFired) {
                        hapticFired = false
                    }
                },
                onDragStopped = {
                    val triggered = rawDragX >= swipeThresholdPx
                    isDragging = false
                    rawDragX = 0f
                    hapticFired = false
                    if (triggered) {
                        onSwipeReply()
                    }
                },
            ),
    ) {
        // Subtle reply icon indicator on the left while swiping right
        if (swipeProgress > 0.05f) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp)
                    .size(28.dp)
                    .alpha(swipeProgress)
                    .clip(CircleShape)
                    .background(if (swipeProgress >= 1f) colors.accent else colors.surfaceSubtle)
                    .border(
                        width = 1.dp,
                        color = if (swipeProgress >= 1f) colors.accent else colors.borderStrong,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Reply,
                    contentDescription = "Reply",
                    tint = if (swipeProgress >= 1f) colors.accentFg else colors.textMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(animatedOffsetX.roundToInt(), 0) },
            horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start,
        ) {
            if (showSenderName && !isOutgoing && !isGroupedWithPrev) {
                Text(
                    text = PurrsConstants.displayName(message.sender, nicknames),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = colors.accent,
                    modifier = Modifier.padding(start = 6.dp, bottom = 2.dp),
                )
            }
            val hasLocalMediaFile = message.isSavedOnDevice || !message.localMediaPath.isNullOrBlank()
            val isUnsavedExpiredPhoto = isPhoto &&
                !message.isOptimistic &&
                !hasLocalMediaFile &&
                isExpiringMediaExpiredOnServer(message, mediaExpiryDays)
            Box(
                modifier = Modifier
                    .widthIn(max = 292.dp)
                    .alpha(if (message.isOptimistic) 0.78f else 1f)
                    .combinedClickable(
                        onClick = {
                            if (message.sendFailed && isOutgoing) {
                                onRetrySend()
                            } else if ((isPhoto && !isUnsavedExpiredPhoto) || isImageSticker || isDoodle) {
                                onImageClick()
                            }
                        },
                        onDoubleClick = onDoubleTap,
                        onLongClick = onLongPress,
                    ),
            ) {
                when {
                    isEmojiSticker -> {
                        Column(horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start) {
                            message.replyTo?.let { reply ->
                                ReplyQuoteBlock(
                                    reply = reply,
                                    nicknames = nicknames,
                                    onClick = { onJumpToMessage(reply.id) },
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            Text(
                                text = message.text,
                                fontSize = 46.sp,
                                lineHeight = 52.sp,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }

                    isImageSticker -> {
                        Column(horizontalAlignment = if (isOutgoing) Alignment.End else Alignment.Start) {
                            message.replyTo?.let { reply ->
                                ReplyQuoteBlock(
                                    reply = reply,
                                    nicknames = nicknames,
                                    onClick = { onJumpToMessage(reply.id) },
                                    modifier = Modifier.padding(bottom = 4.dp),
                                )
                            }
                            EncryptedAsyncMedia(
                                message = message,
                                contentDescription = "Sticker",
                                contentScale = ContentScale.Fit,
                                transparentBackground = true,
                                imageModifier = Modifier.size(164.dp),
                            )
                        }
                    }

                    isPhoto -> {
                        Column(
                            modifier = Modifier
                                .clip(bubbleShape)
                                .background(if (isOutgoing) colors.bubbleOut else colors.bubbleIn)
                                .border(BorderStroke(1.dp, colors.border), bubbleShape)
                                .padding(4.dp),
                        ) {
                            message.replyTo?.let { reply ->
                                ReplyQuoteBlock(
                                    reply = reply,
                                    nicknames = nicknames,
                                    onClick = { onJumpToMessage(reply.id) },
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp, vertical = 4.dp),
                                )
                            }
                            EncryptedAsyncMedia(
                                message = message,
                                contentDescription = "Photo",
                                contentScale = ContentScale.Fit,
                                mediaExpiryDays = mediaExpiryDays,
                                showSavedCaption = true,
                                imageModifier = Modifier
                                    .widthIn(min = 140.dp, max = 260.dp)
                                    .heightIn(min = 100.dp, max = 280.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                        }
                    }

                    isDoodle -> {
                        Column(
                            modifier = Modifier
                                .clip(bubbleShape)
                                .background(if (isOutgoing) colors.bubbleOut else colors.bubbleIn)
                                .border(BorderStroke(1.dp, colors.border), bubbleShape)
                                .padding(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            message.replyTo?.let { reply ->
                                ReplyQuoteBlock(
                                    reply = reply,
                                    nicknames = nicknames,
                                    onClick = { onJumpToMessage(reply.id) },
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                                )
                            }
                            EncryptedAsyncMedia(
                                message = message,
                                contentDescription = "Doodle",
                                contentScale = ContentScale.Fit,
                                imageModifier = Modifier
                                    .widthIn(min = 160.dp, max = 252.dp)
                                    .heightIn(min = 110.dp, max = 220.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                            if (!message.isOptimistic) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(onClick = onDrawOnTopDoodle)
                                        .padding(horizontal = 8.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Brush,
                                        contentDescription = "Draw on top",
                                        tint = colors.textMuted,
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Draw on top",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                        color = colors.textMuted,
                                    )
                                }
                            }
                        }
                    }

                    isVideo -> {
                        Column(
                            modifier = Modifier
                                .clip(bubbleShape)
                                .background(if (isOutgoing) colors.bubbleOut else colors.bubbleIn)
                                .border(BorderStroke(1.dp, colors.border), bubbleShape)
                                .padding(4.dp),
                        ) {
                            message.replyTo?.let { reply ->
                                ReplyQuoteBlock(
                                    reply = reply,
                                    nicknames = nicknames,
                                    onClick = { onJumpToMessage(reply.id) },
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                                )
                            }
                            VideoMessageBubble(
                                message = message,
                                resolveMediaFile = resolveMediaFile,
                                mediaExpiryDays = mediaExpiryDays,
                                onOpenFullscreen = onOpenVideoFullscreen,
                                onLongPress = onLongPress,
                                onDoubleTap = onDoubleTap,
                            )
                        }
                    }

                    isDocument -> {
                        Column(
                            modifier = Modifier
                                .clip(bubbleShape)
                                .background(if (isOutgoing) colors.bubbleOut else colors.bubbleIn)
                                .border(BorderStroke(1.dp, colors.border), bubbleShape)
                                .padding(
                                    horizontal = if (compactMode) 10.dp else 11.dp,
                                    vertical = if (compactMode) 8.dp else 9.dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            message.replyTo?.let { reply ->
                                ReplyQuoteBlock(
                                    reply = reply,
                                    nicknames = nicknames,
                                    onClick = { onJumpToMessage(reply.id) },
                                )
                            }
                            DocumentMessageBubble(
                                message = message,
                                isOpening = openingDocumentId == message.id,
                                onOpenDocument = onOpenDocument,
                                onLongPress = onLongPress,
                                onDoubleTap = onDoubleTap,
                            )
                        }
                    }

                    isVoice -> {
                        Column(
                            modifier = Modifier
                                .clip(bubbleShape)
                                .background(if (isOutgoing) colors.bubbleOut else colors.bubbleIn)
                                .border(BorderStroke(1.dp, colors.border), bubbleShape)
                                .padding(
                                    horizontal = if (compactMode) 10.dp else 12.dp,
                                    vertical = if (compactMode) 8.dp else 10.dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            message.replyTo?.let { reply ->
                                ReplyQuoteBlock(
                                    reply = reply,
                                    nicknames = nicknames,
                                    onClick = { onJumpToMessage(reply.id) },
                                )
                            }
                            VoiceNoteBubble(
                                message = message,
                                playbackState = voicePlayback,
                                onTogglePlay = onToggleVoice,
                                onSeek = onSeekVoice,
                                onLongPress = onLongPress,
                            )
                        }
                    }

                    isGame -> {
                        Column(
                            modifier = Modifier
                                .clip(bubbleShape)
                                .background(if (isOutgoing) colors.bubbleOut else colors.bubbleIn)
                                .border(BorderStroke(1.dp, colors.border), bubbleShape)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            message.replyTo?.let { reply ->
                                ReplyQuoteBlock(
                                    reply = reply,
                                    nicknames = nicknames,
                                    onClick = { onJumpToMessage(reply.id) },
                                )
                            }
                            GameBubbleContent(
                                message = message,
                                activeSender = activeSender,
                                nicknames = nicknames,
                                onPlayTttCell = onPlayTttCell,
                                onResetTtt = onResetTtt,
                                onPlayRpsChoice = onPlayRpsChoice,
                                onResetRps = onResetRps,
                                onPlayC4Column = onPlayC4Column,
                                onResetC4 = onResetC4,
                                onSubmitGmaAnswer = onSubmitGmaAnswer,
                                onNextGmaPrompt = onNextGmaPrompt,
                                onQueensSolved = onQueensSolved,
                                onNewQueensBoard = onNewQueensBoard,
                                onSetHangmanWord = onSetHangmanWord,
                                onGuessHangmanLetter = onGuessHangmanLetter,
                                onNextHangmanRound = onNextHangmanRound,
                                onTangoSolved = onTangoSolved,
                                onNewTangoBoard = onNewTangoBoard,
                            )
                        }
                    }

                    else -> {
                        Column(
                            modifier = Modifier
                                .clip(bubbleShape)
                                .background(if (isOutgoing) colors.bubbleOut else colors.bubbleIn)
                                .border(BorderStroke(1.dp, colors.border), bubbleShape)
                                .padding(
                                    horizontal = if (compactMode) 11.dp else 13.dp,
                                    vertical = if (compactMode) 6.dp else 8.dp,
                                ),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            message.replyTo?.let { reply ->
                                ReplyQuoteBlock(
                                    reply = reply,
                                    nicknames = nicknames,
                                    onClick = { onJumpToMessage(reply.id) },
                                )
                            }
                            LinkifiedMessageText(
                                text = message.text,
                                style = if (compactMode) {
                                    MaterialTheme.typography.bodyMedium
                                } else {
                                    MaterialTheme.typography.bodyLarge
                                },
                                textColor = colors.text,
                                linkColor = if (colors.isDark) Color(0xFF8AB8E6) else Color(0xFF2B5F8A),
                                onNonLinkTap = {
                                    if (message.sendFailed && isOutgoing) onRetrySend()
                                },
                                onDoubleTap = onDoubleTap,
                                onLongPress = onLongPress,
                            )
                        }
                    }
                }
            }

            // Reaction badges
            if (message.reactions.isNotEmpty()) {
                ReactionBadgeRow(
                    reactions = message.reactions,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }

            // Compact metadata (timestamp + edited + Sent/Seen/Sending…/Not sent)
            if (showMeta || message.isOptimistic || message.sendFailed) {
                val timeLabel = remember(message.ts) { formatMessageTime(message.ts) }
                val statusText = when {
                    !isOutgoing -> null
                    message.sendFailed -> "Not sent · Tap to retry"
                    message.isOptimistic -> "Sending…"
                    isSeen -> "Seen"
                    else -> "Sent"
                }

                Row(
                    modifier = Modifier.padding(top = 3.dp, start = 4.dp, end = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = timeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = colors.textMuted,
                    )
                    if (message.edited) {
                        Text(
                            text = "· edited",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = colors.textMuted,
                        )
                    }
                    if (statusText != null) {
                        Text(
                            text = "· $statusText",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = if (isSeen || message.sendFailed) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = when {
                                message.sendFailed -> colors.error
                                isSeen -> colors.statusSeen
                                else -> colors.statusSent
                            },
                            modifier = if (message.sendFailed) {
                                Modifier.clickable(onClick = onRetrySend)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }
    }
}

internal fun isExpiringMediaExpiredOnServer(
    message: ChatMessage,
    expiryDays: Int,
): Boolean = try {
    if (message.isMediaExpired) {
        true
    } else {
        val mKey = message.mediaKey.orEmpty()
        val isExpiringMedia = mKey.startsWith("media/images/") || mKey.startsWith("media/videos/")
        if (!isExpiringMedia || message.ts <= 0L) {
            false
        } else {
            val safeDays = expiryDays.coerceAtLeast(1)
            (System.currentTimeMillis() - message.ts) >= safeDays * 86_400_000L
        }
    }
} catch (_: Throwable) {
    false
}

@Composable
internal fun ExpiredMediaCard(
    expiryDays: Int = 7,
    modifier: Modifier = Modifier,
) {
    val colors = PurrsThemeTokens.colors
    val safeDays = expiryDays.coerceAtLeast(1)
    Column(
        modifier = modifier
            .widthIn(min = 176.dp, max = 236.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceSubtle)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = "Media expired",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = colors.textMuted,
        )
        Text(
            text = "Removed after $safeDays days",
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted.copy(alpha = 0.78f),
        )
    }
}

@Composable
private fun EncryptedAsyncMedia(
    message: ChatMessage,
    contentDescription: String,
    contentScale: ContentScale,
    transparentBackground: Boolean = false,
    mediaExpiryDays: Int = 7,
    showSavedCaption: Boolean = false,
    imageModifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = PurrsThemeTokens.colors
    var loadError by remember(message.id, message.mediaKey, message.localMediaPath) {
        mutableStateOf<String?>(null)
    }
    var fetchReportedExpired by remember(message.id, message.mediaKey, message.localMediaPath) {
        mutableStateOf(false)
    }

    val isGif = remember(message.mimeType, message.localMediaPath) {
        message.mimeType?.contains("gif", ignoreCase = true) == true ||
            message.localMediaPath?.endsWith(".gif", ignoreCase = true) == true
    }

    val localFile: File? = remember(message.localMediaPath) {
        try {
            message.localMediaPath?.let { File(it) }?.takeIf { it.exists() && it.length() > 0L }
        } catch (_: Throwable) {
            null
        }
    }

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

    if (localFile == null && expiredOnServer && !message.isOptimistic) {
        ExpiredMediaCard(expiryDays = mediaExpiryDays)
    } else {
        val model: Any? = remember(localFile, message.mediaKey, message.iv, message.mimeType) {
            when {
                localFile != null -> localFile
                message.mediaKey != null && message.iv.isNotEmpty() -> EncryptedMediaRequest(
                    mediaKey = message.mediaKey,
                    iv = message.iv,
                    mimeType = message.mimeType,
                )
                else -> null
            }
        }

        val containerModifier = if (transparentBackground) {
            Modifier.background(Color.Transparent)
        } else {
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(colors.surfaceSubtle)
        }

        Column {
            Box(
                modifier = containerModifier,
                contentAlignment = Alignment.Center,
            ) {
                if (model != null) {
                    val request = remember(model, isGif) {
                        ImageRequest.Builder(context)
                            .data(model)
                            .allowHardware(false)
                            .crossfade(false)
                            .apply {
                                if (!isGif) {
                                    bitmapConfig(Bitmap.Config.ARGB_8888)
                                    colorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
                                }
                            }
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = contentDescription,
                        contentScale = contentScale,
                        onSuccess = {
                            loadError = null
                            fetchReportedExpired = false
                        },
                        onError = { err ->
                            val isExpiredErr = try {
                                err.result.throwable.isMediaExpiredError()
                            } catch (_: Throwable) {
                                false
                            }
                            if (isExpiredErr) {
                                fetchReportedExpired = true
                                loadError = null
                            } else {
                                loadError = "Unable to load media"
                            }
                        },
                        modifier = imageModifier,
                    )
                }
                if (loadError != null && !message.isOptimistic) {
                    Text(
                        text = loadError.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        modifier = Modifier.padding(10.dp),
                    )
                }
                if (message.isOptimistic) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.toastBg.copy(alpha = 0.72f))
                            .padding(6.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = colors.toastFg,
                        )
                    }
                }
            }
            if (showSavedCaption && localFile != null && expiredOnServer && !message.isOptimistic) {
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

@Composable
private fun ReplyQuoteBlock(
    reply: ReplySnapshot,
    nicknames: Map<String, String> = emptyMap(),
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = modifier
            .height(IntrinsicSize.Min)
            .clip(RoundedCornerShape(6.dp))
            .background(colors.quoteBg)
            .clickable(onClick = onClick)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .fillMaxHeight()
                .background(colors.quoteBorder),
        )
        Spacer(modifier = Modifier.width(7.dp))
        Column(modifier = Modifier.padding(vertical = 4.dp)) {
            Text(
                text = PurrsConstants.displayName(reply.sender, nicknames),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.quoteSender,
            )
            Text(
                text = reply.text,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ReactionBadgeRow(
    reactions: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    val colors = PurrsThemeTokens.colors
    val grouped = remember(reactions) {
        reactions.values
            .mapNotNull { PurrsConstants.REACTION_EMOJI_MAP[it] }
            .groupingBy { it }
            .eachCount()
    }
    if (grouped.isEmpty()) return

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surface)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(12.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        grouped.forEach { (emoji, count) ->
            Text(
                text = if (count > 1) "$emoji $count" else emoji,
                fontSize = 12.sp,
                color = colors.text,
            )
        }
    }
}

@Composable
fun DaySeparator(label: String) {
    val colors = PurrsThemeTokens.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.textMuted,
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceSubtle)
                .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

private fun formatMessageTime(ts: Long): String {
    val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
    return fmt.format(Date(ts))
}

private const val URL_ANNOTATION_TAG = "URL"
private val MESSAGE_URL_REGEX: Regex by lazy {
    Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
}

@Composable
private fun LinkifiedMessageText(
    text: String,
    style: TextStyle,
    textColor: Color,
    linkColor: Color,
    onNonLinkTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onLongPress: () -> Unit,
) {
    val context = LocalContext.current
    val (annotated, hasLinks) = remember(text, linkColor) {
        buildLinkifiedMessage(text, linkColor)
    }

    if (!hasLinks) {
        Text(
            text = text,
            style = style,
            color = textColor,
        )
        return
    }

    var layoutResult by remember(text) { mutableStateOf<TextLayoutResult?>(null) }

    Text(
        text = annotated,
        style = style.copy(color = textColor),
        onTextLayout = { layoutResult = it },
        modifier = Modifier.pointerInput(text, annotated, onNonLinkTap, onDoubleTap, onLongPress) {
            detectTapGestures(
                onTap = { pos ->
                    val hitUrl = try {
                        val layout = layoutResult
                        if (layout != null && layout.lineCount > 0) {
                            val line = layout.getLineForVerticalPosition(pos.y)
                            val insideLine = pos.x >= layout.getLineLeft(line) && pos.x <= layout.getLineRight(line)
                            if (insideLine) {
                                val offset = layout.getOffsetForPosition(pos)
                                annotated
                                    .getStringAnnotations(tag = URL_ANNOTATION_TAG, start = offset, end = offset)
                                    .firstOrNull()
                                    ?.item
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                    } catch (_: Throwable) {
                        null
                    }
                    if (hitUrl != null) {
                        openUrlSafely(context, hitUrl)
                    } else {
                        onNonLinkTap()
                    }
                },
                onDoubleTap = { onDoubleTap() },
                onLongPress = { onLongPress() },
            )
        },
    )
}

private fun buildLinkifiedMessage(text: String, linkColor: Color): Pair<AnnotatedString, Boolean> {
    return try {
        val matches = MESSAGE_URL_REGEX.findAll(text).toList()
        if (matches.isEmpty()) {
            return AnnotatedString(text) to false
        }
        var foundAny = false
        val annotated = buildAnnotatedString {
            append(text)
            for (match in matches) {
                val raw = match.value
                val cleaned = trimTrailingUrlPunctuation(raw)
                val schemeEnd = cleaned.indexOf("://")
                if (schemeEnd < 0 || cleaned.length <= schemeEnd + 3) continue
                val start = match.range.first
                val end = start + cleaned.length
                if (start in 0 until end && end <= text.length) {
                    addStyle(
                        style = SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                        ),
                        start = start,
                        end = end,
                    )
                    addStringAnnotation(
                        tag = URL_ANNOTATION_TAG,
                        annotation = cleaned,
                        start = start,
                        end = end,
                    )
                    foundAny = true
                }
            }
        }
        annotated to foundAny
    } catch (_: Throwable) {
        AnnotatedString(text) to false
    }
}

private fun trimTrailingUrlPunctuation(raw: String): String {
    var end = raw.length
    while (end > 0) {
        val ch = raw[end - 1]
        val shouldTrim = when (ch) {
            '.', ',', ';', ':', '!', '?', '…', '\'', '"', '”', '’', ']' -> true
            ')' -> raw.substring(0, end).count { it == '(' } < raw.substring(0, end).count { it == ')' }
            else -> false
        }
        if (shouldTrim) end-- else break
    }
    return raw.substring(0, end)
}

private fun openUrlSafely(context: Context, rawUrl: String) {
    try {
        val trimmed = rawUrl.trim()
        if (!trimmed.startsWith("http://", ignoreCase = true) &&
            !trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return
        }
        val uri = Uri.parse(trimmed)
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: Throwable) {
        // Never crash on malformed URLs or devices without a browser handler
    }
}
