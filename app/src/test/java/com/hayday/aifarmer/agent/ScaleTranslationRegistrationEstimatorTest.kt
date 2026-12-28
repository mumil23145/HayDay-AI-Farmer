package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScaleTranslationRegistrationEstimatorTest {
    private fun point(x: Float, y: Float, scale: Float, dx: Float, dy: Float) =
        LandmarkMatch(scale * x + dx, scale * y + dy, x, y, 0.95f)

    @Test
    fun estimatesUniformZoomAndTranslation() {
        val matches = listOf(
            point(0.2f, 0.2f, 1.2f, -0.05f, 0.03f),
            point(0.7f, 0.2f, 1.2f, -0.05f, 0.03f),
            point(0.2f, 0.7f, 1.2f, -0.05f, 0.03f),
            point(0.7f, 0.7f, 1.2f, -0.05f, 0.03f)
        )
        val result = ScaleTranslationRegistrationEstimator().estimate(matches)
        assertNotNull(result)
        assertTrue(result!!.stable)
        assertEquals(1.2f, result.scale, 0.001f)
        assertEquals(-0.05f, result.dx, 0.001f)
        assertEquals(0.03f, result.dy, 0.001f)
    }

    @Test
    fun rejectsTooFewMatches() {
        assertNull(ScaleTranslationRegistrationEstimator().estimate(listOf(
            point(0.2f, 0.2f, 1f, 0f, 0f),
            point(0.7f, 0.2f, 1f, 0f, 0f),
            point(0.2f, 0.7f, 1f, 0f, 0f)
        )))
    }

    @Test
    fun rejectsScaleOutsideConfiguredRange() {
        val matches = listOf(
            point(0.2f, 0.2f, 2.5f, 0f, 0f),
            point(0.7f, 0.2f, 2.5f, 0f, 0f),
            point(0.2f, 0.7f, 2.5f, 0f, 0f),
            point(0.7f, 0.7f, 2.5f, 0f, 0f)
        )
        assertNull(ScaleTranslationRegistrationEstimator().estimate(matches))
    }

    @Test
    fun toleratesOneMismatchedLandmarkAsAnOutlier() {
        val matches = listOf(
            point(0.2f, 0.2f, 1.1f, -0.02f, 0.01f),
            point(0.7f, 0.2f, 1.1f, -0.02f, 0.01f),
            point(0.2f, 0.7f, 1.1f, -0.02f, 0.01f),
            point(0.7f, 0.7f, 1.1f, -0.02f, 0.01f),
            LandmarkMatch(0.91f, 0.08f, 0.12f, 0.88f, 0.9f)
        )
        val result = ScaleTranslationRegistrationEstimator().estimate(matches)
        assertNotNull(result)
        assertTrue(result!!.stable)
        assertEquals(1.1f, result.scale, 0.001f)
        assertEquals(4, result.inlierCount)
        assertEquals(5, result.totalMatches)
    }

    @Test
    fun toleratesTwoMismatchedLandmarksWhenConsensusIsStrong() {
        val matches = listOf(
            point(0.15f, 0.15f, 1.15f, -0.03f, 0.02f),
            point(0.75f, 0.15f, 1.15f, -0.03f, 0.02f),
            point(0.15f, 0.75f, 1.15f, -0.03f, 0.02f),
            point(0.75f, 0.75f, 1.15f, -0.03f, 0.02f),
            point(0.45f, 0.45f, 1.15f, -0.03f, 0.02f),
            LandmarkMatch(0.88f, 0.09f, 0.10f, 0.91f, 0.95f),
            LandmarkMatch(0.08f, 0.89f, 0.90f, 0.12f, 0.95f)
        )
        val result = ScaleTranslationRegistrationEstimator().estimate(matches)
        assertNotNull(result)
        assertTrue(result!!.stable)
        assertEquals(1.15f, result.scale, 0.001f)
        assertEquals(5, result.inlierCount)
        assertEquals(7, result.totalMatches)
    }

    @Test
    fun transformationMapsCurrentPointIntoPreviousFrame() {
        val result = ScaleTranslationRegistration(1.2f, -0.05f, 0.03f, 0.9f, 4, 4, true)
        assertEquals(0.43f, result.transformX(0.4f), 0.0001f)
        assertEquals(0.51f, result.transformY(0.4f), 0.0001f)
    }
}
