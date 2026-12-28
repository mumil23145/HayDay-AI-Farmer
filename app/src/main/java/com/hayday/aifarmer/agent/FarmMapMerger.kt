package com.hayday.aifarmer.agent

import kotlin.math.hypot

/**
 * Merges detections expressed in the same normalized farm-map coordinate system.
 *
 * This is a map-data association layer, not a visual tracker: camera registration
 * must already have transformed detections into stable scene coordinates.
 */
class FarmMapMerger(
    private val matchRadius: Float = 0.035f,
    private val retentionMillis: Long = 120_000L
) {
    init {
        require(matchRadius.isFinite() && matchRadius > 0f && matchRadius <= 1f) {
            "matchRadius must be finite and in (0, 1]."
        }
        require(retentionMillis >= 0L) { "retentionMillis must not be negative." }
    }

    fun merge(
        previous: FarmMapSnapshot,
        observed: List<FarmMapPlot>,
        shopLandmarkSeen: Boolean,
        capturedAtMillis: Long
    ): FarmMapSnapshot {
        require(previous.isStructurallyValid()) { "Previous farm map is invalid." }
        require(capturedAtMillis >= previous.updatedAtMillis) {
            "New observation timestamp must not precede the previous map."
        }
        require(observed.all { validObservation(it, capturedAtMillis) }) {
            "Observed plots contain invalid coordinates, confidence, or timestamps."
        }

        val unmatchedPrevious = previous.plots.toMutableList()
        val merged = mutableListOf<FarmMapPlot>()
        var nextId = nextNumericId(previous.plots)

        observed.forEach { detection ->
            val nearest = unmatchedPrevious
                .map { existing -> existing to distance(existing, detection) }
                .filter { (_, distance) -> distance <= matchRadius }
                .minByOrNull { it.second }

            if (nearest != null) {
                val existing = nearest.first
                unmatchedPrevious.remove(existing)
                merged += detection.copy(id = existing.id)
            } else {
                var id = "plot-$nextId"
                while ((merged + unmatchedPrevious).any { it.id == id }) {
                    nextId++
                    id = "plot-$nextId"
                }
                merged += detection.copy(id = id)
                nextId++
            }
        }

        unmatchedPrevious
            .filter { capturedAtMillis - it.lastSeenMillis <= retentionMillis }
            .forEach { merged += it }

        return FarmMapSnapshot(
            plots = merged,
            shopLandmarkSeen = previous.shopLandmarkSeen || shopLandmarkSeen,
            updatedAtMillis = capturedAtMillis
        )
    }

    private fun validObservation(plot: FarmMapPlot, timestamp: Long): Boolean =
        plot.centerX.isFinite() && plot.centerX in 0f..1f &&
            plot.centerY.isFinite() && plot.centerY in 0f..1f &&
            plot.confidence.isFinite() && plot.confidence in 0f..1f &&
            plot.lastSeenMillis in 0L..timestamp

    private fun distance(a: FarmMapPlot, b: FarmMapPlot): Float =
        hypot(a.centerX - b.centerX, a.centerY - b.centerY)

    private fun nextNumericId(plots: List<FarmMapPlot>): Int =
        (plots.mapNotNull { it.id.removePrefix("plot-").toIntOrNull() }.maxOrNull() ?: 0) + 1
}
