package com.purrs.app.ui.components

import android.graphics.Bitmap
import android.graphics.ColorSpace
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.purrs.app.media.EncryptedMediaRequest
import com.purrs.app.ui.viewmodel.LightboxMedia
import com.purrs.app.ui.viewmodel.MediaSaveState
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.abs

/**
 * Full-screen native Android gallery photo viewer:
 * - Pinch-to-zoom & pan
 * - Double-tap to zoom (1x <-> 2.5x)
 * - Swipe left/right across all photos in chat (HorizontalPager)
 * - Swipe down to close
 * - Top bar with photo counter, Save to Gallery button, and Close button
 */
@Composable
fun ImageLightbox(
    items: List<LightboxMedia>,
    initialIndex: Int,
    saveStates: Map<String, MediaSaveState> = emptyMap(),
    onDismiss: () -> Unit,
    onSaveToGallery: (LightboxMedia) -> Unit,
) {
    if (items.isEmpty()) return

    val safeInitial = initialIndex.coerceIn(0, items.lastIndex)
    val pagerState = rememberPagerState(initialPage = safeInitial, pageCount = { items.size })

    var currentPageZoomed by remember { mutableStateOf(false) }
    var dismissDragY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(pagerState.currentPage) {
        currentPageZoomed = false
        dismissDragY = 0f
    }

    val currentMedia = items.getOrNull(pagerState.currentPage)
    val currentKey = currentMedia?.let { it.messageId.ifEmpty { it.mediaKey ?: it.localMediaPath ?: "photo" } } ?: "photo"
    val currentSaveState = saveStates[currentKey] ?: MediaSaveState.Idle
    var inlineBanner by remember { mutableStateOf<Pair<String, Boolean>?>(null) }

    LaunchedEffect(currentKey, currentSaveState) {
        when (currentSaveState) {
            is MediaSaveState.Saved -> {
                inlineBanner = "Saved to Gallery" to false
                delay(2000L)
                inlineBanner = null
            }
            is MediaSaveState.Failed -> {
                inlineBanner = currentSaveState.message to true
                delay(3500L)
                inlineBanner = null
            }
            else -> {}
        }
    }

    val backdropAlpha = (1f - (abs(dismissDragY) / 700f)).coerceIn(0.25f, 1f)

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
                .background(Color(0xF5111110).copy(alpha = backdropAlpha)),
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !currentPageZoomed && abs(dismissDragY) < 4f,
                modifier = Modifier.fillMaxSize(),
            ) { pageIndex ->
                val media = items[pageIndex]
                ZoomableGalleryPage(
                    media = media,
                    isActivePage = pagerState.currentPage == pageIndex,
                    onZoomStateChanged = { zoomed ->
                        if (pagerState.currentPage == pageIndex) {
                            currentPageZoomed = zoomed
                        }
                    },
                    onVerticalDismissDrag = { dy ->
                        if (pagerState.currentPage == pageIndex) {
                            dismissDragY = dy
                        }
                    },
                    onDismiss = onDismiss,
                )
            }

            // Top translucent controls bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (items.size > 1) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x7A000000))
                            .padding(horizontal = 11.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${items.size}",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                            color = Color.White,
                        )
                    }
                } else {
                    Box(modifier = Modifier.size(1.dp))
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // Save to Gallery button with per-item Idle / Saving / Saved / Failed state
                    val isSaving = currentSaveState is MediaSaveState.Saving
                    val isSaved = currentSaveState is MediaSaveState.Saved
                    val isFailed = currentSaveState is MediaSaveState.Failed
                    val canTapSave = !isSaving && !isSaved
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
                            .clickable(enabled = canTapSave) {
                                val current = items.getOrNull(pagerState.currentPage) ?: return@clickable
                                onSaveToGallery(current)
                            }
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
                                    contentDescription = "Save to gallery",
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

                    // Close button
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
                            contentDescription = "Close viewer",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            // Brief flat toast inside the Dialog window so save feedback is always visible
            inlineBanner?.let { (msg, isErr) ->
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 36.dp, start = 20.dp, end = 20.dp)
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

@Composable
private fun ZoomableGalleryPage(
    media: LightboxMedia,
    isActivePage: Boolean,
    onZoomStateChanged: (Boolean) -> Unit,
    onVerticalDismissDrag: (Float) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 120.dp.toPx() }

    var scale by remember(media) { mutableFloatStateOf(1f) }
    var offset by remember(media) { mutableStateOf(Offset.Zero) }
    var verticalDragY by remember(media) { mutableFloatStateOf(0f) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(isActivePage) {
        if (!isActivePage) {
            scale = 1f
            offset = Offset.Zero
            verticalDragY = 0f
        }
    }

    LaunchedEffect(scale) {
        onZoomStateChanged(scale > 1.02f)
    }

    val animatedScale by animateFloatAsState(
        targetValue = scale,
        animationSpec = tween(140),
        label = "gallery_scale",
    )

    val model: Any? = remember(media) {
        val local = media.localMediaPath?.let { File(it) }?.takeIf { it.exists() }
        when {
            local != null -> local
            media.mediaKey != null && media.iv.isNotEmpty() -> EncryptedMediaRequest(
                mediaKey = media.mediaKey,
                iv = media.iv,
                mimeType = media.mimeType,
            )
            else -> null
        }
    }

    val isGif = remember(media.mimeType, media.localMediaPath) {
        media.mimeType?.contains("gif", ignoreCase = true) == true ||
            media.localMediaPath?.endsWith(".gif", ignoreCase = true) == true
    }

    val request = remember(model, isGif) {
        model?.let {
            ImageRequest.Builder(context)
                .data(it)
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
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(media) {
                detectTapGestures(
                    onDoubleTap = {
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.5f
                        }
                    },
                )
            }
            .pointerInput(media) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var lockedVerticalDismiss = false
                    var lockedHorizontalPager = false
                    var totalDx = 0f
                    var totalDy = 0f

                    do {
                        val event = awaitPointerEvent()
                        val pointerCount = event.changes.count { it.pressed }
                        val zoomChange = event.calculateZoom()
                        val panChange = event.calculatePan()

                        if (pointerCount >= 2 || scale > 1.02f) {
                            val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
                            val maxX = ((containerSize.width * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
                            val maxY = ((containerSize.height * (nextScale - 1f)) / 2f).coerceAtLeast(0f)
                            val nextOffset = if (nextScale <= 1.02f) {
                                Offset.Zero
                            } else {
                                Offset(
                                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY),
                                )
                            }
                            scale = nextScale
                            offset = nextOffset
                            event.changes.forEach { change ->
                                if (change.positionChanged()) change.consume()
                            }
                        } else if (pointerCount == 1) {
                            totalDx += panChange.x
                            totalDy += panChange.y

                            if (!lockedVerticalDismiss && !lockedHorizontalPager) {
                                if (abs(totalDy) > 14f && abs(totalDy) > abs(totalDx) * 1.25f) {
                                    lockedVerticalDismiss = true
                                } else if (abs(totalDx) > 14f && abs(totalDx) > abs(totalDy)) {
                                    lockedHorizontalPager = true
                                }
                            }

                            if (lockedVerticalDismiss) {
                                verticalDragY = (verticalDragY + panChange.y).coerceAtLeast(0f)
                                onVerticalDismissDrag(verticalDragY)
                                event.changes.forEach { change ->
                                    if (change.positionChanged()) change.consume()
                                }
                            }
                        }
                    } while (event.changes.any { it.pressed })

                    if (lockedVerticalDismiss) {
                        if (verticalDragY >= dismissThresholdPx) {
                            onDismiss()
                        } else {
                            verticalDragY = 0f
                            onVerticalDismissDrag(0f)
                        }
                    }
                    if (scale < 1.03f) {
                        scale = 1f
                        offset = Offset.Zero
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = "Full screen photo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = animatedScale
                        scaleY = animatedScale
                        translationX = offset.x
                        translationY = offset.y + verticalDragY
                    },
            )
        }
    }
}
