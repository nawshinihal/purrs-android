package com.purrs.app.ui.components

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Rect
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.purrs.app.ui.theme.PurrsThemeTokens
import java.io.ByteArrayOutputStream

private data class DoodleStroke(
    val color: Color,
    val widthNorm: Float, // normalized to canvas width
    val points: List<Offset>, // normalized 0f..1f in canvas bounds
)

private val DOODLE_PALETTE: List<Color> by lazy {
    listOf(
        Color(0xFF262522),
        Color(0xFFCF4B45),
        Color(0xFFD97D3A),
        Color(0xFFD8A832),
        Color(0xFF478A5C),
        Color(0xFF3E78B2),
        Color(0xFF7B5EA7),
        Color(0xFFCC648B),
    )
}

private val BRUSH_SIZES: List<Pair<Float, Dp>> by lazy {
    listOf(
        0.008f to 6.dp,
        0.016f to 10.dp,
        0.028f to 14.dp,
    )
}

/**
 * Simple flat Doodle canvas for the 3rd picker tab and "Draw on top" continuation flow.
 * Lazy-composed only when the Doodle tab is opened.
 */
@Composable
fun DoodlePad(
    baseBitmap: Bitmap? = null,
    onSendDoodle: (ByteArray) -> Unit,
    onCancelBase: (() -> Unit)? = null,
) {
    val colors = PurrsThemeTokens.colors
    val safeBaseBitmap = baseBitmap?.takeIf { !it.isRecycled }
    val paperColor = if (colors.isDark && safeBaseBitmap == null) Color(0xFF242321) else Color(0xFFFBF9F5)
    val defaultColorIdx = if (colors.isDark && safeBaseBitmap == null) 2 else 0

    var selectedColor by remember(safeBaseBitmap) { mutableStateOf(DOODLE_PALETTE[defaultColorIdx]) }
    var selectedBrushIdx by remember { mutableIntStateOf(1) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    val strokes = remember(safeBaseBitmap) { mutableStateListOf<DoodleStroke>() }
    var activePoints by remember(safeBaseBitmap) { mutableStateOf<List<Offset>>(emptyList()) }
    var dragTick by remember { mutableFloatStateOf(0f) }

    val activeBrushNorm = BRUSH_SIZES[selectedBrushIdx.coerceIn(0, BRUSH_SIZES.lastIndex)].first
    val canSend = strokes.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (safeBaseBitmap != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Drawing on top of doodle",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = colors.accent,
                )
                if (onCancelBase != null) {
                    Text(
                        text = "Blank canvas",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.textMuted,
                        modifier = Modifier
                            .clickable(onClick = onCancelBase)
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }

        // Drawing surface (4:3 flat matte canvas)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .background(paperColor)
                .border(BorderStroke(1.dp, colors.borderStrong), RoundedCornerShape(10.dp))
                .onSizeChanged { canvasSize = it }
                .pointerInput(selectedColor, activeBrushNorm, canvasSize) {
                    detectTapGestures { pos ->
                        try {
                            val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                            val h = canvasSize.height.toFloat().coerceAtLeast(1f)
                            val p = Offset((pos.x / w).coerceIn(0f, 1f), (pos.y / h).coerceIn(0f, 1f))
                            strokes.add(
                                DoodleStroke(
                                    color = selectedColor,
                                    widthNorm = activeBrushNorm,
                                    points = listOf(p, Offset((p.x + 0.001f).coerceAtMost(1f), p.y)),
                                )
                            )
                        } catch (_: Throwable) {
                            // Ignore transient pointer errors
                        }
                    }
                }
                .pointerInput(selectedColor, activeBrushNorm, canvasSize) {
                    detectDragGestures(
                        onDragStart = { start ->
                            try {
                                val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                                val h = canvasSize.height.toFloat().coerceAtLeast(1f)
                                activePoints = listOf(
                                    Offset((start.x / w).coerceIn(0f, 1f), (start.y / h).coerceIn(0f, 1f))
                                )
                            } catch (_: Throwable) {
                                activePoints = emptyList()
                            }
                        },
                        onDrag = { change, _ ->
                            try {
                                change.consume()
                                val w = canvasSize.width.toFloat().coerceAtLeast(1f)
                                val h = canvasSize.height.toFloat().coerceAtLeast(1f)
                                val pos = change.position
                                val next = Offset((pos.x / w).coerceIn(0f, 1f), (pos.y / h).coerceIn(0f, 1f))
                                activePoints = activePoints + next
                                dragTick += 1f
                            } catch (_: Throwable) {
                                // Ignore malformed pointer sample
                            }
                        },
                        onDragEnd = {
                            try {
                                if (activePoints.isNotEmpty()) {
                                    val pts = if (activePoints.size == 1) {
                                        val p = activePoints[0]
                                        listOf(p, Offset((p.x + 0.001f).coerceAtMost(1f), p.y))
                                    } else {
                                        activePoints
                                    }
                                    strokes.add(
                                        DoodleStroke(
                                            color = selectedColor,
                                            widthNorm = activeBrushNorm,
                                            points = pts,
                                        )
                                    )
                                }
                            } catch (_: Throwable) {
                                // Ignore stroke finalization error
                            } finally {
                                activePoints = emptyList()
                            }
                        },
                        onDragCancel = {
                            activePoints = emptyList()
                        },
                    )
                },
        ) {
            if (safeBaseBitmap != null) {
                val baseImageBitmap = remember(safeBaseBitmap) {
                    try {
                        safeBaseBitmap.asImageBitmap()
                    } catch (_: Throwable) {
                        null
                    }
                }
                if (baseImageBitmap != null) {
                    Image(
                        bitmap = baseImageBitmap,
                        contentDescription = "Base doodle",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                try {
                    val _tick = dragTick // observe active stroke updates
                    val w = size.width
                    val h = size.height
                    if (w <= 0f || h <= 0f) return@Canvas

                    fun drawStroke(stroke: DoodleStroke) {
                        if (stroke.points.isEmpty()) return
                        val path = Path().apply {
                            val first = stroke.points.first()
                            moveTo(first.x * w, first.y * h)
                            for (i in 1 until stroke.points.size) {
                                val pt = stroke.points[i]
                                lineTo(pt.x * w, pt.y * h)
                            }
                        }
                        drawPath(
                            path = path,
                            color = stroke.color,
                            style = Stroke(
                                width = (stroke.widthNorm * w).coerceAtLeast(2f),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    }

                    strokes.forEach(::drawStroke)
                    if (activePoints.isNotEmpty()) {
                        drawStroke(
                            DoodleStroke(
                                color = selectedColor,
                                widthNorm = activeBrushNorm,
                                points = activePoints,
                            )
                        )
                    }
                } catch (_: Throwable) {
                    // Protect Compose draw frame from unexpected canvas errors
                }
            }
        }

        // Color swatches row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val palette = if (colors.isDark && safeBaseBitmap == null) {
                listOf(Color(0xFFECE9E2)) + DOODLE_PALETTE.drop(1)
            } else {
                DOODLE_PALETTE
            }
            palette.forEach { swatch ->
                val selected = selectedColor == swatch
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) colors.text else colors.borderStrong,
                            shape = CircleShape,
                        )
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(swatch)
                        .clickable { selectedColor = swatch },
                )
            }
        }

        // Brush sizes + Undo / Clear / Send controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BRUSH_SIZES.forEachIndexed { idx, (_, dotDp) ->
                    val selected = selectedBrushIdx == idx
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(if (selected) colors.iconActiveBg else Color.Transparent)
                            .border(
                                width = 1.dp,
                                color = if (selected) colors.accent else colors.border,
                                shape = CircleShape,
                            )
                            .clickable { selectedBrushIdx = idx },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(dotDp)
                                .clip(CircleShape)
                                .background(selectedColor),
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Undo",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (strokes.isNotEmpty()) colors.text else colors.textMuted.copy(alpha = 0.45f),
                    modifier = Modifier
                        .clickable(enabled = strokes.isNotEmpty()) {
                            if (strokes.isNotEmpty()) {
                                strokes.removeAt(strokes.lastIndex)
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                )
                Text(
                    text = "Clear",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (strokes.isNotEmpty()) colors.text else colors.textMuted.copy(alpha = 0.45f),
                    modifier = Modifier
                        .clickable(enabled = strokes.isNotEmpty()) {
                            strokes.clear()
                            activePoints = emptyList()
                        }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                )
                FlatChipButton(
                    label = "Send",
                    primary = canSend,
                    onClick = {
                        if (!canSend) return@FlatChipButton
                        val bytes = renderDoodleToPng(
                            baseBitmap = safeBaseBitmap,
                            paperColor = paperColor,
                            strokes = strokes.toList(),
                        )
                        if (bytes.isNotEmpty()) {
                            strokes.clear()
                            activePoints = emptyList()
                            onSendDoodle(bytes)
                        }
                    },
                )
            }
        }
    }
}

