package com.purrs.app.ui.components

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.purrs.app.media.StickerBrushTool
import com.purrs.app.media.StickerMode
import com.purrs.app.media.StickerStudioEngine
import com.purrs.app.ui.theme.PurrsThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

@Composable
fun StickerStudioDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onSendSticker: (bytes: ByteArray, mimeType: String) -> Unit,
    onSaveSticker: (bytes: ByteArray, mimeType: String) -> Unit,
    onError: (String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var foregroundBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var alphaMask by remember(uri) { mutableStateOf<ByteArray?>(null) }
    var maskVersion by remember(uri) { mutableIntStateOf(0) }
    val undoStack = remember(uri) { mutableStateListOf<ByteArray>() }

    var mode by remember(uri) { mutableStateOf(StickerMode.CUTOUT) }
    var brushTool by remember(uri) { mutableStateOf(StickerBrushTool.ERASE) }
    var caption by remember(uri) { mutableStateOf("") }

    var isLoading by remember(uri) { mutableStateOf(true) }
    var isCutting by remember(uri) { mutableStateOf(false) }
    var isExporting by remember(uri) { mutableStateOf(false) }
    var statusLabel by remember(uri) { mutableStateOf("Loading photo…") }
    var cutoutError by remember(uri) { mutableStateOf<String?>(null) }
    var previewBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var retryNonce by remember(uri) { mutableIntStateOf(0) }

    // Load source bitmap and run ML Kit Subject Segmentation (never silently falls back on failure)
    LaunchedEffect(uri, retryNonce) {
        cutoutError = null
        val src = sourceBitmap ?: run {
            isLoading = true
            statusLabel = "Loading photo…"
            try {
                StickerStudioEngine.loadSourceBitmap(context, uri).also {
                    sourceBitmap = it
                    isLoading = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                isLoading = false
                val msg = t.message ?: "Could not load image for Sticker Studio"
                onError(msg)
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                onDismiss()
                return@LaunchedEffect
            }
        }

        isCutting = true
        statusLabel = "Cutting out..."
        try {
            val cutout = StickerStudioEngine.segmentForeground(
                context = context,
                source = src,
                onStatusUpdate = { status -> statusLabel = status },
            )
            foregroundBitmap = cutout.foregroundBitmap
            alphaMask = cutout.alphaMask
            undoStack.clear()
            cutoutError = null
            isCutting = false
            maskVersion += 1
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            isCutting = false
            foregroundBitmap = null
            alphaMask = null
            previewBitmap = null
            val reason = t.message ?: "Subject segmentation failed"
            cutoutError = reason
            onError(reason)
            Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
        }
    }

    // Re-render transparent composite preview (zero rectangular white border)
    LaunchedEffect(sourceBitmap, foregroundBitmap, mode, caption, maskVersion, cutoutError) {
        val src = sourceBitmap ?: return@LaunchedEffect
        if (mode == StickerMode.CUTOUT && alphaMask == null) {
            previewBitmap = null
            return@LaunchedEffect
        }
        val fgSnapshot = foregroundBitmap
        val maskSnapshot = alphaMask?.copyOf()
        val rendered = withContext(Dispatchers.Default) {
            StickerStudioEngine.renderComposite(
                source = src,
                foregroundBitmap = fgSnapshot,
                alphaMask = maskSnapshot,
                mode = mode,
                caption = caption,
            )
        }
        previewBitmap = rendered
    }

    val latestSource by rememberUpdatedState(sourceBitmap)
    val latestMask by rememberUpdatedState(alphaMask)
    val latestMode by rememberUpdatedState(mode)
    val latestBrush by rememberUpdatedState(brushTool)

    fun pushUndoSnapshot() {
        val cur = latestMask ?: return
        if (undoStack.size >= 15) {
            undoStack.removeAt(0)
        }
        undoStack.add(cur.copyOf())
    }

    fun applyBrushAt(normX: Float, normY: Float) {
        val src = latestSource ?: return
        val mask = latestMask ?: return
        if (latestMode != StickerMode.CUTOUT) return
        StickerStudioEngine.paintMaskStroke(
            mask = mask,
            w = src.width,
            h = src.height,
            normX = normX.coerceIn(0f, 1f),
            normY = normY.coerceIn(0f, 1f),
            tool = latestBrush,
        )
        maskVersion += 1
    }

    val canExport = !isLoading && !isCutting && !isExporting &&
        sourceBitmap != null &&
        (mode != StickerMode.CUTOUT || (alphaMask != null && cutoutError == null))

    fun exportAndFinish(saveOnly: Boolean) {
        val src = sourceBitmap ?: return
        if (!canExport) {
            if (mode == StickerMode.CUTOUT && cutoutError != null) {
                val msg = cutoutError ?: "Cutout not ready yet"
                onError(msg)
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
            return
        }
        isExporting = true
        statusLabel = "Exporting transparent WebP…"
        scope.launch {
            try {
                val composite = previewBitmap ?: withContext(Dispatchers.Default) {
                    StickerStudioEngine.renderComposite(
                        source = src,
                        foregroundBitmap = foregroundBitmap,
                        alphaMask = alphaMask?.copyOf(),
                        mode = mode,
                        caption = caption,
                    )
                }
                val exported = StickerStudioEngine.exportTransparentWebp(composite)
                isExporting = false
                if (saveOnly) {
                    onSaveSticker(exported.bytes, exported.mimeType)
                } else {
                    onSendSticker(exported.bytes, exported.mimeType)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                isExporting = false
                val msg = t.message ?: "Unable to export sticker"
                onError(msg)
                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isExporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 380.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.surface)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState()),
        ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Sticker Studio",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.text,
                )
                IconButton(
                    onClick = { if (!isExporting) onDismiss() },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close Sticker Studio",
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            // Preview Stage with Checkerboard Transparency Background
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
                    .height(236.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                CheckerboardBackground(modifier = Modifier.fillMaxSize())

                val bmp = previewBitmap
                if (bmp != null) {
                    val aspect = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                        .coerceIn(0.4f, 2.5f)
                    Box(
                        modifier = Modifier
                            .padding(10.dp)
                            .heightIn(max = 216.dp)
                            .aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f)
                            .pointerInput(Unit) {
                                detectTapGestures { pos ->
                                    if (latestMode == StickerMode.CUTOUT && size.width > 0 && size.height > 0) {
                                        pushUndoSnapshot()
                                        applyBrushAt(
                                            pos.x / size.width.toFloat(),
                                            pos.y / size.height.toFloat(),
                                        )
                                    }
                                }
                            }
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { startOffset ->
                                        if (latestMode == StickerMode.CUTOUT && size.width > 0 && size.height > 0) {
                                            pushUndoSnapshot()
                                            applyBrushAt(
                                                startOffset.x / size.width.toFloat(),
                                                startOffset.y / size.height.toFloat(),
                                            )
                                        }
                                    },
                                    onDrag = { change, _ ->
                                        if (latestMode == StickerMode.CUTOUT && size.width > 0 && size.height > 0) {
                                            change.consume()
                                            applyBrushAt(
                                                change.position.x / size.width.toFloat(),
                                                change.position.y / size.height.toFloat(),
                                            )
                                        }
                                    },
                                )
                            },
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Sticker preview",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else if (mode == StickerMode.CUTOUT && cutoutError != null && !isLoading && !isCutting) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xD9181817))
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = cutoutError ?: "Cutout failed",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        FlatChipButton(
                            label = "Retry Cutout",
                            primary = true,
                            onClick = { retryNonce += 1 },
                        )
                    }
                }

                if (isLoading || isCutting || isExporting) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x99141413)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.surface)
                                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = colors.accent,
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.text,
                            )
                        }
                    }
                }
            }

            if (mode == StickerMode.CUTOUT && alphaMask != null) {
                Text(
                    text = "Drag on the cutout to erase or restore edges",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textMuted,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            // Controls: Mode | Refine (Cutout) | Caption
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Mode selector: Cutout | Rounded | Circle | Square
                StudioControlRow(label = "Mode") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        StickerMode.entries.forEach { m ->
                            StudioSegmentChip(
                                label = m.label,
                                selected = mode == m,
                                onClick = { mode = m },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                if (mode == StickerMode.CUTOUT && alphaMask != null) {
                    // Refine row: Erase | Restore | Undo
                    StudioControlRow(label = "Refine") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            StudioSegmentChip(
                                label = "Erase",
                                selected = brushTool == StickerBrushTool.ERASE,
                                onClick = { brushTool = StickerBrushTool.ERASE },
                                modifier = Modifier.weight(1f),
                            )
                            StudioSegmentChip(
                                label = "Restore",
                                selected = brushTool == StickerBrushTool.RESTORE,
                                onClick = { brushTool = StickerBrushTool.RESTORE },
                                modifier = Modifier.weight(1f),
                            )
                            StudioSegmentChip(
                                label = "Undo",
                                selected = false,
                                enabled = undoStack.isNotEmpty(),
                                onClick = {
                                    if (undoStack.isNotEmpty()) {
                                        alphaMask = undoStack.removeAt(undoStack.lastIndex)
                                        maskVersion += 1
                                    }
                                },
                                modifier = Modifier.weight(0.85f),
                            )
                        }
                    }
                }

                // Optional short caption (maxLength = 24)
                StudioControlRow(label = "Caption") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(colors.bg)
                            .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        if (caption.isEmpty()) {
                            Text(
                                text = "Optional short caption…",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.placeholder,
                            )
                        }
                        BasicTextField(
                            value = caption,
                            onValueChange = { caption = it.take(24) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = colors.text),
                            cursorBrush = SolidColor(colors.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.border)

            // Footer buttons: Save to Stickers | Send Sticker
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .alpha(if (canExport) 1f else 0.45f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Save to Stickers",
                    primary = false,
                    onClick = { exportAndFinish(saveOnly = true) },
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = "Send Sticker",
                    primary = true,
                    onClick = { exportAndFinish(saveOnly = false) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CheckerboardBackground(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val tile = 10.dp.toPx()
        val cols = ceil(size.width / tile).toInt()
        val rows = ceil(size.height / tile).toInt()
        val light = Color(0xFFE7E5E1)
        val dark = Color(0xFFD4D1CB)
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                drawRect(
                    color = if ((r + c) % 2 == 0) light else dark,
                    topLeft = Offset(c * tile, r * tile),
                    size = Size(tile, tile),
                )
            }
        }
    }
}

@Composable
private fun StudioControlRow(
    label: String,
    content: @Composable () -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = colors.textMuted,
        )
        content()
    }
}

@Composable
private fun StudioSegmentChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = PurrsThemeTokens.colors
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                when {
                    selected -> colors.accent
                    else -> colors.surfaceSubtle
                }
            )
            .border(
                width = 1.dp,
                color = if (selected) colors.accent else colors.border,
                shape = shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
            color = when {
                selected -> colors.accentFg
                !enabled -> colors.textMuted.copy(alpha = 0.45f)
                else -> colors.text
            },
            maxLines = 1,
        )
    }
}
