package com.hayday.aifarmer.vision

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlotStateStabilizerTest {
    @Test
    fun requiresConsecutiveEvidenceBeforeChangingState() {
        val stabilizer = PlotStateStabilizer(requiredConsecutiveFrames = 2)

        val first = stabilizer.update("plot-1", PlotState.EMPTY_PLOT, 0.9f, 100L)
        assertEquals(PlotState.UNKNOWN, first.state)
        assertTrue(first.needsMoreEvidence)

        val second = stabilizer.update("plot-1", PlotState.EMPTY_PLOT, 0.95f, 200L)
        assertEquals(PlotState.EMPTY_PLOT, second.state)
        assertTrue(second.transitionConfirmed)

        val transitionFirst = stabilizer.update("plot-1", PlotState.RIPE_WHEAT, 0.92f, 300L)
        assertEquals(PlotState.EMPTY_PLOT, transitionFirst.state)
        assertFalse(transitionFirst.transitionConfirmed)

        val transitionSecond = stabilizer.update("plot-1", PlotState.RIPE_WHEAT, 0.94f, 400L)
        assertEquals(PlotState.RIPE_WHEAT, transitionSecond.state)
        assertTrue(transitionSecond.transitionConfirmed)
    }

    @Test
    fun lowConfidenceFrameDoesNotChangeStableStateAndBreaksSequence() {
        val stabilizer = PlotStateStabilizer(requiredConsecutiveFrames = 2)
        stabilizer.update("plot-1", PlotState.EMPTY_PLOT, 0.9f, 100L)
        stabilizer.update("plot-1", PlotState.EMPTY_PLOT, 0.9f, 200L)

        stabilizer.update("plot-1", PlotState.RIPE_WHEAT, 0.9f, 300L)
        val uncertain = stabilizer.update("plot-1", PlotState.RIPE_WHEAT, 0.4f, 400L)
        assertEquals(PlotState.EMPTY_PLOT, uncertain.state)

        val restarted = stabilizer.update("plot-1", PlotState.RIPE_WHEAT, 0.9f, 500L)
        assertEquals(PlotState.EMPTY_PLOT, restarted.state)
        assertFalse(restarted.transitionConfirmed)
    }

    @Test
    fun staleTrackReturnsToUnknownAfterLongGap() {
        val stabilizer = PlotStateStabilizer(requiredConsecutiveFrames = 1, maximumGapMillis = 500L)
        val initial = stabilizer.update("plot-1", PlotState.GROWING_WHEAT, 0.9f, 100L)
        assertEquals(PlotState.GROWING_WHEAT, initial.state)

        val stale = stabilizer.update("plot-1", PlotState.UNKNOWN, 0.9f, 700L)
        assertEquals(PlotState.UNKNOWN, stale.state)
        assertTrue(stale.needsMoreEvidence)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOutOfOrderObservations() {
        val stabilizer = PlotStateStabilizer()
        stabilizer.update("plot-1", PlotState.EMPTY_PLOT, 0.9f, 200L)
        stabilizer.update("plot-1", PlotState.EMPTY_PLOT, 0.9f, 100L)
    }
}
