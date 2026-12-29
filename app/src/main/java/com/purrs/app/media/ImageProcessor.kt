package com.purrs.app.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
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
 * Resizes picked images/stickers to at most 512x512 WebP BEFORE AES-GCM encryption and R2 upload.
 */
object ImageProcessor {
    private const val WEBP_QUALITY = 80

    suspend fun resizeToWebp(
        context: Context,
        uri: Uri,
        maxDimension: Int = PurrsConstants.MAX_IMAGE_DIM,
    ): ProcessedWebpImage = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver

        // 1. Read EXIF orientation
        val rotationDegrees = resolver.openInputStream(uri)?.use { stream ->
            runCatching {
                when (ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)
        } ?: 0f

        // 2. Measure bounds without loading full bitmap into RAM
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: throw IOException("Unable to read selected image.")

        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) {
            throw IOException("Unsupported or empty image.")
        }

        // 3. Subsample roughly to avoid OOM on high-megapixel camera shots
        var sampleSize = 1
        while (max(srcW / sampleSize, srcH / sampleSize) > maxDimension * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decoded = resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: throw IOException("Unable to decode selected image.")

        // 4. Apply EXIF rotation if needed
        val oriented = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        // 5. Scale proportionally to <= 512x512 (never upscale smaller images)
        val curW = oriented.width
        val curH = oriented.height
        val scaled = if (curW > maxDimension || curH > maxDimension) {
            val scale = maxDimension.toFloat() / max(curW, curH).toFloat()
            val targetW = max(1, (curW * scale).roundToInt())
            val targetH = max(1, (curH * scale).roundToInt())
            Bitmap.createScaledBitmap(oriented, targetW, targetH, true).also {
                if (it !== oriented) oriented.recycle()
            }
        } else {
            oriented
        }

        // 6. Compress to WebP
        val out = ByteArrayOutputStream()
        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        val finalW = scaled.width
        val finalH = scaled.height
        val ok = scaled.compress(format, WEBP_QUALITY, out)
        scaled.recycle()

        if (!ok) {
            throw IOException("Failed to encode WebP image.")
        }

        ProcessedWebpImage(
            bytes = out.toByteArray(),
            mimeType = "image/webp",
            width = finalW,
            height = finalH,
        )
    }
}
