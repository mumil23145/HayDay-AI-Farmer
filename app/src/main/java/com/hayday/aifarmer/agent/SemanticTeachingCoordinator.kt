package com.hayday.aifarmer.agent

import java.io.IOException

/**
 * Coordinates the pure teaching state machine with durable skill memory.
 * A skill is written only after postcondition verification succeeds.
 */
class SemanticTeachingCoordinator(
    private val session: SemanticTeachingSession,
    private val repository: SemanticSkillRepository
) {
    fun requestSkill(skillId: String, intent: String, displayName: String): TeachingDialogueState =
        session.requestDemonstration(skillId, intent, displayName)

    fun beginDemonstration(nowMillis: Long): TeachingDialogueState =
        session.beginObserving(nowMillis)

    fun finishDemonstration(observations: List<DemonstrationObservation>): TeachingDialogueState =
        session.finishObserving(observations)

    fun confirmInferredSkill(
        goalPredicate: String,
        preconditions: List<SemanticPrecondition>,
        steps: List<AbstractSkillStep>,
        postconditions: List<SemanticPrecondition>,
        failureRecovery: String,
        nowMillis: Long
    ): TeachingDialogueState = session.confirmInferredSkill(
        goalPredicate, preconditions, steps, postconditions, failureRecovery, nowMillis
    )

    @Throws(IOException::class)
    fun verifyAndRemember(success: Boolean, nowMillis: Long): TeachingDialogueState {
        val result = session.verifyPostconditions(success, nowMillis)
        if (result is TeachingDialogueState.Learned) {
            repository.save(result.skill)
        }
        return result
    }

    /** Returns only verified skills whose intent exactly matches the requested intent. */
    @Throws(IOException::class)
    fun findLearnedSkill(intent: String): SemanticSkill? {
        require(intent.isNotBlank())
        return repository.loadAll().firstOrNull {
            it.isVerified && it.intent.trim().equals(intent.trim(), ignoreCase = true)
        }
    }

    fun cancel(): TeachingDialogueState = session.cancel()
}
