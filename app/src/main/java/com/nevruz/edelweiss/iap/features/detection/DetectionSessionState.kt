package com.nevruz.edelweiss.iap.features.detection

import com.nevruz.edelweiss.iap.features.alerts.AlertEvent

data class DetectionSessionState(
    val detection: DetectionSnapshot,
    val alert: AlertEvent?
)
