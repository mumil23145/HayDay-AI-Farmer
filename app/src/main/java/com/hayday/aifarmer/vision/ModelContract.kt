package com.hayday.aifarmer.vision

import android.content.Context
import org.json.JSONObject

/**
 * Explicit, versioned description of a trained model's preprocessing and output layout.
 * No defaults are guessed: an absent or mismatched contract prevents inference.
 */
data class ModelContract(
    val formatVersion: Int,
    val inputShape: List<Int>,
    val inputType: String,
    val colorOrder: String,
    val normalization: String,
    val outputTensors: List<OutputTensor>,
    val classNames: List<String>
) {
    data class OutputTensor(
        val index: Int,
        val layout: String
    )

    fun validate(runtime: TfliteModelRuntime): String? {
        if (formatVersion != CURRENT_FORMAT_VERSION) return "Unsupported contract format version"
        if (inputShape != runtime.input.shape) return "Input shape does not match model contract"
        if (inputType != runtime.input.dataType.toString()) return "Input type does not match model contract"
        if (outputTensors.isEmpty()) return "Contract has no output tensors"
        if (outputTensors.any { it.index !in runtime.outputs.indices }) return "Output tensor index is out of range"
        if (outputTensors.map { it.index }.distinct().size != outputTensors.size) return "Duplicate output tensor index"
        if (classNames != EXPECTED_CLASSES) return "Class order does not match the app's plot classes"
        if (colorOrder != "RGB") return "Current Android preprocessor requires RGB input"
        val expectedNormalization = when (runtime.input.dataType) {
            org.tensorflow.lite.DataType.FLOAT32,
            org.tensorflow.lite.DataType.INT8 -> "ZERO_TO_ONE"
            org.tensorflow.lite.DataType.UINT8 -> "ZERO_TO_255"
            else -> return "Input data type is not supported by the current preprocessor"
        }
        if (normalization != expectedNormalization) {
            return "Normalization does not match the current Android preprocessor"
        }
        if (outputTensors.any { it.layout.isBlank() || it.layout.startsWith("REPLACE") }) {
            return "Output tensor layout is not defined"
        }
        return null
    }

    companion object {
        const val CURRENT_FORMAT_VERSION = 1
        const val DEFAULT_ASSET = "models/hayday-plot-seg.json"
        val EXPECTED_CLASSES = listOf("empty_plot", "growing_wheat", "ripe_wheat")

        fun load(context: Context, assetName: String = DEFAULT_ASSET): ModelContract? {
            return try {
                val json = context.assets.open(assetName).bufferedReader().use { it.readText() }
                val root = JSONObject(json)
                val input = root.getJSONObject("input")
                val outputsJson = root.getJSONArray("outputs")
                val outputs = (0 until outputsJson.length()).map { index ->
                    val item = outputsJson.getJSONObject(index)
                    OutputTensor(item.getInt("tensor_index"), item.getString("layout"))
                }
                val shapeJson = input.getJSONArray("shape")
                val shape = (0 until shapeJson.length()).map { shapeJson.getInt(it) }
                val classesJson = root.getJSONArray("class_names")
                val classes = (0 until classesJson.length()).map { classesJson.getString(it) }
                ModelContract(
                    formatVersion = root.getInt("format_version"),
                    inputShape = shape,
                    inputType = input.getString("data_type"),
                    colorOrder = input.getString("color_order"),
                    normalization = input.getString("normalization"),
                    outputTensors = outputs,
                    classNames = classes
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}
