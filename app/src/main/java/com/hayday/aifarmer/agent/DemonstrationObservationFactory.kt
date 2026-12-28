package com.hayday.aifarmer.agent

/**
 * Builds teaching evidence only from two caller-supplied semantic scene snapshots.
 *
 * The action meaning and intent must come from the teaching dialogue/action marker;
 * this factory never derives a tap, gesture, or causal claim from timestamps.
 */
object DemonstrationObservationFactory {
    fun create(
        intent: String,
        before: SceneObservation,
        after: SceneObservation,
        actionMeaning: AbstractAction,
        targetRole: SemanticRole?,
        expectedResultRole: SemanticRole,
        causalEvidence: String,
        observedInputHint: String? = null,
        minimumConfidence: Float = 0.75f
    ): DemonstrationObservation? {
        require(intent.isNotBlank())
        require(causalEvidence.isNotBlank())
        require(actionMeaning != AbstractAction.UNKNOWN)
        require(minimumConfidence in 0f..1f)
        require(after.timestampMillis >= before.timestampMillis) {
            "After scene cannot precede before scene."
        }
        require(before.entities.map { it.id }.distinct().size == before.entities.size) {
            "Before scene contains duplicate entity IDs."
        }
        require(after.entities.map { it.id }.distinct().size == after.entities.size) {
            "After scene contains duplicate entity IDs."
        }

        val beforeById = before.entities.associateBy { it.id }
        val afterById = after.entities.associateBy { it.id }

        val supported = if (targetRole == null) {
            // For targetless UI actions, require a newly visible expected UI entity.
            after.entities.filter { entity ->
                entity.role == expectedResultRole &&
                    entity.confidence >= minimumConfidence &&
                    beforeById[entity.id]?.role != expectedResultRole
            }
        } else {
            before.entities.filter { entity ->
                val result = afterById[entity.id]
                entity.role == targetRole &&
                    entity.confidence >= minimumConfidence &&
                    result?.role == expectedResultRole &&
                    result.confidence >= minimumConfidence
            }
        }

        // Ambiguous transitions are not converted into a single teaching step.
        if (supported.size != 1) return null
        val confidence = if (targetRole == null) {
            supported.single().confidence
        } else {
            minOf(supported.single().confidence, afterById.getValue(supported.single().id).confidence)
        }

        return DemonstrationObservation(
            intent = intent.trim(),
            before = before,
            after = after,
            actionMeaning = actionMeaning,
            targetRole = targetRole,
            expectedResultRole = expectedResultRole,
            causalEvidence = causalEvidence.trim(),
            confidence = confidence,
            observedInputHint = observedInputHint
        )
    }
}
