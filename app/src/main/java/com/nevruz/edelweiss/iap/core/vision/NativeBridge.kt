package com.nevruz.edelweiss.iap.core.vision

import java.nio.ByteBuffer

object NativeBridge {
    init {
        System.loadLibrary("iap_vision")
    }

    external fun engineVersion(): String

    external fun frameLumaQualityDirect(
        yBuffer: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        step: Int
    ): Float

    external fun yuv420ToRgbaDirect(
        yBuf: ByteBuffer,
        yRowStride: Int,
        yPixelStride: Int,
        uBuf: ByteBuffer,
        uRowStride: Int,
        uPixelStride: Int,
        vBuf: ByteBuffer,
        vRowStride: Int,
        vPixelStride: Int,
        outRgbaBuf: ByteBuffer,
        width: Int,
        height: Int
    ): Boolean

    external fun extractRgbIrisFeature(
        rgbaBuf: ByteBuffer,
        width: Int,
        height: Int,
        normCenterX: Float,
        normCenterY: Float,
        radiusPx: Float
    ): FloatArray?

    external fun stepAdaptivePollMs(
        elapsedMs: Long,
        faceCount: Int,
        irisPoints: Int,
        qualityScore: Float
    ): Long
}
