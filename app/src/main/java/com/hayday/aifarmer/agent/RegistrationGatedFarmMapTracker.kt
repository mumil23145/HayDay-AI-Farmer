package com.hayday.aifarmer.agent

/**
 * Applies camera registration before stable-ID farm-map association.
 *
 * Input plot centers are normalized coordinates in the CURRENT frame.
 * ScaleTranslationRegistration maps current-frame coordinates into the
 * PREVIOUS map coordinate system. Unstable or malformed registration is a
 * hard rejection: no map merge and no new IDs are produced.
 *
 * This class does not detect plots or estimate camera motion. Both are supplied
 * by the upstream vision pipeline.
 */
class RegistrationGatedFarmMapTracker(
    private val merger: FarmMapMerger = FarmMapMerger(),
    private val minimumRegistrationConfidence: Float = 0.70f
) {
    sealed class Result {
        data class Accepted(val snapshot: FarmMapSnapshot) : Result()
        data class Rejected(val reason: String) : Result()
    }

    init {
        require(minimumRegistrationConfidence.isFinite() &&
            minimumRegistrationConfidence in 0f..1f
        ) { "minimumRegistrationConfidence must be between 0 and 1." }
    }

    fun update(
        previous: FarmMapSnapshot,
        currentFramePlots: List<FarmMapPlot>,
        registration: ScaleTranslationRegistration,
        shopLandmarkSeen: Boolean,
        capturedAtMillis: Long
    ): Result {
        if (!previous.isStructurallyValid()) {
            return Result.Rejected("Previous farm map is structurally invalid.")
        }
        if (capturedAtMillis < previous.updatedAtMillis) {
            return Result.Rejected("Capture timestamp precedes the previous map.")
        }
        if (!registration.stable ||
            !registration.scale.isFinite() || registration.scale <= 0f ||
            !registration.dx.isFinite() || !registration.dy.isFinite() ||
            !registration.confidence.isFinite() ||
            registration.confidence < minimumRegistrationConfidence ||
            registration.confidence !in 0f..1f ||
            registration.inlierCount <= 0 ||
            registration.totalMatches < registration.inlierCount
        ) {
            return Result.Rejected("Camera registration is not sufficiently reliable.")
        }
        if (currentFramePlots.any {
                !it.centerX.isFinite() || it.centerX !in 0f..1f ||
                    !it.centerY.isFinite() || it.centerY !in 0f..1f ||
                    !it.confidence.isFinite() || it.confidence !in 0f..1f ||
                    it.lastSeenMillis !in 0L..capturedAtMillis
            }
        ) {
            return Result.Rejected("Current-frame plot detections are invalid.")
        }

        val transformed = currentFramePlots.map { plot ->
            val sceneX = registration.transformX(plot.centerX)
            val sceneY = registration.transformY(plot.centerY)
            if (!sceneX.isFinite() || !sceneY.isFinite() ||
                sceneX !in 0f..1f || sceneY !in 0f..1f
            ) {
                return Result.Rejected("Registered plot center falls outside the shared scene.")
            }
            plot.copy(centerX = sceneX, centerY = sceneY)
        }

        return try {
            Result.Accepted(
                merger.merge(previous, transformed, shopLandmarkSeen, capturedAtMillis)
            )
        } catch (error: IllegalArgumentException) {
            Result.Rejected(error.message ?: "Farm-map association rejected the observation.")
        }
    }
}
