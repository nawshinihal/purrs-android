package com.purrs.app.media

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class ContentCheckResult(
    val allowed: Boolean,
    val reason: String? = null,
    val suggestedTags: List<String> = emptyList(),
    val extractedText: String? = null,
    val coverFaceOverride: Boolean = false,
)

sealed interface HumanCheckResult {
    data object SafeNonHuman : HumanCheckResult
    data class HumanDetected(val reason: String) : HumanCheckResult
    data class Error(val message: String) : HumanCheckResult
}

/**
 * Lightweight on-device ML Kit validator for the non-humans-only Feed.
 * Runs lazily only when a photo is selected/submitted (zero cold-start work).
 * - Rejects dominant human poses and selfies/portraits.
 * - Allows small printed faces (<18% image area) when book/poster/screen labels or OCR text (>=12 chars) are present.
 * - Returns clean auto-suggested #tags (Image Labeling) and optional OCR text snippet (Text Recognition).
 */
object HumanContentChecker {

    private const val REJECTION_MESSAGE =
        "Humans aren't allowed in this feed. Please pick a photo without people."
    private const val MIN_POSE_LANDMARKS_FOR_HUMAN = 5
    private const val MIN_LANDMARK_LIKELIHOOD = 0.70f
    private const val MAX_COVER_FACE_AREA_RATIO = 0.18f
    private const val MIN_OCR_CHARS_FOR_MEDIA = 12
    private const val MAX_OCR_SNIPPET_CHARS = 160

    private val MEDIA_CONTEXT_LABELS = setOf(
        "book",
        "magazine",
        "poster",
        "paper",
        "text",
        "publication",
        "album",
        "screen",
        "comics",
        "package",
        "packaging",
        "newspaper",
        "novel",
        "brochure",
        "flyer",
        "screenshot",
        "monitor",
        "laptop",
        "tablet",
    )

    private val BLOCKED_TAG_WORDS = setOf(
        "person",
        "human",
        "face",
        "smile",
        "flesh",
        "skin",
        "selfie",
        "portrait",
        "eyebrow",
        "eyelash",
        "forehead",
        "chin",
        "jaw",
        "beard",
        "hair",
        "head",
        "cheek",
        "nose",
        "lip",
        "mouth",
        "eye",
    )

