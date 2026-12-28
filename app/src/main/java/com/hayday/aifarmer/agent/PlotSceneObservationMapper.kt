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

            // Reject zero-length edges and self-intersections before using the
            // polygon's bounding box as semantic evidence.
            if (detection.polygon.indices.any { index ->
                    val current = detection.polygon[index]
                    val next = detection.polygon[(index + 1) % detection.polygon.size]
                    current.first == next.first && current.second == next.second
                } || hasSelfIntersection(detection.polygon)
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

    private fun hasSelfIntersection(polygon: List<Pair<Float, Float>>): Boolean {
        fun orientation(a: Pair<Float, Float>, b: Pair<Float, Float>, c: Pair<Float, Float>): Double =
            (b.first - a.first).toDouble() * (c.second - a.second).toDouble() -
                (b.second - a.second).toDouble() * (c.first - a.first).toDouble()

        fun onSegment(a: Pair<Float, Float>, b: Pair<Float, Float>, p: Pair<Float, Float>): Boolean =
            p.first.toDouble() >= minOf(a.first, b.first).toDouble() - 1e-6 &&
                p.first.toDouble() <= maxOf(a.first, b.first).toDouble() + 1e-6 &&
                p.second.toDouble() >= minOf(a.second, b.second).toDouble() - 1e-6 &&
                p.second.toDouble() <= maxOf(a.second, b.second).toDouble() + 1e-6

        fun intersects(
            a: Pair<Float, Float>, b: Pair<Float, Float>,
            c: Pair<Float, Float>, d: Pair<Float, Float>
        ): Boolean {
            val o1 = orientation(a, b, c)
            val o2 = orientation(a, b, d)
            val o3 = orientation(c, d, a)
            val o4 = orientation(c, d, b)
            if (((o1 > 1e-6 && o2 < -1e-6) || (o1 < -1e-6 && o2 > 1e-6)) &&
                ((o3 > 1e-6 && o4 < -1e-6) || (o3 < -1e-6 && o4 > 1e-6))
            ) return true
            return (kotlin.math.abs(o1) <= 1e-6 && onSegment(a, b, c)) ||
                (kotlin.math.abs(o2) <= 1e-6 && onSegment(a, b, d)) ||
                (kotlin.math.abs(o3) <= 1e-6 && onSegment(c, d, a)) ||
                (kotlin.math.abs(o4) <= 1e-6 && onSegment(c, d, b))
        }

        for (first in polygon.indices) {
            val firstNext = (first + 1) % polygon.size
            for (second in first + 1 until polygon.size) {
                val secondNext = (second + 1) % polygon.size
                if (first == second || firstNext == second || secondNext == first) continue
                if (intersects(
                        polygon[first], polygon[firstNext],
                        polygon[second], polygon[secondNext]
                    )
                ) return true
            }
        }
        return false
    }
}
