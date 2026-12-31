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
    val chromaticFeatures: EyeChromaticFeatures? = null,
    // Stable eye slot for this face (provided from the corresponding
    // MediaPipe iris landmark group by IrisLandmarkAnalyzer).
    val side: Int = if (x < 0.5f) 0 else 1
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

data class FaceAttentionObservation(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    // Geometric proxies, not calibrated gaze angles.
    val headYawProxy: Float,
    val headPitchProxy: Float,
    val leftEyeHorizontalOffset: Float?,
    val rightEyeHorizontalOffset: Float?,
    val leftEyeVerticalOffset: Float?,
    val rightEyeVerticalOffset: Float?,
    val leftEyeVisibility: Float? = null,
    val rightEyeVisibility: Float? = null,
    val leftEyeChromaticConfidence: Float? = null,
    val rightEyeChromaticConfidence: Float? = null
)

data class FaceIrisObservation(
    val attention: FaceAttentionObservation,
    val eyes: List<IrisEyePoint>,
    val faceSupport: FaceSupportGeometry?,
    val identityDescriptor: FloatArray? = null
)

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
    val faceSupport: FaceSupportGeometry? = null,
    val attentionFaces: List<FaceAttentionObservation> = emptyList(),
    // Face-scoped eye descriptors preserve the association between each face
    // and its own eye pair. Never infer another person's identity from eyes[0].
    val faceObservations: List<FaceIrisObservation> = emptyList()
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
    private val onError: (Exception) -> Unit,
    private val runningMode: RunningMode = RunningMode.VIDEO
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
            .setRunningMode(runningMode)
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
                val face = faces.singleOrNull()
                // Extract a separate eye pair and attention observation for each
                // detected face. Enrollment remains deliberately single-person.
                // Iris landmark extraction is independent from attention geometry.
                // A failed head/attention measurement must never discard valid iris points.
                val eyesByFace = faces.map { landmarks -> extractIrisEyePoints(landmarks, bitmap) }
                val faceObservations = faces.mapIndexedNotNull { index, landmarks ->
                    val attention = extractAttentionObservation(landmarks, bitmap) ?: return@mapIndexedNotNull null
                    FaceIrisObservation(
                        attention,
                        eyesByFace[index],
                        extractFaceSupport(landmarks),
                        FaceShapeDescriptor.extract(
                            landmarks.map { FaceLandmarkPoint(it.x(), it.y(), it.z()) },
                            imageHeightToWidthRatio = bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)
                        )
                    )
                }
                val attentionFaces = faceObservations.map { it.attention }
                val eyes = if (faces.size == 1) eyesByFace.single() else emptyList()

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
                            faceSupport = face?.let { extractFaceSupport(it) },
                            attentionFaces = attentionFaces,
                            faceObservations = faceObservations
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

    /**
     * Runs one gallery bitmap through an IMAGE-mode FaceLandmarker instance.
     * The caller owns the bitmap and must recycle it after this call. Only
     * numeric eye descriptors are returned; the source image is never stored.
     */
    @Synchronized
    fun analyzeStillImage(
        bitmap: Bitmap,
        includeEyeAuxiliaryFeatures: Boolean = true
    ): IrisFrameResult? {
        if (runningMode != RunningMode.IMAGE || closed ||
            bitmap.width < 64 || bitmap.height < 64
        ) return null

        // A full 12 MP JPEG is unnecessarily expensive for landmark inference.
        // Run MediaPipe on a bounded analysis copy, but keep all measurements and
        // iris texture extraction anchored to the original full-resolution bitmap.
        val scale = minOf(1f, MAX_STILL_ANALYSIS_DIMENSION.toFloat() /
            maxOf(bitmap.width, bitmap.height).toFloat())
        val analysisBitmap = if (scale < 1f) {
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }

        val mpImage = BitmapImageBuilder(analysisBitmap).build()
        try {
            val result = landmarker.detect(mpImage)
            val faces = result.faceLandmarks()
            // Normalized landmark coordinates are resolution-independent. Passing
            // the original bitmap restores true full-resolution iris diameters.
            val eyesByFace = faces.map { landmarks ->
                extractIrisEyePoints(landmarks, bitmap, includeEyeAuxiliaryFeatures)
            }
            val faceObservations = faces.mapIndexedNotNull { index, landmarks ->
                val attention = extractAttentionObservation(
                    landmarks, bitmap, includeChromaticFeatures = includeEyeAuxiliaryFeatures
                ) ?: return@mapIndexedNotNull null
                FaceIrisObservation(
                    attention,
                    eyesByFace[index],
                    extractFaceSupport(landmarks),
                    FaceShapeDescriptor.extract(
                        landmarks.map { FaceLandmarkPoint(it.x(), it.y(), it.z()) },
                        imageHeightToWidthRatio = bitmap.height.toFloat() / bitmap.width.coerceAtLeast(1)
                    )
                )
            }
            val face = faces.singleOrNull()
            val eyes = if (faces.size == 1) eyesByFace.single() else emptyList()
            val luma = measureLuma(bitmap)
            val quality = if (eyes.isEmpty()) 0f else eyes.map { it.qualityScore }.average().toFloat()
            return IrisFrameResult(
                eyes = eyes,
                faceCount = faces.size,
                frameWidth = bitmap.width,
                frameHeight = bitmap.height,
                averageLuma = luma.mean,
                lumaQualityScore = quality,
                singleEyeMode = eyes.size == 1,
                lumaStdDev = luma.standardDeviation,
                faceSupport = face?.let { extractFaceSupport(it) },
                attentionFaces = faceObservations.map { it.attention },
                faceObservations = faceObservations
            )
        } finally {
            mpImage.close()
            if (analysisBitmap !== bitmap && !analysisBitmap.isRecycled) {
                analysisBitmap.recycle()
            }
        }
    }

    /**
     * Extracts face/head and eye-direction cues for every detected face.
     * These are camera-relative proxies, not screen-gaze decisions. Calibration
     * and temporal tracking are applied by ScreenAttentionEngine.
     */
    private fun extractAttentionObservation(
        landmarks: List<NormalizedLandmark>,
        bitmap: Bitmap,
        includeChromaticFeatures: Boolean = true
    ): FaceAttentionObservation? {
        if (landmarks.size < 468) return null
        fun point(index: Int): Pair<Float, Float>? {
            val item = landmarks.getOrNull(index) ?: return null
            val x = item.x()
            val y = item.y()
            return if (x.isFinite() && y.isFinite()) x to y else null
        }
        val points = landmarks.mapNotNull { item ->
            val x = item.x()
            val y = item.y()
            if (x.isFinite() && y.isFinite()) x to y else null
        }
        if (points.size < 20) return null
        val minX = points.minOf { it.first }
        val maxX = points.maxOf { it.first }
        val minY = points.minOf { it.second }
        val maxY = points.maxOf { it.second }
        val faceWidth = maxX - minX
        val faceHeight = maxY - minY
        if (faceWidth < 0.025f || faceHeight < 0.025f) return null

        val nose = point(1) ?: return null
        val eyeOuterA = point(33) ?: return null
        val eyeOuterB = point(263) ?: return null
        val eyeCenterX = (eyeOuterA.first + eyeOuterB.first) * 0.5f
        val eyeCenterY = (eyeOuterA.second + eyeOuterB.second) * 0.5f

        fun horizontalOffset(irisIndex: Int, cornerA: Int, cornerB: Int): Float? {
            val iris = point(irisIndex) ?: return null
            val a = point(cornerA) ?: return null
            val b = point(cornerB) ?: return null
            val width = kotlin.math.abs(b.first - a.first)
            if (width < 0.008f) return null
            return ((iris.first - (a.first + b.first) * 0.5f) / width)
                .coerceIn(-0.75f, 0.75f)
        }
        fun verticalOffset(irisIndex: Int, upperIndex: Int, lowerIndex: Int): Float? {
            val iris = point(irisIndex) ?: return null
            val upper = point(upperIndex) ?: return null
            val lower = point(lowerIndex) ?: return null
            val height = kotlin.math.abs(lower.second - upper.second)
            if (height < 0.004f) return null
            return ((iris.second - minOf(upper.second, lower.second)) / height)
                .coerceIn(-0.5f, 1.5f)
        }

        fun eyeVisibility(upper: Int, lower: Int, cornerA: Int, cornerB: Int): Float? {
            val u = point(upper) ?: return null
            val l = point(lower) ?: return null
            val a = point(cornerA) ?: return null
            val b = point(cornerB) ?: return null
            val eyeWidth = hypot(b.first - a.first, b.second - a.second)
            if (eyeWidth < 0.006f) return null
            val aperture = hypot(l.first - u.first, l.second - u.second) / eyeWidth
            // Visibility proxy only. It is not a blink or gaze classifier.
            return ((aperture - 0.025f) / 0.22f).coerceIn(0f, 1f)
        }
        fun chromaticFeatures(centerIndex: Int, contour: IntArray): EyeChromaticFeatures? {
            if (landmarks.size < 478) return null
            val a = landmarks.getOrNull(if (centerIndex == 468) 469 else 474) ?: return null
            val b = landmarks.getOrNull(if (centerIndex == 468) 471 else 476) ?: return null
            val diameter = hypot(
                (a.x() - b.x()) * bitmap.width,
                (a.y() - b.y()) * bitmap.height
            )
            return EyeChromaticAnalyzer.analyze(
                bitmap, landmarks, contour, centerIndex, diameter
            )
        }
        val leftContour = intArrayOf(33, 160, 158, 133, 153, 144)
        val rightContour = intArrayOf(362, 387, 385, 263, 373, 380)
        val leftPupil = if (includeChromaticFeatures) chromaticFeatures(468, leftContour) else null
        val rightPupil = if (includeChromaticFeatures) chromaticFeatures(473, rightContour) else null
        val leftPupilUsable = leftPupil?.takeIf {
            it.confidence >= MIN_PUPIL_TRACKING_CONFIDENCE && it.pupilOffsetX != null
        }
        val rightPupilUsable = rightPupil?.takeIf {
            it.confidence >= MIN_PUPIL_TRACKING_CONFIDENCE && it.pupilOffsetX != null
        }

        return FaceAttentionObservation(
            centerX = (minX + maxX) * 0.5f,
            centerY = (minY + maxY) * 0.5f,
            width = faceWidth,
            height = faceHeight,
            headYawProxy = ((nose.first - eyeCenterX) / faceWidth).coerceIn(-0.5f, 0.5f),
            headPitchProxy = ((nose.second - eyeCenterY) / faceHeight).coerceIn(-0.2f, 0.8f),
            // Prefer a measured dark-pupil centroid; fall back to iris landmarks
            // when reflections, low light or blur make pupil pixels unreliable.
            leftEyeHorizontalOffset = leftPupilUsable?.pupilOffsetX ?: horizontalOffset(468, 33, 133),
            rightEyeHorizontalOffset = rightPupilUsable?.pupilOffsetX ?: horizontalOffset(473, 362, 263),
            leftEyeVerticalOffset = leftPupilUsable?.pupilOffsetY?.plus(0.5f)
                ?: verticalOffset(468, 159, 145),
            rightEyeVerticalOffset = rightPupilUsable?.pupilOffsetY?.plus(0.5f)
                ?: verticalOffset(473, 386, 374),
            leftEyeVisibility = eyeVisibility(159, 145, 33, 133),
            rightEyeVisibility = eyeVisibility(386, 374, 362, 263),
            leftEyeChromaticConfidence = leftPupil?.confidence,
            rightEyeChromaticConfidence = rightPupil?.confidence
        )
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

    private fun extractIrisEyePoints(
        landmarks: List<NormalizedLandmark>,
        bitmap: Bitmap,
        includeAuxiliaryFeatures: Boolean = true
    ): List<IrisEyePoint> {
        if (landmarks.size < 478) return emptyList()
        return listOfNotNull(
            irisPoint(
                landmarks, 468, 469, 471, bitmap,
                intArrayOf(33, 160, 158, 133, 153, 144), eyeSide = 0,
                includeAuxiliaryFeatures = includeAuxiliaryFeatures
            ),
            irisPoint(
                landmarks, 473, 474, 476, bitmap,
                intArrayOf(362, 387, 385, 263, 373, 380), eyeSide = 1,
                includeAuxiliaryFeatures = includeAuxiliaryFeatures
            )
        ).sortedBy { it.x }
    }

    private fun irisPoint(
        landmarks: List<NormalizedLandmark>,
        centerIndex: Int,
        edgeAIndex: Int,
        edgeBIndex: Int,
        bitmap: Bitmap,
        eyeContourIndices: IntArray,
        eyeSide: Int,
        includeAuxiliaryFeatures: Boolean = true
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
        val feature = if (includeAuxiliaryFeatures) {
            NativeBridge.extractRgbIrisFeatureFromBitmap(
                bitmap, center.x(), center.y(), diameter
            )
        } else null
        val chromatic = if (includeAuxiliaryFeatures) {
            EyeChromaticAnalyzer.analyze(
                bitmap, landmarks, eyeContourIndices, centerIndex, diameter
            )
        } else null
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
            chromaticFeatures = chromatic,
            // Landmark-group slot is face-relative; absolute frame X breaks
            // pairing whenever a detected person is away from screen center.
            side = eyeSide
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

    private fun measureLuma(bitmap: Bitmap): LumaStats {
        val stepY = maxOf(1, bitmap.height / 32)
        val stepX = maxOf(1, bitmap.width / 32)
        var sum = 0.0
        var sumSquares = 0.0
        var count = 0
        for (y in 0 until bitmap.height step stepY) {
            for (x in 0 until bitmap.width step stepX) {
                val pixel = bitmap.getPixel(x, y)
                val value = (
                    0.299 * android.graphics.Color.red(pixel) +
                    0.587 * android.graphics.Color.green(pixel) +
                    0.114 * android.graphics.Color.blue(pixel)
                )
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
        private const val MAX_STILL_ANALYSIS_DIMENSION = 1600
        private const val MAX_DETECTED_FACES = 5
        private const val MIN_PUPIL_TRACKING_CONFIDENCE = 0.24f
    }
}
