package com.purrs.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import com.google.android.gms.common.moduleinstall.InstallStatusListener
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.android.gms.common.moduleinstall.ModuleInstallStatusUpdate
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenter
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class StickerMode(val key: String, val label: String) {
    CUTOUT("cutout", "Cutout"),
    ROUNDED("rounded", "Rounded"),
    CIRCLE("circle", "Circle"),
    SQUARE("square", "Square"),
}

enum class StickerBrushTool { ERASE, RESTORE }

data class SubjectCutoutResult(
    val foregroundBitmap: Bitmap,
    val alphaMask: ByteArray,
)

/**
 * Sticker Cutout & Shapes Engine powered by ML Kit Subject Segmentation:
 * - Pre-downloads/checks the ML Kit subject_segment module via Google Play Services ModuleInstallClient
 * - Uses SubjectSegmenterOptions.Builder().enableForegroundBitmap().build() and reads result.foregroundBitmap
 * - Never falls back silently to the full rectangular photo on failure
 * - Renders transparent cutouts with zero rectangular white border
 * - Crops empty transparent margins and exports as transparent WEBP_LOSSLESS (<= 512x512)
 */
object StickerStudioEngine {
    const val STUDIO_MAX_DIM = 512
    const val EXPORT_MAX_DIM = 512
    private const val MODEL_DOWNLOAD_TIMEOUT_MS = 45_000L

    private fun createSegmenter(): SubjectSegmenter {
        val options = SubjectSegmenterOptions.Builder()
            .enableForegroundBitmap()
            .build()
        return SubjectSegmentation.getClient(options)
    }

    /**
     * Proactively checks whether the ML Kit Subject Segmentation module is installed and
     * triggers Play Services download in the background if missing.
     */
    fun prefetchSegmentationModule(context: Context) {
        runCatching {
            val appContext = context.applicationContext
            val segmenter = createSegmenter()
            val moduleInstallClient = ModuleInstall.getClient(appContext)
            moduleInstallClient.areModulesAvailable(segmenter)
                .addOnSuccessListener { avail ->
                    runCatching {
                        if (!avail.areModulesAvailable()) {
                            val request = ModuleInstallRequest.newBuilder()
                                .addApi(segmenter)
                                .build()
                            moduleInstallClient.installModules(request)
                                .addOnFailureListener { /* non-critical background prefetch */ }
                        }
                    }
                }
                .addOnFailureListener { /* non-critical background prefetch */ }
        }
    }

    suspend fun loadSourceBitmap(
        context: Context,
        uri: Uri,
        maxDim: Int = STUDIO_MAX_DIM,
    ): Bitmap = withContext(Dispatchers.IO) {
        ImageProcessor.decodeNormalizedBitmap(
            context = context,
            uri = uri,
            maxDimension = maxDim,
            preserveAlpha = true,
        )
    }

    /**
     * Runs Google ML Kit Subject Segmentation and returns the transparent foregroundBitmap
     * plus its extracted alpha mask (for optional Erase/Restore refinement).
     * Throws a descriptive IOException if the model is still downloading or segmentation fails —
     * NEVER silently returns the full rectangular photo.
     */
    suspend fun segmentForeground(
        context: Context,
        source: Bitmap,
        onStatusUpdate: (String) -> Unit = {},
    ): SubjectCutoutResult {
        val appContext = context.applicationContext
        val segmenter = createSegmenter()
        val moduleInstallClient = ModuleInstall.getClient(appContext)

        try {
            // 1. Ensure the ML Kit Subject Segmentation module is installed via ModuleInstallClient
            onStatusUpdate("Checking cutout model…")
            val availability = try {
                moduleInstallClient.areModulesAvailable(segmenter).awaitResult()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw IOException("Google Play Services unavailable: ${e.message ?: "Unable to check cutout model"}")
            }

            if (!availability.areModulesAvailable()) {
                onStatusUpdate("Downloading cutout model…")
                ensureModuleDownloaded(moduleInstallClient, segmenter, onStatusUpdate)
            }

            // 2. Run ML Kit Subject Segmentation with enableForegroundBitmap()
            onStatusUpdate("Cutting out...")
            val inputImage = InputImage.fromBitmap(source, 0)
            val result = try {
                segmenter.process(inputImage).awaitResult()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: e.javaClass.simpleName
                throw IOException("Subject segmentation failed: $msg")
            }

            val rawFg = result.foregroundBitmap
                ?: throw IOException("Subject segmentation returned no foreground cutout (model may still be initializing).")

            // 3. Copy foregroundBitmap into clean software sRGB ARGB_8888 matching source dimensions & extract alpha mask
            val (normalizedFg, alphaMask) = withContext(Dispatchers.Default) {
                val w = source.width
                val h = source.height
                val total = w * h
                if (w <= 0 || h <= 0 || rawFg.width <= 0 || rawFg.height <= 0) {
                    throw IOException("Cutout produced an empty image.")
                }

                val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
                val cleanFg = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888, true, srgb)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                    cleanFg.gainmap = null
                }
                val canvas = Canvas(cleanFg)
                canvas.drawBitmap(
                    rawFg,
                    Rect(0, 0, rawFg.width, rawFg.height),
                    Rect(0, 0, w, h),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
                )

                val pixels = IntArray(total)
                cleanFg.getPixels(pixels, 0, w, 0, 0, w, h)

                val mask = ByteArray(total)
                var visibleCount = 0
                for (i in 0 until total) {
                    val a = (pixels[i] ushr 24) and 0xff
                    mask[i] = a.toByte()
                    if (a > 12) visibleCount += 1
                }

                if (visibleCount == 0) {
                    cleanFg.recycle()
                    throw IOException("No foreground subject detected in this photo.")
                }

                cleanFg to mask
            }

