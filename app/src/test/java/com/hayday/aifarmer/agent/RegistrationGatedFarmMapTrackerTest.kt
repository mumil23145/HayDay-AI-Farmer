package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.PlotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistrationGatedFarmMapTrackerTest {
    private fun plot(
        id: String,
        x: Float,
        y: Float,
        time: Long = 100L
    ) = FarmMapPlot(id, x, y, PlotState.GROWING_WHEAT, 0.95f, time)

    private fun registration(
        scale: Float = 1f,
        dx: Float = 0f,
        dy: Float = 0f,
        confidence: Float = 0.95f,
        stable: Boolean = true
    ) = ScaleTranslationRegistration(
        scale, dx, dy, confidence, 8, 9, stable
    )

    private fun previous() = FarmMapSnapshot(
        plots = listOf(plot("plot-7", 0.40f, 0.40f)),
        shopLandmarkSeen = false,
        updatedAtMillis = 100L
    )

    @Test
    fun appliesPanTransformBeforeAssociatingAndPreservesStableId() {
        val result = RegistrationGatedFarmMapTracker().update(
            previous(),
            listOf(plot("temporary-detection", 0.45f, 0.40f, 200L)),
            registration(dx = -0.05f),
            shopLandmarkSeen = false,
            capturedAtMillis = 200L
        )

        assertTrue(result is RegistrationGatedFarmMapTracker.Result.Accepted)
        val snapshot = (result as RegistrationGatedFarmMapTracker.Result.Accepted).snapshot
        assertEquals("plot-7", snapshot.plots.single().id)
        assertEquals(0.40f, snapshot.plots.single().centerX, 0.001f)
    }

    @Test
    fun refusesUnstableRegistrationWithoutProducingMap() {
        val result = RegistrationGatedFarmMapTracker().update(
            previous(),
            listOf(plot("new", 0.4f, 0.4f, 200L)),
            registration(stable = false),
            shopLandmarkSeen = false,
            capturedAtMillis = 200L
        )
        assertTrue(result is RegistrationGatedFarmMapTracker.Result.Rejected)
    }

    @Test
    fun refusesRegistrationBelowConfidenceThreshold() {
        val result = RegistrationGatedFarmMapTracker().update(
            previous(),
            listOf(plot("new", 0.4f, 0.4f, 200L)),
            registration(confidence = 0.45f),
            shopLandmarkSeen = false,
            capturedAtMillis = 200L
        )
        assertTrue(result is RegistrationGatedFarmMapTracker.Result.Rejected)
    }

    @Test
    fun refusesTransformedPlotOutsideSharedScene() {
        val result = RegistrationGatedFarmMapTracker().update(
            previous(),
            listOf(plot("new", 0.95f, 0.4f, 200L)),
            registration(dx = 0.10f),
            shopLandmarkSeen = false,
            capturedAtMillis = 200L
        )
        assertTrue(result is RegistrationGatedFarmMapTracker.Result.Rejected)
    }

    @Test
    fun rejectsInvalidRegistrationMetadata() {
        val result = RegistrationGatedFarmMapTracker().update(
            previous(),
            listOf(plot("new", 0.4f, 0.4f, 200L)),
            registration().copy(inlierCount = 10, totalMatches = 4),
            shopLandmarkSeen = false,
            capturedAtMillis = 200L
        )
        assertTrue(result is RegistrationGatedFarmMapTracker.Result.Rejected)
    }
}
