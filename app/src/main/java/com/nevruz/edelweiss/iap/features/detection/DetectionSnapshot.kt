package com.nevruz.edelweiss.iap.features.detection

data class DetectionSnapshot(
    val faceCount: Int,
    val status: DetectionStatus,
    val analyzedAtMillis: Long
) {
    init {
        require(faceCount >= 0) {
            "Face count cannot be negative."
        }
    }
}
