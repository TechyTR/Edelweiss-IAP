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
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import java.io.ByteArrayOutputStream
import kotlin.math.hypot

data class IrisEyePoint(val x: Float, val y: Float, val diameterPx: Float)
data class IrisFrameResult(
    val eyes: List<IrisEyePoint>,
    val faceCount: Int,
    val frameWidth: Int,
    val frameHeight: Int,
    val averageLuma: Int
)

/** Tracks iris landmarks. It deliberately does not claim to identify a person. */
class IrisLandmarkAnalyzer(
    context: Context,
    private val onResult: (IrisFrameResult) -> Unit,
    private val onError: (Exception) -> Unit
) : ImageAnalysis.Analyzer {

    private val landmarker: FaceLandmarker
    private var lastFrameAt = 0L
    @Volatile private var closed = false

    init {
        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumFaces(1)
            .setMinFaceDetectionConfidence(0.65f)
            .setMinFacePresenceConfidence(0.65f)
            .setMinTrackingConfidence(0.65f)
            .build()
        landmarker = FaceLandmarker.createFromOptions(context.applicationContext, options)
    }

    override fun analyze(imageProxy: ImageProxy) {
        if (closed) {
            imageProxy.close()
            return
        }
        val timestamp = SystemClock.elapsedRealtime()
        if (timestamp - lastFrameAt < 140L) {
            imageProxy.close()
            return
        }
        lastFrameAt = timestamp
        try {
            val luma = averageLuma(imageProxy)
            val bitmap = imageProxyToBitmap(imageProxy)
            try {
                val mpImage = BitmapImageBuilder(bitmap).build()
                try {
                    val result = landmarker.detectForVideo(mpImage, timestamp)
                    val face = result.faceLandmarks().firstOrNull()
                    val eyes = if (face != null && face.size >= 478) {
                        listOfNotNull(
                            irisPoint(face, 468, 469, 471, bitmap.width, bitmap.height),
                            irisPoint(face, 473, 474, 476, bitmap.width, bitmap.height)
                        )
                    } else emptyList()
                    if (!closed) onResult(
                        IrisFrameResult(
                            eyes = eyes,
                            faceCount = if (face == null) 0 else 1,
                            frameWidth = bitmap.width,
                            frameHeight = bitmap.height,
                            averageLuma = luma
                        )
                    )
                } finally {
                    mpImage.close()
                }
            } finally {
                bitmap.recycle()
            }
        } catch (error: Exception) {
            if (!closed) onError(error)
        } finally {
            imageProxy.close()
        }
    }

    private fun irisPoint(
        landmarks: List<NormalizedLandmark>,
        centerIndex: Int,
        edgeAIndex: Int,
        edgeBIndex: Int,
        width: Int,
        height: Int
    ): IrisEyePoint? {
        val center = landmarks[centerIndex]
        val edgeA = landmarks[edgeAIndex]
        val edgeB = landmarks[edgeBIndex]
        val diameter = hypot(
            (edgeA.x() - edgeB.x()) * width,
            (edgeA.y() - edgeB.y()) * height
        )
        if (!center.x().isFinite() || !center.y().isFinite() ||
            !diameter.isFinite() || diameter <= 0f) return null
        return IrisEyePoint(center.x(), center.y(), diameter)
    }

    private fun averageLuma(proxy: ImageProxy): Int {
        val plane = proxy.planes[0]
        val buffer = plane.buffer.duplicate()
        var total = 0L
        var samples = 0
        val stepY = maxOf(1, proxy.height / 24)
        val stepX = maxOf(1, proxy.width / 24)
        for (y in 0 until proxy.height step stepY) {
            for (x in 0 until proxy.width step stepX) {
                total += buffer.get(y * plane.rowStride + x * plane.pixelStride).toInt() and 0xFF
                samples++
            }
        }
        return if (samples == 0) 0 else (total / samples).toInt()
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
        var index = 0
        for (row in 0 until height) {
            for (col in 0 until width) {
                nv21[index++] = yBuffer.get(row * yPlane.rowStride + col * yPlane.pixelStride)
            }
        }
        val chromaWidth = width / 2
        val chromaHeight = height / 2
        val chromaStart = width * height
        for (row in 0 until chromaHeight) {
            for (col in 0 until chromaWidth) {
                val offset = row * chromaWidth + col
                val u = uBuffer.get(row * uPlane.rowStride + col * uPlane.pixelStride)
                val v = vBuffer.get(row * vPlane.rowStride + col * vPlane.pixelStride)
                nv21[chromaStart + offset * 2] = v
                nv21[chromaStart + offset * 2 + 1] = u
            }
        }
        val jpeg = ByteArrayOutputStream()
        YuvImage(nv21, android.graphics.ImageFormat.NV21, width, height, null)
            .compressToJpeg(Rect(0, 0, width, height), 92, jpeg)
        val raw = BitmapFactory.decodeByteArray(jpeg.toByteArray(), 0, jpeg.size())
            ?: error("Camera frame conversion failed")
        val rotation = proxy.imageInfo.rotationDegrees
        if (rotation == 0) return raw
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        val rotated = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
        raw.recycle()
        return rotated
    }

    fun close() {
        closed = true
        landmarker.close()
    }
}