    suspend fun analyzeImage(context: Context, imageUri: Uri): ContentCheckResult = withContext(Dispatchers.Default) {
        val inputImage = try {
            withContext(Dispatchers.IO) {
                InputImage.fromFilePath(context.applicationContext, imageUri)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return@withContext ContentCheckResult(
                allowed = false,
                reason = t.message ?: "Unable to read the selected image.",
            )
        }

        val imageArea = (inputImage.width.toLong() * inputImage.height.toLong()).coerceAtLeast(1L)

        // 1. Pose detection check (reject full human figures unconditionally)
        val poseDetector = try {
            val poseOpts = PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE)
                .build()
            PoseDetection.getClient(poseOpts)
        } catch (t: Throwable) {
            return@withContext ContentCheckResult(
                allowed = false,
                reason = t.message ?: "Unable to initialize on-device pose check.",
            )
        }

        try {
            val pose = poseDetector.process(inputImage).awaitResult()
            val confidentLandmarks = pose.allPoseLandmarks.count { lm ->
                lm.inFrameLikelihood >= MIN_LANDMARK_LIKELIHOOD
            }
            if (confidentLandmarks >= MIN_POSE_LANDMARKS_FOR_HUMAN) {
                return@withContext ContentCheckResult(
                    allowed = false,
                    reason = REJECTION_MESSAGE,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return@withContext ContentCheckResult(
                allowed = false,
                reason = t.message ?: "On-device pose check failed. Please try again.",
            )
        } finally {
            runCatching { poseDetector.close() }
        }

        // 2. Face detection check
        val faceDetector = try {
            val faceOpts = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.08f)
                .build()
            FaceDetection.getClient(faceOpts)
        } catch (t: Throwable) {
            return@withContext ContentCheckResult(
                allowed = false,
                reason = t.message ?: "Unable to initialize on-device face check.",
            )
        }

        val hasFace: Boolean
        val largestFaceRatio: Float
        try {
            val faces = faceDetector.process(inputImage).awaitResult()
            hasFace = faces.isNotEmpty()
            largestFaceRatio = faces.maxOfOrNull { face ->
                val box = face.boundingBox
                val area = box.width().coerceAtLeast(0).toLong() * box.height().coerceAtLeast(0).toLong()
                area.toFloat() / imageArea.toFloat()
            } ?: 0f
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return@withContext ContentCheckResult(
                allowed = false,
                reason = t.message ?: "On-device face check failed. Please try again.",
            )
        } finally {
            runCatching { faceDetector.close() }
        }

        // Reject dominant faces/selfies immediately
        if (hasFace && largestFaceRatio >= MAX_COVER_FACE_AREA_RATIO) {
            return@withContext ContentCheckResult(
                allowed = false,
                reason = REJECTION_MESSAGE,
            )
        }

        // 3. Image Labeling (auto-tags + media/object context for cover-face exception)
        val rawLabels = runImageLabeling(inputImage)
        val hasMediaContext = rawLabels.any { lbl ->
            lbl.lowercase().split(" ", "-", "_").any { token -> token in MEDIA_CONTEXT_LABELS } ||
                lbl.lowercase() in MEDIA_CONTEXT_LABELS
        }
        val suggestedTags = rawLabels
            .map { toCleanTag(it) }
            .filter { it.length >= 2 && it !in BLOCKED_TAG_WORDS }
            .distinct()
            .take(5)

        // 4. Text Recognition (OCR snippet + media context signal)
        val ocrText = runTextRecognition(inputImage)
        val hasMeaningfulText = ocrText != null && ocrText.length >= MIN_OCR_CHARS_FOR_MEDIA

        // 5. Smart cover/media exception for small printed faces (<18% area)
        if (hasFace) {
            return@withContext if (hasMediaContext || hasMeaningfulText) {
                ContentCheckResult(
                    allowed = true,
                    reason = null,
                    suggestedTags = suggestedTags,
                    extractedText = ocrText,
                    coverFaceOverride = true,
                )
            } else {
                ContentCheckResult(
                    allowed = false,
                    reason = REJECTION_MESSAGE,
                )
            }
        }

        ContentCheckResult(
            allowed = true,
            reason = null,
            suggestedTags = suggestedTags,
            extractedText = ocrText,
            coverFaceOverride = false,
        )
    }

    suspend fun checkImage(context: Context, imageUri: Uri): HumanCheckResult {
        val result = analyzeImage(context, imageUri)
        return when {
            result.allowed -> HumanCheckResult.SafeNonHuman
            result.reason == REJECTION_MESSAGE -> HumanCheckResult.HumanDetected(REJECTION_MESSAGE)
            else -> HumanCheckResult.Error(result.reason ?: "Unable to verify image.")
        }
    }

    private suspend fun runImageLabeling(inputImage: InputImage): List<String> {
        val labeler = try {
            val opts = ImageLabelerOptions.Builder()
                .setConfidenceThreshold(0.60f)
                .build()
            ImageLabeling.getClient(opts)
        } catch (_: Throwable) {
            return emptyList()
        }
        return try {
            labeler.process(inputImage).awaitResult()
                .sortedByDescending { it.confidence }
                .map { it.text.trim() }
                .filter { it.isNotEmpty() }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        } finally {
            runCatching { labeler.close() }
        }
    }

    private suspend fun runTextRecognition(inputImage: InputImage): String? {
        val recognizer = try {
            TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        } catch (_: Throwable) {
            return null
        }
        return try {
            val visionText = recognizer.process(inputImage).awaitResult()
            val cleaned = visionText.text
                .trim()
                .replace(Regex("\\s+"), " ")
            if (cleaned.length >= MIN_OCR_CHARS_FOR_MEDIA) {
                cleaned.take(MAX_OCR_SNIPPET_CHARS)
            } else {
                null
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { recognizer.close() }
        }
    }

    private fun toCleanTag(raw: String): String =
        raw.lowercase()
            .replace(Regex("[^a-z0-9]+"), "")
            .take(24)

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result ->
            if (cont.isActive) cont.resume(result)
        }
        addOnFailureListener { exc ->
            if (cont.isActive) cont.resumeWithException(exc)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }
}
