package com.nevruz.edelweiss.iap.core.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class FaceShapeDescriptorTest {
    private fun sampleFace(): List<FaceLandmarkPoint> =
        MutableList(478) { index ->
            val angle = (index % FaceShapeDescriptor.LANDMARK_COUNT) * (2.0 * Math.PI / 468.0)
            FaceLandmarkPoint(
                x = 0.5f + 0.18f * cos(angle).toFloat(),
                y = 0.45f + 0.26f * sin(angle).toFloat(),
                z = 0.025f * sin(angle * 2.0).toFloat()
            )
        }.also { points ->
            points[33] = FaceLandmarkPoint(0.32f, 0.40f, 0.005f)
            points[263] = FaceLandmarkPoint(0.68f, 0.40f, 0.005f)
            points[10] = FaceLandmarkPoint(0.50f, 0.17f, -0.01f)
            points[152] = FaceLandmarkPoint(0.50f, 0.75f, 0.02f)
        }

    @Test
    fun fullFaceDescriptorContainsAll468MeshLandmarks() {
        val descriptor = FaceShapeDescriptor.extract(sampleFace())
        assertNotNull(descriptor)
        assertEquals(FaceShapeDescriptor.FEATURE_SIZE, descriptor!!.size)
    }

    @Test
    fun descriptorIsInvariantToTranslationScaleAndRigidHeadRotation() {
        val original = sampleFace()
        val yaw = 0.31f
        val roll = -0.22f
        val cy = cos(yaw)
        val sy = sin(yaw)
        val cr = cos(roll)
        val sr = sin(roll)
        val transformed = original.map { point ->
            val rotatedX = point.x * cy + point.z * sy
            val rotatedZ = -point.x * sy + point.z * cy
            FaceLandmarkPoint(
                x = 1.7f * (rotatedX * cr - point.y * sr) + 2.3f,
                y = 1.7f * (rotatedX * sr + point.y * cr) - 1.1f,
                z = 1.7f * rotatedZ + 0.4f
            )
        }
        val first = FaceShapeDescriptor.extract(original)
        val second = FaceShapeDescriptor.extract(transformed)
        assertNotNull(first)
        assertNotNull(second)
        assertEquals(0f, FaceShapeDescriptor.distance(first!!, second!!)!!, 0.001f)
    }

    @Test
    fun descriptorUsesLandmarksOutsideTheOldSparseSubset() {
        val original = sampleFace()
        val changed = original.toMutableList().also {
            it[420] = it[420].copy(x = it[420].x + 0.15f)
        }
        val first = FaceShapeDescriptor.extract(original)
        val second = FaceShapeDescriptor.extract(changed)
        assertNotNull(first)
        assertNotNull(second)
        assertTrue(FaceShapeDescriptor.distance(first!!, second!!)!! > 0.001f)
    }

    @Test
    fun missingMeshLandmarksReturnsNoDescriptor() {
        assertNull(FaceShapeDescriptor.extract(sampleFace().take(300)))
    }

    @Test
    fun oldSparseFaceProfilesAreMarkedIncompatible() {
        assertTrue(!FaceShapeDescriptor.isCompatible(FloatArray(47 * 3)))
        assertTrue(FaceShapeDescriptor.isCompatible(FloatArray(FaceShapeDescriptor.FEATURE_SIZE)))
    }

    @Test
    fun faceOnlyStrongMatchCanConfirmOwner() {
        assertEquals(
            NativeIdentityEngine.DECISION_USER,
            NativeIdentityEngine.faceOnlyDecision(NativeIdentityEngine.DECISION_USER)
        )
    }

    @Test
    fun faceOnlyClearMismatchCanRejectOwner() {
        assertEquals(
            NativeIdentityEngine.DECISION_STRANGER,
            NativeIdentityEngine.faceOnlyDecision(NativeIdentityEngine.DECISION_STRANGER)
        )
    }

    @Test
    fun faceOnlyAmbiguousEvidenceRemainsUnknown() {
        assertEquals(
            NativeIdentityEngine.DECISION_UNKNOWN,
            NativeIdentityEngine.faceOnlyDecision(NativeIdentityEngine.DECISION_UNKNOWN)
        )
    }
}
