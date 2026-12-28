package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.PlotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmMapMergerTest {
    private fun plot(
        id: String,
        x: Float,
        y: Float = 0.5f,
        state: PlotState = PlotState.EMPTY_PLOT,
        confidence: Float = 0.9f,
        seen: Long = 1_000L
    ) = FarmMapPlot(id, x, y, state, confidence, seen)

    @Test
    fun nearbyDetectionKeepsExistingPlotIdentityAndUpdatesState() {
        val previous = FarmMapSnapshot(listOf(plot("plot-4", 0.2f)), false, 1_000L)
        val observed = plot("temporary", 0.21f, state = PlotState.RIPE_WHEAT, seen = 2_000L)

        val result = FarmMapMerger().merge(previous, listOf(observed), true, 2_000L)

        assertEquals(1, result.plots.size)
        assertEquals("plot-4", result.plots.single().id)
        assertEquals(PlotState.RIPE_WHEAT, result.plots.single().state)
        assertTrue(result.shopLandmarkSeen)
    }

    @Test
    fun onePreviousPlotCannotMatchTwoNewDetections() {
        val previous = FarmMapSnapshot(listOf(plot("plot-1", 0.2f)), false, 1_000L)
        val observed = listOf(plot("a", 0.2f, seen = 2_000L), plot("b", 0.205f, seen = 2_000L))

        val result = FarmMapMerger().merge(previous, observed, false, 2_000L)

        assertEquals(2, result.plots.size)
        assertEquals(2, result.plots.map { it.id }.distinct().size)
        assertTrue(result.plots.any { it.id == "plot-1" })
    }

    @Test
    fun unmatchedRecentPlotsAreRetainedAndExpiredPlotsAreRemoved() {
        val previous = FarmMapSnapshot(
            listOf(plot("plot-1", 0.1f, seen = 1_000L), plot("plot-2", 0.8f, seen = 1_000L)),
            false,
            1_000L
        )

        val result = FarmMapMerger(retentionMillis = 500L)
            .merge(previous, emptyList(), false, 1_600L)

        assertEquals(listOf("plot-1", "plot-2").filter { it == "never" }, result.plots.map { it.id })
        assertTrue(result.plots.isEmpty())
    }

    @Test
    fun newPlotGetsUniqueGeneratedId() {
        val previous = FarmMapSnapshot(listOf(plot("plot-1", 0.1f)), false, 1_000L)
        val result = FarmMapMerger().merge(
            previous,
            listOf(plot("temp", 0.8f, seen = 2_000L)),
            false,
            2_000L
        )
        assertEquals(setOf("plot-1", "plot-2"), result.plots.map { it.id }.toSet())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsObservationWithInvalidCoordinates() {
        FarmMapMerger().merge(
            FarmMapSnapshot(emptyList(), false, 1_000L),
            listOf(plot("bad", 1.2f, seen = 2_000L)),
            false,
            2_000L
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTimeGoingBackwards() {
        FarmMapMerger().merge(
            FarmMapSnapshot(emptyList(), false, 2_000L),
            emptyList(),
            false,
            1_000L
        )
    }
}
