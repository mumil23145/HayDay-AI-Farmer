package com.hayday.aifarmer.vision

import android.graphics.Bitmap
import android.util.Log

/**
 * Observation-only bridge between captured frames and the future trained detector.
 * A detector can be attached later without changing MediaProjection capture.
 */
class VisionFramePipeline(
    private val detector: PlotDetector? = null
) {
    data class Result(
        val width: Int,
        val height: Int,
        val detectedPlots: Int,
        val modelAvailable: Boolean
    )

    fun process(bitmap: Bitmap): Result {
        val plots = detector?.detect(bitmap).orEmpty()
        if (detector == null) {
            Log.d(TAG, "Frame received by vision pipeline; no trained detector is attached yet.")
        }
        return Result(
            width = bitmap.width,
            height = bitmap.height,
            detectedPlots = plots.size,
            modelAvailable = detector != null
        )
    }

    private companion object {
        const val TAG = "VisionFramePipeline"
    }
}
