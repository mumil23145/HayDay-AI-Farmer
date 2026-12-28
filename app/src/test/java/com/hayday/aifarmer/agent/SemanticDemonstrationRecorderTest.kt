package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticDemonstrationRecorderTest {
    private fun transition(afterRole: SemanticRole = SemanticRole.GROWING_WHEAT) =
        MarkedSceneTransition(
            intent = "plant wheat",
            before = SceneObservation(
                "before", 100,
                listOf(SemanticEntity("plot-1", SemanticRole.EMPTY_PLOT, confidence = 0.95f))
            ),
            after = SceneObservation(
                "after", 200,
                listOf(SemanticEntity("plot-1", afterRole, confidence = 0.96f))
            ),
            actionMeaning = AbstractAction.APPLY_TO_TARGET,
            targetRole = SemanticRole.EMPTY_PLOT,
            expectedResultRole = SemanticRole.GROWING_WHEAT,
            actionMarker = "User marked the planting action."
        )

    @Test
    fun buildsEvidenceFromMarkedVisibleTransition() {
        val evidence = SemanticDemonstrationRecorder().buildEvidence(listOf(transition()))

        assertEquals(1, evidence.size)
        assertEquals("plant wheat", evidence.single().intent)
        assertEquals(AbstractAction.APPLY_TO_TARGET, evidence.single().actionMeaning)
    }

    @Test
    fun discardsTransitionWithoutExpectedVisibleOutcome() {
        val evidence = SemanticDemonstrationRecorder().buildEvidence(
            listOf(transition(SemanticRole.EMPTY_PLOT))
        )

        assertTrue(evidence.isEmpty())
    }

    @Test
    fun keepsOnlyUnambiguousTransitions() {
        val evidence = SemanticDemonstrationRecorder().buildEvidence(
            listOf(transition(), transition(SemanticRole.EMPTY_PLOT))
        )

        assertEquals(1, evidence.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun requiresAtLeastOneMarkedTransition() {
        SemanticDemonstrationRecorder().buildEvidence(emptyList())
    }
}
