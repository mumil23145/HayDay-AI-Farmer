package com.hayday.aifarmer.vision

import android.graphics.Bitmap
import android.util.Log

/**
 * Observation-only bridge from captured frames to model inference and detection.
 * Raw TFLite outputs are not treated as plot detections until a matching decoder exists.
 */
class VisionFramePipeline(
    private val detector: PlotDetector? = null,
    private val runtime: TfliteModelRuntime? = null,
    private val configurationError: String? = null
) {
    data class Result(
        val width: Int,
        val height: Int,
        val detectedPlots: Int,
        val modelAvailable: Boolean,
        val inferenceExecuted: Boolean,
        val outputTensorCount: Int,
        val inferenceError: String? = null,
        val modelStatus: String
    )

    fun process(bitmap: Bitmap): Result {
        val plots = detector?.detect(bitmap).orEmpty()
        var inferenceExecuted = false
        var outputCount = 0
        var errorMessage: String? = null

        if (runtime != null) {
            try {
                outputCount = runtime.run(bitmap).size
                inferenceExecuted = true
            } catch (error: Exception) {
                errorMessage = error.message ?: error.javaClass.simpleName
                Log.w(TAG, "TFLite inference failed", error)
            }
        } else if (detector == null) {
            Log.d(TAG, "Frame received; no trained model runtime or detector is installed.")
        }

        return Result(
            width = bitmap.width,
            height = bitmap.height,
            detectedPlots = plots.size,
            modelAvailable = runtime != null || detector != null,
            inferenceExecuted = inferenceExecuted,
            outputTensorCount = outputCount,
            inferenceError = errorMessage,
            modelStatus = when {
                runtime != null && inferenceExecuted -> "inference OK"
                runtime != null -> "inference failed"
                configurationError != null -> configurationError
                else -> "model not installed"
            }
        )
    }

    private companion object {
        const val TAG = "VisionFramePipeline"
    }
}
