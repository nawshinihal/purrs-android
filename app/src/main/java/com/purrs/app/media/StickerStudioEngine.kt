package com.purrs.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

enum class StickerMode(val key: String, val label: String) {
    CUTOUT("cutout", "Cutout"),
    ROUNDED("rounded", "Rounded"),
    CIRCLE("circle", "Circle"),
    SQUARE("square", "Square"),
}

enum class StickerBrushTool { ERASE, RESTORE }

/**
 * 1-to-1 Kotlin port of Purrs web sticker-studio.js + sticker-worker.js:
 * - Downscales to clean software sRGB ARGB_8888 (<= 484px for studio editing, <= 512px export)
 * - Fast border-palette BFS flood-fill subject cutout with 1px feathered anti-aliased edges
 * - Cutout / Rounded / Circle / Square shapes, manual Erase/Restore brush, classic white die-cut outline, caption
 * - Exports transparent WebP (quality 82, max 512x512)
 */
object StickerStudioEngine {
    const val STUDIO_MAX_DIM = 484
    const val EXPORT_MAX_DIM = 512
    private const val WEBP_QUALITY = 82

    suspend fun loadSourceBitmap(
        context: Context,
        uri: Uri,
        maxDim: Int = STUDIO_MAX_DIM,
    ): Bitmap = withContext(Dispatchers.IO) {
        val processed = ImageProcessor.decodeNormalizedBitmap(
            context = context,
            uri = uri,
            maxDimension = maxDim,
            preserveAlpha = true,
        )
        processed
    }

    /**
     * Exact port of sticker-worker.js computeFastCutoutMask().
     * Returns an IntArray of length w*h containing alpha values 0..255.
     */
    suspend fun computeSubjectAlphaMask(source: Bitmap): ByteArray = withContext(Dispatchers.Default) {
        val w = source.width
        val h = source.height
        val total = w * h
        if (total == 0) return@withContext ByteArray(0)

        val pixels = IntArray(total)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val step = max(1, floor(min(w, h) / 36.0).toInt())
        var sumR = 0L
        var sumG = 0L
        var sumB = 0L
        var borderCount = 0

        var x = 0
        while (x < w) {
            val top = pixels[x]
            val bot = pixels[(h - 1) * w + x]
            sumR += ((top ushr 16) and 0xff) + ((bot ushr 16) and 0xff)
            sumG += ((top ushr 8) and 0xff) + ((bot ushr 8) and 0xff)
            sumB += (top and 0xff) + (bot and 0xff)
            borderCount += 2
            x += step
        }
        var y = 0
        while (y < h) {
            val left = pixels[y * w]
            val right = pixels[y * w + (w - 1)]
            sumR += ((left ushr 16) and 0xff) + ((right ushr 16) and 0xff)
            sumG += ((left ushr 8) and 0xff) + ((right ushr 8) and 0xff)
            sumB += (left and 0xff) + (right and 0xff)
            borderCount += 2
            y += step
        }

        val n = max(1, borderCount).toFloat()
        val refIndices = intArrayOf(
            0,
            w - 1,
            (h - 1) * w,
            total - 1,
            w ushr 1,
            (h - 1) * w + (w ushr 1),
            (h ushr 1) * w,
            (h ushr 1) * w + (w - 1),
        )
        val refCount = refIndices.size + 1
        val refR = FloatArray(refCount)
        val refG = FloatArray(refCount)
        val refB = FloatArray(refCount)
        refR[0] = sumR / n
        refG[0] = sumG / n
        refB[0] = sumB / n
        for (i in refIndices.indices) {
            val c = pixels[refIndices[i]]
            refR[i + 1] = ((c ushr 16) and 0xff).toFloat()
            refG[i + 1] = ((c ushr 8) and 0xff).toFloat()
            refB[i + 1] = (c and 0xff).toFloat()
        }

        val globalThreshSq = 52f * 52f
        val localStepThreshSq = 28 * 28
        val visited = BooleanArray(total)
        val bgMask = BooleanArray(total)
        val queue = IntArray(total)
        var head = 0
        var tail = 0

        fun matchesBorderPalette(pixel: Int): Boolean {
            val r = ((pixel ushr 16) and 0xff).toFloat()
            val g = ((pixel ushr 8) and 0xff).toFloat()
            val b = (pixel and 0xff).toFloat()
            for (k in 0 until refCount) {
                val dr = r - refR[k]
                val dg = g - refG[k]
                val db = b - refB[k]
                if (dr * dr + dg * dg + db * db <= globalThreshSq) return true
            }
            return false
        }

        fun trySeed(idx: Int) {
            if (visited[idx]) return
            visited[idx] = true
            val px = pixels[idx]
            val a = (px ushr 24) and 0xff
            if (a < 20 || matchesBorderPalette(px)) {
                bgMask[idx] = true
                queue[tail++] = idx
            }
        }

        for (ix in 0 until w) {
            trySeed(ix)
            trySeed((h - 1) * w + ix)
        }
        for (iy in 1 until h - 1) {
            trySeed(iy * w)
            trySeed(iy * w + (w - 1))
        }

        fun tryExpand(nextIdx: Int, curPx: Int) {
            if (visited[nextIdx]) return
            val nextPx = pixels[nextIdx]
            val a = (nextPx ushr 24) and 0xff
            if (a < 20) {
                visited[nextIdx] = true
                bgMask[nextIdx] = true
                queue[tail++] = nextIdx
                return
            }
            val dr = ((nextPx ushr 16) and 0xff) - ((curPx ushr 16) and 0xff)
            val dg = ((nextPx ushr 8) and 0xff) - ((curPx ushr 8) and 0xff)
            val db = (nextPx and 0xff) - (curPx and 0xff)
            if (dr * dr + dg * dg + db * db <= localStepThreshSq || matchesBorderPalette(nextPx)) {
                visited[nextIdx] = true
                bgMask[nextIdx] = true
                queue[tail++] = nextIdx
            }
        }

        while (head < tail) {
            val cur = queue[head++]
            val curPx = pixels[cur]
            val cx = cur % w
            val cy = cur / w
            if (cx > 0) tryExpand(cur - 1, curPx)
            if (cx < w - 1) tryExpand(cur + 1, curPx)
            if (cy > 0) tryExpand(cur - w, curPx)
            if (cy < h - 1) tryExpand(cur + w, curPx)
        }

        val alpha = ByteArray(total)
        var kept = 0
        for (i in 0 until total) {
            if (bgMask[i]) {
                alpha[i] = 0
            } else {
                alpha[i] = 0xff.toByte()
                kept += 1
            }
        }

        // Safety guard matching web: if flood-fill removed > 97% of image, keep full photo
        if (kept < total * 0.03) {
            alpha.fill(0xff.toByte())
            return@withContext alpha
        }

        // Light 1px anti-aliased edge feathering
        val feathered = alpha.copyOf()
        for (iy in 1 until h - 1) {
            val row = iy * w
            for (ix in 1 until w - 1) {
                val idx = row + ix
                if ((alpha[idx].toInt() and 0xff) == 255) {
                    val neighbors =
                        (alpha[idx - 1].toInt() and 0xff) +
                            (alpha[idx + 1].toInt() and 0xff) +
                            (alpha[idx - w].toInt() and 0xff) +
                            (alpha[idx + w].toInt() and 0xff)
                    if (neighbors < 1020) {
                        feathered[idx] = ((510 + neighbors) / 6).coerceIn(0, 255).toByte()
                    }
                }
            }
        }
        feathered
    }

