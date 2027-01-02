package com.nevruz.edelweiss.iap.core.vision

import org.junit.Assert.*
import org.junit.Test

class HeadGazeFusionEngineTest {
    private fun face(
        yaw: Float = 0f,
        pitch: Float = 0.3f,
        left: Float? = 0f,
        right: Float? = 0f,
        leftVisibility: Float? = 0.9f,
        rightVisibility: Float? = 0.9f
    ) = FaceAttentionObservation(
        centerX = 0.5f, centerY = 0.5f, width = 0.3f, height = 0.4f,
        headYawProxy = yaw, headPitchProxy = pitch,
        leftEyeHorizontalOffset = left, rightEyeHorizontalOffset = right,
        leftEyeVerticalOffset = 0.5f, rightEyeVerticalOffset = 0.5f,
        leftEyeVisibility = leftVisibility, rightEyeVisibility = rightVisibility
    )

    @Test fun frontalEyeAlignmentIsDirect() {
        val result = HeadGazeFusionEngine.evaluate(face())
        assertEquals(GazeMode.DIRECT, result.mode)
        assertTrue(result.screenAlignment > 0.95f)
        assertEquals(2, result.visibleEyeCount)
    }

    @Test fun opposingEyeDeviationCanCompensateForTurnedHead() {
        val result = HeadGazeFusionEngine.evaluate(face(yaw = 0.14f, left = -0.30f, right = -0.29f))
        assertEquals(GazeMode.SIDE, result.mode)
        assertTrue(result.screenAlignment > 0.56f)
    }

    @Test fun normalPhoneViewingOffsetStillCountsAsDirect() {
        val result = HeadGazeFusionEngine.evaluate(
            face(yaw = 0.02f, left = 0.20f, right = 0.19f)
        )
        assertEquals(GazeMode.DIRECT, result.mode)
        assertTrue("Natural eye offset should retain usable alignment", result.screenAlignment >= 0.56f)
    }

    @Test fun headAndEyesPointingAwayAreNotLooking() {
        val result = HeadGazeFusionEngine.evaluate(face(yaw = 0.19f, left = 0.32f, right = 0.31f))
        assertEquals(GazeMode.AWAY, result.mode)
    }

    @Test fun oneVisibleEyeRemainsUsable() {
        val result = HeadGazeFusionEngine.evaluate(face(right = null, rightVisibility = null))
        assertEquals(1, result.visibleEyeCount)
        assertTrue(result.confidence > 0.43f)
    }

    @Test fun closedOrOccludedEyesBecomeUncertain() {
        val result = HeadGazeFusionEngine.evaluate(
            face(leftVisibility = 0.04f, rightVisibility = 0.05f)
        )
        assertEquals(GazeMode.UNCERTAIN, result.mode)
        assertEquals(0, result.visibleEyeCount)
    }
}
