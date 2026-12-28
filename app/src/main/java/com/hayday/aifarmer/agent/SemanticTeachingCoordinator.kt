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

    /**
     * Completes teaching from user-marked transitions supplied by the validated
     * semantic scene pipeline. Transitions without a unique visible outcome are
     * discarded; if none remain, the session stays open for another attempt.
     */
    fun finishMarkedDemonstration(
        transitions: List<MarkedSceneTransition>,
        recorder: SemanticDemonstrationRecorder = SemanticDemonstrationRecorder()
    ): TeachingDialogueState {
        val evidence = recorder.buildEvidence(transitions)
        require(evidence.isNotEmpty()) {
            "No unambiguous semantic transition was observed; continue the demonstration."
        }
        return session.finishObserving(evidence)
    }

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
        return SemanticSkillMatcher.findUniqueMatch(repository.loadAll(), intent)
    }

    fun cancel(): TeachingDialogueState = session.cancel()
}
