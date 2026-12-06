package com.nevruz.edelweiss.iap.features.detection

import com.nevruz.edelweiss.iap.core.vision.FaceDetectionResult

data class DetectionEvent(
    val result: FaceDetectionResult,
    val timestampMillis: Long
)
