package com.nevruz.edelweiss.iap.core.vision

import com.nevruz.edelweiss.iap.core.sensor.SensorFusionSnapshot
import org.junit.Assert.*
import org.junit.Test

class ScreenAttentionEngineTest {
    @Test fun strangerLabelRequiresTwoConsecutiveFramesPerTrack() {
        val tracker = FaceIdentityDecisionStabilizer()
        val stranger = NativeIdentityEngine.DECISION_STRANGER
        assertEquals(NativeIdentityEngine.DECISION_UNKNOWN, tracker.update(11L, stranger, 100L))
        assertEquals(NativeIdentityEngine.DECISION_STRANGER, tracker.update(11L, stranger, 300L))
    }

    @Test fun strangerEvidenceNeverTransfersBetweenFaceTracks() {
        val tracker = FaceIdentityDecisionStabilizer()
        val stranger = NativeIdentityEngine.DECISION_STRANGER
        tracker.update(11L, stranger, 100L)
        tracker.update(11L, stranger, 250L)
        assertEquals(NativeIdentityEngine.DECISION_UNKNOWN, tracker.update(22L, stranger, 300L))
        assertEquals(NativeIdentityEngine.DECISION_STRANGER, tracker.update(11L, stranger, 400L))
    }

    @Test fun uncertainFrameResetsStrangerCandidate() {
        val tracker = FaceIdentityDecisionStabilizer()
        val stranger = NativeIdentityEngine.DECISION_STRANGER
        tracker.update(11L, stranger, 100L)
        tracker.update(11L, stranger, 250L)
        assertEquals(
            NativeIdentityEngine.DECISION_UNKNOWN,
            tracker.update(11L, NativeIdentityEngine.DECISION_UNKNOWN, 300L)
        )
        assertEquals(NativeIdentityEngine.DECISION_UNKNOWN, tracker.update(11L, stranger, 400L))
    }

    @Test fun userDecisionRequiresTwoConsecutiveFramesAndIsTrackScoped() {
        val tracker = FaceIdentityDecisionStabilizer()
        val user = NativeIdentityEngine.DECISION_USER
        assertEquals(NativeIdentityEngine.DECISION_UNKNOWN, tracker.update(11L, user, 100L))
        assertEquals(user, tracker.update(11L, user, 250L))
        assertEquals(
            NativeIdentityEngine.DECISION_UNKNOWN,
            tracker.update(22L, NativeIdentityEngine.DECISION_UNKNOWN, 250L)
        )
    }

    @Test fun unknownFramesPreserveTheConfirmedIdentityOnTheSameTrack() {
        val tracker = FaceIdentityDecisionStabilizer()
        val user = NativeIdentityEngine.DECISION_USER
        assertEquals(NativeIdentityEngine.DECISION_UNKNOWN, tracker.update(11L, user, 100L))
        assertEquals(user, tracker.update(11L, user, 200L))
        assertEquals(user, tracker.update(11L, NativeIdentityEngine.DECISION_UNKNOWN, 300L))
        assertEquals(user, tracker.update(11L, NativeIdentityEngine.DECISION_UNKNOWN, 1_000L))
    }

    @Test fun confirmedUserIsNotReplacedByOneContradictoryFrame() {
        val tracker = FaceIdentityDecisionStabilizer()
        val user = NativeIdentityEngine.DECISION_USER
        val stranger = NativeIdentityEngine.DECISION_STRANGER
        tracker.update(11L, user, 100L)
        assertEquals(user, tracker.update(11L, user, 200L))
        assertEquals(user, tracker.update(11L, stranger, 300L))
        assertEquals(stranger, tracker.update(11L, stranger, 400L))
    }

    @Test fun confirmedIdentityExpiresAfterProlongedUnknownEvidence() {
        val tracker = FaceIdentityDecisionStabilizer()
        val user = NativeIdentityEngine.DECISION_USER
        assertEquals(NativeIdentityEngine.DECISION_UNKNOWN, tracker.update(11L, user, 100L))
        assertEquals(user, tracker.update(11L, user, 200L))
        assertEquals(user, tracker.update(11L, NativeIdentityEngine.DECISION_UNKNOWN, 300L))
        assertEquals(
            NativeIdentityEngine.DECISION_UNKNOWN,
            tracker.update(11L, NativeIdentityEngine.DECISION_UNKNOWN, 1_200L)
        )
    }