private fun renderDoodleToPng(
    baseBitmap: Bitmap?,
    paperColor: Color,
    strokes: List<DoodleStroke>,
): ByteArray {
    var outBitmap: Bitmap? = null
    return try {
        val width = 720
        val height = 540
        outBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(outBitmap)
        canvas.drawColor(paperColor.toArgb())

        if (baseBitmap != null && !baseBitmap.isRecycled) {
            val dst = Rect(0, 0, width, height)
            val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            canvas.drawBitmap(baseBitmap, null, dst, bmpPaint)
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            paint.color = stroke.color.toArgb()
            paint.strokeWidth = (stroke.widthNorm * width).coerceAtLeast(3f)
            val path = android.graphics.Path()
            val first = stroke.points.first()
            path.moveTo(first.x * width, first.y * height)
            for (i in 1 until stroke.points.size) {
                val pt = stroke.points[i]
                path.lineTo(pt.x * width, pt.y * height)
            }
            canvas.drawPath(path, paint)
        }

        val baos = ByteArrayOutputStream()
        outBitmap.compress(Bitmap.CompressFormat.PNG, 92, baos)
        baos.toByteArray()
    } catch (_: Throwable) {
        ByteArray(0)
    } finally {
        try {
            outBitmap?.recycle()
        } catch (_: Throwable) {
        }
    }
}
