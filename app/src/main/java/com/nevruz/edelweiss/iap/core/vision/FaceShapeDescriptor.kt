package com.nevruz.edelweiss.iap.core.vision

import kotlin.math.sqrt

data class FaceLandmarkPoint(val x: Float, val y: Float, val z: Float)

/**
 * Complete FaceLandmarker face-mesh descriptor.
 * All 468 non-iris face landmarks are expressed in a face-local 3D basis.
 * This is experimental geometry, not a certified biometric model.
 */
object FaceShapeDescriptor {
    const val LANDMARK_COUNT = 468
    const val FEATURE_SIZE = LANDMARK_COUNT * 3

    private data class Vec3(val x: Float, val y: Float, val z: Float) {
        operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
        operator fun plus(other: Vec3) = Vec3(x + other.x, y + other.y, z + other.z)
        operator fun times(scale: Float) = Vec3(x * scale, y * scale, z * scale)
        fun dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z
        fun length(): Float = sqrt(dot(this))
        fun normalized(): Vec3? {
            val magnitude = length()
            return if (magnitude.isFinite() && magnitude > 1e-5f) this * (1f / magnitude) else null
        }
    }

    private fun cross(a: Vec3, b: Vec3) = Vec3(
        a.y * b.z - a.z * b.y,
        a.z * b.x - a.x * b.z,
        a.x * b.y - a.y * b.x
    )

    fun isCompatible(vector: FloatArray?): Boolean =
        vector != null && vector.size == FEATURE_SIZE && vector.all { it.isFinite() }

    /** Converts MediaPipe's normalized Y coordinate to width-normalized units. */
    fun extract(
        points: List<FaceLandmarkPoint>,
        imageHeightToWidthRatio: Float = 1f
    ): FloatArray? {
        if (points.size < LANDMARK_COUNT ||
            !imageHeightToWidthRatio.isFinite() ||
            imageHeightToWidthRatio <= 0f
        ) return null

        val face = ArrayList<Vec3>(LANDMARK_COUNT)
        for (index in 0 until LANDMARK_COUNT) {
            val point = points[index]
            if (!point.x.isFinite() || !point.y.isFinite() || !point.z.isFinite()) return null
            face += Vec3(point.x, point.y * imageHeightToWidthRatio, point.z)
        }

        // MediaPipe indices: 33/263 outer eye corners, 10 forehead, 152 chin.
        val leftEye = face[33]
        val rightEye = face[263]
        val eyeVector = rightEye - leftEye
        val eyeSpan = eyeVector.length()
        if (!eyeSpan.isFinite() || eyeSpan < 0.015f) return null
        val axisX = eyeVector.normalized() ?: return null

        val verticalRaw = face[152] - face[10]
        val verticalOrthogonal = verticalRaw - axisX * verticalRaw.dot(axisX)
        val axisY = verticalOrthogonal.normalized() ?: return null
        val axisZ = cross(axisX, axisY).normalized() ?: return null
        val center = (leftEye + rightEye) * 0.5f

        val output = FloatArray(FEATURE_SIZE)
        for (landmarkIndex in 0 until LANDMARK_COUNT) {
            val offset = face[landmarkIndex] - center
            val base = landmarkIndex * 3
            output[base] = offset.dot(axisX) / eyeSpan
            output[base + 1] = offset.dot(axisY) / eyeSpan
            output[base + 2] = offset.dot(axisZ) / eyeSpan
        }
        return output.takeIf { isCompatible(it) }
    }

    /** RMS 3D distance per coordinate; lower means more similar geometry. */
    fun distance(first: FloatArray, second: FloatArray): Float? {
        if (!isCompatible(first) || !isCompatible(second)) return null
        var sum = 0.0
        for (index in first.indices) {
            val delta = first[index].toDouble() - second[index].toDouble()
            sum += delta * delta
        }
        return sqrt(sum / FEATURE_SIZE).toFloat().takeIf { it.isFinite() }
    }
}