    @Test fun privacyLabelsRequireGazeForNonOwnersButNeverForTheUser() {
        assertEquals(
            NativeIdentityEngine.DECISION_USER,
            ScreenPrivacyDecisionPolicy.resolve(
                NativeIdentityEngine.DECISION_USER,
                AttentionState.UNKNOWN
            )
        )
        assertEquals(
            NativeIdentityEngine.DECISION_STRANGER,
            ScreenPrivacyDecisionPolicy.resolve(
                NativeIdentityEngine.DECISION_UNKNOWN,
                AttentionState.LOOKING
            )
        )
        assertEquals(
            NativeIdentityEngine.DECISION_STRANGER,
            ScreenPrivacyDecisionPolicy.resolve(
                NativeIdentityEngine.DECISION_STRANGER,
                AttentionState.LOOKING
            )
        )
        assertEquals(
            NativeIdentityEngine.DECISION_UNKNOWN,
            ScreenPrivacyDecisionPolicy.resolve(
                NativeIdentityEngine.DECISION_STRANGER,
                AttentionState.UNKNOWN
            )
        )
    }

    private fun directFace() = FaceAttentionObservation(
        centerX = 0.5f, centerY = 0.5f, width = 0.25f, height = 0.35f,
        headYawProxy = 0f, headPitchProxy = 0.3f,
        leftEyeHorizontalOffset = 0f, rightEyeHorizontalOffset = 0f,
        leftEyeVerticalOffset = 0.5f, rightEyeVerticalOffset = 0.5f,
        leftEyeVisibility = 0.9f, rightEyeVisibility = 0.9f
    )

    @Test fun fivePeopleAreTrackedIndependentlyInOneFrame() {
        val engine = ScreenAttentionEngine()
        val faces = (0 until 5).map { index ->
            directFace().copy(
                centerX = 0.12f + index * 0.18f,
                centerY = 0.45f + (index % 2) * 0.08f
            )
        }
        val first = engine.process(faces, 100)
        assertEquals(5, first.people.size)
        assertEquals(5, first.people.map { it.trackId }.toSet().size)
        engine.process(faces, 350)
        val third = engine.process(faces, 650)
        assertEquals(5, third.people.size)
        assertEquals(first.people.map { it.trackId }.toSet(), third.people.map { it.trackId }.toSet())
        assertTrue(third.people.all { it.state == AttentionState.LOOKING })
    }

    @Test fun fivePeopleCanHaveOnlyOneVerifiedOwner() {
        val engine = ScreenAttentionEngine()
        val faces = (0 until 5).map { index ->
            directFace().copy(centerX = 0.10f + index * 0.19f)
        }
        val result = engine.process(faces, 100L, directlyVerifiedOwnerIndex = 2)
        assertEquals(1, result.people.count { it.isOwner })
        assertEquals(2, result.people.single { it.isOwner }.faceIndex)
        assertEquals(4, result.people.count { !it.isOwner })
    }

    @Test fun verifiedOwnerIsExemptWhileOtherPeopleAreStillEvaluated() {
        val engine = ScreenAttentionEngine()
        val faces = (0 until 3).map { index ->
            directFace().copy(centerX = 0.20f + index * 0.30f)
        }
        val first = engine.process(faces, 100L, directlyVerifiedOwnerIndex = 1)
        val owner = first.people.single { it.isOwner }
        assertEquals(AttentionState.EXEMPT, owner.state)
        assertEquals(0f, owner.confidence)
        assertEquals(GazeMode.UNCERTAIN, owner.gazeMode)

        engine.process(faces, 300L, directlyVerifiedOwnerIndex = 1)
        val third = engine.process(faces, 650L, directlyVerifiedOwnerIndex = 1)
        assertEquals(AttentionState.EXEMPT, third.people.single { it.isOwner }.state)
        assertTrue(third.people.filterNot { it.isOwner }.all {
            it.state == AttentionState.LOOKING
        })
    }

    @Test fun previousOwnerTrackIsReevaluatedWhenNotVerifiedInCurrentFrame() {
        val engine = ScreenAttentionEngine()
        val face = listOf(directFace())
        assertEquals(
            AttentionState.EXEMPT,
            engine.process(face, 100L, directlyVerifiedOwnerIndex = 0).people.single().state
        )
        val firstNonOwnerFrame = engine.process(face, 250L).people.single()
        assertFalse(firstNonOwnerFrame.isOwner)
        assertEquals(AttentionState.UNKNOWN, firstNonOwnerFrame.state)

        engine.process(face, 450L)
        val looking = engine.process(face, 700L).people.single()
        assertFalse(looking.isOwner)
        assertEquals(AttentionState.LOOKING, looking.state)
    }

    @Test fun directGazeRequiresSustainedEvidence() {
        val engine = ScreenAttentionEngine()
        assertEquals(AttentionState.UNKNOWN, engine.process(listOf(directFace()), 100).people.single().state)
        assertEquals(AttentionState.UNKNOWN, engine.process(listOf(directFace()), 300).people.single().state)
        assertEquals(AttentionState.LOOKING, engine.process(listOf(directFace()), 650).people.single().state)
    }

