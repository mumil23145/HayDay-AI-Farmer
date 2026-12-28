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
    fun transformationMapsCurrentPointIntoPreviousFrame() {
        val result = ScaleTranslationRegistration(1.2f, -0.05f, 0.03f, 0.9f, 4, 4, true)
        assertEquals(0.43f, result.transformX(0.4f), 0.0001f)
        assertEquals(0.51f, result.transformY(0.4f), 0.0001f)
    }
}
