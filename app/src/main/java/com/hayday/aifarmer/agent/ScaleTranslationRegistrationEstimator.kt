package com.hayday.aifarmer.agent

import kotlin.math.hypot

/** Similarity limited to uniform scale plus translation (no rotation). */
data class ScaleTranslationRegistration(
    val scale: Float,
    val dx: Float,
    val dy: Float,
    val confidence: Float,
    val inlierCount: Int,
    val totalMatches: Int,
    val stable: Boolean
) {
    fun transformX(currentX: Float): Float = scale * currentX + dx
    fun transformY(currentY: Float): Float = scale * currentY + dy
}

/**
 * Robustly estimates previous = scale * current + translation.
 *
 * Candidate scales are generated from landmark-pair distance ratios. Each
 * hypothesis is scored by geometric residual consensus, then refined from its
 * inliers. This tolerates a minority of incorrect descriptor matches; it does
 * not make the upstream feature matcher scale-invariant or estimate rotation.
 */
class ScaleTranslationRegistrationEstimator(
    private val minimumMatches: Int = 4,
    private val minimumInliers: Int = 4,
    private val minimumPairDistance: Float = 0.04f,
    private val minimumScale: Float = 0.5f,
    private val maximumScale: Float = 2f,
    private val maximumResidual: Float = 0.025f,
    private val minimumInlierRatio: Float = 0.65f,
    private val minimumConfidence: Float = 0.7f
) {
    init {
        require(minimumMatches >= 3 && minimumInliers > 0)
        require(minimumPairDistance.isFinite() && minimumPairDistance > 0f)
        require(minimumScale.isFinite() && maximumScale.isFinite() && minimumScale > 0f && maximumScale >= minimumScale)
        require(maximumResidual.isFinite() && maximumResidual > 0f)
        require(minimumInlierRatio.isFinite() && minimumInlierRatio in 0f..1f)
        require(minimumConfidence.isFinite() && minimumConfidence in 0f..1f)
    }

    fun estimate(matches: List<LandmarkMatch>): ScaleTranslationRegistration? {
        if (matches.size < minimumMatches || matches.any { !it.valid() }) return null

        val scaleCandidates = pairScaleCandidates(matches)
            .filter { it.isFinite() && it in minimumScale..maximumScale }
            .distinct()
        if (scaleCandidates.isEmpty()) return null

        val best = scaleCandidates.mapNotNull { scale ->
            val dx = median(matches.map { it.previousX - scale * it.currentX }.sorted())
            val dy = median(matches.map { it.previousY - scale * it.currentY }.sorted())
            val inliers = findInliers(matches, scale, dx, dy)
            if (inliers.isEmpty()) null else Hypothesis(scale, dx, dy, inliers)
        }.maxWithOrNull(
            compareBy<Hypothesis> { it.inliers.size }
                .thenBy { it.inliers.sumOf { match -> match.confidence.toDouble() } }
                .thenByDescending { it.meanResidual }
        ) ?: return null

        // Refit the winning transform using consensus inliers only.
        val refinedScales = pairScaleCandidates(best.inliers)
            .filter { it.isFinite() && it in minimumScale..maximumScale }
        val scale = if (refinedScales.isEmpty()) best.scale else median(refinedScales.sorted())
        val dx = median(best.inliers.map { it.previousX - scale * it.currentX }.sorted())
        val dy = median(best.inliers.map { it.previousY - scale * it.currentY }.sorted())
        val inliers = findInliers(matches, scale, dx, dy)
        val ratio = inliers.size.toFloat() / matches.size
        val confidence = inliers.map { it.confidence }.average().toFloat() * ratio

        return ScaleTranslationRegistration(
            scale = scale,
            dx = dx,
            dy = dy,
            confidence = confidence.coerceIn(0f, 1f),
            inlierCount = inliers.size,
            totalMatches = matches.size,
            stable = inliers.size >= minimumInliers &&
                ratio >= minimumInlierRatio && confidence >= minimumConfidence
        )
    }

    private data class Hypothesis(
        val scale: Float,
        val dx: Float,
        val dy: Float,
        val inliers: List<LandmarkMatch>
    ) {
        val meanResidual: Float
            get() = inliers.map {
                hypot(it.previousX - (scale * it.currentX + dx), it.previousY - (scale * it.currentY + dy))
            }.average().toFloat()
    }

    private fun pairScaleCandidates(matches: List<LandmarkMatch>): List<Float> {
        val ratios = mutableListOf<Float>()
        for (i in matches.indices) for (j in i + 1 until matches.size) {
            val a = matches[i]
            val b = matches[j]
            val previousDistance = hypot(a.previousX - b.previousX, a.previousY - b.previousY)
            val currentDistance = hypot(a.currentX - b.currentX, a.currentY - b.currentY)
            if (previousDistance >= minimumPairDistance && currentDistance >= minimumPairDistance) {
                ratios += previousDistance / currentDistance
            }
        }
        return ratios
    }

    private fun findInliers(
        matches: List<LandmarkMatch>,
        scale: Float,
        dx: Float,
        dy: Float
    ): List<LandmarkMatch> = matches.filter {
        hypot(
            it.previousX - (scale * it.currentX + dx),
            it.previousY - (scale * it.currentY + dy)
        ) <= maximumResidual
    }

    private fun median(values: List<Float>): Float {
        val middle = values.size / 2
        return if (values.size % 2 == 0) (values[middle - 1] + values[middle]) / 2f else values[middle]
    }

    private fun LandmarkMatch.valid(): Boolean =
        previousX.isFinite() && previousY.isFinite() && currentX.isFinite() && currentY.isFinite() &&
            previousX in 0f..1f && previousY in 0f..1f &&
            currentX in 0f..1f && currentY in 0f..1f &&
            confidence.isFinite() && confidence in 0f..1f
}
