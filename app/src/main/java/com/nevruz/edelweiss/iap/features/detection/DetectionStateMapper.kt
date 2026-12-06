package com.nevruz.edelweiss.iap.features.detection

import com.nevruz.edelweiss.iap.core.vision.FaceDetectionResult

object DetectionStateMapper {

    fun map(result: FaceDetectionResult): DetectionSnapshot {
        val safeFaceCount = result.faceCount.coerceAtLeast(0)

        val status = when {
            safeFaceCount == 0 -> DetectionStatus.NO_FACE
            safeFaceCount == 1 -> DetectionStatus.SINGLE_FACE
            else -> DetectionStatus.MULTIPLE_FACES
        }

        return DetectionSnapshot(
            faceCount = safeFaceCount,
            status = status,
            analyzedAtMillis = result.analyzedAtMillis
        )
    }
}
