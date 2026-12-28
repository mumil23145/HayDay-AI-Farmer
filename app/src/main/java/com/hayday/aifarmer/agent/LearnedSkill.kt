package com.hayday.aifarmer.agent

/** Semantic knowledge inferred from a demonstration, not an executable touch trace. */
data class NormalizedRegion(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f)
        require(left < right && top < bottom)
    }
}

enum class SemanticRole { EMPTY_PLOT, GROWING_WHEAT, HARVEST_READY_PLOT, SEED_SELECTOR, WHEAT_SEED_OPTION, UNKNOWN }

data class SemanticEntity(
    val id: String,
    val role: SemanticRole,
    val visualAttributes: Map<String, String> = emptyMap(),
    val observedRegion: NormalizedRegion? = null,
    val confidence: Float
) {
    init { require(id.isNotBlank()); require(confidence in 0f..1f) }
}

data class SceneObservation(
    val sceneId: String,
    val timestampMillis: Long,
    val entities: List<SemanticEntity>,
    val relations: Set<String> = emptySet()
) {
    init { require(sceneId.isNotBlank()); require(timestampMillis >= 0) }
}

enum class AbstractAction { OPEN_SELECTION, SELECT_OPTION, APPLY_TO_TARGET, WAIT_FOR_STATE_CHANGE, UNKNOWN }

/** A semantic transition inferred from scene changes. Input hints are evidence only. */
data class DemonstrationObservation(
    val intent: String,
    val before: SceneObservation,
    val after: SceneObservation,
    val actionMeaning: AbstractAction,
    val targetRole: SemanticRole?,
    val expectedResultRole: SemanticRole?,
    val causalEvidence: String,
    val confidence: Float,
    val observedInputHint: String? = null
) {
    init {
        require(intent.isNotBlank())
        require(after.timestampMillis >= before.timestampMillis)
        require(causalEvidence.isNotBlank())
        require(confidence in 0f..1f)
    }
}

data class SemanticPrecondition(val role: SemanticRole, val minimumConfidence: Float = 0.7f) {
    init { require(minimumConfidence in 0f..1f) }
}

data class AbstractSkillStep(
    val action: AbstractAction,
    val targetRole: SemanticRole?,
    val preconditions: List<SemanticPrecondition>,
    val expectedResultRole: SemanticRole?,
    val successDescription: String
) {
    init { require(successDescription.isNotBlank()) }
}

/** Goal-directed skill with no screen coordinates or raw gesture sequence. */
data class SemanticSkill(
    val id: String,
    val intent: String,
    val displayName: String,
    val goalPredicate: String,
    val preconditions: List<SemanticPrecondition>,
    val steps: List<AbstractSkillStep>,
    val postconditions: List<SemanticPrecondition>,
    val failureRecovery: String,
    val evidence: List<DemonstrationObservation>,
    val createdAtMillis: Long,
    val verifiedAtMillis: Long? = null,
    val confidence: Float = 0f
) {
    init {
        require(id.isNotBlank() && intent.isNotBlank() && displayName.isNotBlank())
        require(goalPredicate.isNotBlank() && failureRecovery.isNotBlank())
        require(steps.isNotEmpty() && evidence.isNotEmpty())
        require(confidence in 0f..1f && createdAtMillis >= 0)
    }
    val isVerified: Boolean get() = verifiedAtMillis != null
}

sealed class TeachingDialogueState {
    data object Idle : TeachingDialogueState()
    data class AwaitingDemonstration(val skillId: String, val intent: String, val displayName: String) : TeachingDialogueState()
    data class Observing(val skillId: String, val intent: String, val displayName: String, val startedAtMillis: Long) : TeachingDialogueState()
    data class AwaitingInferenceConfirmation(val observations: List<DemonstrationObservation>) : TeachingDialogueState()
    data class AwaitingVerification(val draft: SemanticSkill) : TeachingDialogueState()
    data class Learned(val skill: SemanticSkill) : TeachingDialogueState()
    data class NeedsMoreTeaching(val skillId: String, val reason: String) : TeachingDialogueState()
}

/** Pure state model; it does not capture frames, infer vision, or control the game. */
class SemanticTeachingSession {
    var state: TeachingDialogueState = TeachingDialogueState.Idle
        private set
    private var observingContext: TeachingDialogueState.Observing? = null

    fun requestDemonstration(skillId: String, intent: String, displayName: String): TeachingDialogueState {
        require(skillId.isNotBlank() && intent.isNotBlank() && displayName.isNotBlank())
        state = TeachingDialogueState.AwaitingDemonstration(skillId, intent, displayName)
        return state
    }