    @Test fun normalPhoneViewingWithOneVisibleEyeIsRecognized() {
        val engine = ScreenAttentionEngine()
        val phoneUser = directFace().copy(
            leftEyeHorizontalOffset = 0.20f,
            rightEyeHorizontalOffset = null,
            leftEyeVisibility = 0.90f,
            rightEyeVisibility = null
        )
        engine.process(listOf(phoneUser), 100L)
        engine.process(listOf(phoneUser), 250L)
        val confirmed = engine.process(listOf(phoneUser), 500L)
        assertEquals(GazeMode.DIRECT, confirmed.people.single().gazeMode)
        assertEquals(AttentionState.LOOKING, confirmed.people.single().state)
    }

    @Test fun shortGlanceDoesNotPromoteToLooking() {
        val engine = ScreenAttentionEngine()
        for (time in listOf(100L, 220L, 390L)) {
            assertNotEquals(AttentionState.LOOKING, engine.process(listOf(directFace()), time).people.single().state)
        }
    }

    @Test fun sustainedSideGlanceIsRecognizedSeparately() {
        val engine = ScreenAttentionEngine()
        val sideFace = directFace().copy(
            headYawProxy = 0.14f,
            leftEyeHorizontalOffset = -0.30f,
            rightEyeHorizontalOffset = -0.29f
        )
        engine.process(listOf(sideFace), 100)
        engine.process(listOf(sideFace), 350)
        val confirmed = engine.process(listOf(sideFace), 650)
        assertEquals(GazeMode.SIDE, confirmed.people.single().gazeMode)
        assertEquals(AttentionState.LOOKING, confirmed.people.single().state)
    }

    @Test fun staleGyroscopeSampleDoesNotTriggerMotionGate() {
        val stale = SensorFusionSnapshot(
            timestampNanos = 900_000_000L, rotationMatrix = null, orientationRadians = null,
            angularVelocityRadPerSec = 3f, accelerationMagnitude = 9.81f, linearAccelerationMagnitude = 0f,
            ambientLux = 100f, proximityCm = 10f, sampleAgeMs = 5,
            gyroSampleAgeMs = 800, accelerationSampleAgeMs = 5, linearAccelerationSampleAgeMs = 5,
            lightSampleAgeMs = 5, proximitySampleAgeMs = 5, rotationSampleAgeMs = 5,
            rotationTimestampNanos = 900_000_000L
        )
        assertFalse(stale.isMoving)
    }

    @Test fun deviceRotationResetsCandidateDwell() {
        val engine = ScreenAttentionEngine()
        val still = SensorFusionSnapshot(
            timestampNanos = 100_000_000L, rotationMatrix = null,
            orientationRadians = floatArrayOf(0f, 0f, 0f),
            angularVelocityRadPerSec = 0f, accelerationMagnitude = 9.81f, linearAccelerationMagnitude = 0f,
            ambientLux = 100f, proximityCm = 10f, sampleAgeMs = 5,
            gyroSampleAgeMs = 5, accelerationSampleAgeMs = 5, linearAccelerationSampleAgeMs = 5,
            lightSampleAgeMs = 5, proximitySampleAgeMs = 5,
            rotationSampleAgeMs = 5, rotationTimestampNanos = 100_000_000L
        )
        engine.process(listOf(directFace()), 100, sensorSnapshot = still)
        val turned = still.copy(
            timestampNanos = 300_000_000L,
            orientationRadians = floatArrayOf(0.12f, 0f, 0f),
            rotationTimestampNanos = 300_000_000L
        )
        val result = engine.process(listOf(directFace()), 300, sensorSnapshot = turned)
        assertEquals(AttentionState.UNKNOWN, result.people.single().state)
    }

    @Test fun phoneMotionResetsCandidateDwell() {
        val engine = ScreenAttentionEngine()
        engine.process(listOf(directFace()), 100)
        engine.process(listOf(directFace()), 350)
        val moving = SensorFusionSnapshot(
            timestampNanos = 400_000_000L, rotationMatrix = null, orientationRadians = null,
            angularVelocityRadPerSec = 2f, accelerationMagnitude = 9.81f, linearAccelerationMagnitude = 0f,
            ambientLux = 100f, proximityCm = 10f, sampleAgeMs = 5,
            gyroSampleAgeMs = 5, accelerationSampleAgeMs = 5, linearAccelerationSampleAgeMs = 5,
            lightSampleAgeMs = 5, proximitySampleAgeMs = 5, rotationSampleAgeMs = 5,
            rotationTimestampNanos = 400_000_000L
        )
        val reset = engine.process(listOf(directFace()), 400, sensorSnapshot = moving)
        assertEquals(AttentionState.UNKNOWN, reset.people.single().state)
        assertEquals(AttentionState.UNKNOWN, engine.process(listOf(directFace()), 650).people.single().state)
    }
}
