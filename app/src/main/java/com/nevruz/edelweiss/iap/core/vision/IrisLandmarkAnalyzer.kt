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
import java.nio.ByteBuffer
import kotlin.math.hypot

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
    val singleEyeMode: Boolean = false
)

class IrisLandmarkAnalyzer(
    context: Context,
    private val onResult: (IrisFrameResult) -> Unit,
    private val onError: (Exception) -> Unit
) : ImageAnalysis.Analyzer {

    private val landmarker: FaceLandmarker
    private var lastFrameAt = 0L
    @Volatile private var closed = false
    @Volatile var minPollIntervalMs: Long = 90L

    private var rgbaDirectBuffer: ByteBuffer? = null
    private var rawBitmap: Bitmap? = null

    init {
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

        try {
            val yPlane = imageProxy.planes[0]
            val step = maxOf(1, imageProxy.height / 24)
            val lumaQuality = NativeBridge.frameLumaQualityDirect(
                yBuffer = yPlane.buffer,
                width = imageProxy.width,
                height = imageProxy.height,
                rowStride = yPlane.rowStride,
                pixelStride = yPlane.pixelStride,
                step = step
            )
            val luma = averageLuma(imageProxy)
            val (bitmap, rgbaBuf) = imageProxyToBitmapAndRgba(imageProxy)
            try {
                val mpImage = BitmapImageBuilder(bitmap).build()
                try {
                    val result = landmarker.detectForVideo(mpImage, timestamp)
                    val face = result.faceLandmarks().firstOrNull()
                    val eyes = if (face != null && face.size >= 478) {
                        listOfNotNull(
                            irisPoint(face, 468, 469, 471, bitmap.width, bitmap.height, rgbaBuf),
                            irisPoint(face, 473, 474, 476, bitmap.width, bitmap.height, rgbaBuf)
                        )
                    } else {
                        emptyList()
                    }
                    val faceCount = if (face == null) 0 else 1
                    minPollIntervalMs = NativeBridge.stepAdaptivePollMs(
                        elapsedMs = timestamp,
                        faceCount = faceCount,
                        irisPoints = eyes.size,
                        qualityScore = lumaQuality
                    )
                    if (!closed) {
                        onResult(
                            IrisFrameResult(
                                eyes = eyes,
                                faceCount = faceCount,
                                frameWidth = bitmap.width,
                                frameHeight = bitmap.height,
                                averageLuma = luma,
                                lumaQualityScore = lumaQuality,
                                singleEyeMode = eyes.size == 1
                            )
                        )
                    }
                } finally {
                    mpImage.close()
                }
            } finally {
                if (bitmap !== rawBitmap) {
                    bitmap.recycle()
                }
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
        height: Int,
        rgbaBuf: ByteBuffer
    ): IrisEyePoint? {
        val center = landmarks[centerIndex]
        val edgeA = landmarks[edgeAIndex]
        val edgeB = landmarks[edgeBIndex]
        val diameter = hypot(
            (edgeA.x() - edgeB.x()) * width,
            (edgeA.y() - edgeB.y()) * height
        )
        if (!center.x().isFinite() || !center.y().isFinite() ||
            !diameter.isFinite() || diameter < 6f
        ) return null

        rgbaBuf.rewind()
        val feature = NativeBridge.extractRgbIrisFeature(
            rgbaBuf = rgbaBuf,
            width = width,
            height = height,
            normCenterX = center.x(),
            normCenterY = center.y(),
            radiusPx = diameter * 0.5f
        )
        return IrisEyePoint(center.x(), center.y(), diameter, feature)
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

    private fun imageProxyToBitmapAndRgba(proxy: ImageProxy): Pair<Bitmap, ByteBuffer> {
        val width = proxy.width
        val height = proxy.height
        val neededBytes = width * height * 4

        val rgbaBuf = rgbaDirectBuffer?.takeIf { it.capacity() >= neededBytes }
            ?: ByteBuffer.allocateDirect(neededBytes).also { rgbaDirectBuffer = it }
        rgbaBuf.rewind()

        val baseBitmap = rawBitmap?.takeIf {
            !it.isRecycled && it.width == width && it.height == height
        } ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
            rawBitmap?.recycle()
            rawBitmap = it
        }

        val planes = proxy.planes
        val ok = NativeBridge.yuv420ToRgbaDirect(
            yBuf = planes[0].buffer,
            yRowStride = planes[0].rowStride,
            yPixelStride = planes[0].pixelStride,
            uBuf = planes[1].buffer,
            uRowStride = planes[1].rowStride,
            uPixelStride = planes[1].pixelStride,
            vBuf = planes[2].buffer,
            vRowStride = planes[2].rowStride,
            vPixelStride = planes[2].pixelStride,
            outRgbaBuf = rgbaBuf,
            width = width,
            height = height
        )
        if (!ok) error("Native YUV to RGBA conversion failed")

        rgbaBuf.rewind()
        baseBitmap.copyPixelsFromBuffer(rgbaBuf)

        val rotation = proxy.imageInfo.rotationDegrees
        if (rotation == 0) return baseBitmap to rgbaBuf
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        return Bitmap.createBitmap(baseBitmap, 0, 0, width, height, matrix, true) to rgbaBuf
    }

    fun close() {
        closed = true
        landmarker.close()
        rawBitmap?.recycle()
        rawBitmap = null
        rgbaDirectBuffer = null
    }
}
