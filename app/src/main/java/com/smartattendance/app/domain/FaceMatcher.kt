package com.smartattendance.app.domain

import android.content.Context
import android.graphics.Bitmap
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/** Result of the on-device face check on a selfie. */
sealed interface FaceCheckResult {
    /** No face found in the selfie at all. */
    data object NoFace : FaceCheckResult

    /** Face found and matched the enrolled profile photo (score 0..1). */
    data class Matched(val score: Float) : FaceCheckResult

    /** Face found but does not look like the enrolled photo. Never blocks a punch
     *  on its own — the punch is saved with photo proof for admin review. */
    data class NotMatched(val score: Float) : FaceCheckResult

    /** No enrolled profile photo exists yet: photo proof only, no comparison. */
    data object NoEnrolledPhoto : FaceCheckResult

    /** ML Kit failed (e.g. model not downloaded yet). Fall back to photo proof. */
    data object Error : FaceCheckResult
}

/**
 * On-device face check using ML Kit face detection.
 *
 * A simple, robust similarity heuristic: normalised pairwise distances between
 * face landmarks (eyes, nose, mouth, cheeks), compared with cosine similarity
 * against the same vector computed from the enrolled profile photo.
 * This is NOT a biometric-grade matcher — it is a sanity check. A low score
 * never blocks a punch; it only flags the punch for admin review. Face
 * templates are never uploaded anywhere: matching happens on-device only.
 */
object FaceMatcher {

    /** Minimum cosine similarity to count as a match. Shared with auto-scan. */
    const val MATCH_THRESHOLD = 0.82f

    private fun detectorOptions() = FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
        .build()

    /** Feature vector from one bitmap, or null when no face is found. */
    suspend fun featureVector(context: Context, bitmap: Bitmap): FloatArray? =
        withContext(Dispatchers.IO) {
            try {
                val detector = FaceDetection.getClient(detectorOptions())
                val image = InputImage.fromBitmap(bitmap, 0)
                val faces = Tasks.await(detector.process(image))
                val face = faces.firstOrNull() ?: return@withContext null
                val box = face.boundingBox
                val scale = maxOf(box.width(), box.height()).toFloat().coerceAtLeast(1f)
                fun point(type: Int): Pair<Float, Float>? =
                    face.getLandmark(type)?.position?.let { p ->
                        ((p.x - box.left) / scale) to ((p.y - box.top) / scale)
                    }
                val leftEye = point(FaceLandmark.LEFT_EYE) ?: return@withContext null
                val rightEye = point(FaceLandmark.RIGHT_EYE) ?: return@withContext null
                val nose = point(FaceLandmark.NOSE_BASE)
                val leftMouth = point(FaceLandmark.MOUTH_LEFT)
                val rightMouth = point(FaceLandmark.MOUTH_RIGHT)
                val leftCheek = point(FaceLandmark.LEFT_CHEEK)
                val rightCheek = point(FaceLandmark.RIGHT_CHEEK)
                val points = listOfNotNull(leftEye, rightEye, nose, leftMouth, rightMouth, leftCheek, rightCheek)
                if (points.size < 4) return@withContext null
                // Pairwise distances between all landmark points, normalised.
                val vec = ArrayList<Float>()
                for (i in points.indices) {
                    for (j in i + 1 until points.size) {
                        val dx = points[i].first - points[j].first
                        val dy = points[i].second - points[j].second
                        vec += sqrt(dx * dx + dy * dy)
                    }
                }
                vec.toFloatArray()
            } catch (_: Exception) {
                null
            }
        }

    /** Cosine similarity between two feature vectors (0..1). */
    fun similarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        val denom = sqrt(na) * sqrt(nb)
        return if (denom == 0f) 0f else (dot / denom).coerceIn(0f, 1f)
    }

    /** Full check: selfie vs enrolled profile photo. */
    suspend fun check(
        context: Context,
        selfie: Bitmap,
        enrolledPhoto: Bitmap?
    ): FaceCheckResult {
        val selfieVec = try {
            featureVector(context, selfie)
        } catch (_: Exception) {
            return FaceCheckResult.Error
        } ?: return FaceCheckResult.NoFace
        if (enrolledPhoto == null) return FaceCheckResult.NoEnrolledPhoto
        val enrolledVec = try {
            featureVector(context, enrolledPhoto)
        } catch (_: Exception) {
            return FaceCheckResult.Error
        } ?: return FaceCheckResult.NoEnrolledPhoto
        val score = similarity(selfieVec, enrolledVec)
        return if (score >= MATCH_THRESHOLD) FaceCheckResult.Matched(score)
        else FaceCheckResult.NotMatched(score)
    }
}
