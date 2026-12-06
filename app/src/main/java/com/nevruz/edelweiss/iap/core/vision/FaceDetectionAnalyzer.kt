
package com.nevruz.edelweiss.iap.core.vision

import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions

/**
 * Detects faces only.
 * Does not identify or recognize people.
 */
class FaceDetectionAnalyzer(
    private val onFacesDetected: (Int) -> Unit,
    private val onError: (Exception) -> Unit
) : ImageAnalysis.Analyzer {

    private val detector: FaceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(
                FaceDetectorOptions.PERFORMANCE_MODE_FAST
            )
            .setLandmarkMode(
                FaceDetectorOptions.LANDMARK_MODE_NONE
            )
            .setContourMode(
                FaceDetectorOptions.CONTOUR_MODE_NONE
            )
            .setClassificationMode(
                FaceDetectorOptions.CLASSIFICATION_MODE_NONE
            )
            .build()
    )

    private var lastAnalysisTime = 0L
    private val analysisIntervalMs = 400L

    @Volatile
    private var closed = false

    override fun analyze(imageProxy: ImageProxy) {
        if (closed) {
            imageProxy.close()
            return
        }

        val now = SystemClock.elapsedRealtime()

        if (now - lastAnalysisTime < analysisIntervalMs) {
            imageProxy.close()
            return
        }

        lastAnalysisTime = now

        try {
            val mediaImage = imageProxy.image

            if (mediaImage == null) {
                imageProxy.close()
                return
            }

            val inputImage = InputImage.fromMediaImage(
                mediaImage,
                imageProxy.imageInfo.rotationDegrees
            )

            detector.process(inputImage)
                .addOnSuccessListener { faces ->
                    if (!closed) {
                        onFacesDetected(faces.size)
                    }
                }
                .addOnFailureListener { error ->
                    if (!closed) {
                        onError(error)
                    }
                }
                .addOnCompleteListener {
                    imageProxy.close()
                }

        } catch (error: Exception) {
            imageProxy.close()
            if (!closed) {
                onError(error)
            }
        }
    }

    fun close() {
        closed = true
        detector.close()
    }
}
