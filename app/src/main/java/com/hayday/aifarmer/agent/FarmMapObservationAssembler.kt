package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.DetectedPlot

/**
 * Converts a tracked farm-map snapshot into the pixel-space observation expected
 * by FarmDecisionEngine. Geometry must come from a decoder for this exact frame;
 * normalized map centers are never treated as polygon or tap coordinates.
 */
class FarmMapObservationAssembler(
    private val maximumSnapshotAgeMillis: Long = 2_000L,
    private val maximumPlotAgeMillis: Long = 2_000L
) {
    init {
        require(maximumSnapshotAgeMillis >= 0L) {
            "maximumSnapshotAgeMillis must not be negative."
        }
        require(maximumPlotAgeMillis >= 0L) {
            "maximumPlotAgeMillis must not be negative."
        }
    }

    sealed class Result {
        data class Ready(val observation: FarmObservation) : Result()
        data class Rejected(val reason: String) : Result()
    }

    /**
     * [polygonsByPlotId] contains pixel-space polygons decoded from [capturedAtMillis]'s
     * frame and associated with stable map IDs by the caller. Every snapshot plot
     * must have current geometry and a sufficiently recent state observation.
     */
    fun assemble(
        snapshot: FarmMapSnapshot,
        polygonsByPlotId: Map<String, List<Pair<Float, Float>>>,
        capturedAtMillis: Long,
        frameWidth: Int,
        frameHeight: Int
    ): Result {
        if (frameWidth <= 0 || frameHeight <= 0) {
            return Result.Rejected("Frame dimensions must be positive.")
        }
        if (capturedAtMillis < 0L || capturedAtMillis < snapshot.updatedAtMillis) {
            return Result.Rejected("Capture timestamp is invalid or precedes the map snapshot.")
        }
        if (!snapshot.isStructurallyValid()) {
            return Result.Rejected("Farm map snapshot failed structural validation.")
        }
        if (!snapshot.isFresh(capturedAtMillis, maximumSnapshotAgeMillis)) {
            return Result.Rejected("Farm map snapshot is stale; refresh the scene map.")
        }
        if (snapshot.plots.isEmpty()) {
            return Result.Rejected("Farm map contains no tracked plots.")
        }

        val stalePlot = snapshot.plots.firstOrNull {
            capturedAtMillis - it.lastSeenMillis > maximumPlotAgeMillis
        }
        if (stalePlot != null) {
            return Result.Rejected("Plot ${stalePlot.id} has stale state; observe it again before planning.")
        }

        val mapIds = snapshot.plots.map { it.id }.toSet()
        if (polygonsByPlotId.keys != mapIds) {
            return Result.Rejected("Current-frame geometry must match every tracked plot ID exactly.")
        }

        val detections = mutableListOf<DetectedPlot>()
        for (plot in snapshot.plots) {
            val polygon = polygonsByPlotId[plot.id]
                ?: return Result.Rejected("Missing current-frame geometry for ${plot.id}.")
            if (polygon.size < 3 || polygon.any { (x, y) ->
                    !x.isFinite() || !y.isFinite() ||
                        x !in 0f..frameWidth.toFloat() || y !in 0f..frameHeight.toFloat()
                }
            ) {
                return Result.Rejected("Invalid pixel-space polygon for ${plot.id}.")
            }
            detections += DetectedPlot(
                polygon = polygon,
                state = plot.state,
                confidence = plot.confidence
            )
        }

        return Result.Ready(
            FarmObservation(
                plots = detections,
                capturedAtMillis = capturedAtMillis,
                frameWidth = frameWidth,
                frameHeight = frameHeight
            )
        )
    }
}
