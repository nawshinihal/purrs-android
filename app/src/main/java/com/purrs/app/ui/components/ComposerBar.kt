package com.purrs.app.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SentimentSatisfiedAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.purrs.app.data.ChatMessage
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.ReplySnapshot
import com.purrs.app.ui.theme.PurrsThemeTokens

@Composable
fun ComposerBar(
    draftText: String,
    replyTarget: ReplySnapshot?,
    editTarget: ChatMessage?,
    pendingImageUri: Uri?,
    isProcessingImage: Boolean,
    processingAttachmentLabel: String? = null,
    isRecordingVoice: Boolean,
    recordingElapsedSec: Int,
    isComfortMode: Boolean = false,
    onDraftChanged: (String) -> Unit,
    onSendText: () -> Unit,
    onClearReply: () -> Unit,
    onCancelEdit: () -> Unit,
    onOpenAttachmentSheet: () -> Unit,
    onClearPendingImage: () -> Unit,
    onSendPendingPhoto: () -> Unit,
    onOpenStickerStudio: () -> Unit,
    onOpenGifStudio: () -> Unit,
    onOpenEmojiStickerSheet: () -> Unit,
    onStartVoiceRecord: () -> Unit,
    onCancelVoiceRecord: () -> Unit,
    onSendVoiceRecord: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            .navigationBarsPadding()
            .imePadding(),
    ) {
        HorizontalDivider(thickness = 1.dp, color = colors.border)

        // Reply or Edit preview strip
        if (editTarget != null) {
            val preview = editTarget.text.replace(Regex("\\s+"), " ").trim()
            ContextStrip(
                label = if (preview.isNotEmpty()) "Editing: \"$preview\"" else "Editing message…",
                onClose = onCancelEdit,
            )
        } else if (replyTarget != null) {
            val who = PurrsConstants.senderInitial(replyTarget.sender)
            ContextStrip(
                label = "Replying to $who: \"${replyTarget.text}\"",
                onClose = onClearReply,
            )
        }

        // Pending image preview strip (Photo | Sticker Studio | GIF Maker — matching Purrs web)
        if (pendingImageUri != null) {
            PendingImageStrip(
                uri = pendingImageUri,
                onSendPhoto = onSendPendingPhoto,
                onOpenStickerStudio = onOpenStickerStudio,
                onOpenGifStudio = onOpenGifStudio,
                onCancel = onClearPendingImage,
            )
        } else if (isProcessingImage || processingAttachmentLabel != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surfaceSubtle)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = colors.accent,
                )
                Text(
                    text = processingAttachmentLabel ?: "Optimizing 512px WebP & encrypting…",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textMuted,
                )
            }
            HorizontalDivider(thickness = 1.dp, color = colors.border)
        }

        if (isRecordingVoice) {
            VoiceRecordingBar(
                elapsedSec = recordingElapsedSec,
                onCancel = onCancelVoiceRecord,
                onSend = onSendVoiceRecord,
            )
        } else {
            val actionBtnSize = if (isComfortMode) 44.dp else 40.dp
            val actionIconSize = if (isComfortMode) 23.dp else 20.dp
            val inputMinHeight = actionBtnSize

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = if (isComfortMode) 10.dp else 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = inputMinHeight, max = 130.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.bg)
                        .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = if (isComfortMode) 10.dp else 9.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (draftText.isEmpty()) {
                        Text(
                            text = if (pendingImageUri != null) "Add a caption..." else "Write a purr...",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.placeholder,
                        )
                    }
                    BasicTextField(
                        value = draftText,
                        onValueChange = onDraftChanged,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.accent),
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // WhatsApp-style paperclip attachment sheet button (Gallery, Camera, Document, Video)
                IconButton(
                    onClick = onOpenAttachmentSheet,
                    modifier = Modifier.size(actionBtnSize),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AttachFile,
                        contentDescription = "Attach media or document",
                        tint = colors.textMuted,
                        modifier = Modifier.size(actionIconSize),
                    )
                }

                // Voice note mic button
                IconButton(
                    onClick = onStartVoiceRecord,
                    modifier = Modifier.size(actionBtnSize),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = "Record voice note",
                        tint = colors.textMuted,
                        modifier = Modifier.size(actionIconSize),
                    )
                }

                // Emoji & Stickers drawer
                IconButton(
                    onClick = onOpenEmojiStickerSheet,
                    modifier = Modifier.size(actionBtnSize),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SentimentSatisfiedAlt,
                        contentDescription = "Emojis and stickers",
                        tint = colors.textMuted,
                        modifier = Modifier.size(actionIconSize),
                    )
                }

                // Send / Save Edit button: enabled whenever text OR a staged photo/sticker is ready
                val isEditing = editTarget != null
                val canSend = !isProcessingImage && processingAttachmentLabel == null &&
                    (draftText.isNotBlank() || (!isEditing && pendingImageUri != null))
                Box(
                    modifier = Modifier
                        .size(actionBtnSize)
                        .clip(CircleShape)
                        .background(if (canSend) colors.accent else colors.border)
                        .clickable(enabled = canSend) {
                            if (!isEditing && pendingImageUri != null) {
                                onSendPendingPhoto()
                            } else {
                                onSendText()
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isEditing) Icons.Rounded.Check else Icons.Rounded.ArrowUpward,
                        contentDescription = if (isEditing) "Save edit" else "Send",
                        tint = if (canSend) colors.accentFg else colors.textMuted,
                        modifier = Modifier.size(if (isComfortMode) 22.dp else 19.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ContextStrip(
    label: String,
    onClose: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSubtle)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .height(18.dp)
                .background(colors.quoteBorder),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(
            onClick = onClose,
            modifier = Modifier.size(28.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Cancel",
                tint = colors.textMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
    HorizontalDivider(thickness = 1.dp, color = colors.border)
}

@Composable
private fun PendingImageStrip(
    uri: Uri,
    onSendPhoto: () -> Unit,
    onOpenStickerStudio: () -> Unit,
    onOpenGifStudio: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfaceSubtle)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AsyncImage(
            model = uri,
            contentDescription = "Selected image preview",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(8.dp)),
        )

        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FlatChipButton(
                label = "Photo",
                primary = true,
                onClick = onSendPhoto,
            )
            FlatChipButton(
                label = "Sticker",
                primary = false,
                onClick = onOpenStickerStudio,
            )
            FlatChipButton(
                label = "GIF",
                primary = false,
                onClick = onOpenGifStudio,
            )
        }

        IconButton(
            onClick = onCancel,
            modifier = Modifier.size(30.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Cancel image",
                tint = colors.textMuted,
                modifier = Modifier.size(17.dp),
            )
        }
    }
    HorizontalDivider(thickness = 1.dp, color = colors.border)
}

