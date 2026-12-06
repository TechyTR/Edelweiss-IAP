package com.nevruz.edelweiss.iap.features.alerts

import com.nevruz.edelweiss.iap.features.detection.DetectionSnapshot
import com.nevruz.edelweiss.iap.features.detection.DetectionStatus
import com.nevruz.edelweiss.iap.features.recognition.IdentityResult
import com.nevruz.edelweiss.iap.features.recognition.IdentityState

object AlertPolicy {

    fun evaluate(
        detection: DetectionSnapshot,
        identity: IdentityResult?
    ): AlertType {

        if (detection.status == DetectionStatus.MULTIPLE_FACES) {
            return AlertType.MULTIPLE_FACES
        }

        if (detection.status != DetectionStatus.SINGLE_FACE) {
            return AlertType.NONE
        }

        return when (identity?.state) {
            IdentityState.USER -> AlertType.NONE
            IdentityState.STRANGER -> AlertType.STRANGER_DETECTED
            IdentityState.UNKNOWN -> AlertType.UNKNOWN_PERSON
            null -> AlertType.NONE
        }
    }
}
