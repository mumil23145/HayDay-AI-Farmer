package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.PlotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmMapObservationAssemblerTest {
    private val assembler = FarmMapObservationAssembler()
    private val polygon = listOf(10f to 10f, 30f to 10f, 30f to 30f, 10f to 30f)

    private fun snapshot() = FarmMapSnapshot(
        plots = listOf(
            FarmMapPlot("plot-1", 0.2f, 0.3f, PlotState.RIPE_WHEAT, 0.94f, 1_000L),
            FarmMapPlot("plot-2", 0.5f, 0.6f, PlotState.EMPTY_PLOT, 0.91f, 1_000L)
        ),
        shopLandmarkSeen = false,
        updatedAtMillis = 1_000L
    )

    @Test
    fun assemblesTrackedStatesWithCurrentPixelGeometry() {
        val result = assembler.assemble(
            snapshot(),
            mapOf("plot-1" to polygon, "plot-2" to polygon),
            1_200L, 100, 100
        )
        assertTrue(result is FarmMapObservationAssembler.Result.Ready)
        val observation = (result as FarmMapObservationAssembler.Result.Ready).observation
        assertEquals(2, observation.plots.size)
        assertEquals(PlotState.RIPE_WHEAT, observation.plots[0].state)
        assertEquals(polygon, observation.plots[0].polygon)
    }

    @Test
    fun rejectsMissingGeometryInsteadOfInventingPolygonFromMapCenter() {
        val result = assembler.assemble(
            snapshot(), mapOf("plot-1" to polygon), 1_200L, 100, 100
        )
        assertTrue(result is FarmMapObservationAssembler.Result.Rejected)
    }

    @Test
    fun rejectsStaleMap() {
        val result = assembler.assemble(
            snapshot(),
            mapOf("plot-1" to polygon, "plot-2" to polygon),
            4_000L, 100, 100
        )
        assertTrue(result is FarmMapObservationAssembler.Result.Rejected)
    }

    @Test
    fun rejectsStaleIndividualPlotEvenWhenSnapshotIsFresh() {
        val staleSnapshot = snapshot().copy(
            updatedAtMillis = 3_000L,
            plots = snapshot().plots.mapIndexed { index, plot ->
                plot.copy(lastSeenMillis = if (index == 1) 900L else 3_000L)
            }
        )
        val result = assembler.assemble(
            staleSnapshot,
            mapOf("plot-1" to polygon, "plot-2" to polygon),
            3_200L, 100, 100
        )
        assertTrue(result is FarmMapObservationAssembler.Result.Rejected)
    }

    @Test
    fun rejectsInvalidPixelGeometry() {
        val invalid = listOf(10f to 10f, 120f to 10f, 30f to 30f)
        val result = assembler.assemble(
            snapshot(),
            mapOf("plot-1" to invalid, "plot-2" to polygon),
            1_200L, 100, 100
        )
        assertTrue(result is FarmMapObservationAssembler.Result.Rejected)
    }

    @Test
    fun rejectsGeometryForUnknownOrMissingIds() {
        val result = assembler.assemble(
            snapshot(),
            mapOf("plot-1" to polygon, "plot-3" to polygon),
            1_200L, 100, 100
        )
        assertTrue(result is FarmMapObservationAssembler.Result.Rejected)
    }
}
