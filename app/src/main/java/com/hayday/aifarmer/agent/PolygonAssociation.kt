package com.hayday.aifarmer.agent

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A polygon observation in normalized frame coordinates. */
data class PlotPolygon(
    val id: String,
    val vertices: List<Pair<Float, Float>>
)

/**
 * Associates current-frame polygons with previous stable plot IDs after camera
 * registration. Every vertex is transformed before shape comparison.
 *
 * Similarity combines bounding-box IoU, centroid proximity, and area ratio.
 * This deliberately avoids claiming exact polygon IoU: the bounding-box term
 * is an approximation. Ambiguous best/second-best candidates are rejected.
 * Detection and camera-motion estimation remain upstream responsibilities.
 */
class PolygonAssociation(
    private val minimumScore: Float = 0.48f,
    private val ambiguityMargin: Float = 0.08f,
    private val maximumCentroidDistance: Float = 0.12f,
    private val minimumRegistrationConfidence: Float = 0.70f
) {
    data class Result(
        /** Current detection index to its previous stable ID. Unmatched detections are absent. */
        val currentIndexToId: Map<Int, String>,
        val unmatchedCurrentIndices: Set<Int>,
        /** Current polygons transformed into the previous shared-scene coordinates. */
        val transformedCurrentPolygons: List<PlotPolygon>
    )

    private data class Geometry(
        val centerX: Float,
        val centerY: Float,
        val area: Float,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float
    )

    private data class Candidate(val oldIndex: Int, val currentIndex: Int, val score: Float)

    init {
        require(minimumScore.isFinite() && minimumScore in 0f..1f)
        require(ambiguityMargin.isFinite() && ambiguityMargin >= 0f && ambiguityMargin < 1f)
        require(maximumCentroidDistance.isFinite() && maximumCentroidDistance > 0f)
        require(minimumRegistrationConfidence.isFinite() && minimumRegistrationConfidence in 0f..1f)
    }

    fun associate(
        previous: List<PlotPolygon>,
        current: List<PlotPolygon>,
        registration: ScaleTranslationRegistration
    ): Result? {
        if (!registration.stable || !registration.scale.isFinite() || registration.scale !in 0.5f..2f ||
            !registration.dx.isFinite() || !registration.dy.isFinite() ||
            !registration.confidence.isFinite() ||
            registration.confidence < minimumRegistrationConfidence ||
            registration.confidence !in 0f..1f ||
            registration.inlierCount <= 0 || registration.totalMatches < registration.inlierCount
        ) return null
        if (!validSet(previous) || !validSet(current)) return null

        val transformed = current.map { polygon ->
            PlotPolygon(polygon.id, polygon.vertices.map { (x, y) ->
                registration.transformX(x) to registration.transformY(y)
            })
        }
        if (!validSet(transformed)) return null

        val oldGeometry = previous.map { geometry(it.vertices)!! }
        val newGeometry = transformed.map { geometry(it.vertices)!! }
        val candidates = buildList {
            oldGeometry.forEachIndexed { oldIndex, old ->
                newGeometry.forEachIndexed { currentIndex, fresh ->
                    val score = similarity(old, fresh)
                    if (score >= minimumScore) add(Candidate(oldIndex, currentIndex, score))
                }
            }
        }

        // Reject close alternatives instead of making a potentially identity-swapping guess.
        for (oldIndex in previous.indices) {
            val ranked = candidates.filter { it.oldIndex == oldIndex }.sortedByDescending { it.score }
            if (ranked.size >= 2 && ranked[0].score - ranked[1].score < ambiguityMargin) return null
        }
        for (currentIndex in current.indices) {
            val ranked = candidates.filter { it.currentIndex == currentIndex }.sortedByDescending { it.score }
            if (ranked.size >= 2 && ranked[0].score - ranked[1].score < ambiguityMargin) return null
        }

        val assignedOld = mutableSetOf<Int>()
        val assignedCurrent = mutableSetOf<Int>()
        val associations = linkedMapOf<Int, String>()
        candidates.sortedByDescending { it.score }.forEach { candidate ->
            if (candidate.oldIndex !in assignedOld && candidate.currentIndex !in assignedCurrent) {
                assignedOld += candidate.oldIndex
                assignedCurrent += candidate.currentIndex
                associations[candidate.currentIndex] = previous[candidate.oldIndex].id
            }
        }
        return Result(
            currentIndexToId = associations,
            unmatchedCurrentIndices = current.indices.filterNot { it in assignedCurrent }.toSet(),
            transformedCurrentPolygons = transformed
        )
    }

    private fun validSet(polygons: List<PlotPolygon>): Boolean {
        if (polygons.map { it.id }.distinct().size != polygons.size) return false
        return polygons.all { polygon ->
            polygon.id.isNotBlank() && polygon.vertices.size >= 3 &&
                polygon.vertices.all { (x, y) ->
                    x.isFinite() && y.isFinite() && x in 0f..1f && y in 0f..1f
                } && isSimplePolygon(polygon.vertices) &&
                geometry(polygon.vertices)?.area?.let { it > 0.000001f } == true
        }
    }

    /** Reject self-intersecting boundaries before computing polygon geometry. */
    private fun isSimplePolygon(vertices: List<Pair<Float, Float>>): Boolean {
        fun orientation(a: Pair<Float, Float>, b: Pair<Float, Float>, c: Pair<Float, Float>): Float =
            (b.first - a.first) * (c.second - a.second) -
                (b.second - a.second) * (c.first - a.first)

        fun onSegment(a: Pair<Float, Float>, b: Pair<Float, Float>, p: Pair<Float, Float>): Boolean =
            p.first >= min(a.first, b.first) - 0.000001f &&
                p.first <= max(a.first, b.first) + 0.000001f &&
                p.second >= min(a.second, b.second) - 0.000001f &&
                p.second <= max(a.second, b.second) + 0.000001f

        fun intersects(
            a: Pair<Float, Float>, b: Pair<Float, Float>,
            c: Pair<Float, Float>, d: Pair<Float, Float>
        ): Boolean {
            val o1 = orientation(a, b, c)
            val o2 = orientation(a, b, d)
            val o3 = orientation(c, d, a)
            val o4 = orientation(c, d, b)
            if (((o1 > 0f && o2 < 0f) || (o1 < 0f && o2 > 0f)) &&
                ((o3 > 0f && o4 < 0f) || (o3 < 0f && o4 > 0f))
            ) return true
            return (abs(o1) <= 0.000001f && onSegment(a, b, c)) ||
                (abs(o2) <= 0.000001f && onSegment(a, b, d)) ||
                (abs(o3) <= 0.000001f && onSegment(c, d, a)) ||
                (abs(o4) <= 0.000001f && onSegment(c, d, b))
        }

        for (i in vertices.indices) {
            val nextI = (i + 1) % vertices.size
            for (j in i + 1 until vertices.size) {
                val nextJ = (j + 1) % vertices.size
                if (i == j || nextI == j || nextJ == i) continue
                if (intersects(vertices[i], vertices[nextI], vertices[j], vertices[nextJ])) return false
            }
        }
        return true
    }

    private fun geometry(vertices: List<Pair<Float, Float>>): Geometry? {
        if (vertices.size < 3) return null
        var twiceArea = 0f
        var cx = 0f
        var cy = 0f
        vertices.indices.forEach { index ->
            val a = vertices[index]
            val b = vertices[(index + 1) % vertices.size]
            val cross = a.first * b.second - b.first * a.second
            twiceArea += cross
            cx += (a.first + b.first) * cross
            cy += (a.second + b.second) * cross
        }
        if (!twiceArea.isFinite() || abs(twiceArea) < 0.000002f) return null
        val area = abs(twiceArea) / 2f
        val divisor = 3f * twiceArea
        val xs = vertices.map { it.first }
        val ys = vertices.map { it.second }
        return Geometry(
            cx / divisor, cy / divisor, area,
            xs.minOrNull()!!, ys.minOrNull()!!, xs.maxOrNull()!!, ys.maxOrNull()!!
        )
    }

    private fun similarity(a: Geometry, b: Geometry): Float {
        val left = max(a.minX, b.minX)
        val top = max(a.minY, b.minY)
        val right = min(a.maxX, b.maxX)
        val bottom = min(a.maxY, b.maxY)
        val intersection = max(0f, right - left) * max(0f, bottom - top)
        val areaA = (a.maxX - a.minX) * (a.maxY - a.minY)
        val areaB = (b.maxX - b.minX) * (b.maxY - b.minY)
        val union = areaA + areaB - intersection
        val boxIou = if (union > 0f) intersection / union else 0f
        val distance = hypot(a.centerX - b.centerX, a.centerY - b.centerY)
        val centerScore = (1f - distance / maximumCentroidDistance).coerceIn(0f, 1f)
        val areaRatio = min(a.area, b.area) / max(a.area, b.area)
        return (0.45f * boxIou + 0.35f * centerScore + 0.20f * areaRatio).coerceIn(0f, 1f)
    }
}
