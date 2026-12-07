package com.nevruz.edelweiss.iap.core.vision

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** MobileFaceNet 112x112 RGB -> 192D embedding. */
class MobileFaceNetEngine(context: Context) : AutoCloseable {
    companion object {
        private const val INPUT_SIZE = 112
        private const val EXPECTED_EMBEDDING_SIZE = 192
    }

    private val interpreter: Interpreter
    private val input = ByteBuffer.allocateDirect(
        INPUT_SIZE * INPUT_SIZE * 3 * 4
    ).order(ByteOrder.nativeOrder())
    private val output: Array<FloatArray>

    init {
        val modelBytes = context.assets.open("mobilefacenet.tflite").use { it.readBytes() }
        require(modelBytes.size > 100_000) { "MobileFaceNet model asset is missing or invalid." }
        val modelBuffer = ByteBuffer.allocateDirect(modelBytes.size).order(ByteOrder.nativeOrder())
        modelBuffer.put(modelBytes)
        modelBuffer.rewind()

        interpreter = Interpreter(modelBuffer, Interpreter.Options().apply {
            setNumThreads(2)
        })

        val inputShape = interpreter.getInputTensor(0).shape()
        require(inputShape.contentEquals(intArrayOf(1, INPUT_SIZE, INPUT_SIZE, 3))) {
            "Unsupported MobileFaceNet input shape: ${inputShape.contentToString()}"
        }
        val outputShape = interpreter.getOutputTensor(0).shape()
        require(outputShape.size == 2 && outputShape[0] == 1 &&
            outputShape[1] == EXPECTED_EMBEDDING_SIZE) {
            "Unsupported MobileFaceNet output shape: ${outputShape.contentToString()}"
        }
        output = Array(1) { FloatArray(EXPECTED_EMBEDDING_SIZE) }
    }

    @Synchronized
    fun embed(faceBitmap: Bitmap): FloatArray {
        val scaled = Bitmap.createScaledBitmap(faceBitmap, INPUT_SIZE, INPUT_SIZE, true)
        input.rewind()
        val pixel = IntArray(INPUT_SIZE * INPUT_SIZE)
        scaled.getPixels(pixel, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
        for (color in pixel) {
            input.putFloat((((color shr 16) and 0xFF) / 127.5f) - 1.0f)
            input.putFloat((((color shr 8) and 0xFF) / 127.5f) - 1.0f)
            input.putFloat(((color and 0xFF) / 127.5f) - 1.0f)
        }
        if (scaled !== faceBitmap) scaled.recycle()
        input.rewind()
        interpreter.run(input, output)

        val vector = output[0].copyOf()
        var normSquared = 0.0
        for (value in vector) {
            require(value.isFinite()) { "MobileFaceNet returned a non-finite value." }
            normSquared += value * value
        }
        val norm = sqrt(normSquared).toFloat()
        require(norm > 1e-8f) { "MobileFaceNet returned an empty embedding." }
        for (i in vector.indices) vector[i] /= norm
        return vector
    }

    /** Expand the detector rectangle slightly, then return a square crop. */
    fun cropFace(source: Bitmap, bounds: Rect): Bitmap {
        val side = (maxOf(bounds.width(), bounds.height()) * 1.25f)
            .toInt().coerceAtLeast(1)
        val cx = bounds.centerX()
        val cy = bounds.centerY()
        val left = (cx - side / 2).coerceIn(0, source.width - 1)
        val top = (cy - side / 2).coerceIn(0, source.height - 1)
        val right = (left + side).coerceAtMost(source.width)
        val bottom = (top + side).coerceAtMost(source.height)
        val width = (right - left).coerceAtLeast(1)
        val height = (bottom - top).coerceAtLeast(1)
        return Bitmap.createBitmap(source, left, top, width, height)
    }

    override fun close() {
        interpreter.close()
    }
}