@Composable
private fun VoiceRecordingBar(
    elapsedSec: Int,
    onCancel: () -> Unit,
    onSend: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFD9534F)),
            )
            Text(
                text = formatVoiceSeconds(elapsedSec),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                ),
                color = colors.text,
            )
            Text(
                text = "/ ${formatVoiceSeconds(PurrsConstants.MAX_VOICE_SECONDS)}",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.textMuted,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlatChipButton(label = "Cancel", primary = false, onClick = onCancel)
            FlatChipButton(label = "Send", primary = true, onClick = onSend)
        }
    }
}

@Composable
fun FlatChipButton(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = PurrsThemeTokens.colors
    val shape = RoundedCornerShape(8.dp)
    val bgColor = if (primary) {
        if (enabled) colors.accent else colors.accent.copy(alpha = 0.42f)
    } else {
        if (enabled) colors.surface else colors.surface.copy(alpha = 0.6f)
    }
    val borderColor = if (primary) {
        if (enabled) colors.accent else colors.accent.copy(alpha = 0.42f)
    } else {
        if (enabled) colors.borderStrong else colors.border
    }
    val textColor = if (primary) {
        if (enabled) colors.accentFg else colors.accentFg.copy(alpha = 0.72f)
    } else {
        if (enabled) colors.text else colors.textMuted
    }
    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp),
            color = textColor,
        )
    }
}
