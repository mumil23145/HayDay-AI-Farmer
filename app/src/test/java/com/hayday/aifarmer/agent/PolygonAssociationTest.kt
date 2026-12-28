package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PolygonAssociationTest {
    private fun polygon(id: String, x: Float, y: Float, w: Float = 0.10f, h: Float = 0.08f) =
        PlotPolygon(id, listOf(x to y, (x + w) to y, (x + w) to (y + h), x to (y + h)))

    private fun registration(
        scale: Float = 1f,
        dx: Float = 0f,
        dy: Float = 0f,
        stable: Boolean = true,
        confidence: Float = 0.95f
    ) = ScaleTranslationRegistration(scale, dx, dy, confidence, 8, 9, stable)

    @Test
    fun preservesIdAfterPanAndUniformZoomByTransformingPolygonVertices() {
        val previous = listOf(polygon("plot-8", 0.30f, 0.35f))
        // previous = 0.8 * current + translation
        val current = listOf(polygon("temporary", 0.375f, 0.375f, 0.125f, 0.10f))

        val result = PolygonAssociation().associate(
            previous, current, registration(scale = 0.8f, dx = 0f, dy = 0.05f)
        )

        assertEquals("plot-8", result?.currentIndexToId?.get(0))
        assertTrue(result?.unmatchedCurrentIndices?.isEmpty() == true)
    }


    @Test
    fun returnsTransformedPolygonsInSharedSceneCoordinates() {
        val result = PolygonAssociation().associate(
            listOf(polygon("plot-1", 0.30f, 0.20f)),
            listOf(polygon("new", 0.35f, 0.20f)),
            registration(dx = -0.05f)
        )
        assertEquals(0.30f, result?.transformedCurrentPolygons?.single()?.vertices?.first()?.first ?: -1f, 0.001f)
    }

    @Test
    fun rejectsUnstableRegistration() {
        assertNull(
            PolygonAssociation().associate(
                listOf(polygon("plot-1", 0.2f, 0.2f)),
                listOf(polygon("new", 0.2f, 0.2f)),
                registration(stable = false)
            )
        )
    }

    @Test
    fun rejectsTransformedPolygonOutsideScene() {
        assertNull(
            PolygonAssociation().associate(
                listOf(polygon("plot-1", 0.8f, 0.2f)),
                listOf(polygon("new", 0.8f, 0.2f)),
                registration(dx = 0.15f)
            )
        )
    }

    @Test
    fun rejectsInvalidPolygonGeometry() {
        val degenerate = PlotPolygon("bad", listOf(0.2f to 0.2f, 0.3f to 0.3f, 0.4f to 0.4f))
        assertNull(
            PolygonAssociation().associate(
                listOf(polygon("plot-1", 0.2f, 0.2f)),
                listOf(degenerate),
                registration()
            )
        )
    }

    @Test
    fun leavesUnmatchedCurrentPolygonWithoutBorrowingAnIdentity() {
        val result = PolygonAssociation().associate(
            listOf(polygon("plot-1", 0.1f, 0.1f)),
            listOf(polygon("new", 0.75f, 0.75f)),
            registration()
        )

        assertTrue(result?.currentIndexToId?.isEmpty() == true)
        assertEquals(setOf(0), result?.unmatchedCurrentIndices)
    }


    @Test
    fun rejectsLowConfidenceRegistration() {
        assertNull(
            PolygonAssociation().associate(
                listOf(polygon("plot-1", 0.2f, 0.2f)),
                listOf(polygon("new", 0.2f, 0.2f)),
                registration(confidence = 0.4f)
            )
        )
    }

    @Test
    fun rejectsRegistrationScaleOutsideEstimatorContract() {
        assertNull(
            PolygonAssociation().associate(
                listOf(polygon("plot-1", 0.2f, 0.2f)),
                listOf(polygon("new", 0.2f, 0.2f)),
                registration(scale = 2.5f)
            )
        )
    }

    @Test
    fun rejectsSelfIntersectingPolygon() {
        val crossing = PlotPolygon(
            "crossing",
            listOf(
                0.1f to 0.1f,
                0.9f to 0.9f,
                0.1f to 0.9f,
                0.9f to 0.1f,
                0.5f to 0.2f
            )
        )
        assertNull(
            PolygonAssociation().associate(
                listOf(polygon("plot-1", 0.2f, 0.2f)),
                listOf(crossing),
                registration()
            )
        )
    }


    @Test
    fun handlesEmptyPreviousAndCurrentCollections() {
        val association = PolygonAssociation()
        val emptyPrevious = association.associate(emptyList(), listOf(polygon("new", 0.2f, 0.2f)), registration())
        val emptyCurrent = association.associate(listOf(polygon("plot-1", 0.2f, 0.2f)), emptyList(), registration())
        val bothEmpty = association.associate(emptyList(), emptyList(), registration())

        assertEquals(setOf(0), emptyPrevious?.unmatchedCurrentIndices)
        assertTrue(emptyPrevious?.currentIndexToId?.isEmpty() == true)
        assertTrue(emptyCurrent?.currentIndexToId?.isEmpty() == true)
        assertTrue(emptyCurrent?.unmatchedCurrentIndices?.isEmpty() == true)
        assertTrue(bothEmpty?.currentIndexToId?.isEmpty() == true)
        assertTrue(bothEmpty?.transformedCurrentPolygons?.isEmpty() == true)
    }

    @Test
    fun assignmentNeverUsesOnePreviousIdentityTwice() {
        val previous = listOf(
            polygon("plot-1", 0.20f, 0.20f),
            polygon("plot-2", 0.65f, 0.20f)
        )
        val current = listOf(
            polygon("current-a", 0.21f, 0.20f),
            polygon("current-b", 0.66f, 0.20f)
        )
        val result = PolygonAssociation().associate(previous, current, registration())

        assertEquals(2, result?.currentIndexToId?.size)
        assertEquals(2, result?.currentIndexToId?.values?.toSet()?.size)
        assertEquals("plot-1", result?.currentIndexToId?.get(0))
        assertEquals("plot-2", result?.currentIndexToId?.get(1))
    }

    @Test
    fun matchesTwoSeparatedPolygonsOneToOne() {
        val previous = listOf(polygon("plot-1", 0.1f, 0.2f), polygon("plot-2", 0.65f, 0.2f))
        val current = listOf(polygon("a", 0.66f, 0.2f), polygon("b", 0.11f, 0.2f))

        val result = PolygonAssociation().associate(previous, current, registration())

        assertEquals("plot-2", result?.currentIndexToId?.get(0))
        assertEquals("plot-1", result?.currentIndexToId?.get(1))
    }
}
