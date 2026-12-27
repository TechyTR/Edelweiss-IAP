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
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sqrt
import kotlin.math.roundToInt

data class IrisEyePoint(
    val x: Float,
    val y: Float,
    val diameterPx: Float,
    val rgbFeature: FloatArray? = null,
    val qualityScore: Float = 0f,
    val meanLuma: Int = 0,
    val contrastStdDev: Float = 0f,
    val sharpnessScore: Float = 0f,
    val clippedFraction: Float = 0f,
    // 0 = image-left eye, 1 = image-right eye. Keeps a lone visible eye
    // assigned to its own profile instead of shifting it into the other side.
    val side: Int = if (x < 0.5f) 0 else 1,
    // Normalized iris position inside the eye (0..1). Used to estimate whether
    // the pupil is actually directed at the screen; an off-center pupil means
    // the person is likely looking away, so the observation must not by itself
    // raise a stranger alert.
    val gazeX: Float = 0.5f,
    val gazeY: Float = 0.5f,
    val gazeOnScreen: Boolean = true
)

/**
 * Lightweight geometry from the already-running FaceLandmarker pass.
 * It is a short-lived tracking cue only, never an identity template.
 */
data class FaceSupportGeometry(
    val faceWidthRatio: Float,
    val jawToFaceRatio: Float,
    val faceAspectRatio: Float,
    val eyeSpanToFaceRatio: Float,
    val chinPositionY: Float
) {
    fun resembles(other: FaceSupportGeometry): Boolean {
        val widthDelta = kotlin.math.abs(faceWidthRatio - other.faceWidthRatio)
        val jawDelta = kotlin.math.abs(jawToFaceRatio - other.jawToFaceRatio)
        val aspectDelta = kotlin.math.abs(faceAspectRatio - other.faceAspectRatio)
        val eyeDelta = kotlin.math.abs(eyeSpanToFaceRatio - other.eyeSpanToFaceRatio)
        val chinDelta = kotlin.math.abs(chinPositionY - other.chinPositionY)
        // Broad tolerances account for small pose and camera-distance changes.
        return widthDelta < 0.12f && jawDelta < 0.14f &&
            aspectDelta < 0.18f && eyeDelta < 0.12f && chinDelta < 0.12f
    }
}

data class IrisFrameResult(
    // Sorted by image X coordinate: eyes[0] is image-left, eyes[1] image-right.
    // Each side keeps its own descriptor and image-quality measurements.
    val eyes: List<IrisEyePoint>,
    val faceCount: Int,
    val frameWidth: Int,
    val frameHeight: Int,
    val averageLuma: Int,
    val lumaQualityScore: Float,
    val singleEyeMode: Boolean = false,
    val lumaStdDev: Float = 0f,
    val faceSupport: FaceSupportGeometry? = null
)

private data class LumaStats(val mean: Int, val standardDeviation: Float)
private data class EyeRegionStats(
    val quality: Float,
    val meanLuma: Int,
    val contrastStdDev: Float,
    val sharpnessScore: Float,
    val clippedFraction: Float
)

