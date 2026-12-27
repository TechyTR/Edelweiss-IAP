package com.nevruz.edelweiss.iap.core.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class FaceShapeDescriptorTest {
    private fun sampleFace(): List<FaceLandmarkPoint> =
        MutableList(478) { index ->
            FaceLandmarkPoint(
                x = (index % 23) / 23f,
                y = (index / 23) / 21f,
                z = ((index % 7) - 3) / 700f
            )
        }.also { points ->
            points[33] = FaceLandmarkPoint(0.30f, 0.40f, 0.010f)
            points[263] = FaceLandmarkPoint(0.70f, 0.40f, 0.010f)
        }

    @Test
    fun descriptorIsInvariantToTranslationScaleAndInPlaneRotation() {
        val original = sampleFace()
        val angle = 0.31f
        val c = cos(angle)
        val s = sin(angle)
        val transformed = original.map { point ->
            FaceLandmarkPoint(
                x = 1.7f * (point.x * c - point.y * s) + 2.3f,
                y = 1.7f * (point.x * s + point.y * c) - 1.1f,
                z = 1.7f * point.z
            )
        }
        val first = FaceShapeDescriptor.extract(original)
        val second = FaceShapeDescriptor.extract(transformed)
        assertNotNull(first)
        assertNotNull(second)
        assertEquals(0f, FaceShapeDescriptor.distance(first!!, second!!)!!, 0.0001f)
    }

    @Test
    fun descriptorDetectsChangedLandmarkGeometry() {
        val original = sampleFace()
        val different = original.toMutableList().also {
            it[152] = it[152].copy(x = it[152].x + 0.12f)
            it[291] = it[291].copy(y = it[291].y - 0.08f)
            it[454] = it[454].copy(x = it[454].x + 0.10f)
        }
        val first = FaceShapeDescriptor.extract(original)
        val second = FaceShapeDescriptor.extract(different)
        assertNotNull(first)
        assertNotNull(second)
        val distance = FaceShapeDescriptor.distance(first!!, second!!)
        assertNotNull(distance)
        assertTrue(distance!! > 0.01f)
    }

    @Test
    fun missingRequiredLandmarksReturnsNoDescriptor() {
        assertEquals(null, FaceShapeDescriptor.extract(sampleFace().take(200)))
    }
    @Test
    fun faceOnlySimilarityCannotConfirmOwner() {
        assertEquals(
            NativeIdentityEngine.DECISION_UNKNOWN,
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

    @Test
    fun yawInducedFaceMismatchDoesNotBecomeStranger() {
        assertEquals(
            NativeIdentityEngine.DECISION_UNKNOWN,
            NativeIdentityEngine.poseAwareIdentityDecision(
                NativeIdentityEngine.DECISION_STRANGER,
                pairedEyeMatch = false,
                headYawProxy = 0.20f
            )
        )
    }

    @Test
    fun strongPairedEyeMatchCanConfirmUserDuringYaw() {
        assertEquals(
            NativeIdentityEngine.DECISION_USER,
            NativeIdentityEngine.poseAwareIdentityDecision(
                NativeIdentityEngine.DECISION_STRANGER,
                pairedEyeMatch = true,
                headYawProxy = -0.20f
            )
        )
    }

    @Test
    fun frontalFaceMismatchStillRejectsWhenEyesDoNotMatch() {
        assertEquals(
            NativeIdentityEngine.DECISION_STRANGER,
            NativeIdentityEngine.poseAwareIdentityDecision(
                NativeIdentityEngine.DECISION_STRANGER,
                pairedEyeMatch = false,
                headYawProxy = 0.03f
            )
        )
    }

    @Test
    fun invalidHeadPoseRemainsUnknown() {
        assertEquals(
            NativeIdentityEngine.DECISION_UNKNOWN,
            NativeIdentityEngine.poseAwareIdentityDecision(
                NativeIdentityEngine.DECISION_USER,
                pairedEyeMatch = true,
                headYawProxy = Float.NaN
            )
        )
    }

}
