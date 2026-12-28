package com.hayday.aifarmer.agent

import kotlin.math.hypot

/**
 * Merges detections expressed in the same normalized farm-map coordinate system.
 *
 * Associations are selected globally by increasing distance, so an early
 * detection cannot consume the only suitable previous identity for a later one.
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

    private data class Candidate(
        val previousIndex: Int,
        val observedIndex: Int,
        val distance: Float
    )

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

        // Build all plausible pairs, then greedily accept the globally shortest
        // non-conflicting pairs. Each old and new plot can be assigned only once.
        val candidates = previous.plots.indices.flatMap { oldIndex ->
            observed.indices.mapNotNull { newIndex ->
                val distance = distance(previous.plots[oldIndex], observed[newIndex])
                if (distance <= matchRadius) Candidate(oldIndex, newIndex, distance) else null
            }
        }.sortedWith(
            compareBy<Candidate> { it.distance }
                .thenBy { it.previousIndex }
                .thenBy { it.observedIndex }
        )

        val oldToNew = mutableMapOf<Int, Int>()
        val usedObserved = mutableSetOf<Int>()
        candidates.forEach { candidate ->
            if (candidate.previousIndex !in oldToNew &&
                candidate.observedIndex !in usedObserved
            ) {
                oldToNew[candidate.previousIndex] = candidate.observedIndex
                usedObserved += candidate.observedIndex
            }
        }

        val merged = mutableListOf<FarmMapPlot>()
        previous.plots.forEachIndexed { oldIndex, existing ->
            val newIndex = oldToNew[oldIndex]
            if (newIndex != null) {
                merged += observed[newIndex].copy(id = existing.id)
            } else if (capturedAtMillis - existing.lastSeenMillis <= retentionMillis) {
                merged += existing
            }
        }

        var nextId = nextNumericId(previous.plots)
        observed.forEachIndexed { index, detection ->
            if (index !in usedObserved) {
                var id = "plot-$nextId"
                while (merged.any { it.id == id }) {
                    nextId++
                    id = "plot-$nextId"
                }
                merged += detection.copy(id = id)
                nextId++
            }
        }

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
