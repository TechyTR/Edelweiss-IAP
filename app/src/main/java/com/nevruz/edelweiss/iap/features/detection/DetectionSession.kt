package com.nevruz.edelweiss.iap.features.detection

import com.nevruz.edelweiss.iap.core.vision.FaceDetectionResult
import com.nevruz.edelweiss.iap.features.alerts.AlertEventFactory
import com.nevruz.edelweiss.iap.features.alerts.AlertPolicy
import com.nevruz.edelweiss.iap.features.recognition.IdentityResult

class DetectionSession {

    fun process(
        result: FaceDetectionResult,
        identity: IdentityResult? = null
    ): DetectionSessionState {

        val snapshot = DetectionStateMapper.map(result)

        val alertType = AlertPolicy.evaluate(
            detection = snapshot,
            identity = identity
        )

        val alert = AlertEventFactory.create(
            type = alertType,
            timestampMillis = result.analyzedAtMillis
        )

        return DetectionSessionState(
            detection = snapshot,
            alert = alert
        )
    }
}
