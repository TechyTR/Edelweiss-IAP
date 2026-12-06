package com.nevruz.edelweiss.iap.features.detection

import com.nevruz.edelweiss.iap.core.vision.FaceAnalysisState
import com.nevruz.edelweiss.iap.core.vision.FaceDetectionResult

object DetectionStateMapper {

    fun map(result: FaceDetectionResult): DetectionSnapshot {
        val status = when (result.state) {
            FaceAnalysisState.NO_FACE ->
                DetectionStatus.NO_FACE

            FaceAnalysisState.FACE_DETECTED ->
                if (result.faceCount > 1) {
                    DetectionStatus.MULTIPLE_FACES
                } else {
                    DetectionStatus.SINGLE_FACE
                }

            FaceAnalysisState.MULTIPLE_FACES ->
                DetectionStatus.MULTIPLE_FACES

            FaceAnalysisState.ANALYZING ->
                DetectionStatus.ANALYZING

            FaceAnalysisState.ERROR ->
                DetectionStatus.ERROR
        }

        return DetectionSnapshot(
            faceCount = result.faceCount,
            status = status,
            analyzedAtMillis = result.analyzedAtMillis
        )
    }
}
