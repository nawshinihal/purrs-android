package com.purrs.app.media

import android.content.Context
import android.net.Uri
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.pose.PoseDetection
import com.google.mlkit.vision.pose.defaults.PoseDetectorOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface HumanCheckResult {
    data object SafeNonHuman : HumanCheckResult
    data class HumanDetected(val reason: String) : HumanCheckResult
    data class Error(val message: String) : HumanCheckResult
}

/**
 * Lightweight on-device ML Kit validator for the non-humans-only Feed.
 * Runs lazily only when the user submits a photo (zero cold-start work).
 * Fails closed: rejects any image where a human face or confident human pose is detected,
 * or if the on-device check cannot run.
 */
object HumanContentChecker {

    private const val MIN_POSE_LANDMARKS_FOR_HUMAN = 5
    private const val MIN_LANDMARK_LIKELIHOOD = 0.70f

    suspend fun checkImage(context: Context, imageUri: Uri): HumanCheckResult = withContext(Dispatchers.Default) {
        val inputImage = try {
            withContext(Dispatchers.IO) {
                InputImage.fromFilePath(context.applicationContext, imageUri)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return@withContext HumanCheckResult.Error(
                t.message ?: "Unable to read the selected image."
            )
        }

        // 1. Face detection check
        val faceDetector = try {
            val faceOpts = FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setMinFaceSize(0.08f)
                .build()
            FaceDetection.getClient(faceOpts)
        } catch (t: Throwable) {
            return@withContext HumanCheckResult.Error(
                t.message ?: "Unable to initialize on-device face check."
            )
        }

        try {
            val faces = faceDetector.process(inputImage).awaitResult()
            if (faces.isNotEmpty()) {
                return@withContext HumanCheckResult.HumanDetected(
                    "Humans aren't allowed in this feed. Please pick a photo without people."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return@withContext HumanCheckResult.Error(
                t.message ?: "On-device face check failed. Please try again."
            )
        } finally {
            runCatching { faceDetector.close() }
        }

        // 2. Pose detection check
        val poseDetector = try {
            val poseOpts = PoseDetectorOptions.Builder()
                .setDetectorMode(PoseDetectorOptions.SINGLE_IMAGE_MODE)
                .build()
            PoseDetection.getClient(poseOpts)
        } catch (t: Throwable) {
            return@withContext HumanCheckResult.Error(
                t.message ?: "Unable to initialize on-device pose check."
            )
        }

        try {
            val pose = poseDetector.process(inputImage).awaitResult()
            val confidentLandmarks = pose.allPoseLandmarks.count { lm ->
                lm.inFrameLikelihood >= MIN_LANDMARK_LIKELIHOOD
            }
            if (confidentLandmarks >= MIN_POSE_LANDMARKS_FOR_HUMAN) {
                return@withContext HumanCheckResult.HumanDetected(
                    "Humans aren't allowed in this feed. Please pick a photo without people."
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            return@withContext HumanCheckResult.Error(
                t.message ?: "On-device pose check failed. Please try again."
            )
        } finally {
            runCatching { poseDetector.close() }
        }

        HumanCheckResult.SafeNonHuman
    }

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
