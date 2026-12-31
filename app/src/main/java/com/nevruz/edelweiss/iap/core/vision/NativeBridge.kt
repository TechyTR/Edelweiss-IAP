package com.nevruz.edelweiss.iap.core.vision

import android.graphics.Bitmap
import java.nio.ByteBuffer

object NativeBridge {
    init {
        System.loadLibrary("iap_vision")
    }

    external fun engineVersion(): String

    external fun frameLumaQualityDirect(
        yBuffer: ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int, step: Int
    ): Float

    external fun yuv420ToRgbaDirect(
        yBuf: ByteBuffer, yRowStride: Int, yPixelStride: Int,
        uBuf: ByteBuffer, uRowStride: Int, uPixelStride: Int,
        vBuf: ByteBuffer, vRowStride: Int, vPixelStride: Int,
        outRgbaBuf: ByteBuffer, width: Int, height: Int
    ): Boolean

    external fun extractRgbIrisFeature(
        rgbaBuf: ByteBuffer, width: Int, height: Int,
        normCenterX: Float, normCenterY: Float, radiusPx: Float
    ): FloatArray?

    external fun extractRgbIrisFeatureFromBitmap(
        bitmap: Bitmap, normCenterX: Float, normCenterY: Float, diameterPx: Float
    ): FloatArray?

    external fun extractIrisTextureFromBitmap(
        bitmap: Bitmap, normCenterX: Float, normCenterY: Float,
        diameterPx: Float, eyeQuality: Float
    ): FloatArray?

    external fun identityEngineCreate(capacity: Int = 32): Long
    external fun identityEngineDestroy(handle: Long)
    external fun identityEngineEnroll(handle: Long, featureVector: FloatArray): Boolean
    external fun identityEngineSimilarity(handle: Long, featureVector: FloatArray): Float

    // Each eye is scored against its own template/memory. Coordinates and image
    // quality are passed from the real eye ROI; no synthetic eye positions.
    external fun identityEngineEvaluate(
        handle: Long,
        elapsedMs: Long,
        faceCount: Int,
        environmentCode: Int,
        hasLeft: Boolean,
        leftX: Float, leftY: Float, leftWidth: Float, leftHeight: Float,
        leftQuality: Float, leftSimilarity: Float,
        hasRight: Boolean,
        rightX: Float, rightY: Float, rightWidth: Float, rightHeight: Float,
        rightQuality: Float, rightSimilarity: Float
    ): IntArray

    external fun identityEngineLearn(
        handle: Long, elapsedMs: Long, featureVector: FloatArray,
        quality: Float, environmentCode: Int
    ): Boolean

    external fun identityEngineRemoveLearned(handle: Long, elapsedMs: Long): Boolean

    external fun stepAdaptivePollMs(
        elapsedMs: Long, faceCount: Int, irisPoints: Int, qualityScore: Float
    ): Long
}
