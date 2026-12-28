package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.DetectedPlot
import com.hayday.aifarmer.vision.PlotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmDecisionEngineTest {
    private fun detected(state: PlotState, confidence: Float = 0.95f) =
        DetectedPlot(
            polygon = listOf(0.1f to 0.1f, 0.2f to 0.1f, 0.2f to 0.2f, 0.1f to 0.2f),
            state = state,
            confidence = confidence
        )

    private fun observation(vararg plots: DetectedPlot, capturedAt: Long = 1_000L) =
        FarmObservation(plots.toList(), capturedAt, 1_000, 1_000)

    @Test
    fun harvestGoalTargetsOnlyRipeWheatAndLeavesGrowingFieldsAlone() {
        val decision = FarmDecisionEngine().decide(
            FarmGoal.HARVEST_RIPE_WHEAT,
            observation(
                detected(PlotState.RIPE_WHEAT),
                detected(PlotState.GROWING_WHEAT),
                detected(PlotState.EMPTY_PLOT)
            ),
            1_100L
        )

        assertTrue(decision.requiresHumanReview)
        assertEquals(1, decision.steps.count { it.action == FarmAction.HARVEST_RIPE_PLOTS })
        assertEquals(1, decision.steps.single { it.action == FarmAction.HARVEST_RIPE_PLOTS }.plotCount)
        assertEquals(1, decision.steps.single { it.action == FarmAction.WAIT_FOR_GROWTH }.plotCount)
    }

    @Test
    fun harvestThenPlantOrdersHarvestBeforePlanting() {
        val decision = FarmDecisionEngine().decide(
            FarmGoal.HARVEST_THEN_PLANT,
            observation(
                detected(PlotState.RIPE_WHEAT),
                detected(PlotState.EMPTY_PLOT)
            ),
            1_100L
        )

        assertEquals(
            listOf(FarmAction.HARVEST_RIPE_PLOTS, FarmAction.PLANT_WHEAT_IN_EMPTY_PLOTS),
            decision.steps.map { it.action }
        )
    }

    @Test
    fun refusesStaleOrLowConfidenceObservations() {
        val engine = FarmDecisionEngine()
        val stale = engine.decide(
            FarmGoal.HARVEST_RIPE_WHEAT,
            observation(detected(PlotState.RIPE_WHEAT), capturedAt = 1_000L),
            4_000L
        )
        assertTrue(stale.requiresHumanReview)
        assertEquals(FarmAction.REQUEST_BETTER_VIEW, stale.steps.single().action)

        val uncertain = engine.decide(
            FarmGoal.HARVEST_RIPE_WHEAT,
            observation(detected(PlotState.RIPE_WHEAT, confidence = 0.3f)),
            1_100L
        )
        assertTrue(uncertain.requiresHumanReview)
        assertEquals(FarmAction.REQUEST_BETTER_VIEW, uncertain.steps.single().action)
    }

    @Test
    fun doesNotTreatNonPlotOrUnknownAsPlantableFields() {
        val decision = FarmDecisionEngine().decide(
            FarmGoal.PLANT_EMPTY_PLOTS_WITH_WHEAT,
            observation(
                detected(PlotState.NON_PLOT),
                detected(PlotState.UNKNOWN)
            ),
            1_100L
        )

        assertTrue(decision.requiresHumanReview)
        assertEquals(FarmAction.REQUEST_BETTER_VIEW, decision.steps.single().action)
    }
}

