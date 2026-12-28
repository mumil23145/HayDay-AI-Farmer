package com.hayday.aifarmer.agent

import org.junit.Assert.*
import org.junit.Test

class SemanticTeachingSessionTest {
    private fun scene(id: String, time: Long, role: SemanticRole) = SceneObservation(
        id, time, listOf(SemanticEntity("plot-1", role, confidence = 0.95f))
    )

    private fun evidence() = DemonstrationObservation(
        intent = "plant wheat",
        before = scene("before", 100, SemanticRole.EMPTY_PLOT),
        after = scene("after", 500, SemanticRole.GROWING_WHEAT),
        actionMeaning = AbstractAction.APPLY_TO_TARGET,
        targetRole = SemanticRole.EMPTY_PLOT,
        expectedResultRole = SemanticRole.GROWING_WHEAT,
        causalEvidence = "The empty plot changed into a growing-wheat plot.",
        confidence = 0.9f,
        observedInputHint = "A user interaction occurred during the transition."
    )

    private fun confirmedSession(): SemanticTeachingSession {
        val session = SemanticTeachingSession()
        session.requestDemonstration("plant_wheat", "plant wheat", "Plant wheat")
        session.beginObserving(50)
        session.finishObserving(listOf(evidence()))
        session.confirmInferredSkill(
            "Target empty plots become growing wheat",
            listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
            listOf(AbstractSkillStep(
                AbstractAction.APPLY_TO_TARGET, SemanticRole.EMPTY_PLOT,
                listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                SemanticRole.GROWING_WHEAT, "Apply selected wheat seeds to a detected empty plot"
            )),
            listOf(SemanticPrecondition(SemanticRole.GROWING_WHEAT)),
            "Stop and ask for another demonstration if the plot does not change.",
            600
        )
        return session
    }

    @Test fun semanticSkillRequiresTransitionAndVerification() {
        val session = confirmedSession()
        val pending = session.state as TeachingDialogueState.AwaitingVerification
        assertEquals(SemanticRole.EMPTY_PLOT, pending.draft.steps.single().targetRole)
        assertEquals(SemanticRole.GROWING_WHEAT, pending.draft.postconditions.single().role)
        val learned = session.verifyPostconditions(true, 900) as TeachingDialogueState.Learned
        assertTrue(learned.skill.isVerified)
    }

    @Test fun failedPostconditionDoesNotPromoteSkill() {
        assertTrue(confirmedSession().verifyPostconditions(false, 900) is TeachingDialogueState.NeedsMoreTeaching)
    }

    @Test(expected = IllegalArgumentException::class)
    fun emptySemanticEvidenceIsRejected() {
        val session = SemanticTeachingSession()
        session.requestDemonstration("plant_wheat", "plant wheat", "Plant wheat")
        session.beginObserving(10)
        session.finishObserving(emptyList())
    }

    @Test fun semanticRoleSurvivesRegionChange() {
        val first = evidence().before.entities.single()
        val moved = first.copy(observedRegion = NormalizedRegion(0.7f, 0.6f, 0.9f, 0.8f))
        assertEquals(first.role, moved.role)
        assertNotEquals(first.observedRegion, moved.observedRegion)
    }
}
