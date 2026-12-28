package com.hayday.aifarmer.vision

import android.content.Context
import android.graphics.Bitmap
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Loads and invokes a TensorFlow Lite image model.
 * Raw outputs are returned; segmentation decoding remains model-signature-specific.
 */
class TfliteModelRuntime private constructor(
    private val interpreter: Interpreter
) : AutoCloseable {

    data class TensorInfo(
        val index: Int,
        val shape: List<Int>,
        val dataType: DataType
    )

    val input: TensorInfo
        get() = interpreter.getInputTensor(0).let {
            TensorInfo(0, it.shape().toList(), it.dataType())
        }

    val outputs: List<TensorInfo>
        get() = (0 until interpreter.outputTensorCount).map { index ->
            interpreter.getOutputTensor(index).let {
                TensorInfo(index, it.shape().toList(), it.dataType())
            }
        }

    /**
     * Supports fixed batch-1 NHWC RGB models with FLOAT32 or UINT8 input.
     * INT8 input uses the tensor's quantization parameters.
     */
    fun run(bitmap: Bitmap): List<ByteBuffer> {
        val tensor = interpreter.getInputTensor(0)
        val shape = tensor.shape()
        require(shape.size == 4 && shape[0] == 1 && shape[3] == 3) {
            "Only batch-1 NHWC RGB inputs are supported: ${shape.contentToString()}"
        }
        val height = shape[1]
        val width = shape[2]
        require(width > 0 && height > 0) { "Input dimensions must be positive and fixed" }

        val resized = Bitmap.createScaledBitmap(bitmap, width, height, true)
        val pixels = IntArray(width * height)
        resized.getPixels(pixels, 0, width, 0, 0, width, height)
        if (resized !== bitmap) resized.recycle()

        val inputBuffer = ByteBuffer.allocateDirect(width * height * 3 * bytesPerElement(tensor.dataType()))
            .order(ByteOrder.nativeOrder())
        val quant = tensor.quantizationParams()
        for (pixel in pixels) {
            val channels = intArrayOf((pixel shr 16) and 255, (pixel shr 8) and 255, pixel and 255)
            for (channel in channels) {
                when (tensor.dataType()) {
                    DataType.FLOAT32 -> inputBuffer.putFloat(channel / 255.0f)
                    DataType.UINT8 -> inputBuffer.put(channel.toByte())
                    DataType.INT8 -> {
                        require(quant.scale > 0f) { "INT8 input has invalid quantization scale" }
                        val value = kotlin.math.round(channel / 255.0f / quant.scale + quant.zeroPoint)
                            .toInt().coerceIn(-128, 127)
                        inputBuffer.put(value.toByte())
                    }
                    else -> error("Unsupported input type: ${tensor.dataType()}")
                }
            }
        }
        inputBuffer.rewind()

        val outputBuffers = HashMap<Int, Any>()
        for (index in 0 until interpreter.outputTensorCount) {
            val outputTensor = interpreter.getOutputTensor(index)
            val elements = outputTensor.shape().fold(1L) { total, dimension ->
                require(dimension > 0) { "Dynamic output shapes are not supported yet" }
                total * dimension
            }
            val byteCount = elements * bytesPerElement(outputTensor.dataType())
            require(byteCount in 1..Int.MAX_VALUE.toLong()) { "Invalid output tensor size" }
            outputBuffers[index] = ByteBuffer.allocateDirect(byteCount.toInt())
                .order(ByteOrder.nativeOrder())
        }

        interpreter.runForMultipleInputsOutputs(arrayOf(inputBuffer), outputBuffers)
        return outputBuffers.toSortedMap().values.map { value -> (value as ByteBuffer).apply { rewind() } }
    }

    private fun bytesPerElement(type: DataType): Int = when (type) {
        DataType.FLOAT32, DataType.INT32 -> 4
        DataType.INT16 -> 2
        DataType.UINT8, DataType.INT8, DataType.BOOL -> 1
        DataType.INT64, DataType.FLOAT64 -> 8
        else -> error("Unsupported tensor type: $type")
    }

    override fun close() {
        interpreter.close()
    }

    companion object {
        const val DEFAULT_MODEL_ASSET = "models/hayday-plot-seg.tflite"

        fun load(
            context: Context,
            assetName: String = DEFAULT_MODEL_ASSET,
            numThreads: Int = 2
        ): TfliteModelRuntime? {
            val bytes = try {
                context.assets.open(assetName).use { it.readBytes() }
            } catch (_: Exception) {
                return null
            }
            if (bytes.isEmpty()) return null

            return try {
                val model = ByteBuffer.allocateDirect(bytes.size)
                    .order(ByteOrder.nativeOrder())
                    .apply { put(bytes); rewind() }
                val options = Interpreter.Options().setNumThreads(numThreads.coerceIn(1, 4))
                TfliteModelRuntime(Interpreter(model, options))
            } catch (_: Exception) {
                null
            }
        }
    }
}
