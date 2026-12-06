package com.nevruz.edelweiss.iap.features.alerts

object AlertEventFactory {

    fun create(
        type: AlertType,
        timestampMillis: Long
    ): AlertEvent? {

        val message = when (type) {
            AlertType.NONE -> return null

            AlertType.UNKNOWN_PERSON ->
                "Kişi doğrulanamadı."

            AlertType.STRANGER_DETECTED ->
                "Tanımlı kullanıcı dışında biri algılandı."

            AlertType.MULTIPLE_FACES ->
                "Birden fazla yüz algılandı."
        }

        return AlertEvent(
            type = type,
            message = message,
            timestampMillis = timestampMillis
        )
    }
}
