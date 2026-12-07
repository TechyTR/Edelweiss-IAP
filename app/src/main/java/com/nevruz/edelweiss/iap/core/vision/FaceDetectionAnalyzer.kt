package com.nevruz.edelweiss.iap.core.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Detects faces and generates one MobileFaceNet embedding per detected face. */
class FaceDetectionAnalyzer(
    context: Context,
    private val onEmbeddings: (List<FloatArray>) -> Unit,
    private val onError: (Exception) -> Unit
) : ImageAnalysis.Analyzer {

    private val detector: FaceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .build()
    )
    private val model = MobileFaceNetEngine(context.applicationContext)
    private val inferenceExecutor: ExecutorService = Executors.newSingleThreadExecutor()
    private var lastAnalysisTime = 0L
    @Volatile private var closed = false

    override fun analyze(imageProxy: ImageProxy) {
        if (closed) {
            imageProxy.close()
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastAnalysisTime < 500L) {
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
                mediaImage, imageProxy.imageInfo.rotationDegrees
            )
            detector.process(inputImage)
                .addOnSuccessListener(inferenceExecutor) { faces ->
                    if (closed) return@addOnSuccessListener
                    try {
                        val upright = imageProxyToBitmap(imageProxy)
                        val embeddings = faces.mapNotNull { face ->
                            val rect = Rect(face.boundingBox)
                            if (rect.width() < 40 || rect.height() < 40) return@mapNotNull null
                            val crop = model.cropFace(upright, rect)
                            try { model.embed(crop) } finally { crop.recycle() }
                        }
                        upright.recycle()
                        if (!closed) onEmbeddings(embeddings)
                    } catch (error: Exception) {
                        if (!closed) onError(error)
                    }
                }
                .addOnFailureListener(inferenceExecutor) { error ->
                    if (!closed) onError(error)
                }
                .addOnCompleteListener(inferenceExecutor) {
                    imageProxy.close()
                }
        } catch (error: Exception) {
            imageProxy.close()
            if (!closed) onError(error)
        }
    }

    private fun imageProxyToBitmap(proxy: ImageProxy): Bitmap {
        val width = proxy.width
        val height = proxy.height
        val planes = proxy.planes
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        val yBuffer = yPlane.buffer.duplicate()
        val uBuffer = uPlane.buffer.duplicate()
        val vBuffer = vPlane.buffer.duplicate()
        val nv21 = ByteArray(width * height + width * height / 2)

        var outputIndex = 0
        for (row in 0 until height) {
            for (col in 0 until width) {
                nv21[outputIndex++] = yBuffer.get(row * yPlane.rowStride + col * yPlane.pixelStride)
            }
        }
        val chromaHeight = height / 2
        val chromaWidth = width / 2
        val chromaStart = width * height
        for (row in 0 until chromaHeight) {
            for (col in 0 until chromaWidth) {
                val u = uBuffer.get(row * uPlane.rowStride + col * uPlane.pixelStride)
                val v = vBuffer.get(row * vPlane.rowStride + col * vPlane.pixelStride)
                nv21[chromaStart + (row * chromaWidth + col) * 2] = v
                nv21[chromaStart + (row * chromaWidth + col) * 2 + 1] = u
            }
        }

        val jpeg = ByteArrayOutputStream()
        YuvImage(nv21, android.graphics.ImageFormat.NV21, width, height, null)
            .compressToJpeg(Rect(0, 0, width, height), 88, jpeg)
        val raw = BitmapFactory.decodeByteArray(jpeg.toByteArray(), 0, jpeg.size())
            ?: error("Could not convert camera frame to RGB bitmap")
        val rotation = proxy.imageInfo.rotationDegrees
        if (rotation == 0) return raw
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        raw.recycle()
        return rotated
    }

    fun close() {
        closed = true
        detector.close()
        model.close()
        inferenceExecutor.shutdown()
    }
}
