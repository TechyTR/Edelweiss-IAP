package com.nevruz.edelweiss.iap.core.vision

import kotlin.math.abs

enum class GazeMode { DIRECT, SIDE, AWAY, UNCERTAIN }

data class HeadGazeFusionResult(
    val mode: GazeMode,
    /** Normalized alignment score, not a probability or calibrated angle. */
    val screenAlignment: Float,
    val headDeviation: Float,
    val eyeDeviation: Float?,
    val confidence: Float,
    val visibleEyeCount: Int,
    val screenX: Float? = null,
    val screenY: Float? = null,
    val calibrated: Boolean = false
)

/**
 * Fuses signed head and eye offsets in the same normalized image-relative
 * coordinate convention. This is a calibrated-later geometric heuristic,
 * not a physical gaze-angle solver. Eye aperture only affects measurement
 * confidence; it is never treated as gaze direction.
 */
object HeadGazeFusionEngine {
    fun evaluate(
        face: FaceAttentionObservation,
        calibration: GazeCalibrationEngine.Profile? = null
    ): HeadGazeFusionResult {
        val head = (face.headYawProxy / HEAD_PROXY_RANGE).coerceIn(-1f, 1f)
        val rawEyes = listOfNotNull(
            face.leftEyeHorizontalOffset?.let {
                val visibility = face.leftEyeVisibility ?: 1f
                val chromatic = face.leftEyeChromaticConfidence ?: 1f
                it to (visibility * (0.65f + 0.35f * chromatic.coerceIn(0f, 1f)))
            },
            face.rightEyeHorizontalOffset?.let {
                val visibility = face.rightEyeVisibility ?: 1f
                val chromatic = face.rightEyeChromaticConfidence ?: 1f
                it to (visibility * (0.65f + 0.35f * chromatic.coerceIn(0f, 1f)))
            }
        ).filter { it.second >= MIN_EYE_VISIBILITY }

        val eye = if (rawEyes.isEmpty()) null else {
            rawEyes.map { (offset, visibility) ->
                (offset / EYE_OFFSET_RANGE).coerceIn(-1f, 1f) * visibility.coerceIn(0f, 1f)
            }.average().toFloat()
        }
        val eyeVisibility = if (rawEyes.isEmpty()) 0f else
            rawEyes.map { it.second.coerceIn(0f, 1f) }.average().toFloat()

        // A side glance is the opposing eye-in-head deviation that compensates
        // for a turned head. Coefficient remains a tunable calibration parameter.
        val combined = if (eye == null) head else head + eye * EYE_TO_HEAD_SCALE
        // Small eye/head offsets are normal when looking at a phone display,
        // especially when the front camera is above the screen. Ignore a small
        // neutral zone before scoring meaningful off-screen deviation.
        val effectiveDeviation = (abs(combined) - NATURAL_ALIGNMENT_DEADBAND)
            .coerceAtLeast(0f)
        val alignment = (1f - effectiveDeviation / MAX_COMBINED_DEVIATION).coerceIn(0f, 1f)
        val pitchPlausible = face.headPitchProxy in MIN_PITCH_PROXY..MAX_PITCH_PROXY
        val verticalPlausible = listOfNotNull(
            face.leftEyeVerticalOffset, face.rightEyeVerticalOffset
        ).any { it in 0.04f..0.96f }

        val verticalValues = listOfNotNull(
            face.leftEyeVerticalOffset, face.rightEyeVerticalOffset
        )
        val calibratedPoint = if (calibration != null && eye != null && verticalValues.isNotEmpty()) {
            calibration.project(
                GazeCalibrationSample(
                    headYawProxy = face.headYawProxy.toDouble(),
                    headPitchProxy = face.headPitchProxy.toDouble(),
                    eyeHorizontalOffset = rawEyes.map { it.first }.average(),
                    eyeVerticalOffset = verticalValues.average(),
                    targetX = 0.5,
                    targetY = 0.5
                )
            )
        } else null
        val calibratedAlignment = calibratedPoint?.let { point ->
            val outsideX = maxOf(0f, -point.x, point.x - 1f)
            val outsideY = maxOf(0f, -point.y, point.y - 1f)
            (1f - kotlin.math.sqrt(outsideX * outsideX + outsideY * outsideY) / 0.20f)
                .coerceIn(0f, 1f)
        }
        val effectiveAlignment = calibratedAlignment ?: alignment
        val mode = when {
            eye == null -> GazeMode.UNCERTAIN
            effectiveAlignment < MIN_ALIGNMENT -> GazeMode.AWAY
            abs(head) >= SIDE_HEAD_THRESHOLD && head * eye < 0f -> GazeMode.SIDE
            abs(head) < SIDE_HEAD_THRESHOLD -> GazeMode.DIRECT
            else -> GazeMode.UNCERTAIN
        }
        val baseConfidence = when (rawEyes.size) {
            2 -> 0.82f
            1 -> 0.58f
            else -> 0.22f
        }
        val aperture = listOfNotNull(face.leftEyeVisibility, face.rightEyeVisibility)
            .ifEmpty { listOf(eyeVisibility) }.average().toFloat().coerceIn(0f, 1f)
        val rawConfidence = (baseConfidence * (0.55f + eyeVisibility * 0.30f + aperture * 0.15f) *
            (if (pitchPlausible) 1f else 0.72f) *
            (if (verticalPlausible) 1f else 0.82f)).coerceIn(0f, 1f)
        val confidence = if (calibratedPoint != null) {
            minOf(rawConfidence, calibratedPoint.confidence)
        } else rawConfidence

        return HeadGazeFusionResult(
            mode = mode,
            screenAlignment = effectiveAlignment,
            headDeviation = head,
            eyeDeviation = eye,
            confidence = confidence,
            visibleEyeCount = rawEyes.size,
            screenX = calibratedPoint?.x,
            screenY = calibratedPoint?.y,
            calibrated = calibratedPoint != null
        )
    }

    private const val NATURAL_ALIGNMENT_DEADBAND = 0.08f
    private const val HEAD_PROXY_RANGE = 0.20f
    private const val EYE_OFFSET_RANGE = 0.42f
    private const val EYE_TO_HEAD_SCALE = 0.65f
    private const val MAX_COMBINED_DEVIATION = 0.72f
    private const val MIN_ALIGNMENT = 0.45f
    private const val SIDE_HEAD_THRESHOLD = 0.22f
    private const val MIN_EYE_VISIBILITY = 0.12f
    private const val MIN_PITCH_PROXY = 0.12f
    private const val MAX_PITCH_PROXY = 0.62f
}
