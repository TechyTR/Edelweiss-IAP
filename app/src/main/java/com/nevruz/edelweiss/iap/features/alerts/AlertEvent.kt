package com.nevruz.edelweiss.iap.features.alerts

data class AlertEvent(
    val type: AlertType,
    val message: String,
    val timestampMillis: Long
)
