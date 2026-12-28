package com.hayday.aifarmer.agent

/**
 * Extracts observed semantic state changes from two scene snapshots.
 *
 * This is a learning/evidence stage only. A state change does not prove which
 * input caused it, so this class never invents an abstract action or a causal
 * explanation. Entity IDs must be stable across the two observations.
 */
data class SemanticStateChange(
    val entityId: String,
    val beforeRole: SemanticRole,
    val afterRole: SemanticRole,
    val confidence: Float,
    val beforeTimestampMillis: Long,
    val afterTimestampMillis: Long
)

class SemanticTransitionAnalyzer(
    private val minimumEntityConfidence: Float = 0.75f
) {
    init {
        require(minimumEntityConfidence in 0f..1f)
    }

    fun infer(before: SceneObservation, after: SceneObservation): List<SemanticStateChange> {
        require(after.timestampMillis >= before.timestampMillis) {
            "The after observation cannot precede the before observation."
        }
        require(before.entities.map { it.id }.distinct().size == before.entities.size) {
            "Before observation contains duplicate entity IDs."
        }
        require(after.entities.map { it.id }.distinct().size == after.entities.size) {
            "After observation contains duplicate entity IDs."
        }

        val afterById = after.entities.associateBy { it.id }
        return before.entities.mapNotNull { previous ->
            val current = afterById[previous.id] ?: return@mapNotNull null
            if (previous.role == current.role) return@mapNotNull null
            if (previous.role == SemanticRole.UNKNOWN || current.role == SemanticRole.UNKNOWN) {
                return@mapNotNull null
            }
            if (previous.confidence < minimumEntityConfidence ||
                current.confidence < minimumEntityConfidence
            ) return@mapNotNull null

            SemanticStateChange(
                entityId = previous.id,
                beforeRole = previous.role,
                afterRole = current.role,
                confidence = minOf(previous.confidence, current.confidence),
                beforeTimestampMillis = before.timestampMillis,
                afterTimestampMillis = after.timestampMillis
            )
        }
    }
}
