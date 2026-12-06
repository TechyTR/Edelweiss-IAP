package com.nevruz.edelweiss.iap.features.recognition

data class IdentityResult(
    val state: IdentityState,
    val confidence: Float,
    val timestampMillis: Long
) {
    init {
        require(confidence in 0f..1f) {
            "Confidence must be between 0 and 1."
        }
    }
}
