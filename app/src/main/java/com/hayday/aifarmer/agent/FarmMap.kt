package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.PlotState

/**
 * Map records are produced by automatic vision and landmark tracking.
 * Coordinates are normalized scene/map coordinates, not screen tap positions.
 */
data class FarmMapPlot(
    val id: String,
    val centerX: Float,
    val centerY: Float,
    val state: PlotState,
    val confidence: Float,
    val lastSeenMillis: Long
)

data class FarmMapSnapshot(
    val plots: List<FarmMapPlot>,
    val shopLandmarkSeen: Boolean,
    val updatedAtMillis: Long
) {
    fun counts(): Map<PlotState, Int> =
        plots.groupingBy { it.state }.eachCount()

    fun isFresh(nowMillis: Long, maxAgeMillis: Long = 5_000L): Boolean =
        nowMillis >= updatedAtMillis && nowMillis - updatedAtMillis <= maxAgeMillis
}
