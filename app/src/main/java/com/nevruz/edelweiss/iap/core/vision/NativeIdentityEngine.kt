package com.nevruz.edelweiss.iap.core.vision

import android.os.SystemClock

/**
 * Session-scoped owner for the native Rust identity engine.
 * The current visual descriptor is experimental and is not a validated
 * biometric iris template.
 */
class NativeIdentityEngine : AutoCloseable {
    private var handle: Long = NativeBridge.identityEngineCreate(32)
    var isEnrolled: Boolean = false
        private set

    @Synchronized
    fun enroll(featureVector: FloatArray): Boolean {
        if (handle == 0L || featureVector.isEmpty()) return false
        val accepted = NativeBridge.identityEngineEnroll(handle, featureVector)
        if (accepted) isEnrolled = true
        return accepted
    }

    @Synchronized
    fun evaluate(
        faceCount: Int,
        eyeCount: Int,
        quality: Float,
        featureVector: FloatArray?,
        environmentCode: Int = 0
    ): Int {
        if (handle == 0L) return DECISION_UNKNOWN
        return NativeBridge.identityEngineEvaluate(
            handle,
            SystemClock.elapsedRealtime(),
            faceCount,
            eyeCount,
            quality.coerceIn(0f, 1f),
            featureVector,
            environmentCode
        )
    }

    @Synchronized
    override fun close() {
        if (handle != 0L) {
            NativeBridge.identityEngineDestroy(handle)
            handle = 0L
        }
    }

    companion object {
        const val DECISION_UNKNOWN = 0
        const val DECISION_USER = 1
        const val DECISION_STRANGER = 2
    }
}
