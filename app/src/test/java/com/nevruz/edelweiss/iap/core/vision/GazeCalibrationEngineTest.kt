package com.nevruz.edelweiss.iap.core.vision

import org.junit.Assert.*
import org.junit.Test

class GazeCalibrationEngineTest {
    @Test fun fitRejectsTooFewSamples() {
        val samples = listOf(
            GazeCalibrationSample(0.0, 0.0, 0.0, 0.0, 0.5, 0.5)
        )
        assertNull(GazeCalibrationEngine().fit(samples))
    }

    @Test fun fitRejectsDegenerateSamples() {
        val samples = (0..9).map {
            GazeCalibrationSample(0.1, 0.1, 0.2, 0.2, 0.5, 0.5)
        }
        assertNull(GazeCalibrationEngine().fit(samples))
    }

    @Test fun affineCalibrationFitsConsistentSamples() {
        val samples = (0 until 12).map { index ->
            val eyeX = ((index % 4) - 1.5) / 3.0
            val eyeY = ((index / 4) - 1.0) / 2.0
            val yaw = ((index * 7 % 9) - 4) / 20.0
            val pitch = ((index * 5 % 7) - 3) / 20.0
            GazeCalibrationSample(
                headYawProxy = yaw,
                headPitchProxy = pitch,
                eyeHorizontalOffset = eyeX,
                eyeVerticalOffset = eyeY,
                targetX = (0.5 + 0.22 * eyeX + 0.12 * yaw).coerceIn(0.0, 1.0),
                targetY = (0.5 + 0.22 * eyeY - 0.10 * pitch).coerceIn(0.0, 1.0)
            )
        }
        val profile = GazeCalibrationEngine().fit(samples)
        assertNotNull(profile)
        assertTrue(profile!!.residualRms < 0.001f)
        val point = profile.project(samples[4])
        assertEquals(samples[4].targetX.toFloat(), point.x, 0.01f)
        assertEquals(samples[4].targetY.toFloat(), point.y, 0.01f)
    }
}
