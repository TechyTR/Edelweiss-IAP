package com.nevruz.edelweiss.iap.core.vision

/**
 * JNI boundary for the native C++ vision engine.
 * Keep native processing optional until profiling shows it is needed.
 */
object NativeBridge {
    init {
        System.loadLibrary("iap_vision")
    }

    external fun engineVersion(): String
}
