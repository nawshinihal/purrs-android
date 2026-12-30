package com.purrs.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorSpace
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.purrs.app.media.GifExpression
import com.purrs.app.media.GifMakerEngine
import com.purrs.app.ui.theme.PurrsThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun GifStudioDialog(
    uri: Uri,
    onDismiss: () -> Unit,
    onSendGif: (bytes: ByteArray) -> Unit,
    onSaveGif: (bytes: ByteArray) -> Unit,
    onError: (String) -> Unit,
) {
    val colors = PurrsThemeTokens.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var sourceBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var selectedExpr by remember(uri) { mutableStateOf("shocked") }
    var isLoading by remember(uri) { mutableStateOf(true) }
    var isEncoding by remember(uri) { mutableStateOf(false) }
    var previewBitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(uri) {
        isLoading = true
        try {
            sourceBitmap = GifMakerEngine.loadSourceBitmap(context, uri, GifMakerEngine.EXPORT_MAX_DIM)
            isLoading = false
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            isLoading = false
            onError(t.message ?: "Could not load image for GIF Maker")
            onDismiss()
        }
    }

    // Live looping animated preview matching web gif-maker.js (1150ms loop)
    LaunchedEffect(sourceBitmap, selectedExpr, isEncoding) {
        val src = sourceBitmap ?: return@LaunchedEffect
        if (isEncoding) return@LaunchedEffect
        val (pw, ph) = GifMakerEngine.computeTargetDimensions(
            src.width,
            src.height,
            GifMakerEngine.PREVIEW_MAX_DIM,
        )
        val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
        val startMs = SystemClock.uptimeMillis()

        while (isActive) {
            val elapsed = SystemClock.uptimeMillis() - startMs
            val t = ((elapsed % GifMakerEngine.PREVIEW_LOOP_MS).toFloat() / GifMakerEngine.PREVIEW_LOOP_MS.toFloat())
            val frame = withContext(Dispatchers.Default) {
                val bmp = Bitmap.createBitmap(pw, ph, Bitmap.Config.ARGB_8888, false, srgb)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    bmp.gainmap = null
                }
                val canvas = Canvas(bmp)
                GifMakerEngine.renderExpressionFrame(canvas, src, pw, ph, selectedExpr, t)
                bmp
            }
            previewBitmap = frame
            delay(48L)
        }
    }

    fun encodeAndFinish(saveOnly: Boolean) {
        val src = sourceBitmap ?: return
        if (isEncoding || isLoading) return
        isEncoding = true
        scope.launch {
            try {
                val gifBytes = GifMakerEngine.encodeExpressionGif(
                    source = src,
                    exprId = selectedExpr,
                    maxDim = GifMakerEngine.EXPORT_MAX_DIM,
                    frameCount = GifMakerEngine.DEFAULT_FRAME_COUNT,
                    delayCs = GifMakerEngine.DEFAULT_DELAY_CS,
                )
                isEncoding = false
                if (saveOnly) {
                    onSaveGif(gifBytes)
                } else {
                    onSendGif(gifBytes)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                isEncoding = false
                onError(t.message ?: "Unable to encode animated GIF")
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!isEncoding) onDismiss() },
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
                    text = "GIF Maker",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.text,
                )
                IconButton(
                    onClick = { if (!isEncoding) onDismiss() },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close GIF Maker",
                        tint = colors.textMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = colors.border)

            // Live Animated Preview Stage
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp)
                    .height(206.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF181817))
                    .border(BorderStroke(1.dp, colors.border), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                val bmp = previewBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Animated GIF preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(6.dp),
                    )
                }

                if (isLoading || isEncoding) {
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
                                text = if (isEncoding) "Encoding GIF…" else "Loading photo…",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.text,
                            )
                        }
                    }
                }
            }

            // 12-Expression Grid (3 columns x 4 rows)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GifMakerEngine.EXPRESSIONS.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        rowItems.forEach { expr ->
                            GifExpressionTile(
                                expression = expr,
                                selected = selectedExpr == expr.id,
                                enabled = !isEncoding,
                                onClick = { selectedExpr = expr.id },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(thickness = 1.dp, color = colors.border)

            // Footer buttons: Save to Stickers | Send GIF
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlatChipButton(
                    label = "Save to Stickers",
                    primary = false,
                    onClick = { encodeAndFinish(saveOnly = true) },
                    modifier = Modifier.weight(1f),
                )
                FlatChipButton(
                    label = "Send GIF",
                    primary = true,
                    onClick = { encodeAndFinish(saveOnly = false) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun GifExpressionTile(
    expression: GifExpression,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = PurrsThemeTokens.colors
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) colors.iconActiveBg else colors.surfaceSubtle)
            .border(
                width = 1.dp,
                color = if (selected) colors.accent else colors.border,
                shape = shape,
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = expression.emoji,
            fontSize = 18.sp,
        )
        Text(
            text = expression.label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (selected) colors.text else colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
