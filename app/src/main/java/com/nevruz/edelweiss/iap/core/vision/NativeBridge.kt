package com.nevruz.edelweiss.iap.core.vision

/**
 * JNI boundary for the native C++ vision helpers.
 * Native quality scoring is only a frame-quality heuristic, not identity recognition.
 */
object NativeBridge {
    init {
        System.loadLibrary("iap_vision")
    }

    external fun engineVersion(): String

    /** Returns a rough 0..1 exposure/contrast score for a Y-plane byte array. */
    external fun frameLumaQuality(luma: ByteArray): Float
}
