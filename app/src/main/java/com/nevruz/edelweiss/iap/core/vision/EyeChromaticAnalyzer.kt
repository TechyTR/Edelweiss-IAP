package com.nevruz.edelweiss.iap.core.vision

import android.graphics.Bitmap
import android.graphics.Color
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Experimental RGB eye-region analyser.
 *
 * MediaPipe supplies the eye contour and iris centre. This class measures
 * chromatic/luminance contrast inside that contour to estimate a pupil-centre
 * offset and visible sclera fraction. It is NOT iris recognition and does not
 * independently determine screen gaze.
 *
 * All results are frame-local; callers should not persist the source image.
 */
data class EyeChromaticFeatures(
    val pupilOffsetX: Float?,
    val pupilOffsetY: Float?,
    val scleraFraction: Float,
    val pupilContrast: Float,
    val lightingAdequate: Boolean,
    val confidence: Float
)

object EyeChromaticAnalyzer {
    private data class Point(val x: Float, val y: Float)
    private data class Pixel(val x: Int, val y: Int, val luma: Float, val saturation: Float)

    /**
     * @param contourIndices six MediaPipe eye-contour landmarks in perimeter order.
     * @param irisCenterIndex iris centre landmark (468 or 473).
     * @param irisDiameterPx diameter estimated from the iris ring landmarks.
     */
    fun analyze(
        bitmap: Bitmap,
        landmarks: List<NormalizedLandmark>,
        contourIndices: IntArray,
        irisCenterIndex: Int,
        irisDiameterPx: Float
    ): EyeChromaticFeatures? {
        if (contourIndices.size < 6 || irisDiameterPx < 3f) return null
        val contour = contourIndices.map { index ->
            val landmark = landmarks.getOrNull(index) ?: return null
            val x = landmark.x()
            val y = landmark.y()
            if (!x.isFinite() || !y.isFinite()) return null
            Point(x * bitmap.width, y * bitmap.height)
        }

        val minX = contour.minOf { it.x }.roundToInt().coerceIn(0, bitmap.width - 1)
        val maxX = contour.maxOf { it.x }.roundToInt().coerceIn(minX + 1, bitmap.width)
        val minY = contour.minOf { it.y }.roundToInt().coerceIn(0, bitmap.height - 1)
        val maxY = contour.maxOf { it.y }.roundToInt().coerceIn(minY + 1, bitmap.height)
        val iris = landmarks.getOrNull(irisCenterIndex) ?: return null
        val irisX = iris.x() * bitmap.width
        val irisY = iris.y() * bitmap.height
        if (!irisX.isFinite() || !irisY.isFinite()) return null

        val eyeWidth = maxX - minX
        val eyeHeight = maxY - minY
        if (eyeWidth < 8 || eyeHeight < 4) return null

        val pixels = ArrayList<Pixel>(eyeWidth * eyeHeight)
        var lumaSum = 0.0
        var lumaSq = 0.0
        for (y in minY until maxY) {
            for (x in minX until maxX) {
                if (!insidePolygon(x + 0.5f, y + 0.5f, contour)) continue
                val color = bitmap.getPixel(x, y)
                val r = Color.red(color) / 255f
                val g = Color.green(color) / 255f
                val b = Color.blue(color) / 255f
                val luma = (0.299f * r + 0.587f * g + 0.114f * b) * 255f
                val high = max(r, max(g, b))
                val low = min(r, min(g, b))
                val saturation = if (high <= 0.001f) 0f else (high - low) / high
                pixels += Pixel(x, y, luma, saturation)
                lumaSum += luma
                lumaSq += luma.toDouble() * luma
            }
        }
        if (pixels.size < 24) return null

        val mean = lumaSum / pixels.size
        val variance = (lumaSq / pixels.size - mean * mean).coerceAtLeast(0.0)
        val lumaStd = kotlin.math.sqrt(variance)
        // This is a conservative quality gate, not a universal camera-light threshold.
        val lightingAdequate = mean >= 42.0 && lumaStd >= 9.0
        val scleraFraction = pixels.count {
            it.luma >= max(78.0, mean * 0.82) && it.saturation <= 0.42f
        }.toFloat() / pixels.size

        val irisRadius = irisDiameterPx * 0.48f
        val centralRadius = irisDiameterPx * 0.34f
        val annulus = pixels.filter {
            val distance = hypot(it.x + 0.5f - irisX, it.y + 0.5f - irisY)
            distance in (centralRadius * 1.25f)..irisRadius
        }
        val central = pixels.filter {
            hypot(it.x + 0.5f - irisX, it.y + 0.5f - irisY) <= centralRadius
        }
        if (!lightingAdequate || annulus.size < 6 || central.size < 4) {
            return EyeChromaticFeatures(null, null, scleraFraction, 0f, lightingAdequate, 0f)
        }

        val annulusMedian = median(annulus.map { it.luma })
        val darkThreshold = min(92f, annulusMedian * 0.72f)
        val dark = central.filter { it.luma <= darkThreshold }
        if (dark.size < 3) {
            return EyeChromaticFeatures(null, null, scleraFraction, 0f, true, 0.1f)
        }

        val pupilX = dark.map { it.x + 0.5f }.average().toFloat()
        val pupilY = dark.map { it.y + 0.5f }.average().toFloat()
        val contrast = ((annulusMedian - dark.map { it.luma }.average()) / 100.0)
            .toFloat().coerceIn(0f, 1f)
        val offsetX = ((pupilX - (minX + maxX) * 0.5f) / eyeWidth).coerceIn(-0.75f, 0.75f)
        val offsetY = ((pupilY - (minY + maxY) * 0.5f) / eyeHeight).coerceIn(-0.75f, 0.75f)
        val sampleCoverage = (dark.size / 8f).coerceIn(0f, 1f)
        val contrastConfidence = ((annulusMedian - darkThreshold) / 70f).coerceIn(0f, 1f)
        val confidence = (contrast * 0.55f + sampleCoverage * 0.20f +
            contrastConfidence * 0.25f).coerceIn(0f, 1f)

        return EyeChromaticFeatures(
            pupilOffsetX = offsetX,
            pupilOffsetY = offsetY,
            scleraFraction = scleraFraction.coerceIn(0f, 1f),
            pupilContrast = contrast,
            lightingAdequate = true,
            confidence = confidence
        )
    }

    private fun median(values: List<Float>): Float {
        val sorted = values.sorted()
        val middle = sorted.size / 2
        return if (sorted.size % 2 == 0) {
            (sorted[middle - 1] + sorted[middle]) * 0.5f
        } else sorted[middle]
    }

    private fun insidePolygon(x: Float, y: Float, polygon: List<Point>): Boolean {
        var inside = false
        var j = polygon.lastIndex
        for (i in polygon.indices) {
            val a = polygon[i]
            val b = polygon[j]
            val crosses = (a.y > y) != (b.y > y) &&
                x < (b.x - a.x) * (y - a.y) / (b.y - a.y + 1e-6f) + a.x
            if (crosses) inside = !inside
            j = i
        }
        return inside
    }
}
