package com.purrs.app.ui.components

import android.graphics.Bitmap
import android.graphics.ColorSpace
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.purrs.app.data.PurrsConstants
import com.purrs.app.data.SavedSticker
import com.purrs.app.media.EncryptedMediaRequest
import com.purrs.app.ui.theme.PurrsThemeTokens
import kotlinx.coroutines.CancellationException
import java.io.File
import java.text.BreakIterator

/**
 * Bottom tray with 3 tabs: Emojis, Stickers, and Doodle (Games moved exclusively to top header gamepad button).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerEmojiSheet(
    savedStickers: List<SavedSticker>,
    draftText: String,
    initialTab: Int = 0,
    doodleBaseBitmap: Bitmap? = null,
    onClearDoodleBase: () -> Unit = {},
    onDismiss: () -> Unit,
    onSelectEmoji: (String) -> Unit,
    onDraftChanged: (String) -> Unit,
    onSelectEmojiSticker: (String) -> Unit,
    onSelectSavedSticker: (SavedSticker) -> Unit,
    onDeleteSavedSticker: (SavedSticker) -> Unit,
    onPickStickerFromGallery: () -> Unit,
    onSendDoodleBytes: (ByteArray) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 2)) } // 0 = Emojis, 1 = Stickers, 2 = Doodle

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SegmentedTab(
                    label = "Emojis",
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    modifier = Modifier.weight(1f),
                )
                SegmentedTab(
                    label = "Stickers",
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    modifier = Modifier.weight(1f),
                )
                SegmentedTab(
                    label = "Doodle",
                    selected = activeTab == 2,
                    onClick = { activeTab = 2 },
                    modifier = Modifier.weight(1f),
                )
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            when (activeTab) {
                0 -> {
                    val previewScroll = rememberScrollState()
                    LaunchedEffect(draftText) {
                        try {
                            previewScroll.scrollTo(previewScroll.maxValue)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            // Non-fatal preview scroll
                        }
                    }

                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Compact flat live preview strip showing current input text & added emojis
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceSubtle)
                                .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable(onClick = onDismiss)
                                    .horizontalScroll(previewScroll)
                                    .padding(vertical = 2.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                Text(
                                    text = draftText.ifEmpty { "Tap emojis to add…" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (draftText.isEmpty()) colors.textMuted else colors.text,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }

                            if (draftText.isNotEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onDraftChanged(removeLastGrapheme(draftText))
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                        contentDescription = "Backspace",
                                        tint = colors.textMuted,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                            }
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(7),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(216.dp),
                        ) {
                            items(PurrsConstants.QUICK_EMOJIS) { emoji ->
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onSelectEmoji(emoji) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(text = emoji, fontSize = 24.sp)
                                }
                            }
                        }
                        HorizontalDivider(thickness = 1.dp, color = colors.border)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FlatChipButton(
                                label = "Done",
                                primary = true,
                                onClick = onDismiss,
                            )
                        }
                    }
                }

                1 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(colors.surfaceSubtle)
                                .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                                .clickable {
                                    onDismiss()
                                    onPickStickerFromGallery()
                                }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = null,
                                tint = colors.accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Make custom Sticker or GIF from photo",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.text,
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) {
                            items(savedStickers, key = { "saved_${it.id}" }) { sticker ->
                                SavedStickerTile(
                                    sticker = sticker,
                                    onClick = {
                                        onDismiss()
                                        onSelectSavedSticker(sticker)
                                    },
                                    onDelete = { onDeleteSavedSticker(sticker) },
                                )
                            }

                            items(PurrsConstants.EMOJI_STICKERS, key = { "emoji_$it" }) { emoji ->
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(colors.surfaceSubtle)
                                        .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
                                        .clickable {
                                            onDismiss()
                                            onSelectEmojiSticker(emoji)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(text = emoji, fontSize = 32.sp)
                                }
                            }
                        }
                    }
                }

                else -> {
                    DoodlePad(
                        baseBitmap = doodleBaseBitmap,
                        onCancelBase = if (doodleBaseBitmap != null) onClearDoodleBase else null,
                        onSendDoodle = { bytes ->
                            onDismiss()
                            onSendDoodleBytes(bytes)
                        },
                    )
                }
            }
        }
    }
}

private fun removeLastGrapheme(text: String): String {
    if (text.isEmpty()) return text
    return try {
        val iterator = BreakIterator.getCharacterInstance()
        iterator.setText(text)
        val end = iterator.last()
        val prev = iterator.previous()
        if (prev != BreakIterator.DONE && prev >= 0 && prev < end) {
            text.substring(0, prev)
        } else {
            text.dropLast(1)
        }
    } catch (_: Throwable) {
        text.dropLast(1)
    }
}

/**
 * Dedicated Mini Games sheet accessible exclusively from the top header gamepad icon.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesSheet(
    onDismiss: () -> Unit,
    onLaunchGame: (String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surface,
        tonalElevation = 0.dp,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "Mini Games",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = colors.text,
            )
            HorizontalDivider(thickness = 1.dp, color = colors.border)

            GameLauncherRow(
                icon = "#",
                title = "Tic-Tac-Toe",
                subtitle = "Live 3×3 board",
                onClick = {
                    onDismiss()
                    onLaunchGame("ttt")
                },
            )
            GameLauncherRow(
                icon = "Aa",
                title = "Hangman",
                subtitle = "2-player secret word guess",
                onClick = {
                    onDismiss()
                    onLaunchGame("hangman")
                },
            )
            GameLauncherRow(
                icon = "☀",
                title = "Tango",
                subtitle = "Sun & Moon 6×6 logic race",
                onClick = {
                    onDismiss()
                    onLaunchGame("tango")
                },
            )
            GameLauncherRow(
                icon = "💬",
                title = "Guess My Answer",
                subtitle = "Lock in answers & reveal match",
                onClick = {
                    onDismiss()
                    onLaunchGame("gma")
                },
            )
            GameLauncherRow(
                icon = "♛",
                title = "Queens",
                subtitle = "Shared colored-region logic race",
                onClick = {
                    onDismiss()
                    onLaunchGame("queens")
                },
            )
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SavedStickerTile(
    sticker: SavedSticker,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val colors = PurrsThemeTokens.colors
    val model: Any = remember(sticker.localMediaPath, sticker.mediaKey, sticker.iv) {
        val local = sticker.localMediaPath?.let { File(it) }?.takeIf { it.exists() }
        local ?: EncryptedMediaRequest(
            mediaKey = sticker.mediaKey,
            iv = sticker.iv,
            mimeType = sticker.mimeType,
        )
    }

    val isGif = remember(sticker.mimeType, sticker.label, sticker.localMediaPath) {
        sticker.label == "gif" ||
            sticker.mimeType.contains("gif", ignoreCase = true) ||
            sticker.localMediaPath?.endsWith(".gif", ignoreCase = true) == true
    }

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

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(colors.surfaceSubtle)
            .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(6.dp),
    ) {
        AsyncImage(
            model = request,
            contentDescription = "Saved sticker",
            contentScale = ContentScale.Fit,
            modifier = Modifier.matchParentSize(),
        )

        if (!sticker.isOptimistic) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(colors.toastBg.copy(alpha = 0.78f))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Remove sticker",
                    tint = colors.toastFg,
                    modifier = Modifier.size(11.dp),
                )
            }
        }
    }
}

@Composable
private fun GameLauncherRow(
    icon: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val shape = RoundedCornerShape(10.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceSubtle)
            .border(BorderStroke(1.dp, colors.border), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = icon, fontSize = 18.sp, color = colors.text)
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.text,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.textMuted,
            )
        }
    }
}

@Composable
private fun SegmentedTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PurrsThemeTokens.colors
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.iconActiveBg else colors.surface)
            .border(
                width = 1.dp,
                color = if (selected) colors.borderStrong else colors.border,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) colors.text else colors.textMuted,
        )
    }
}