/**
 * MediaPipe FaceLandmarker is used as the eye/iris landmark anchor. Its model
 * still performs a face-landmark pass; only the two iris centers and nearby
 * eye regions are consumed by IAP. The actual per-eye quality/features are
 * calculated separately from small eye-centered image crops.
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
            .setNumFaces(MAX_DETECTED_FACES)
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
                val eyes = if (faces.size == 1 && face != null && face.size >= 478) {
                    listOfNotNull(
                        irisPoint(face, 468, 469, 471, bitmap),
                        irisPoint(face, 473, 474, 476, bitmap)
                    ).sortedBy { it.x }
                } else {
                    emptyList()
                }

                val luma = measureLuma(imageProxy)
                val eyeQuality = if (eyes.isEmpty()) 0f else eyes.map { it.qualityScore }.average().toFloat()
                minPollIntervalMs = if (face == null) 300L else if (eyes.isEmpty()) 160L else 100L

                if (!closed) {
                    onResult(
                        IrisFrameResult(
                            eyes = eyes,
                            faceCount = faces.size,
                            frameWidth = bitmap.width,
                            frameHeight = bitmap.height,
                            averageLuma = luma.mean,
                            lumaQualityScore = eyeQuality,
                            singleEyeMode = eyes.size == 1,
                            lumaStdDev = luma.standardDeviation,
                            faceSupport = if (faces.size == 1) face?.let { extractFaceSupport(it) } else null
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

    private fun extractFaceSupport(landmarks: List<NormalizedLandmark>): FaceSupportGeometry? {
        if (landmarks.size < 455) return null
        fun point(index: Int): Pair<Float, Float>? {
            val item = landmarks.getOrNull(index) ?: return null
            val x = item.x()
            val y = item.y()
            return if (x.isFinite() && y.isFinite()) x to y else null
        }
        fun distance(a: Pair<Float, Float>?, b: Pair<Float, Float>?): Float? {
            if (a == null || b == null) return null
            return hypot(a.first - b.first, a.second - b.second)
        }

        val faceWidth = distance(point(234), point(454)) ?: return null
        val jawWidth = distance(point(172), point(397)) ?: return null
        val faceHeight = distance(point(10), point(152)) ?: return null
        val eyeSpan = distance(point(33), point(263)) ?: return null
        val chin = point(152) ?: return null
        if (faceWidth <= 0.001f || faceHeight <= 0.001f) return null
        return FaceSupportGeometry(
            faceWidthRatio = faceWidth,
            jawToFaceRatio = jawWidth / faceWidth,
            faceAspectRatio = faceHeight / faceWidth,
            eyeSpanToFaceRatio = eyeSpan / faceWidth,
            chinPositionY = chin.second
        )
    }

    private fun irisPoint(
        landmarks: List<NormalizedLandmark>,
        centerIndex: Int,
        edgeAIndex: Int,
        edgeBIndex: Int,
        bitmap: Bitmap
    ): IrisEyePoint? {
        val center = landmarks[centerIndex]
        val edgeA = landmarks[edgeAIndex]
        val edgeB = landmarks[edgeBIndex]
        val diameter = hypot(
            (edgeA.x() - edgeB.x()) * bitmap.width,
            (edgeA.y() - edgeB.y()) * bitmap.height
        )
        if (!center.x().isFinite() || !center.y().isFinite() ||
            !diameter.isFinite() || diameter < 4f
        ) return null

        val region = measureEyeRegion(bitmap, center.x(), center.y(), diameter)
        val feature = NativeBridge.extractRgbIrisFeatureFromBitmap(
            bitmap, center.x(), center.y(), diameter
        )

        // Estimate gaze direction from iris position within the eye. A pupil
        // near the centre of the eye means the person is looking toward the
        // front camera (and thus the screen); an off-centre pupil means the
        // person is looking away, so the observation must not by itself raise
        // a stranger/user identity decision.
        val corners = if (centerIndex == 468) intArrayOf(33, 133) else intArrayOf(263, 362)
        fun lm(i: Int): Pair<Float, Float>? {
            val item = landmarks.getOrNull(i) ?: return null
            val x = item.x(); val y = item.y()
            return if (x.isFinite() && y.isFinite()) x to y else null
        }
        val c0 = lm(corners[0]); val c1 = lm(corners[1]); val ic = center.x() to center.y()
        var gazeX = 0.5f; var gazeY = 0.5f
        if (c0 != null && c1 != null) {
            val minX = minOf(c0.first, c1.first); val maxX = maxOf(c0.first, c1.first)
            val minY = minOf(c0.second, c1.second); val maxY = maxOf(c0.second, c1.second)
            val w = (maxX - minX).coerceAtLeast(1e-4f)
            val h = (maxY - minY).coerceAtLeast(1e-4f)
            gazeX = ((ic.first - minX) / w).coerceIn(0f, 1f)
            gazeY = ((ic.second - minY) / h).coerceIn(0f, 1f)
        }
        val gazeOnScreen = gazeX in 0.25f..0.75f && gazeY in 0.25f..0.75f

        return IrisEyePoint(
            x = center.x(),
            y = center.y(),
            diameterPx = diameter,
            rgbFeature = feature,
            qualityScore = region.quality,
            meanLuma = region.meanLuma,
            contrastStdDev = region.contrastStdDev,
            sharpnessScore = region.sharpnessScore,
            clippedFraction = region.clippedFraction,
            side = if (center.x() < 0.5f) 0 else 1,
            gazeX = gazeX,
            gazeY = gazeY,
            gazeOnScreen = gazeOnScreen
        )
    }

    /**
     * Measures only the eye-centered ROI (approximately 4.4 iris diameters wide
     * and 2.8 high): exposure, local contrast, Laplacian sharpness and clipping.
     * This replaces the old whole-frame standard-deviation-as-quality shortcut.
     */
    private fun measureEyeRegion(bitmap: Bitmap, normX: Float, normY: Float, diameter: Float): EyeRegionStats {
        val cx = normX * bitmap.width
        val cy = normY * bitmap.height
        val halfWidth = maxOf(8f, diameter * 2.2f)
        val halfHeight = maxOf(6f, diameter * 1.4f)
        val expectedArea = (halfWidth * 2f) * (halfHeight * 2f)

        val x0 = (cx - halfWidth).roundToInt().coerceIn(0, bitmap.width - 1)
        val x1 = (cx + halfWidth).roundToInt().coerceIn(x0 + 1, bitmap.width)
        val y0 = (cy - halfHeight).roundToInt().coerceIn(0, bitmap.height - 1)
        val y1 = (cy + halfHeight).roundToInt().coerceIn(y0 + 1, bitmap.height)
        val width = x1 - x0
        val height = y1 - y0

        val gray = IntArray(width * height)
        var sum = 0.0
        var sumSq = 0.0
        var clipped = 0
        var index = 0
        for (y in y0 until y1) {
            for (x in x0 until x1) {
                val pixel = bitmap.getPixel(x, y)
                val value = (
                    0.299 * android.graphics.Color.red(pixel) +
                    0.587 * android.graphics.Color.green(pixel) +
                    0.114 * android.graphics.Color.blue(pixel)
                ).roundToInt().coerceIn(0, 255)
                gray[index++] = value
                sum += value
                sumSq += value.toDouble() * value
                if (value <= 10 || value >= 245) clipped++
            }
        }

        val count = gray.size.coerceAtLeast(1)
        val mean = sum / count
        val variance = (sumSq / count - mean * mean).coerceAtLeast(0.0)
        val contrast = sqrt(variance)
        var lapSum = 0.0
        var lapSumSq = 0.0
        var lapCount = 0
        if (width >= 3 && height >= 3) {
            for (y in 1 until height - 1) {
                for (x in 1 until width - 1) {
                    val i = y * width + x
                    val lap = (4 * gray[i] - gray[i - 1] - gray[i + 1] -
                        gray[i - width] - gray[i + width]).toDouble()
                    lapSum += lap
                    lapSumSq += lap * lap
                    lapCount++
                }
            }
        }
        val lapMean = if (lapCount == 0) 0.0 else lapSum / lapCount
        val lapVariance = if (lapCount == 0) 0.0 else
            (lapSumSq / lapCount - lapMean * lapMean).coerceAtLeast(0.0)

        val exposureScore = when {
            mean < 35.0 -> (mean / 35.0).coerceIn(0.0, 1.0)
            mean > 235.0 -> ((255.0 - mean) / 20.0).coerceIn(0.0, 1.0)
            else -> 1.0
        }
        val contrastScore = (contrast / 48.0).coerceIn(0.0, 1.0)
        val sharpnessScore = (sqrt(lapVariance) / 24.0).coerceIn(0.0, 1.0)
        val clippingScore = (1.0 - clipped.toDouble() / count).coerceIn(0.0, 1.0)
        val coverageScore = (width.toDouble() * height / expectedArea).coerceIn(0.0, 1.0)
        val quality = (
            exposureScore * 0.25 +
            contrastScore * 0.20 +
            sharpnessScore * 0.40 +
            clippingScore * 0.10 +
            coverageScore * 0.05
        ).coerceIn(0.0, 1.0)

        return EyeRegionStats(
            quality = quality.toFloat(),
            meanLuma = mean.roundToInt(),
            contrastStdDev = contrast.toFloat(),
            sharpnessScore = sharpnessScore.toFloat(),
            clippedFraction = (clipped.toFloat() / count)
        )
    }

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

    companion object {
        // Bounded to keep multi-face detection practical on mobile CPUs.
        private const val MAX_DETECTED_FACES = 5
    }
}
