package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.PlotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FarmMapTest {
    private fun plot(
        id: String = "plot-1",
        x: Float = 0.25f,
        y: Float = 0.75f,
        confidence: Float = 0.95f,
        seen: Long = 900L
    ) = FarmMapPlot(id, x, y, PlotState.EMPTY_PLOT, confidence, seen)

    @Test
    fun validSnapshotPassesValidation() {
        val snapshot = FarmMapSnapshot(listOf(plot()), true, 1_000L)
        assertTrue(snapshot.isStructurallyValid())
        assertEquals(emptyList<String>(), snapshot.validationErrors())
    }

    @Test
    fun duplicateAndBlankIdsAreRejected() {
        val snapshot = FarmMapSnapshot(
            listOf(plot(id = "same"), plot(id = "same"), plot(id = " ")),
            false,
            1_000L
        )
        val errors = snapshot.validationErrors()
        assertTrue(errors.any { it.contains("non-blank id") })
        assertTrue(errors.any { it.contains("unique") })
    }

    @Test
    fun outOfRangeCoordinatesAndConfidenceAreRejected() {
        val snapshot = FarmMapSnapshot(
            listOf(plot(x = 1.2f, y = -0.1f, confidence = 1.1f)),
            false,
            1_000L
        )
        val errors = snapshot.validationErrors()
        assertTrue(errors.any { it.contains("centerX") })
        assertTrue(errors.any { it.contains("centerY") })
        assertTrue(errors.any { it.contains("confidence") })
    }

    @Test
    fun futurePlotTimestampIsRejected() {
        val snapshot = FarmMapSnapshot(listOf(plot(seen = 1_001L)), false, 1_000L)
        assertFalse(snapshot.isStructurallyValid())
    }

    @Test
    fun freshnessRejectsFutureAndExpiredSnapshots() {
        val snapshot = FarmMapSnapshot(listOf(plot()), false, 1_000L)
        assertTrue(snapshot.isFresh(1_500L))
        assertFalse(snapshot.isFresh(999L))
        assertFalse(snapshot.isFresh(7_000L))
    }
}
