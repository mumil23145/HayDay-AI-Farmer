package com.hayday.aifarmer.agent

import kotlin.math.abs
import kotlin.math.hypot

/** A matched visual landmark in two normalized camera frames. */
data class LandmarkMatch(
    val previousX: Float,
    val previousY: Float,
    val currentX: Float,
    val currentY: Float,
    val confidence: Float
)

/**
 * Translation-only frame registration estimated from already-matched landmarks.
 * Feature detection/matching is deliberately external; this class does not claim
 * to find visual landmarks by itself.
 */
data class SceneRegistration(
    val dx: Float,
    val dy: Float,
    val confidence: Float,
    val inlierCount: Int,
    val totalMatches: Int,
    val stable: Boolean
) {
    fun transformX(currentX: Float): Float = currentX + dx
    fun transformY(currentY: Float): Float = currentY + dy
}

class SceneRegistrationEstimator(
    private val minimumMatches: Int = 3,
    private val minimumInliers: Int = 3,
    private val maximumResidual: Float = 0.025f,
    private val minimumInlierRatio: Float = 0.65f,
    private val minimumConfidence: Float = 0.7f
) {
    init {
        require(minimumMatches > 0 && minimumInliers > 0)
        require(maximumResidual.isFinite() && maximumResidual > 0f)
        require(minimumInlierRatio.isFinite() && minimumInlierRatio in 0f..1f)
        require(minimumConfidence.isFinite() && minimumConfidence in 0f..1f)
    }

    fun estimate(matches: List<LandmarkMatch>): SceneRegistration? {
        if (matches.size < minimumMatches || matches.any { !it.isValid() }) return null

        val dxValues = matches.map { it.previousX - it.currentX }.sorted()
        val dyValues = matches.map { it.previousY - it.currentY }.sorted()
        val dx = median(dxValues)
        val dy = median(dyValues)

        val inliers = matches.filter {
            hypot((it.previousX - it.currentX) - dx, (it.previousY - it.currentY) - dy) <= maximumResidual
        }
        val ratio = inliers.size.toFloat() / matches.size
        val confidence = inliers.map { it.confidence }.average().toFloat() * ratio
        val stable = inliers.size >= minimumInliers &&
            ratio >= minimumInlierRatio && confidence >= minimumConfidence

        return SceneRegistration(
            dx = dx,
            dy = dy,
            confidence = confidence.coerceIn(0f, 1f),
            inlierCount = inliers.size,
            totalMatches = matches.size,
            stable = stable
        )
    }

    private fun median(values: List<Float>): Float {
        val middle = values.size / 2
        return if (values.size % 2 == 0) {
            (values[middle - 1] + values[middle]) / 2f
        } else values[middle]
    }

    private fun LandmarkMatch.isValid(): Boolean =
        previousX.isFinite() && previousY.isFinite() &&
            currentX.isFinite() && currentY.isFinite() &&
            previousX in 0f..1f && previousY in 0f..1f &&
            currentX in 0f..1f && currentY in 0f..1f &&
            confidence.isFinite() && confidence in 0f..1f
}
