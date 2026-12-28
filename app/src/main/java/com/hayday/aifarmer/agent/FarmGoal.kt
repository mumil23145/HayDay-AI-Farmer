package com.hayday.aifarmer.agent

/** User-selected objective. The engine never invents or changes the user's goal. */
enum class FarmGoal {
    HARVEST_RIPE_WHEAT,
    PLANT_EMPTY_PLOTS_WITH_WHEAT,
    HARVEST_THEN_PLANT
}

enum class FarmAction {
    HARVEST_RIPE_PLOTS,
    PLANT_WHEAT_IN_EMPTY_PLOTS,
    WAIT_FOR_GROWTH,
    REQUEST_BETTER_VIEW,
    NO_ACTION
}

data class FarmObservation(
    val plots: List<com.hayday.aifarmer.vision.DetectedPlot>,
    val capturedAtMillis: Long,
    val frameWidth: Int,
    val frameHeight: Int
)

data class PlannedStep(
    val action: FarmAction,
    val plotCount: Int,
    val explanation: String
)

data class FarmDecision(
    val goal: FarmGoal,
    val steps: List<PlannedStep>,
    val requiresHumanReview: Boolean,
    val summary: String
)
