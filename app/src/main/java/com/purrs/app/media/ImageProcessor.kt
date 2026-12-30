package com.purrs.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorSpace
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import com.purrs.app.data.PurrsConstants
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.math.max
import kotlin.math.roundToInt

data class ProcessedWebpImage(
    val bytes: ByteArray,
    val mimeType: String = "image/webp",
    val width: Int,
    val height: Int,
)

/**
 * Decodes picked images/stickers into clean software sRGB ARGB_8888 (stripping HDR gainmaps
 * and wide-gamut profiles that corrupt libwebp output), resizes to <= 512x512, and encodes
 * to WebP BEFORE AES-GCM encryption and R2 upload.
 */
object ImageProcessor {
    private const val WEBP_QUALITY = 82
    private const val JPEG_FALLBACK_QUALITY = 82

    suspend fun decodeNormalizedBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int = PurrsConstants.MAX_IMAGE_DIM,
        preserveAlpha: Boolean = false,
    ): Bitmap = withContext(Dispatchers.IO) {
        val srgb = ColorSpace.get(ColorSpace.Named.SRGB)

        val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(context, uri, maxDimension, srgb)
        } else {
            decodeWithBitmapFactory(context, uri, maxDimension, srgb)
        }

        val srcW = rawBitmap.width
        val srcH = rawBitmap.height
        if (srcW <= 0 || srcH <= 0) {
            rawBitmap.recycle()
            throw IOException("Decoded image has invalid dimensions.")
        }

        val (targetW, targetH) = computeTargetSize(srcW, srcH, maxDimension)

        val normalized = Bitmap.createBitmap(
            targetW,
            targetH,
            Bitmap.Config.ARGB_8888,
            preserveAlpha,
            srgb,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            normalized.gainmap = null
        }

        val canvas = Canvas(normalized)
        if (!preserveAlpha) {
            canvas.drawColor(Color.WHITE)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        canvas.drawBitmap(
            rawBitmap,
            Rect(0, 0, srcW, srcH),
            Rect(0, 0, targetW, targetH),
            paint,
        )
        rawBitmap.recycle()
        normalized
    }

    suspend fun resizeToWebp(
        context: Context,
        uri: Uri,
        maxDimension: Int = PurrsConstants.MAX_IMAGE_DIM,
        preserveAlpha: Boolean = false,
    ): ProcessedWebpImage = withContext(Dispatchers.IO) {
        val normalized = decodeNormalizedBitmap(
            context = context,
            uri = uri,
            maxDimension = maxDimension,
            preserveAlpha = preserveAlpha,
        )
        val targetW = normalized.width
        val targetH = normalized.height

        val out = ByteArrayOutputStream()
        val webpFormat = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        val webpOk = normalized.compress(webpFormat, WEBP_QUALITY, out)
        val webpBytes = out.toByteArray()

        if (webpOk && isValidWebp(webpBytes)) {
            normalized.recycle()
            return@withContext ProcessedWebpImage(
                bytes = webpBytes,
                mimeType = "image/webp",
                width = targetW,
                height = targetH,
            )
        }

        // Safe fallback to JPEG if device WebP encoder fails
        val jpgOut = ByteArrayOutputStream()
        val jpgOk = normalized.compress(Bitmap.CompressFormat.JPEG, JPEG_FALLBACK_QUALITY, jpgOut)
        normalized.recycle()
        if (!jpgOk || jpgOut.size() == 0) {
            throw IOException("Failed to encode image.")
        }

        ProcessedWebpImage(
            bytes = jpgOut.toByteArray(),
            mimeType = "image/jpeg",
            width = targetW,
            height = targetH,
        )
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decodeWithImageDecoder(
        context: Context,
        uri: Uri,
        maxDimension: Int,
        srgb: ColorSpace,
    ): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetColorSpace(srgb)
            val w = info.size.width
            val h = info.size.height
            if (w > 0 && h > 0) {
                val (targetW, targetH) = computeTargetSize(w, h, maxDimension)
                decoder.setTargetSize(targetW, targetH)
            }
        }
    }

    private fun decodeWithBitmapFactory(
        context: Context,
        uri: Uri,
        maxDimension: Int,
        srgb: ColorSpace,
    ): Bitmap {
        val resolver = context.contentResolver

        val orientation = resolver.openInputStream(uri)?.use { stream ->
            runCatching {
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: throw IOException("Unable to read selected image.")

        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) {
            throw IOException("Unsupported or empty image.")
        }

        var sampleSize = 1
        while (max(srcW / sampleSize, srcH / sampleSize) > maxDimension * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPreferredColorSpace = srgb
        }

        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IOException("Unable to decode selected image.")

        val matrix = exifMatrix(orientation) ?: return decoded
        return Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
            if (it !== decoded) decoded.recycle()
        }
    }

    private fun computeTargetSize(w: Int, h: Int, maxDim: Int): Pair<Int, Int> {
        if (w <= maxDim && h <= maxDim) return w to h
        val scale = maxDim.toFloat() / max(w, h).toFloat()
        return max(1, (w * scale).roundToInt()) to max(1, (h * scale).roundToInt())
    }

    private fun exifMatrix(orientation: Int): Matrix? = when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { postRotate(90f) }
        ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { postRotate(180f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { postRotate(270f) }
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> Matrix().apply { postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> Matrix().apply { postScale(1f, -1f) }
        ExifInterface.ORIENTATION_TRANSPOSE -> Matrix().apply {
            postRotate(90f)
            postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> Matrix().apply {
            postRotate(270f)
            postScale(-1f, 1f)
        }
        else -> null
    }

    private fun isValidWebp(bytes: ByteArray): Boolean {
        if (bytes.size < 16) return false
        return bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
    }
}
