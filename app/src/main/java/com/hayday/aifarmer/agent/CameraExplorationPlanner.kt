package com.hayday.aifarmer.agent

/**
 * Plans camera exploration from visual coverage, never from user-entered plot
 * coordinates. A future visual landmark tracker supplies the coverage values.
 *
 * This planner emits proposals only; it does not perform gestures.
 */
enum class CameraMove { ZOOM_OUT, PAN_LEFT, PAN_RIGHT, PAN_UP, PAN_DOWN, HOLD }

data class ViewportCoverage(
    val zoomOutAvailable: Boolean,
    val leftEdgeUnexplored: Boolean,
    val rightEdgeUnexplored: Boolean,
    val topEdgeUnexplored: Boolean,
    val bottomEdgeUnexplored: Boolean,
    val visiblePlotCount: Int,
    val visibleShopLandmark: Boolean,
    val stableLandmarks: Int
)

data class CameraPlan(
    val move: CameraMove,
    val reason: String,
    val confidence: Float,
    val explorationComplete: Boolean
)

class CameraExplorationPlanner(
    private val minimumStableLandmarks: Int = 2
) {
    init {
        require(minimumStableLandmarks > 0) { "minimumStableLandmarks must be positive." }
    }

    fun next(coverage: ViewportCoverage): CameraPlan {
        if (coverage.stableLandmarks < minimumStableLandmarks) {
            return CameraPlan(
                CameraMove.HOLD,
                "Not enough stable visual landmarks to move the camera safely.",
                0.0f,
                false
            )
        }

        if (coverage.zoomOutAvailable) {
            return CameraPlan(
                CameraMove.ZOOM_OUT,
                "Zoom out to increase farm coverage before panning.",
                0.85f,
                false
            )
        }

        if (coverage.leftEdgeUnexplored) return plan(CameraMove.PAN_LEFT, "Explore the left edge.")
        if (coverage.rightEdgeUnexplored) return plan(CameraMove.PAN_RIGHT, "Explore the right edge.")
        if (coverage.topEdgeUnexplored) return plan(CameraMove.PAN_UP, "Explore the upper edge.")
        if (coverage.bottomEdgeUnexplored) return plan(CameraMove.PAN_DOWN, "Explore the lower edge.")

        val complete = coverage.visiblePlotCount > 0 && coverage.visibleShopLandmark
        return CameraPlan(
            CameraMove.HOLD,
            if (complete) "Visible plot area and shop landmark have been observed."
            else "Keep observing: plots or the shop landmark are still missing.",
            if (complete) 0.9f else 0.4f,
            complete
        )
    }

    private fun plan(move: CameraMove, reason: String) =
        CameraPlan(move, reason, 0.7f, false)
}
