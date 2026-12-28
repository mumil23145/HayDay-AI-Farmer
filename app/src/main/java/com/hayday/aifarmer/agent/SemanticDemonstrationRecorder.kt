package com.hayday.aifarmer.agent

/**
 * A user-labelled action bracketed by semantic scene observations.
 * Instances must be built from scenes emitted by the validated vision pipeline;
 * this type does not capture screenshots or manufacture detections.
 */
data class MarkedSceneTransition(
    val intent: String,
    val before: SceneObservation,
    val after: SceneObservation,
    val actionMeaning: AbstractAction,
    val targetRole: SemanticRole?,
    val expectedResultRole: SemanticRole,
    val actionMarker: String,
    val observedInputHint: String? = null
) {
    init {
        require(intent.isNotBlank())
        require(actionMarker.isNotBlank())
        require(actionMeaning != AbstractAction.UNKNOWN)
        require(after.timestampMillis >= before.timestampMillis)
    }
}

/**
 * Converts explicitly marked, validated scene transitions into teaching evidence.
 * Ambiguous transitions are excluded; the caller must collect another demonstration.
 */
class SemanticDemonstrationRecorder(
    private val minimumConfidence: Float = 0.75f
) {
    init { require(minimumConfidence in 0f..1f) }

    fun buildEvidence(transitions: List<MarkedSceneTransition>): List<DemonstrationObservation> {
        require(transitions.isNotEmpty())
        require(transitions.zipWithNext().all { (current, next) ->
            next.before.timestampMillis >= current.after.timestampMillis
        }) {
            "Marked transitions must be supplied in chronological, non-overlapping order."
        }
        val evidence = transitions.mapNotNull { transition ->
            DemonstrationObservationFactory.create(
                intent = transition.intent,
                before = transition.before,
                after = transition.after,
                actionMeaning = transition.actionMeaning,
                targetRole = transition.targetRole,
                expectedResultRole = transition.expectedResultRole,
                causalEvidence = transition.actionMarker,
                observedInputHint = transition.observedInputHint,
                minimumConfidence = minimumConfidence
            )
        }
        return evidence
    }
}
