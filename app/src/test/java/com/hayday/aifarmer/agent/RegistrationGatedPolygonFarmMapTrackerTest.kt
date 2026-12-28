package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.PlotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistrationGatedPolygonFarmMapTrackerTest {
    private fun plot(
        id: String,
        x: Float,
        state: PlotState = PlotState.GROWING_WHEAT,
        seen: Long = 200L
    ) = FarmMapPlot(id, x, 0.30f, state, 0.95f, seen)

    private fun square(id: String, x: Float, y: Float = 0.25f, size: Float = 0.08f) =
        PlotPolygon(id, listOf(x to y, (x + size) to y, (x + size) to (y + size), x to (y + size)))

    private fun registration(
        scale: Float = 1f,
        dx: Float = 0f,
        confidence: Float = 0.95f,
        stable: Boolean = true
    ) = ScaleTranslationRegistration(scale, dx, 0f, confidence, 8, 9, stable)

    private fun previous() = FarmMapSnapshot(
        listOf(plot("plot-1", 0.30f, seen = 100L)),
        false,
        100L
    )

    @Test
    fun preservesStableIdAndUpdatesStateAfterRegisteredPan() {
        val result = RegistrationGatedPolygonFarmMapTracker().update(
            previous(),
            mapOf("plot-1" to square("old", 0.30f).vertices),
            listOf(plot("temporary", 0.35f, PlotState.RIPE_WHEAT)),
            listOf(square("current", 0.35f)),
            registration(dx = -0.05f),
            true,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Accepted)
        val snapshot = (result as RegistrationGatedPolygonFarmMapTracker.Result.Accepted).snapshot
        assertEquals(1, snapshot.plots.size)
        assertEquals("plot-1", snapshot.plots.single().id)
        assertEquals(PlotState.RIPE_WHEAT, snapshot.plots.single().state)
        // The frame center (0.35) is transformed back to shared-scene x=0.30.
        assertEquals(0.30f, snapshot.plots.single().centerX, 0.001f)
        assertTrue(snapshot.shopLandmarkSeen)
    }

    @Test
    fun assignsNewIdToUnmatchedPolygon() {
        val result = RegistrationGatedPolygonFarmMapTracker().update(
            previous(),
            mapOf("plot-1" to square("old", 0.30f).vertices),
            listOf(plot("temporary", 0.75f)),
            listOf(square("new", 0.75f)),
            registration(),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Accepted)
        val plots = (result as RegistrationGatedPolygonFarmMapTracker.Result.Accepted).snapshot.plots
        assertEquals(setOf("plot-1", "plot-2"), plots.map { it.id }.toSet())
    }

    @Test
    fun retainsBrieflyMissingPlot() {
        val result = RegistrationGatedPolygonFarmMapTracker(retentionMillis = 500L).update(
            previous(),
            mapOf("plot-1" to square("old", 0.30f).vertices),
            emptyList(),
            emptyList(),
            registration(),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Accepted)
        assertEquals("plot-1", (result as RegistrationGatedPolygonFarmMapTracker.Result.Accepted)
            .snapshot.plots.single().id)
    }


    @Test
    fun returnsUpdatedPolygonGeometryForEveryStableMapId() {
        val result = RegistrationGatedPolygonFarmMapTracker().update(
            previous(),
            mapOf("plot-1" to square("old", 0.30f).vertices),
            listOf(
                plot("matched", 0.35f, seen = 200L),
                plot("new", 0.75f, seen = 200L)
            ),
            listOf(square("matched", 0.35f), square("new", 0.75f)),
            registration(dx = -0.05f),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Accepted)
        val accepted = result as RegistrationGatedPolygonFarmMapTracker.Result.Accepted
        assertEquals(accepted.snapshot.plots.map { it.id }.toSet(), accepted.polygonsById.keys)
        assertEquals(2, accepted.polygonsById.size)
        assertEquals(0.30f, accepted.polygonsById.getValue("plot-1").first().first, 0.001f)
    }

    @Test
    fun retainsPolygonGeometryForTemporarilyMissingPlot() {
        val oldVertices = square("old", 0.30f).vertices
        val result = RegistrationGatedPolygonFarmMapTracker(retentionMillis = 500L).update(
            previous(),
            mapOf("plot-1" to oldVertices),
            emptyList(),
            emptyList(),
            registration(),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Accepted)
        val accepted = result as RegistrationGatedPolygonFarmMapTracker.Result.Accepted
        assertEquals(oldVertices, accepted.polygonsById.getValue("plot-1"))
    }


    @Test
    fun initializesStableIdsAndGeometryFromAnEmptyMap() {
        val result = RegistrationGatedPolygonFarmMapTracker().update(
            FarmMapSnapshot(emptyList(), false, 100L),
            emptyMap(),
            listOf(plot("temporary-a", 0.20f), plot("temporary-b", 0.70f)),
            listOf(square("a", 0.20f), square("b", 0.70f)),
            registration(),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Accepted)
        val accepted = result as RegistrationGatedPolygonFarmMapTracker.Result.Accepted
        assertEquals(setOf("plot-1", "plot-2"), accepted.snapshot.plots.map { it.id }.toSet())
        assertEquals(accepted.snapshot.plots.map { it.id }.toSet(), accepted.polygonsById.keys)
        assertTrue(accepted.snapshot.isStructurallyValid())
    }

    @Test
    fun removesExpiredPlotAndItsPolygonGeometryTogether() {
        val oldVertices = square("old", 0.30f).vertices
        val result = RegistrationGatedPolygonFarmMapTracker(retentionMillis = 50L).update(
            previous(),
            mapOf("plot-1" to oldVertices),
            emptyList(),
            emptyList(),
            registration(),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Accepted)
        val accepted = result as RegistrationGatedPolygonFarmMapTracker.Result.Accepted
        assertTrue(accepted.snapshot.plots.isEmpty())
        assertTrue(accepted.polygonsById.isEmpty())
        assertTrue(accepted.snapshot.isStructurallyValid())
    }

    @Test
    fun rejectsCaptureTimestampBeforePreviousSnapshot() {
        val result = RegistrationGatedPolygonFarmMapTracker().update(
            previous(),
            mapOf("plot-1" to square("old", 0.30f).vertices),
            emptyList(),
            emptyList(),
            registration(),
            false,
            99L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Rejected)
    }

    @Test
    fun rejectsUnstableRegistrationWithoutChangingMap() {
        val result = RegistrationGatedPolygonFarmMapTracker().update(
            previous(),
            mapOf("plot-1" to square("old", 0.30f).vertices),
            listOf(plot("temp", 0.30f)),
            listOf(square("new", 0.30f)),
            registration(stable = false),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Rejected)
    }

    @Test
    fun rejectsLowConfidenceRegistration() {
        val result = RegistrationGatedPolygonFarmMapTracker().update(
            previous(),
            mapOf("plot-1" to square("old", 0.30f).vertices),
            listOf(plot("temp", 0.30f)),
            listOf(square("new", 0.30f)),
            registration(confidence = 0.4f),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Rejected)
    }

    @Test
    fun rejectsMissingPreviousPolygonGeometry() {
        val result = RegistrationGatedPolygonFarmMapTracker().update(
            previous(),
            emptyMap(),
            emptyList(),
            emptyList(),
            registration(),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Rejected)
    }

    @Test
    fun rejectsAmbiguousOverlappingPolygonCandidates() {
        val old = square("plot-1", 0.30f)
        val result = RegistrationGatedPolygonFarmMapTracker().update(
            previous(),
            mapOf("plot-1" to old.vertices),
            listOf(plot("a", 0.30f), plot("b", 0.30f)),
            listOf(square("a", 0.30f), square("b", 0.30f)),
            registration(),
            false,
            200L
        )
        assertTrue(result is RegistrationGatedPolygonFarmMapTracker.Result.Rejected)
    }
}
