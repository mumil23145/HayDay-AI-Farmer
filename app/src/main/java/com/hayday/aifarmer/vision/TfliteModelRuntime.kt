package com.hayday.aifarmer.vision

import android.content.Context
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Loads the trained segmentation model from app/src/main/assets/models.
 *
 * This class deliberately reports tensor metadata only. YOLO segmentation
 * decoding must be implemented against the exact exported model signature
 * before detections can be trusted or used by the agent.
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

    val outputCount: Int
        get() = interpreter.outputTensorCount

    override fun close() {
        interpreter.close()
    }

    companion object {
        const val DEFAULT_MODEL_ASSET = "models/hayday-plot-seg.tflite"

        /**
         * Returns null when the model asset is not installed or cannot be opened.
         * The caller owns the returned runtime and must close it.
         */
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
                    .apply {
                        put(bytes)
                        rewind()
                    }
                val options = Interpreter.Options().setNumThreads(numThreads.coerceIn(1, 4))
                TfliteModelRuntime(Interpreter(model, options))
            } catch (_: Exception) {
                null
            }
        }
    }
}
