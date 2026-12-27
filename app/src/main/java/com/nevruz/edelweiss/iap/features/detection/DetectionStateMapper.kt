package com.nevruz.edelweiss.iap.features.detection

import com.nevruz.edelweiss.iap.core.vision.FaceDetectionResult

object DetectionStateMapper {

    fun map(result: FaceDetectionResult): DetectionSnapshot {
        // FaceDetectionResult carries a count and timestamp only.
        // Derive the snapshot state from the actual detector result instead of
        // reading a non-existent state property.
        val status = when {
            result.faceCount <= 0 -> DetectionStatus.NO_FACE
            result.faceCount == 1 -> DetectionStatus.SINGLE_FACE
            else -> DetectionStatus.MULTIPLE_FACES
        }

        return DetectionSnapshot(
            faceCount = result.faceCount,
            status = status,
            analyzedAtMillis = result.analyzedAtMillis
        )
    }
}
