package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticTransitionAnalyzerTest {
    private fun scene(
        id: String,
        time: Long,
        vararg entities: SemanticEntity
    ) = SceneObservation(id, time, entities.toList())

    private fun entity(id: String, role: SemanticRole, confidence: Float = 0.95f) =
        SemanticEntity(id = id, role = role, confidence = confidence)

    @Test
    fun detectsAPlotChangingFromEmptyToGrowingWheat() {
        val before = scene("before", 100, entity("plot-a", SemanticRole.EMPTY_PLOT))
        val after = scene("after", 500, entity("plot-a", SemanticRole.GROWING_WHEAT))

        val changes = SemanticTransitionAnalyzer().infer(before, after)

        assertEquals(1, changes.size)
        assertEquals(SemanticRole.EMPTY_PLOT, changes.single().beforeRole)
        assertEquals(SemanticRole.GROWING_WHEAT, changes.single().afterRole)
        assertEquals("plot-a", changes.single().entityId)
    }

    @Test
    fun ignoresUnchangedEntitiesAndEntitiesMissingFromAfterScene() {
        val before = scene(
            "before", 100,
            entity("unchanged", SemanticRole.EMPTY_PLOT),
            entity("gone", SemanticRole.EMPTY_PLOT)
        )
        val after = scene("after", 200, entity("unchanged", SemanticRole.EMPTY_PLOT))

        assertTrue(SemanticTransitionAnalyzer().infer(before, after).isEmpty())
    }

    @Test
    fun ignoresLowConfidenceAndUnknownTransitions() {
        val before = scene(
            "before", 100,
            entity("low", SemanticRole.EMPTY_PLOT, 0.4f),
            entity("unknown", SemanticRole.UNKNOWN)
        )
        val after = scene(
            "after", 200,
            entity("low", SemanticRole.GROWING_WHEAT, 0.99f),
            entity("unknown", SemanticRole.GROWING_WHEAT)
        )

        assertTrue(SemanticTransitionAnalyzer().infer(before, after).isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTimeReversedObservations() {
        SemanticTransitionAnalyzer().infer(
            scene("after", 200, entity("plot", SemanticRole.GROWING_WHEAT)),
            scene("before", 100, entity("plot", SemanticRole.EMPTY_PLOT))
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateEntityIds() {
        SemanticTransitionAnalyzer().infer(
            scene(
                "before", 100,
                entity("plot", SemanticRole.EMPTY_PLOT),
                entity("plot", SemanticRole.EMPTY_PLOT)
            ),
            scene("after", 200, entity("plot", SemanticRole.GROWING_WHEAT))
        )
    }

    @Test
    fun confidenceIsBoundedByTheLessCertainObservation() {
        val before = scene("before", 100, entity("plot", SemanticRole.EMPTY_PLOT, 0.91f))
        val after = scene("after", 200, entity("plot", SemanticRole.GROWING_WHEAT, 0.82f))

        val change = SemanticTransitionAnalyzer().infer(before, after).single()

        assertEquals(0.82f, change.confidence, 0.0001f)
    }
}