            return SubjectCutoutResult(
                foregroundBitmap = normalizedFg,
                alphaMask = alphaMask,
            )
        } finally {
            runCatching { segmenter.close() }
        }
    }

    private suspend fun ensureModuleDownloaded(
        moduleInstallClient: com.google.android.gms.common.moduleinstall.ModuleInstallClient,
        segmenter: SubjectSegmenter,
        onStatusUpdate: (String) -> Unit,
    ) {
        val completed = withTimeoutOrNull(MODEL_DOWNLOAD_TIMEOUT_MS) {
            suspendCancellableCoroutine<Unit> { cont ->
                var listenerRef: InstallStatusListener? = null
                val listener = InstallStatusListener { update ->
                    val progress = update.progressInfo
                    if (progress != null && progress.totalBytesToDownload > 0L) {
                        val pct = ((progress.bytesDownloaded * 100L) / progress.totalBytesToDownload)
                            .toInt()
                            .coerceIn(0, 100)
                        onStatusUpdate("Downloading cutout model ($pct%)…")
                    }

                    when (update.installState) {
                        ModuleInstallStatusUpdate.InstallState.STATE_COMPLETED -> {
                            listenerRef?.let { moduleInstallClient.unregisterListener(it) }
                            if (cont.isActive) cont.resume(Unit)
                        }
                        ModuleInstallStatusUpdate.InstallState.STATE_FAILED -> {
                            listenerRef?.let { moduleInstallClient.unregisterListener(it) }
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    IOException("Cutout model download failed (error code ${update.errorCode}).")
                                )
                            }
                        }
                        ModuleInstallStatusUpdate.InstallState.STATE_CANCELED -> {
                            listenerRef?.let { moduleInstallClient.unregisterListener(it) }
                            if (cont.isActive) {
                                cont.resumeWithException(
                                    IOException("Cutout model download was canceled.")
                                )
                            }
                        }
                    }
                }
                listenerRef = listener

                cont.invokeOnCancellation {
                    runCatching { moduleInstallClient.unregisterListener(listener) }
                }

                val request = ModuleInstallRequest.newBuilder()
                    .addApi(segmenter)
                    .setListener(listener)
                    .build()

                moduleInstallClient.installModules(request)
                    .addOnSuccessListener { response ->
                        if (response.areModulesAlreadyInstalled()) {
                            runCatching { moduleInstallClient.unregisterListener(listener) }
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                    .addOnFailureListener { err ->
                        runCatching { moduleInstallClient.unregisterListener(listener) }
                        if (cont.isActive) {
                            cont.resumeWithException(
                                IOException("Unable to download cutout model: ${err.message ?: err.javaClass.simpleName}")
                            )
                        }
                    }
            }
        }

        if (completed == null) {
            throw IOException("Cutout model is still downloading via Google Play Services — please wait a moment and tap Retry.")
        }
    }

    /**
     * Paints Erase (alpha=0) or Restore (alpha=255) brush strokes onto the alpha mask.
     */
    fun paintMaskStroke(
        mask: ByteArray,
        w: Int,
        h: Int,
        normX: Float,
        normY: Float,
        tool: StickerBrushTool,
    ) {
        if (mask.size != w * h || w <= 0 || h <= 0) return
        val sx = (normX * w).roundToInt()
        val sy = (normY * h).roundToInt()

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
     * Renders a clean transparent sticker with ZERO rectangular white border/box.
     * In CUTOUT mode, applies the ML Kit subject alpha mask (plus any manual brush refinements).
     */
    fun renderComposite(
        source: Bitmap,
        foregroundBitmap: Bitmap?,
        alphaMask: ByteArray?,
        mode: StickerMode,
        caption: String,
    ): Bitmap {
        val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
        val w = source.width
        val h = source.height

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888, true, srgb)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            outBitmap.gainmap = null
        }

        if (mode == StickerMode.CUTOUT) {
            if (alphaMask != null && alphaMask.size == w * h) {
                val srcPixels = IntArray(w * h)
                source.getPixels(srcPixels, 0, w, 0, 0, w, h)
                val fgPixels = if (foregroundBitmap != null && foregroundBitmap.width == w && foregroundBitmap.height == h) {
                    IntArray(w * h).also { foregroundBitmap.getPixels(it, 0, w, 0, 0, w, h) }
                } else {
                    null
                }
                val outPixels = IntArray(w * h)
                for (i in outPixels.indices) {
                    val a = alphaMask[i].toInt() and 0xff
                    if (a == 0) {
                        outPixels[i] = 0
                    } else {
                        val fgPx = fgPixels?.get(i) ?: 0
                        val rgb = if (((fgPx ushr 24) and 0xff) > 0) fgPx else srcPixels[i]
                        outPixels[i] = (rgb and 0x00ffffff) or (a shl 24)
                    }
                }
                outBitmap.setPixels(outPixels, 0, w, 0, 0, w, h)
            }
        } else {
            val canvas = Canvas(outBitmap)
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
            canvas.save()
            canvas.clipPath(clipPath)
            canvas.drawBitmap(source, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            canvas.restore()
        }

        // Optional short bold outlined caption near bottom of the visible subject
        val cleanCaption = caption.trim()
        if (cleanCaption.isNotEmpty()) {
            val canvas = Canvas(outBitmap)
            val fontSize = max(18f, w * 0.10f)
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
            val maxTextWidth = (w - 20).coerceAtLeast(40).toFloat()
            val measured = fillPaint.measureText(cleanCaption)
            if (measured > maxTextWidth && measured > 0f) {
                val scale = maxTextWidth / measured
                strokePaint.textSize = fontSize * scale
                fillPaint.textSize = fontSize * scale
                strokePaint.strokeWidth = max(3f, fontSize * scale * 0.22f)
            }
            val textY = h - 10f - fillPaint.fontMetrics.descent
            canvas.drawText(cleanCaption, w / 2f, textY, strokePaint)
            canvas.drawText(cleanCaption, w / 2f, textY, fillPaint)
        }

        return outBitmap
    }

    /**
     * Crops away empty transparent margins around the subject so the sticker fits tightly.
     */
    fun trimTransparentMargins(bitmap: Bitmap, marginPx: Int = 2): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 1 || h <= 1) return bitmap

        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                val alpha = (pixels[rowOff + x] ushr 24) and 0xff
                if (alpha > 8) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }

        if (maxX < minX || maxY < minY) return bitmap

        val cropLeft = (minX - marginPx).coerceAtLeast(0)
        val cropTop = (minY - marginPx).coerceAtLeast(0)
        val cropRight = (maxX + marginPx).coerceAtMost(w - 1)
        val cropBottom = (maxY + marginPx).coerceAtMost(h - 1)
        val cropW = cropRight - cropLeft + 1
        val cropH = cropBottom - cropTop + 1

        if (cropLeft == 0 && cropTop == 0 && cropW == w && cropH == h) {
            return bitmap
        }

        val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
        val cropped = Bitmap.createBitmap(cropW, cropH, Bitmap.Config.ARGB_8888, true, srgb)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            cropped.gainmap = null
        }
        val canvas = Canvas(cropped)
        canvas.drawBitmap(
            bitmap,
            Rect(cropLeft, cropTop, cropLeft + cropW, cropTop + cropH),
            Rect(0, 0, cropW, cropH),
            null,
        )
        return cropped
    }

    /**
     * Trims empty transparent margins, constrains to <= 512x512, and compresses as
     * transparent Bitmap.CompressFormat.WEBP_LOSSLESS (preserving full alpha transparency).
     */
    suspend fun exportTransparentWebp(composite: Bitmap): ProcessedWebpImage = withContext(Dispatchers.Default) {
        val srgb = ColorSpace.get(ColorSpace.Named.SRGB)
        val trimmed = trimTransparentMargins(composite)
        val w = trimmed.width
        val h = trimmed.height

        val targetBitmap = if (w > EXPORT_MAX_DIM || h > EXPORT_MAX_DIM) {
            val scale = EXPORT_MAX_DIM.toFloat() / max(w, h).toFloat()
            val tw = max(1, (w * scale).roundToInt())
            val th = max(1, (h * scale).roundToInt())
            val resized = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888, true, srgb)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                resized.gainmap = null
            }
            val c = Canvas(resized)
            c.drawBitmap(
                trimmed,
                Rect(0, 0, w, h),
                Rect(0, 0, tw, th),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
            resized
        } else {
            trimmed
        }

        try {
            val out = ByteArrayOutputStream()
            val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSLESS
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
            val ok = targetBitmap.compress(format, 100, out)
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
            if (targetBitmap !== trimmed && targetBitmap !== composite) targetBitmap.recycle()
            if (trimmed !== composite) trimmed.recycle()
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { value ->
            if (cont.isActive) cont.resume(value)
        }
        addOnFailureListener { err ->
            if (cont.isActive) cont.resumeWithException(err)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}
