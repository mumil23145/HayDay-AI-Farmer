package com.hayday.aifarmer.vision

/**
 * Filters one-frame classification flicker before a field state is used by an agent.
 *
 * A state transition is accepted only after the same confident class has been
 * observed for [requiredConsecutiveFrames] consecutive samples. A long capture
 * gap clears the previous stable state rather than trusting stale information.
 * This component does not create detections; it only stabilizes detector output.
 */
class PlotStateStabilizer(
    private val requiredConsecutiveFrames: Int = 2,
    private val minimumConfidence: Float = 0.75f,
    private val maximumGapMillis: Long = 2_000L
) {
    data class Result(
        val state: PlotState,
        val confidence: Float,
        val transitionConfirmed: Boolean,
        val consecutiveFrames: Int,
        val needsMoreEvidence: Boolean
    )

    private data class Track(
        var stableState: PlotState = PlotState.UNKNOWN,
        var candidateState: PlotState = PlotState.UNKNOWN,
        var candidateFrames: Int = 0,
        var candidateConfidenceSum: Float = 0f,
        var stableConfidence: Float = 0f,
        var lastSeenMillis: Long = -1L
    )

    private val tracks = mutableMapOf<String, Track>()

    init {
        require(requiredConsecutiveFrames >= 1) { "requiredConsecutiveFrames must be positive." }
        require(minimumConfidence.isFinite() && minimumConfidence in 0f..1f) {
            "minimumConfidence must be between 0 and 1."
        }
        require(maximumGapMillis >= 0L) { "maximumGapMillis must not be negative." }
    }

    @Synchronized
    fun update(
        plotId: String,
        detectedState: PlotState,
        confidence: Float,
        capturedAtMillis: Long
    ): Result {
        require(plotId.isNotBlank()) { "plotId must not be blank." }
        require(confidence.isFinite() && confidence in 0f..1f) {
            "confidence must be between 0 and 1."
        }
        require(capturedAtMillis >= 0L) { "capturedAtMillis must not be negative." }

        val track = tracks.getOrPut(plotId) { Track() }
        require(track.lastSeenMillis <= capturedAtMillis) {
            "Observations for a plot must be chronological."
        }

        if (track.lastSeenMillis >= 0L &&
            capturedAtMillis - track.lastSeenMillis > maximumGapMillis
        ) {
            track.stableState = PlotState.UNKNOWN
            track.stableConfidence = 0f
            track.candidateState = PlotState.UNKNOWN
            track.candidateFrames = 0
            track.candidateConfidenceSum = 0f
        }
        track.lastSeenMillis = capturedAtMillis

        if (confidence < minimumConfidence || detectedState == PlotState.UNKNOWN) {
            track.candidateState = PlotState.UNKNOWN
            track.candidateFrames = 0
            track.candidateConfidenceSum = 0f
            return Result(
                track.stableState,
                track.stableConfidence,
                false,
                0,
                track.stableState == PlotState.UNKNOWN
            )
        }

        if (detectedState == track.stableState) {
            track.candidateState = PlotState.UNKNOWN
            track.candidateFrames = 0
            track.candidateConfidenceSum = 0f
            track.stableConfidence = confidence
            return Result(track.stableState, confidence, false, requiredConsecutiveFrames, false)
        }

        if (detectedState != track.candidateState) {
            track.candidateState = detectedState
            track.candidateFrames = 1
            track.candidateConfidenceSum = confidence
        } else {
            track.candidateFrames++
            track.candidateConfidenceSum += confidence
        }

        val confirmed = track.candidateFrames >= requiredConsecutiveFrames
        if (confirmed) {
            track.stableState = track.candidateState
            track.stableConfidence = track.candidateConfidenceSum / track.candidateFrames
            track.candidateState = PlotState.UNKNOWN
            track.candidateFrames = 0
            track.candidateConfidenceSum = 0f
        }

        return Result(
            state = track.stableState,
            confidence = track.stableConfidence,
            transitionConfirmed = confirmed,
            consecutiveFrames = if (confirmed) requiredConsecutiveFrames else track.candidateFrames,
            needsMoreEvidence = !confirmed
        )
    }

    @Synchronized
    fun remove(plotId: String) {
        tracks.remove(plotId)
    }

    @Synchronized
    fun clear() {
        tracks.clear()
    }
}
