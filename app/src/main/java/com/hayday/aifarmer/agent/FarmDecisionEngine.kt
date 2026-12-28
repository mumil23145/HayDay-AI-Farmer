package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.PlotState

/**
 * Converts a fresh vision observation into a transparent plan.
 *
 * This class does not tap, swipe, or control the game. It deliberately refuses
 * to plan from stale, empty, or low-confidence observations.
 */
class FarmDecisionEngine(
    private val minimumConfidence: Float = 0.75f,
    private val maximumObservationAgeMillis: Long = 2_000L
) {
    init {
        require(minimumConfidence.isFinite() && minimumConfidence in 0f..1f) {
            "minimumConfidence must be between 0 and 1."
        }
        require(maximumObservationAgeMillis >= 0L) {
            "maximumObservationAgeMillis must not be negative."
        }
    }

    fun decide(
        goal: FarmGoal,
        observation: FarmObservation,
        nowMillis: Long
    ): FarmDecision {
        val age = nowMillis - observation.capturedAtMillis
        if (observation.frameWidth <= 0 || observation.frameHeight <= 0 ||
            age < 0 || age > maximumObservationAgeMillis
        ) {
            return review(goal, "The screen observation is missing, invalid, or stale. Capture a fresh frame.")
        }

        val usable = observation.plots.filter {
            it.state in setOf(PlotState.EMPTY_PLOT, PlotState.GROWING_WHEAT, PlotState.RIPE_WHEAT) &&
                it.confidence.isFinite() && it.confidence >= minimumConfidence &&
                it.polygon.size >= 3 &&
                it.polygon.all { point ->
                    point.first.isFinite() && point.second.isFinite() &&
                        point.first in 0f..observation.frameWidth.toFloat() &&
                        point.second in 0f..observation.frameHeight.toFloat()
                }
        }
        if (usable.isEmpty()) {
            return review(goal, "No reliable field detections are available. Do not act on this frame.")
        }

        val ripe = usable.count { it.state == PlotState.RIPE_WHEAT }
        val empty = usable.count { it.state == PlotState.EMPTY_PLOT }
        val growing = usable.count { it.state == PlotState.GROWING_WHEAT }

        val steps = mutableListOf<PlannedStep>()
        when (goal) {
            FarmGoal.HARVEST_RIPE_WHEAT -> {
                if (ripe > 0) steps += PlannedStep(
                    FarmAction.HARVEST_RIPE_PLOTS, ripe,
                    "Harvest only fields classified as ripe wheat."
                )
            }
            FarmGoal.PLANT_EMPTY_PLOTS_WITH_WHEAT -> {
                if (empty > 0) steps += PlannedStep(
                    FarmAction.PLANT_WHEAT_IN_EMPTY_PLOTS, empty,
                    "Plant wheat only in fields classified as empty."
                )
            }
            FarmGoal.HARVEST_THEN_PLANT -> {
                if (ripe > 0) steps += PlannedStep(
                    FarmAction.HARVEST_RIPE_PLOTS, ripe,
                    "Harvest ripe fields before planting."
                )
                if (empty > 0) steps += PlannedStep(
                    FarmAction.PLANT_WHEAT_IN_EMPTY_PLOTS, empty,
                    "Plant wheat in empty fields after harvest."
                )
            }
        }

        if (growing > 0) steps += PlannedStep(
            FarmAction.WAIT_FOR_GROWTH, growing,
            "Leave growing wheat untouched."
        )
        if (steps.isEmpty()) steps += PlannedStep(
            FarmAction.NO_ACTION, 0,
            "No field currently matches the selected objective."
        )

        val summary = "Reliable fields: ${usable.size} • ripe: $ripe • empty: $empty • growing: $growing"
        return FarmDecision(goal, steps, true, summary)
    }

    private fun review(goal: FarmGoal, reason: String) = FarmDecision(
        goal = goal,
        steps = listOf(PlannedStep(FarmAction.REQUEST_BETTER_VIEW, 0, reason)),
        requiresHumanReview = true,
        summary = reason
    )
}
