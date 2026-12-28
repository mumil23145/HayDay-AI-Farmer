package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticTeachingCoordinatorTest {
    private class InMemoryRepository : SemanticSkillRepository {
        val skills = linkedMapOf<String, SemanticSkill>()
        override fun loadAll() = skills.values.toList()
        override fun findById(skillId: String) = skills[skillId]
        override fun save(skill: SemanticSkill) { skills[skill.id] = skill }
        override fun delete(skillId: String) = skills.remove(skillId) != null
    }

    private fun observation(): DemonstrationObservation {
        val before = SceneObservation(
            "before", 100,
            listOf(SemanticEntity("plot", SemanticRole.EMPTY_PLOT, confidence = 0.95f))
        )
        val after = SceneObservation(
            "after", 200,
            listOf(SemanticEntity("plot", SemanticRole.GROWING_WHEAT, confidence = 0.95f))
        )
        return DemonstrationObservation(
            intent = "plant wheat", before = before, after = after,
            actionMeaning = AbstractAction.APPLY_TO_TARGET,
            targetRole = SemanticRole.EMPTY_PLOT,
            expectedResultRole = SemanticRole.GROWING_WHEAT,
            causalEvidence = "Observed state transition during the user demonstration.",
            confidence = 0.9f
        )
    }

    private fun coordinator(repository: InMemoryRepository): SemanticTeachingCoordinator =
        SemanticTeachingCoordinator(SemanticTeachingSession(), repository)

    private fun teach(coordinator: SemanticTeachingCoordinator) {
        coordinator.requestSkill("plant-wheat", "plant wheat", "Plant wheat")
        coordinator.beginDemonstration(100)
        coordinator.finishDemonstration(listOf(observation()))
        coordinator.confirmInferredSkill(
            goalPredicate = "Target plot becomes growing wheat",
            preconditions = listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
            steps = listOf(AbstractSkillStep(
                AbstractAction.APPLY_TO_TARGET,
                SemanticRole.EMPTY_PLOT,
                listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                SemanticRole.GROWING_WHEAT,
                "Observe growing wheat on the target plot"
            )),
            postconditions = listOf(SemanticPrecondition(SemanticRole.GROWING_WHEAT)),
            failureRecovery = "Ask for another demonstration when the result is uncertain.",
            nowMillis = 300
        )
    }

    @Test
    fun rejectsEvidenceForAnotherIntent() {
        val session = SemanticTeachingSession()
        session.requestDemonstration("plant-wheat", "plant wheat", "Plant wheat")
        session.beginObserving(100)

        var rejected = false
        try {
            session.finishObserving(listOf(observation().copy(intent = "harvest wheat")))
        } catch (_: IllegalArgumentException) {
            rejected = true
        }

        assertTrue(rejected)
        assertTrue(session.state is TeachingDialogueState.Observing)
    }

    @Test
    fun rejectsEvidenceCapturedBeforeDemonstrationStarted() {
        val session = SemanticTeachingSession()
        session.requestDemonstration("plant-wheat", "plant wheat", "Plant wheat")
        session.beginObserving(150)

        var rejected = false
        try {
            session.finishObserving(listOf(observation()))
        } catch (_: IllegalArgumentException) {
            rejected = true
        }

        assertTrue(rejected)
        assertTrue(session.state is TeachingDialogueState.Observing)
    }

    @Test
    fun rejectsSkillStepNotSupportedByDemonstrationEvidence() {
        val session = SemanticTeachingSession()
        session.requestDemonstration("plant-wheat", "plant wheat", "Plant wheat")
        session.beginObserving(100)
        session.finishObserving(listOf(observation()))

        var rejected = false
        try {
            session.confirmInferredSkill(
                goalPredicate = "Target plot becomes growing wheat",
                preconditions = listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                steps = listOf(AbstractSkillStep(
                    AbstractAction.SELECT_OPTION,
                    SemanticRole.EMPTY_PLOT,
                    listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                    SemanticRole.GROWING_WHEAT,
                    "Select wheat"
                )),
                postconditions = listOf(SemanticPrecondition(SemanticRole.GROWING_WHEAT)),
                failureRecovery = "Ask for another demonstration.",
                nowMillis = 300
            )
        } catch (_: IllegalArgumentException) {
            rejected = true
        }

        assertTrue(rejected)
        assertTrue(session.state is TeachingDialogueState.AwaitingInferenceConfirmation)
    }

    @Test
    fun rejectsEvidenceWithoutObservedTargetTransition() {
        val session = SemanticTeachingSession()
        session.requestDemonstration("plant-wheat", "plant wheat", "Plant wheat")
        session.beginObserving(100)
        val weakEvidence = observation().copy(
            before = SceneObservation("before", 100, emptyList()),
            after = SceneObservation("after", 200, emptyList())
        )
        session.finishObserving(listOf(weakEvidence))

        var rejected = false
        try {
            session.confirmInferredSkill(
                goalPredicate = "Target plot becomes growing wheat",
                preconditions = listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                steps = listOf(AbstractSkillStep(
                    AbstractAction.APPLY_TO_TARGET,
                    SemanticRole.EMPTY_PLOT,
                    listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                    SemanticRole.GROWING_WHEAT,
                    "Observe growing wheat"
                )),
                postconditions = listOf(SemanticPrecondition(SemanticRole.GROWING_WHEAT)),
                failureRecovery = "Ask for another demonstration.",
                nowMillis = 300
            )
        } catch (_: IllegalArgumentException) {
            rejected = true
        }

        assertTrue(rejected)
        assertTrue(session.state is TeachingDialogueState.AwaitingInferenceConfirmation)
    }

    @Test
    fun rejectsFutureEvidenceDuringSkillInference() {
        val session = SemanticTeachingSession()
        session.requestDemonstration("plant-wheat", "plant wheat", "Plant wheat")
        session.beginObserving(100)
        session.finishObserving(listOf(observation().copy(
            after = SceneObservation(
                "future", 500,
                listOf(SemanticEntity("plot", SemanticRole.GROWING_WHEAT, confidence = 0.95f))
            )
        )))

        var rejected = false
        try {
            session.confirmInferredSkill(
                goalPredicate = "Target plot becomes growing wheat",
                preconditions = listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                steps = listOf(AbstractSkillStep(
                    AbstractAction.APPLY_TO_TARGET,
                    SemanticRole.EMPTY_PLOT,
                    listOf(SemanticPrecondition(SemanticRole.EMPTY_PLOT)),
                    SemanticRole.GROWING_WHEAT,
                    "Observe growing wheat"
                )),
                postconditions = listOf(SemanticPrecondition(SemanticRole.GROWING_WHEAT)),
                failureRecovery = "Ask for another demonstration.",
                nowMillis = 300
            )
        } catch (_: IllegalArgumentException) {
            rejected = true
        }

        assertTrue(rejected)
        assertTrue(session.state is TeachingDialogueState.AwaitingInferenceConfirmation)
    }

    @Test
    fun targetlessStepRequiresExpectedUiStateToAppear() {
        val session = SemanticTeachingSession()
        session.requestDemonstration("open-seed-selector", "open seed selector", "Open seed selector")
        session.beginObserving(100)
        val noChange = DemonstrationObservation(
            intent = "open seed selector",
            before = SceneObservation("before", 100, emptyList()),
            after = SceneObservation("after", 200, emptyList()),
            actionMeaning = AbstractAction.OPEN_SELECTION,
            targetRole = null,
            expectedResultRole = SemanticRole.SEED_SELECTOR,
            causalEvidence = "No selector appeared.",
            confidence = 0.9f
        )
        session.finishObserving(listOf(noChange))

        var rejected = false
        try {
            session.confirmInferredSkill(
                goalPredicate = "Seed selector becomes visible",
                preconditions = emptyList(),
                steps = listOf(AbstractSkillStep(
                    AbstractAction.OPEN_SELECTION,
                    null,
                    emptyList(),
                    SemanticRole.SEED_SELECTOR,
                    "Seed selector is visible"
                )),
                postconditions = listOf(SemanticPrecondition(SemanticRole.SEED_SELECTOR)),
                failureRecovery = "Ask for another demonstration.",
                nowMillis = 300
            )
        } catch (_: IllegalArgumentException) {
            rejected = true
        }

        assertTrue(rejected)
        assertTrue(session.state is TeachingDialogueState.AwaitingInferenceConfirmation)
    }

    @Test
    fun savesSkillOnlyAfterSuccessfulVerification() {
        val repository = InMemoryRepository()
        val coordinator = coordinator(repository)
        teach(coordinator)

        val result = coordinator.verifyAndRemember(success = true, nowMillis = 400)

        assertTrue(result is TeachingDialogueState.Learned)
        assertEquals(1, repository.skills.size)
        assertTrue(repository.skills.getValue("plant-wheat").isVerified)
    }

    @Test
    fun doesNotPersistWhenPostconditionsFail() {
        val repository = InMemoryRepository()
        val coordinator = coordinator(repository)
        teach(coordinator)

        val result = coordinator.verifyAndRemember(success = false, nowMillis = 400)

        assertTrue(result is TeachingDialogueState.NeedsMoreTeaching)
        assertTrue(repository.skills.isEmpty())
    }

    @Test
    fun lookupReturnsOnlyVerifiedExactIntentMatches() {
        val repository = InMemoryRepository()
        val coordinator = coordinator(repository)
        teach(coordinator)
        coordinator.verifyAndRemember(success = true, nowMillis = 400)

        assertEquals("plant-wheat", coordinator.findLearnedSkill(" Plant Wheat ")?.id)
        assertNull(coordinator.findLearnedSkill("harvest wheat"))
    }
}
