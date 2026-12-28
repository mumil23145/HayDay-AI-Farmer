package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.DetectedPlot
import com.hayday.aifarmer.vision.PlotState

/**
 * Converts already-decoded plot detections into semantic scene entities.
 *
 * This adapter does not detect plots or decode model tensors. It only accepts
 * valid, classified polygons from an upstream detector and normalizes their
 * bounding regions for temporal association.
 */
class PlotSceneObservationMapper {
    fun map(
        sceneId: String,
        timestampMillis: Long,
        frameWidth: Int,
        frameHeight: Int,
        detections: List<DetectedPlot>
    ): SceneObservation {
        require(frameWidth > 0 && frameHeight > 0) { "Frame dimensions must be positive." }
        require(sceneId.isNotBlank()) { "Scene ID must not be blank." }
        require(timestampMillis >= 0L) { "Timestamp must not be negative." }

        val entities = detections.mapIndexedNotNull { index, detection ->
            val role = when (detection.state) {
                PlotState.EMPTY_PLOT -> SemanticRole.EMPTY_PLOT
                PlotState.GROWING_WHEAT -> SemanticRole.GROWING_WHEAT
                PlotState.RIPE_WHEAT -> SemanticRole.HARVEST_READY_PLOT
                // Unknown and non-plot outputs are not semantic field evidence.
                PlotState.UNKNOWN, PlotState.NON_PLOT -> return@mapIndexedNotNull null
            }
            if (!detection.confidence.isFinite() || detection.confidence !in 0f..1f) {
                return@mapIndexedNotNull null
            }
            if (detection.polygon.size < 3 || detection.polygon.any { (x, y) ->
                    !x.isFinite() || !y.isFinite() ||
                        x !in 0f..frameWidth.toFloat() || y !in 0f..frameHeight.toFloat()
                }
            ) return@mapIndexedNotNull null

            // A non-empty bounding box is not enough: collinear or self-cancelling
            // vertices can still describe a zero-area polygon.
            val signedDoubleArea = detection.polygon.indices.sumOf { index ->
                val current = detection.polygon[index]
                val next = detection.polygon[(index + 1) % detection.polygon.size]
                current.first.toDouble() * next.second.toDouble() -
                    next.first.toDouble() * current.second.toDouble()
            }
            if (!signedDoubleArea.isFinite() || kotlin.math.abs(signedDoubleArea) <= 1e-6) {
                return@mapIndexedNotNull null
            }

            val left = detection.polygon.minOf { it.first } / frameWidth.toFloat()
            val top = detection.polygon.minOf { it.second } / frameHeight.toFloat()
            val right = detection.polygon.maxOf { it.first } / frameWidth.toFloat()
            val bottom = detection.polygon.maxOf { it.second } / frameHeight.toFloat()
            if (left >= right || top >= bottom) return@mapIndexedNotNull null

            SemanticEntity(
                id = "plot-detection-$index",
                role = role,
                observedRegion = NormalizedRegion(left, top, right, bottom),
                confidence = detection.confidence
            )
        }
        return SceneObservation(sceneId, timestampMillis, entities)
    }
}
