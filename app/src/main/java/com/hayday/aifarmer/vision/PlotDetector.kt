package com.hayday.aifarmer.vision

/**
 * Contract for the future instance-segmentation inference pipeline.
 * No heuristic detector is presented as a trained AI model.
 */
interface PlotDetector {
    fun detect(frame: android.graphics.Bitmap): List<DetectedPlot>
}