    fun beginObserving(nowMillis: Long): TeachingDialogueState {
        val pending = state as? TeachingDialogueState.AwaitingDemonstration
            ?: error("A teaching request must be active")
        require(nowMillis >= 0)
        return TeachingDialogueState.Observing(pending.skillId, pending.intent, pending.displayName, nowMillis)
            .also { observingContext = it; state = it }
    }

    fun finishObserving(observations: List<DemonstrationObservation>): TeachingDialogueState {
        val context = state as? TeachingDialogueState.Observing
            ?: error("No demonstration is being observed")
        require(observations.isNotEmpty()) { "Semantic before/after observations are required" }
        val expectedIntent = context.intent.trim().replace(Regex("\\s+"), " ")
        require(observations.all {
            it.intent.trim().replace(Regex("\\s+"), " ").equals(expectedIntent, ignoreCase = true)
        }) { "Every observation must belong to the requested demonstration intent." }
        require(observations.all { it.before.timestampMillis >= context.startedAtMillis }) {
            "Demonstration evidence cannot predate the start of the observation session."
        }
        state = TeachingDialogueState.AwaitingInferenceConfirmation(observations.toList())
        return state
    }

    fun confirmInferredSkill(
        goalPredicate: String,
        preconditions: List<SemanticPrecondition>,
        steps: List<AbstractSkillStep>,
        postconditions: List<SemanticPrecondition>,
        failureRecovery: String,
        nowMillis: Long
    ): TeachingDialogueState {
        val pending = state as? TeachingDialogueState.AwaitingInferenceConfirmation
            ?: error("No inferred skill is awaiting confirmation")
        val context = observingContext ?: error("Teaching context is missing")
        require(nowMillis >= context.startedAtMillis) {
            "Skill inference time cannot precede the demonstration session."
        }
        require(pending.observations.all { it.after.timestampMillis <= nowMillis }) {
            "Demonstration evidence cannot come from the future."
        }
        require(steps.isNotEmpty()) { "At least one semantic step is required." }
        require(steps.all { step -> pending.observations.any { evidenceSupportsStep(it, step) } }) {
            "Every proposed skill step must be supported by a matching before/after demonstration observation."
        }
        val draft = SemanticSkill(
            id = context.skillId, intent = context.intent, displayName = context.displayName,
            goalPredicate = goalPredicate, preconditions = preconditions, steps = steps,
            postconditions = postconditions, failureRecovery = failureRecovery,
            evidence = pending.observations, createdAtMillis = nowMillis
        )
        state = TeachingDialogueState.AwaitingVerification(draft)
        return state
    }

    private fun evidenceSupportsStep(
        evidence: DemonstrationObservation,
        step: AbstractSkillStep
    ): Boolean {
        if (evidence.confidence < 0.75f ||
            evidence.actionMeaning != step.action ||
            evidence.targetRole != step.targetRole ||
            evidence.expectedResultRole != step.expectedResultRole
        ) return false

        val expectedRole = step.expectedResultRole ?: return false
        val beforeById = evidence.before.entities.associateBy { it.id }
        val afterById = evidence.after.entities.associateBy { it.id }
        val targetRole = step.targetRole
        if (targetRole == null) {
            // Targetless actions (for example opening a selector) still need
            // visible evidence that the expected UI state appeared.
            return afterById.any { (id, afterEntity) ->
                afterEntity.role == expectedRole &&
                    afterEntity.confidence >= 0.75f &&
                    beforeById[id]?.role != expectedRole
            }
        }
        return beforeById.any { (id, beforeEntity) ->
            val afterEntity = afterById[id] ?: return@any false
            beforeEntity.role == targetRole &&
                afterEntity.role == expectedRole &&
                beforeEntity.confidence >= 0.75f &&
                afterEntity.confidence >= 0.75f
        }
    }

    fun verifyPostconditions(success: Boolean, nowMillis: Long): TeachingDialogueState {
        val pending = state as? TeachingDialogueState.AwaitingVerification
            ?: error("No semantic skill is awaiting verification")
        require(nowMillis >= pending.draft.createdAtMillis)
        state = if (success) TeachingDialogueState.Learned(
            pending.draft.copy(verifiedAtMillis = nowMillis, confidence = 0.7f)
        ) else TeachingDialogueState.NeedsMoreTeaching(
            pending.draft.id, "Expected semantic postconditions were not observed."
        )
        return state
    }

    fun cancel(): TeachingDialogueState {
        observingContext = null
        state = TeachingDialogueState.Idle
        return state
    }
}