    /**
     * Exact port of paintStickerMaskAt() from app.js.
     * Mutates mask in place for Erase (0) or Restore (255).
     */
    fun paintMaskStroke(
        mask: ByteArray,
        w: Int,
        h: Int,
        normX: Float,
        normY: Float,
        whiteOutline: Boolean,
        tool: StickerBrushTool,
    ) {
        if (mask.size != w * h || w <= 0 || h <= 0) return
        val pad = if (whiteOutline) 14 else 4
        val outW = w + pad * 2
        val outH = h + pad * 2
        val sx = (normX * outW - pad).roundToInt()
        val sy = (normY * outH - pad).roundToInt()

        val radius = max(10, (min(w, h) * 0.055f).roundToInt())
        val rSq = radius * radius
        val targetVal: Byte = if (tool == StickerBrushTool.RESTORE) 0xff.toByte() else 0

        val minY = max(0, sy - radius)
        val maxY = min(h - 1, sy + radius)
        val minX = max(0, sx - radius)
        val maxX = min(w - 1, sx + radius)

        for (y in minY..maxY) {
            val dy = y - sy
            val rowOff = y * w
            for (x in minX..maxX) {
                val dx = x - sx
                if (dx * dx + dy * dy <= rSq) {
                    mask[rowOff + x] = targetVal
                }
            }
        }
    }

