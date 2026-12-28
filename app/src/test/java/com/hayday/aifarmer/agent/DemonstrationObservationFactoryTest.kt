package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DemonstrationObservationFactoryTest {
    private fun scene(id: String, time: Long, role: SemanticRole) = SceneObservation(
        id, time, listOf(SemanticEntity("plot-1", role, confidence = 0.95f))
    )

    @Test
    fun createsEvidenceFromOneObservedPlotTransition() {
        val result = DemonstrationObservationFactory.create(
            intent = "plant wheat",
            before = scene("before", 100, SemanticRole.EMPTY_PLOT),
            after = scene("after", 200, SemanticRole.GROWING_WHEAT),
            actionMeaning = AbstractAction.APPLY_TO_TARGET,
            targetRole = SemanticRole.EMPTY_PLOT,
            expectedResultRole = SemanticRole.GROWING_WHEAT,
            causalEvidence = "User marked the planting action."
        )

        assertEquals(AbstractAction.APPLY_TO_TARGET, result?.actionMeaning)
        assertEquals(SemanticRole.EMPTY_PLOT, result?.targetRole)
        assertEquals(SemanticRole.GROWING_WHEAT, result?.expectedResultRole)
    }

    @Test
    fun rejectsWhenNoMatchingSemanticTransitionExists() {
        val result = DemonstrationObservationFactory.create(
            intent = "plant wheat",
            before = scene("before", 100, SemanticRole.EMPTY_PLOT),
            after = scene("after", 200, SemanticRole.EMPTY_PLOT),
            actionMeaning = AbstractAction.APPLY_TO_TARGET,
            targetRole = SemanticRole.EMPTY_PLOT,
            expectedResultRole = SemanticRole.GROWING_WHEAT,
            causalEvidence = "User marked the planting action."
        )

        assertNull(result)
    }

    @Test
    fun rejectsAmbiguousMultiplePlotTransitions() {
        val before = SceneObservation(
            "before", 100,
            listOf(
                SemanticEntity("plot-1", SemanticRole.EMPTY_PLOT, confidence = 0.95f),
                SemanticEntity("plot-2", SemanticRole.EMPTY_PLOT, confidence = 0.96f)
            )
        )
        val after = SceneObservation(
            "after", 200,
            listOf(
                SemanticEntity("plot-1", SemanticRole.GROWING_WHEAT, confidence = 0.95f),
                SemanticEntity("plot-2", SemanticRole.GROWING_WHEAT, confidence = 0.96f)
            )
        )

        assertNull(DemonstrationObservationFactory.create(
            intent = "plant wheat",
            before = before,
            after = after,
            actionMeaning = AbstractAction.APPLY_TO_TARGET,
            targetRole = SemanticRole.EMPTY_PLOT,
            expectedResultRole = SemanticRole.GROWING_WHEAT,
            causalEvidence = "User marked the planting action."
        ))
    }

    @Test
    fun targetlessActionRequiresNewlyVisibleUiEntity() {
        val before = SceneObservation("before", 100, emptyList())
        val after = SceneObservation(
            "after", 200,
            listOf(SemanticEntity("selector-1", SemanticRole.SEED_SELECTOR, confidence = 0.9f))
        )

        val result = DemonstrationObservationFactory.create(
            intent = "open seed selector",
            before = before,
            after = after,
            actionMeaning = AbstractAction.OPEN_SELECTION,
            targetRole = null,
            expectedResultRole = SemanticRole.SEED_SELECTOR,
            causalEvidence = "User marked opening the selector."
        )

        assertEquals(SemanticRole.SEED_SELECTOR, result?.expectedResultRole)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsFutureBeforeAfterOrdering() {
        DemonstrationObservationFactory.create(
            intent = "plant wheat",
            before = scene("before", 300, SemanticRole.EMPTY_PLOT),
            after = scene("after", 200, SemanticRole.GROWING_WHEAT),
            actionMeaning = AbstractAction.APPLY_TO_TARGET,
            targetRole = SemanticRole.EMPTY_PLOT,
            expectedResultRole = SemanticRole.GROWING_WHEAT,
            causalEvidence = "User marked the planting action."
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsUnknownActionMeaning() {
        DemonstrationObservationFactory.create(
            intent = "plant wheat",
            before = scene("before", 100, SemanticRole.EMPTY_PLOT),
            after = scene("after", 200, SemanticRole.GROWING_WHEAT),
            actionMeaning = AbstractAction.UNKNOWN,
            targetRole = SemanticRole.EMPTY_PLOT,
            expectedResultRole = SemanticRole.GROWING_WHEAT,
            causalEvidence = "User marked an action."
        )
    }
}
