package com.hayday.aifarmer.agent

import com.hayday.aifarmer.vision.DetectedPlot
import com.hayday.aifarmer.vision.PlotState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlotSceneObservationMapperTest {
    private val mapper = PlotSceneObservationMapper()

    @Test
    fun mapsClassifiedPlotPolygonsToNormalizedSemanticEntities() {
        val scene = mapper.map(
            sceneId = "frame-1",
            timestampMillis = 100L,
            frameWidth = 1000,
            frameHeight = 500,
            detections = listOf(
                DetectedPlot(
                    polygon = listOf(100f to 50f, 300f to 50f, 300f to 150f, 100f to 150f),
                    state = PlotState.EMPTY_PLOT,
                    confidence = 0.93f
                ),
                DetectedPlot(
                    polygon = listOf(500f to 100f, 700f to 100f, 700f to 200f, 500f to 200f),
                    state = PlotState.RIPE_WHEAT,
                    confidence = 0.88f
                )
            )
        )

        assertEquals(2, scene.entities.size)
        assertEquals(SemanticRole.EMPTY_PLOT, scene.entities[0].role)
        assertEquals(NormalizedRegion(0.1f, 0.1f, 0.3f, 0.3f), scene.entities[0].observedRegion)
        assertEquals(SemanticRole.HARVEST_READY_PLOT, scene.entities[1].role)
        assertEquals(0.88f, scene.entities[1].confidence, 0.0001f)
    }

    @Test
    fun excludesUnknownNonPlotAndInvalidDetections() {
        val scene = mapper.map(
            "frame-2", 200L, 100, 100,
            listOf(
                DetectedPlot(listOf(10f to 10f, 30f to 10f, 30f to 30f),
                    PlotState.UNKNOWN, 0.99f),
                DetectedPlot(listOf(10f to 10f, 30f to 10f, 30f to 30f),
                    PlotState.NON_PLOT, 0.99f),
                DetectedPlot(listOf(10f to 10f, 30f to 10f, 30f to 30f),
                    PlotState.EMPTY_PLOT, Float.NaN),
                DetectedPlot(listOf(-1f to 10f, 30f to 10f, 30f to 30f),
                    PlotState.EMPTY_PLOT, 0.99f),
                DetectedPlot(listOf(10f to 10f, 10f to 10f, 10f to 10f),
                    PlotState.EMPTY_PLOT, 0.99f)
            )
        )

        assertTrue(scene.entities.isEmpty())
    }

    @Test
    fun mappedScenesCanBeTrackedAndComparedAcrossAPlotStateChange() {
        val tracker = SemanticSceneTracker()
        val before = tracker.update(
            mapper.map(
                "before", 100L, 1000, 500,
                listOf(DetectedPlot(
                    listOf(100f to 100f, 200f to 100f, 200f to 180f, 100f to 180f),
                    PlotState.EMPTY_PLOT, 0.96f
                ))
            )
        )
        val after = tracker.update(
            mapper.map(
                "after", 300L, 1000, 500,
                listOf(DetectedPlot(
                    listOf(105f to 102f, 205f to 102f, 205f to 182f, 105f to 182f),
                    PlotState.GROWING_WHEAT, 0.94f
                ))
            )
        )

        val change = SemanticTransitionAnalyzer().infer(before, after).single()
        assertEquals(before.entities.single().id, after.entities.single().id)
        assertEquals(SemanticRole.EMPTY_PLOT, change.beforeRole)
        assertEquals(SemanticRole.GROWING_WHEAT, change.afterRole)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsInvalidFrameDimensions() {
        mapper.map("bad", 100L, 0, 100, emptyList())
    }

    @Test
    fun excludesCollinearZeroAreaPolygonEvenWhenItsBoundsHaveWidthAndHeight() {
        val scene = mapper.map(
            "frame-collinear", 250L, 100, 100,
            listOf(
                DetectedPlot(
                    listOf(10f to 10f, 50f to 50f, 90f to 90f),
                    PlotState.EMPTY_PLOT,
                    0.98f
                )
            )
        )

        assertTrue(scene.entities.isEmpty())
    }

    @Test
    fun mapsGrowingWheatToGrowingSemanticRole() {
        val scene = mapper.map(
            "frame-growing", 275L, 100, 100,
            listOf(
                DetectedPlot(
                    listOf(10f to 10f, 40f to 10f, 40f to 40f, 10f to 40f),
                    PlotState.GROWING_WHEAT,
                    0.91f
                )
            )
        )

        assertEquals(SemanticRole.GROWING_WHEAT, scene.entities.single().role)
    }

    @Test
    fun excludesSelfIntersectingPolygonWithNonZeroSignedArea() {
        val scene = mapper.map(
            "frame-crossing", 300L, 100, 100,
            listOf(
                DetectedPlot(
                    listOf(
                        10f to 10f,
                        90f to 90f,
                        10f to 90f,
                        70f to 10f,
                        90f to 50f
                    ),
                    PlotState.EMPTY_PLOT,
                    0.97f
                )
            )
        )

        assertTrue(scene.entities.isEmpty())
    }

    @Test
    fun excludesPolygonWithZeroLengthEdge() {
        val scene = mapper.map(
            "frame-duplicate-edge", 325L, 100, 100,
            listOf(
                DetectedPlot(
                    listOf(
                        10f to 10f,
                        60f to 10f,
                        60f to 10f,
                        60f to 60f,
                        10f to 60f
                    ),
                    PlotState.EMPTY_PLOT,
                    0.97f
                )
            )
        )

        assertTrue(scene.entities.isEmpty())
    }

    @Test
    fun acceptsValidConcavePolygonWithCollinearBoundaryVertex() {
        val scene = mapper.map(
            "frame-concave", 350L, 100, 100,
            listOf(
                DetectedPlot(
                    listOf(
                        10f to 10f,
                        50f to 10f,
                        90f to 10f,
                        90f to 90f,
                        50f to 50f,
                        10f to 90f
                    ),
                    PlotState.EMPTY_PLOT,
                    0.95f
                )
            )
        )

        assertEquals(1, scene.entities.size)
        assertEquals(SemanticRole.EMPTY_PLOT, scene.entities.single().role)
    }
}
