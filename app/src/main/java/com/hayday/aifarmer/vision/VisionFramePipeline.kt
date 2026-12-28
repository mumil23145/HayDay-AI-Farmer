package com.hayday.aifarmer.vision

import android.graphics.Bitmap
import android.util.Log

/**
 * Observation-only bridge from captured frames to model inference and detection.
 * Raw TFLite outputs are never counted as plot detections: a model-specific,
 * validated segmentation decoder must be supplied separately.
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
        val modelStatus: String,
        val decoderAvailable: Boolean,
        val detectionError: String? = null
    ) {
        /** Distinguishes a real zero-result from a missing or failed decoder. */
        val plotDetectionStatus: String
            get() = when {
                !decoderAvailable -> "unavailable (decoder pending)"
                detectionError != null -> "unavailable (detection failed)"
                else -> detectedPlots.toString()
            }
    }

    fun process(bitmap: Bitmap): Result {
        var plots: List<DetectedPlot> = emptyList()
        var detectionError: String? = null
        if (detector != null) {
            try {
                plots = detector.detect(bitmap)
            } catch (error: Exception) {
                detectionError = error.message ?: error.javaClass.simpleName
                Log.w(TAG, "Plot detection failed", error)
            }
        }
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

        val status = when {
            configurationError != null -> configurationError
            runtime != null && !inferenceExecuted -> "raw inference failed"
            runtime != null && detector == null -> "raw inference OK; segmentation decoder pending"
            runtime != null -> "raw inference OK; detector supplied"
            detector != null -> "detector supplied; TFLite runtime unavailable"
            else -> "model not installed"
        }

        return Result(
            width = bitmap.width,
            height = bitmap.height,
            detectedPlots = plots.size,
            modelAvailable = runtime != null || detector != null,
            inferenceExecuted = inferenceExecuted,
            outputTensorCount = outputCount,
            inferenceError = errorMessage,
            modelStatus = status,
            decoderAvailable = detector != null,
            detectionError = detectionError
        )
    }

    private companion object {
        const val TAG = "VisionFramePipeline"
    }
}
