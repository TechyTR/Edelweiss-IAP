package com.nevruz.edelweiss.iap.core.vision

import kotlin.math.sqrt

data class GazeCalibrationSample(
    val headYawProxy: Double,
    val headPitchProxy: Double,
    val eyeHorizontalOffset: Double,
    val eyeVerticalOffset: Double,
    val targetX: Double,
    val targetY: Double
)

data class CalibratedGazePoint(
    val x: Float,
    val y: Float,
    val residualRms: Float,
    val confidence: Float
)

/**
 * Fits an affine mapping from normalized face/eye features to screen coordinates.
 * At least eight deliberately varied, user-consented calibration samples are required.
 * The result is a per-device/per-position profile, not a universal gaze model.
 */
class GazeCalibrationEngine {
    data class Profile internal constructor(
        internal val xCoefficients: DoubleArray,
        internal val yCoefficients: DoubleArray,
        val residualRms: Float,
        val sampleCount: Int
    ) {
        fun project(sample: GazeCalibrationSample): CalibratedGazePoint {
            val features = doubleArrayOf(
                1.0, sample.eyeHorizontalOffset, sample.eyeVerticalOffset,
                sample.headYawProxy, sample.headPitchProxy
            )
            val x = xCoefficients.indices.sumOf { xCoefficients[it] * features[it] }
            val y = yCoefficients.indices.sumOf { yCoefficients[it] * features[it] }
            val confidence = (1.0 - residualRms / MAX_ACCEPTABLE_RMS).coerceIn(0.0, 1.0)
            return CalibratedGazePoint(
                x = x.toFloat().coerceIn(-0.25f, 1.25f),
                y = y.toFloat().coerceIn(-0.25f, 1.25f),
                residualRms = residualRms,
                confidence = confidence.toFloat()
            )
        }
    }

    fun fit(samples: List<GazeCalibrationSample>): Profile? {
        if (samples.size < MIN_SAMPLES || samples.any { sample ->
                listOf(
                    sample.headYawProxy, sample.headPitchProxy,
                    sample.eyeHorizontalOffset, sample.eyeVerticalOffset,
                    sample.targetX, sample.targetY
                ).any { !it.isFinite() } ||
                    sample.targetX !in 0.0..1.0 || sample.targetY !in 0.0..1.0
            }
        ) return null

        val features = samples.map(::featureVector)
        val normal = Array(FEATURE_COUNT) { DoubleArray(FEATURE_COUNT) }
        val rhsX = DoubleArray(FEATURE_COUNT)
        val rhsY = DoubleArray(FEATURE_COUNT)
        samples.indices.forEach { row ->
            for (i in 0 until FEATURE_COUNT) {
                rhsX[i] += features[row][i] * samples[row].targetX
                rhsY[i] += features[row][i] * samples[row].targetY
                for (j in 0 until FEATURE_COUNT) {
                    normal[i][j] += features[row][i] * features[row][j]
                }
            }
        }
        val x = solve(normal, rhsX) ?: return null
        val y = solve(normal, rhsY) ?: return null
        var squaredError = 0.0
        samples.forEachIndexed { index, sample ->
            val dx = dot(x, features[index]) - sample.targetX
            val dy = dot(y, features[index]) - sample.targetY
            squaredError += dx * dx + dy * dy
        }
        val rms = sqrt(squaredError / (samples.size * 2.0))
        if (!rms.isFinite() || rms > MAX_ACCEPTABLE_RMS) return null
        return Profile(x, y, rms.toFloat(), samples.size)
    }

    private fun featureVector(sample: GazeCalibrationSample) = doubleArrayOf(
        1.0,
        sample.eyeHorizontalOffset,
        sample.eyeVerticalOffset,
        sample.headYawProxy,
        sample.headPitchProxy
    )

    private fun solve(matrix: Array<DoubleArray>, vector: DoubleArray): DoubleArray? {
        val n = vector.size
        val augmented = Array(n) { row ->
            DoubleArray(n + 1).also { line ->
                for (column in 0 until n) line[column] = matrix[row][column]
                line[n] = vector[row]
            }
        }
        for (pivot in 0 until n) {
            var best = pivot
            for (row in pivot + 1 until n) {
                if (kotlin.math.abs(augmented[row][pivot]) >
                    kotlin.math.abs(augmented[best][pivot])) best = row
            }
            if (kotlin.math.abs(augmented[best][pivot]) < SINGULAR_EPSILON) return null
            val swap = augmented[pivot]
            augmented[pivot] = augmented[best]
            augmented[best] = swap
            val divisor = augmented[pivot][pivot]
            for (column in pivot..n) augmented[pivot][column] /= divisor
            for (row in 0 until n) {
                if (row == pivot) continue
                val factor = augmented[row][pivot]
                for (column in pivot..n) {
                    augmented[row][column] -= factor * augmented[pivot][column]
                }
            }
        }
        return DoubleArray(n) { augmented[it][n] }
    }

    private fun dot(a: DoubleArray, b: DoubleArray): Double =
        a.indices.sumOf { a[it] * b[it] }

    companion object {
        private const val FEATURE_COUNT = 5
        private const val MIN_SAMPLES = 8
        private const val MAX_ACCEPTABLE_RMS = 0.18
        private const val SINGULAR_EPSILON = 1e-9
    }
}
