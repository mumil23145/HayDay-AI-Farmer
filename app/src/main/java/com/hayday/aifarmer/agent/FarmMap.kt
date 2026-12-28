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

    /**
     * Returns all structural problems before this snapshot is used for planning.
     * Plot centers must be normalized scene coordinates in the inclusive 0..1 range.
     */
    fun validationErrors(): List<String> {
        val errors = mutableListOf<String>()
        if (updatedAtMillis < 0L) errors += "Snapshot timestamp must not be negative."

        val ids = plots.map { it.id }
        if (ids.any { it.isBlank() }) errors += "Every plot must have a non-blank id."
        if (ids.distinct().size != ids.size) errors += "Plot ids must be unique."

        plots.forEachIndexed { index, plot ->
            if (!plot.centerX.isFinite() || plot.centerX !in 0f..1f) {
                errors += "Plot[$index] centerX must be normalized to 0..1."
            }
            if (!plot.centerY.isFinite() || plot.centerY !in 0f..1f) {
                errors += "Plot[$index] centerY must be normalized to 0..1."
            }
            if (!plot.confidence.isFinite() || plot.confidence !in 0f..1f) {
                errors += "Plot[$index] confidence must be between 0 and 1."
            }
            if (plot.lastSeenMillis < 0L || plot.lastSeenMillis > updatedAtMillis) {
                errors += "Plot[$index] lastSeenMillis must be between zero and the snapshot timestamp."
            }
        }
        return errors
    }

    fun isStructurallyValid(): Boolean = validationErrors().isEmpty()
}
