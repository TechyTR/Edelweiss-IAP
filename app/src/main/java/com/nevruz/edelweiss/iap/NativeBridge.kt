package com.nevruz.edelweiss.iap

/**
 * JNI boundary for the native C++ vision engine.
 * Camera frames will be connected to native processing in a later prototype step.
 */
object NativeBridge {
    init {
        System.loadLibrary("iap_vision")
    }

    external fun engineVersion(): String
}