    /**
     * Exact port of renderStickerComposite() from sticker-studio.js.
     * Produces a transparent software sRGB ARGB_8888 bitmap ready for preview or WebP export.
     */
    fun renderComposite(
        source: Bitmap,
        alphaMask: ByteArray?,
        mode: StickerMode,
        whiteOutline: Boolean,
        caption: String,
    ): Bitmap {
        val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
        val w = source.width
        val h = source.height
        val pad = if (whiteOutline) 14 else 4
        val outW = w + pad * 2
        val outH = h + pad * 2

        // Step 1: Subject bitmap (transparent cutout or shape-clipped photo)
        val subjBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888, true, srgb)
        if (mode == StickerMode.CUTOUT && alphaMask != null && alphaMask.size == w * h) {
            val pixels = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val a = alphaMask[i].toInt() and 0xff
                pixels[i] = (pixels[i] and 0x00ffffff) or (a shl 24)
            }
            subjBitmap.setPixels(pixels, 0, w, 0, 0, w, h)
        } else {
            val sCanvas = Canvas(subjBitmap)
            val clipPath = Path()
            when (mode) {
                StickerMode.CIRCLE -> {
                    val r = min(w, h) / 2f
                    clipPath.addCircle(w / 2f, h / 2f, r, Path.Direction.CW)
                }
                StickerMode.ROUNDED -> {
                    val r = min(w, h) * 0.16f
                    clipPath.addRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), r, r, Path.Direction.CW)
                }
                else -> {
                    clipPath.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
                }
            }
            sCanvas.save()
            sCanvas.clipPath(clipPath)
            sCanvas.drawBitmap(source, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            sCanvas.restore()
        }

        // Step 2: Compose onto transparent output bitmap with optional white die-cut outline
        val outBitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888, true, srgb)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            outBitmap.gainmap = null
        }
        val canvas = Canvas(outBitmap)

        if (whiteOutline) {
            val whitePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
            }
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
                colorFilter = PorterDuffColorFilter(Color.argb(56, 0, 0, 0), PorterDuff.Mode.SRC_IN)
                maskFilter = BlurMaskFilter(6f, BlurMaskFilter.Blur.NORMAL)
            }
            canvas.drawBitmap(subjBitmap, pad.toFloat(), (pad + 2).toFloat(), shadowPaint)

            val outlineRadius = 7f
            val steps = 16
            for (i in 0 until steps) {
                val angle = (i.toDouble() / steps) * (2.0 * PI)
                val ox = (cos(angle) * outlineRadius).toFloat()
                val oy = (sin(angle) * outlineRadius).toFloat()
                canvas.drawBitmap(subjBitmap, pad + ox, pad + oy, whitePaint)
            }
        }

        canvas.drawBitmap(subjBitmap, pad.toFloat(), pad.toFloat(), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        subjBitmap.recycle()

        // Step 3: Optional short bold outlined caption near bottom
        val cleanCaption = caption.trim()
        if (cleanCaption.isNotEmpty()) {
            val fontSize = max(18f, outW * 0.10f)
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = fontSize
                textAlign = Paint.Align.CENTER
                style = Paint.Style.STROKE
                strokeWidth = max(4f, fontSize * 0.22f)
                strokeJoin = Paint.Join.ROUND
                color = Color.parseColor("#1C1B19")
            }
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                textSize = fontSize
                textAlign = Paint.Align.CENTER
                style = Paint.Style.FILL
                color = Color.WHITE
            }
            // Shrink font if caption exceeds available width
            val maxTextWidth = (outW - 20).coerceAtLeast(40).toFloat()
            val measured = fillPaint.measureText(cleanCaption)
            if (measured > maxTextWidth && measured > 0f) {
                val scale = maxTextWidth / measured
                strokePaint.textSize = fontSize * scale
                fillPaint.textSize = fontSize * scale
                strokePaint.strokeWidth = max(3f, fontSize * scale * 0.22f)
            }
            val textY = outH - max(10f, pad * 0.6f) - fillPaint.fontMetrics.descent
            canvas.drawText(cleanCaption, outW / 2f, textY, strokePaint)
            canvas.drawText(cleanCaption, outW / 2f, textY, fillPaint)
        }

        return outBitmap
    }

    /**
     * Exports the composed sticker as a transparent <= 512x512 WebP (fallback PNG if needed).
     */
    suspend fun exportTransparentWebp(composite: Bitmap): ProcessedWebpImage = withContext(Dispatchers.Default) {
        val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
        val w = composite.width
        val h = composite.height
        val targetBitmap = if (w > EXPORT_MAX_DIM || h > EXPORT_MAX_DIM) {
            val scale = EXPORT_MAX_DIM.toFloat() / max(w, h).toFloat()
            val tw = max(1, (w * scale).roundToInt())
            val th = max(1, (h * scale).roundToInt())
            val resized = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888, true, srgb)
            val c = Canvas(resized)
            c.drawBitmap(
                composite,
                Rect(0, 0, w, h),
                Rect(0, 0, tw, th),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
            resized
        } else {
            composite
        }

        try {
            val out = ByteArrayOutputStream()
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            val ok = targetBitmap.compress(format, WEBP_QUALITY, out)
            val bytes = out.toByteArray()
            if (ok && bytes.size > 16) {
                return@withContext ProcessedWebpImage(
                    bytes = bytes,
                    mimeType = "image/webp",
                    width = targetBitmap.width,
                    height = targetBitmap.height,
                )
            }
            val pngOut = ByteArrayOutputStream()
            if (!targetBitmap.compress(Bitmap.CompressFormat.PNG, 100, pngOut)) {
                throw IOException("Unable to encode transparent sticker")
            }
            ProcessedWebpImage(
                bytes = pngOut.toByteArray(),
                mimeType = "image/png",
                width = targetBitmap.width,
                height = targetBitmap.height,
            )
        } finally {
            if (targetBitmap !== composite) targetBitmap.recycle()
        }
    }
}
