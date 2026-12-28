package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraExplorationPlannerTest {
    private fun coverage(
        zoom: Boolean = false,
        left: Boolean = false,
        right: Boolean = false,
        top: Boolean = false,
        bottom: Boolean = false,
        plots: Int = 1,
        shop: Boolean = true,
        landmarks: Int = 2
    ) = ViewportCoverage(zoom, left, right, top, bottom, plots, shop, landmarks)

    @Test
    fun refusesToMoveWithoutEnoughStableLandmarks() {
        val plan = CameraExplorationPlanner().next(coverage(landmarks = 1))
        assertEquals(CameraMove.HOLD, plan.move)
        assertFalse(plan.explorationComplete)
        assertEquals(0.0f, plan.confidence)
    }

    @Test
    fun zoomOutHasPriorityOverPanning() {
        val plan = CameraExplorationPlanner().next(coverage(zoom = true, left = true))
        assertEquals(CameraMove.ZOOM_OUT, plan.move)
        assertFalse(plan.explorationComplete)
    }

    @Test
    fun pansInDeterministicEdgePriority() {
        val planner = CameraExplorationPlanner()
        assertEquals(CameraMove.PAN_LEFT, planner.next(coverage(left = true, right = true)).move)
        assertEquals(CameraMove.PAN_RIGHT, planner.next(coverage(right = true, top = true)).move)
        assertEquals(CameraMove.PAN_UP, planner.next(coverage(top = true, bottom = true)).move)
        assertEquals(CameraMove.PAN_DOWN, planner.next(coverage(bottom = true)).move)
    }

    @Test
    fun completesOnlyWhenPlotsAndShopAreObserved() {
        val planner = CameraExplorationPlanner()
        val complete = planner.next(coverage(plots = 3, shop = true))
        assertEquals(CameraMove.HOLD, complete.move)
        assertTrue(complete.explorationComplete)

        val missingShop = planner.next(coverage(plots = 3, shop = false))
        assertFalse(missingShop.explorationComplete)

        val missingPlots = planner.next(coverage(plots = 0, shop = true))
        assertFalse(missingPlots.explorationComplete)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNonPositiveLandmarkThreshold() {
        CameraExplorationPlanner(minimumStableLandmarks = 0)
    }
}
