package com.hayday.aifarmer.vision

enum class PlotState {
    EMPTY_PLOT,
    GROWING_WHEAT,
    RIPE_WHEAT,
    NON_PLOT,
    UNKNOWN
}

data class DetectedPlot(
    val polygon: List<Pair<Float, Float>>,
    val state: PlotState,
    val confidence: Float
)
