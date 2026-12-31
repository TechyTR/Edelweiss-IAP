package com.nevruz.edelweiss.iap.core.vision

import android.graphics.Bitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.roundToInt

/**
 * Experimental landmark-anchored iris texture descriptor.
 *
 * MediaPipe supplies the iris center and approximate iris diameter. This tool
 * samples a masked annular region and encodes radial intensity gradients. It is
 * a research descriptor, not a standards-compliant or validated iris biometric.
 */
data class IrisTextureDescriptor(
    val eyeSide: Int,
    val vector: FloatArray,
    val irisDiameterPx: Float,
    val textureQuality: Float
)

object IrisTextureEngine {
    private const val RADIAL_BINS = 8
    private const val ANGULAR_BINS = 64
    private const val INNER_RADIUS_RATIO = 0.34f
    private const val OUTER_RADIUS_RATIO = 0.88f

    const val FEATURE_SIZE = RADIAL_BINS * ANGULAR_BINS
    const val MIN_IRIS_DIAMETER_PX = 36f

    fun extract(bitmap: Bitmap, frame: IrisFrameResult): List<IrisTextureDescriptor> {
        if (bitmap.isRecycled || frame.faceCount != 1) return emptyList()
        val eyes = frame.faceObservations.singleOrNull()?.eyes ?: return emptyList()
        return eyes.mapNotNull { eye -> extractEye(bitmap, eye) }
    }

    private fun extractEye(bitmap: Bitmap, eye: IrisEyePoint): IrisTextureDescriptor? {
        val diameter = eye.diameterPx
        if (!diameter.isFinite() || diameter < MIN_IRIS_DIAMETER_PX) return null

        val native = runCatching {
            NativeBridge.extractIrisTextureFromBitmap(
                bitmap, eye.x, eye.y, diameter, eye.qualityScore
            )
        }.getOrNull()

        if (native != null && native.size == FEATURE_SIZE + 1) {
            val quality = native[FEATURE_SIZE]
            if (quality >= 0.20f && quality.isFinite()) {
                return IrisTextureDescriptor(
                    eyeSide = eye.side,
                    vector = native.copyOfRange(0, FEATURE_SIZE),
                    irisDiameterPx = diameter,
                    textureQuality = quality
                )
            }
            return null
        }

        // Safe fallback for devices where native bitmap access is unavailable.
        return extractEyeKotlin(bitmap, eye)
    }

    private fun extractEyeKotlin(bitmap: Bitmap, eye: IrisEyePoint): IrisTextureDescriptor? {
        val diameter = eye.diameterPx
        val centerX = eye.x * bitmap.width
        val centerY = eye.y * bitmap.height
        val radius = diameter * 0.5f
        if (centerX - radius < 1f || centerY - radius < 1f ||
            centerX + radius >= bitmap.width - 1f ||
            centerY + radius >= bitmap.height - 1f
        ) return null

        val values = FloatArray(FEATURE_SIZE)
        var sum = 0.0
        var sumSquares = 0.0
        val radialStep = (OUTER_RADIUS_RATIO - INNER_RADIUS_RATIO) /
            (RADIAL_BINS + 1).toFloat()

        for (ring in 0 until RADIAL_BINS) {
            val radiusRatio = INNER_RADIUS_RATIO + radialStep * (ring + 1)
            val r = radius * radiusRatio
            val delta = maxOf(1.2f, radius * 0.035f)
            for (angleIndex in 0 until ANGULAR_BINS) {
                val angle = 2.0 * PI * angleIndex / ANGULAR_BINS
                val dx = cos(angle).toFloat()
                val dy = sin(angle).toFloat()
                val inner = sampleLuma(bitmap, centerX + dx * (r - delta), centerY + dy * (r - delta))
                val outer = sampleLuma(bitmap, centerX + dx * (r + delta), centerY + dy * (r + delta))
                val gradient = (outer - inner) / 255f
                val index = ring * ANGULAR_BINS + angleIndex
                values[index] = gradient
                sum += gradient
                sumSquares += gradient.toDouble() * gradient
            }
        }

        val mean = (sum / FEATURE_SIZE).toFloat()
        val variance = (sumSquares / FEATURE_SIZE - mean.toDouble() * mean).coerceAtLeast(0.0)
        val deviation = sqrt(variance).toFloat()
        if (!deviation.isFinite() || deviation < 0.012f) return null

        var normalizedEnergy = 0.0
        for (index in values.indices) {
            values[index] = ((values[index] - mean) / deviation).coerceIn(-3f, 3f)
            normalizedEnergy += values[index] * values[index]
        }
        val quality = (deviation / 0.12f).coerceIn(0f, 1f) *
            eye.qualityScore.coerceIn(0f, 1f)
        if (quality < 0.20f || !normalizedEnergy.isFinite()) return null

        return IrisTextureDescriptor(
            eyeSide = eye.side,
            vector = values,
            irisDiameterPx = diameter,
            textureQuality = quality
        )
    }

    private fun sampleLuma(bitmap: Bitmap, x: Float, y: Float): Float {
        val px = x.roundToInt().coerceIn(0, bitmap.width - 1)
        val py = y.roundToInt().coerceIn(0, bitmap.height - 1)
        val color = bitmap.getPixel(px, py)
        return (
            0.299f * android.graphics.Color.red(color) +
                0.587f * android.graphics.Color.green(color) +
                0.114f * android.graphics.Color.blue(color)
            )
    }
}
