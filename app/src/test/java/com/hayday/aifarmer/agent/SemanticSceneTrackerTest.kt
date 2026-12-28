package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticSceneTrackerTest {
    private fun entity(
        frameId: String,
        role: SemanticRole,
        region: NormalizedRegion
    ) = SemanticEntity(frameId, role, observedRegion = region, confidence = 0.95f)

    private fun scene(time: Long, vararg entities: SemanticEntity) =
        SceneObservation("frame-$time", time, entities.toList())

    @Test
    fun keepsIdentityWhenPlotMovesSlightlyAndChangesToGrowingWheat() {
        val tracker = SemanticSceneTracker()
        val first = tracker.update(
            scene(100, entity("detection-1", SemanticRole.EMPTY_PLOT,
                NormalizedRegion(0.10f, 0.20f, 0.22f, 0.34f)))
        )
        val second = tracker.update(
            scene(300, entity("detection-9", SemanticRole.GROWING_WHEAT,
                NormalizedRegion(0.11f, 0.205f, 0.23f, 0.345f)))
        )

        assertEquals(first.entities.single().id, second.entities.single().id)
        assertEquals(SemanticRole.GROWING_WHEAT, second.entities.single().role)
    }

    @Test
    fun keepsIdentityWhenRipePlotIsHarvestedAndBecomesEmpty() {
        val tracker = SemanticSceneTracker()
        val ripe = tracker.update(
            scene(100, entity("detection-ripe", SemanticRole.HARVEST_READY_PLOT,
                NormalizedRegion(0.10f, 0.20f, 0.22f, 0.34f)))
        )
        val empty = tracker.update(
            scene(300, entity("detection-empty", SemanticRole.EMPTY_PLOT,
                NormalizedRegion(0.11f, 0.205f, 0.23f, 0.345f)))
        )

        assertEquals(ripe.entities.single().id, empty.entities.single().id)
        assertEquals(SemanticRole.EMPTY_PLOT, empty.entities.single().role)
    }

    @Test
    fun assignsDifferentIdsToSeparatePlots() {
        val tracker = SemanticSceneTracker()
        val tracked = tracker.update(
            scene(
                100,
                entity("left", SemanticRole.EMPTY_PLOT,
                    NormalizedRegion(0.05f, 0.2f, 0.16f, 0.32f)),
                entity("right", SemanticRole.EMPTY_PLOT,
                    NormalizedRegion(0.70f, 0.2f, 0.81f, 0.32f))
            )
        )

        assertEquals(2, tracked.entities.map { it.id }.distinct().size)
    }

    @Test
    fun doesNotAssociateIncompatibleSemanticRoles() {
        val tracker = SemanticSceneTracker()
        val first = tracker.update(
            scene(100, entity("button", SemanticRole.SEED_SELECTOR,
                NormalizedRegion(0.2f, 0.2f, 0.4f, 0.4f)))
        )
        val second = tracker.update(
            scene(200, entity("plot", SemanticRole.EMPTY_PLOT,
                NormalizedRegion(0.2f, 0.2f, 0.4f, 0.4f)))
        )

        assertNotEquals(first.entities.single().id, second.entities.single().id)
    }

    @Test
    fun expiresTracksAfterConfiguredTimeGap() {
        val tracker = SemanticSceneTracker(maximumGapMillis = 100)
        val first = tracker.update(
            scene(100, entity("plot-a", SemanticRole.EMPTY_PLOT,
                NormalizedRegion(0.2f, 0.2f, 0.4f, 0.4f)))
        )
        val second = tracker.update(
            scene(500, entity("plot-b", SemanticRole.EMPTY_PLOT,
                NormalizedRegion(0.2f, 0.2f, 0.4f, 0.4f)))
        )

        assertNotEquals(first.entities.single().id, second.entities.single().id)
    }

    @Test
    fun doesNotInventIdentityWithoutRegions() {
        val tracker = SemanticSceneTracker()
        val first = tracker.update(
            scene(100, SemanticEntity("a", SemanticRole.EMPTY_PLOT, confidence = 0.9f))
        )
        val second = tracker.update(
            scene(200, SemanticEntity("b", SemanticRole.EMPTY_PLOT, confidence = 0.9f))
        )

        assertNotEquals(first.entities.single().id, second.entities.single().id)
        assertTrue(first.entities.single().id.startsWith("semantic-entity-"))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOutOfOrderFrames() {
        val tracker = SemanticSceneTracker()
        tracker.update(scene(200))
        tracker.update(scene(100))
    }
}
