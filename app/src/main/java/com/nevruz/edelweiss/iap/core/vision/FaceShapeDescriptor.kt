package com.nevruz.edelweiss.iap.core.vision

import kotlin.math.sqrt

data class FaceLandmarkPoint(val x: Float, val y: Float, val z: Float)

/**
 * Pose-normalized facial-landmark shape descriptor.
 * Experimental geometric fallback, not secure face recognition. Ambiguous
 * distances remain UNKNOWN. Only numeric landmarks are retained, never images.
 */
object FaceShapeDescriptor {
    private val landmarkIndices = intArrayOf(
        10, 152, 234, 454, 127, 356, 162, 389,
        132, 361, 93, 323, 58, 288, 172, 397,
        33, 133, 362, 263, 159, 145, 386, 374,
        70, 300, 105, 334, 1, 2, 4, 5,
        6, 19, 61, 291, 13, 14, 17, 50,
        280, 78, 308, 103, 332, 21, 251
    )

    /** Removes translation, scale and in-plane roll using outer eye corners. */
    fun extract(points: List<FaceLandmarkPoint>): FloatArray? {
        val maxIndex = maxOf(landmarkIndices.maxOrNull() ?: return null, 263)
        if (points.size <= maxIndex) return null
        val leftEye = points[33]
        val rightEye = points[263]
        val dx = rightEye.x - leftEye.x
        val dy = rightEye.y - leftEye.y
        val eyeSpan = sqrt(dx * dx + dy * dy)
        if (!eyeSpan.isFinite() || eyeSpan < 0.015f) return null

        val axisX = dx / eyeSpan
        val axisY = dy / eyeSpan
        val perpX = -axisY
        val perpY = axisX
        val centerX = (leftEye.x + rightEye.x) * 0.5f
        val centerY = (leftEye.y + rightEye.y) * 0.5f
        val output = FloatArray(landmarkIndices.size * 3)

        landmarkIndices.forEachIndexed { index, landmarkIndex ->
            val point = points[landmarkIndex]
            if (!point.x.isFinite() || !point.y.isFinite() || !point.z.isFinite()) return null
            val ox = point.x - centerX
            val oy = point.y - centerY
            val base = index * 3
            output[base] = (ox * axisX + oy * axisY) / eyeSpan
            output[base + 1] = (ox * perpX + oy * perpY) / eyeSpan
            output[base + 2] = point.z / eyeSpan
        }
        return output.takeIf { values -> values.all { it.isFinite() } }
    }

    /** RMS distance in eye-span-normalized landmark coordinates. */
    fun distance(first: FloatArray, second: FloatArray): Float? {
        if (first.isEmpty() || first.size != second.size) return null
        var sum = 0.0
        for (index in first.indices) {
            val a = first[index]
            val b = second[index]
            if (!a.isFinite() || !b.isFinite()) return null
            val delta = (a - b).toDouble()
            sum += delta * delta
        }
        return sqrt(sum / first.size).toFloat().takeIf { it.isFinite() }
    }
}
