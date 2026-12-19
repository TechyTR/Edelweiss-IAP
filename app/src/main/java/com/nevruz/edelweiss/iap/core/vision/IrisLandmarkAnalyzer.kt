package com.nevruz.edelweiss.iap.core.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import kotlin.math.hypot
import kotlin.math.sqrt

data class IrisEyePoint(
    val x: Float,
    val y: Float,
    val diameterPx: Float,
    val rgbFeature: FloatArray? = null
)

data class IrisFrameResult(
    val eyes: List<IrisEyePoint>,
    val faceCount: Int,
    val frameWidth: Int,
    val frameHeight: Int,
    val averageLuma: Int,
    val lumaQualityScore: Float,
    val singleEyeMode: Boolean = false,
    val lumaStdDev: Float = 0f
)

private data class LumaStats(
    val mean: Int,
    val standardDeviation: Float
)

/**
 * First-stage detector: MediaPipe face/iris landmarks plus measured frame
 * luminance statistics. It deliberately does not claim identity recognition.
 */
class IrisLandmarkAnalyzer(
    context: Context,
    private val onResult: (IrisFrameResult) -> Unit,
    private val onError: (Exception) -> Unit
) : ImageAnalysis.Analyzer {

    private val landmarker: FaceLandmarker
    private var lastFrameAt = 0L
    @Volatile private var closed = false
    @Volatile var minPollIntervalMs: Long = 120L

    init {
        val modelAvailable = try {
            context.applicationContext.assets.open("face_landmarker.task").use { true }
        } catch (_: Exception) {
            false
        }
        check(modelAvailable) {
            "MediaPipe modeli bulunamadı (face_landmarker.task). Uygulama paketinde model yok."
        }
        val options = FaceLandmarker.FaceLandmarkerOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath("face_landmarker.task").build())
            .setRunningMode(RunningMode.VIDEO)
            .setNumFaces(1)
            .setMinFaceDetectionConfidence(0.55f)
            .setMinFacePresenceConfidence(0.55f)
            .setMinTrackingConfidence(0.55f)
            .build()
        landmarker = FaceLandmarker.createFromOptions(context.applicationContext, options)
    }

    override fun analyze(imageProxy: ImageProxy) {
        if (closed) {
            imageProxy.close()
            return
        }
        val timestamp = SystemClock.elapsedRealtime()
        if (timestamp - lastFrameAt < minPollIntervalMs) {
            imageProxy.close()
            return
        }
        lastFrameAt = timestamp

        var bitmap: Bitmap? = null
        try {
            val source = imageProxy.toBitmap()
            val rotation = imageProxy.imageInfo.rotationDegrees
            bitmap = if (rotation == 0) source else {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
                    .also { if (it !== source) source.recycle() }
            }

            val mpImage = BitmapImageBuilder(bitmap).build()
            try {
                val result = landmarker.detectForVideo(mpImage, timestamp)
                val faces = result.faceLandmarks()
                val face = faces.firstOrNull()
                val eyes = if (face != null && face.size >= 478) {
                    listOfNotNull(
                        irisPoint(face, 468, 469, 471, bitmap.width, bitmap.height, bitmap),
                        irisPoint(face, 473, 474, 476, bitmap.width, bitmap.height, bitmap)
                    )
                } else {
                    emptyList()
                }
                val luma = measureLuma(imageProxy)
                // A whole-frame contrast indicator, not a biometric-quality score.
                val contrastScore = (luma.standardDeviation / 48f).coerceIn(0f, 1f)
                minPollIntervalMs = if (face == null) 300L else if (eyes.isEmpty()) 160L else 100L
                if (!closed) {
                    onResult(
                        IrisFrameResult(
                            eyes = eyes,
                            faceCount = faces.size,
                            frameWidth = bitmap.width,
                            frameHeight = bitmap.height,
                            averageLuma = luma.mean,
                            lumaQualityScore = contrastScore,
                            singleEyeMode = eyes.size == 1,
                            lumaStdDev = luma.standardDeviation
                        )
                    )
                }
            } finally {
                mpImage.close()
            }
        } catch (error: Exception) {
            if (!closed) onError(error)
        } finally {
            bitmap?.recycle()
            imageProxy.close()
        }
    }

    private fun irisPoint(
        landmarks: List<NormalizedLandmark>,
        centerIndex: Int,
        edgeAIndex: Int,
        edgeBIndex: Int,
        width: Int,
        height: Int,
        bitmap: Bitmap
    ): IrisEyePoint? {
        val center = landmarks[centerIndex]
        val edgeA = landmarks[edgeAIndex]
        val edgeB = landmarks[edgeBIndex]
        val diameter = hypot(
            (edgeA.x() - edgeB.x()) * width,
            (edgeA.y() - edgeB.y()) * height
        )
        if (!center.x().isFinite() || !center.y().isFinite() ||
            !diameter.isFinite() || diameter < 4f
        ) return null
        val feature = NativeBridge.extractRgbIrisFeatureFromBitmap(\n            bitmap, center.x(), center.y(), diameter\n        )\n        return IrisEyePoint(center.x(), center.y(), diameter, feature)\n    }

    /**
     * Samples the Y plane while the ImageProxy is still open. The standard
     * deviation is a coarse scene-contrast estimate and must not be treated
     * as iris texture quality.
     */
    private fun measureLuma(proxy: ImageProxy): LumaStats {
        val plane = proxy.planes[0]
        val buffer = plane.buffer.duplicate()
        val stepY = maxOf(1, proxy.height / 32)
        val stepX = maxOf(1, proxy.width / 32)
        var sum = 0.0
        var sumSquares = 0.0
        var count = 0

        for (y in 0 until proxy.height step stepY) {
            val row = y * plane.rowStride
            for (x in 0 until proxy.width step stepX) {
                val value = (buffer.get(row + x * plane.pixelStride).toInt() and 0xFF).toDouble()
                sum += value
                sumSquares += value * value
                count++
            }
        }

        if (count == 0) return LumaStats(0, 0f)
        val mean = sum / count
        val variance = (sumSquares / count - mean * mean).coerceAtLeast(0.0)
        return LumaStats(mean.toInt(), sqrt(variance).toFloat())
    }

    fun close() {
        closed = true
        landmarker.close()
    }
}
