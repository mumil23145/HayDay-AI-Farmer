package com.hayday.aifarmer.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneRegistrationEstimatorTest {
    private fun match(dx: Float, dy: Float, confidence: Float = 0.95f) =
        LandmarkMatch(0.4f, 0.5f, 0.4f - dx, 0.5f - dy, confidence)

    @Test
    fun estimatesTranslationFromConsistentLandmarkMatches() {
        val result = SceneRegistrationEstimator().estimate(
            listOf(match(0.1f, -0.05f), match(0.102f, -0.048f), match(0.098f, -0.052f))
        )
        assertNotNull(result)
        assertTrue(result!!.stable)
        assertEquals(0.1f, result.dx, 0.003f)
        assertEquals(-0.05f, result.dy, 0.003f)
        assertEquals(3, result.inlierCount)
    }

    @Test
    fun rejectsTooFewMatches() {
        assertNull(SceneRegistrationEstimator().estimate(listOf(match(0.1f, 0.1f), match(0.1f, 0.1f))))
    }

    @Test
    fun unstableWhenMatchesDisagree() {
        val result = SceneRegistrationEstimator(maximumResidual = 0.01f).estimate(
            listOf(match(0.1f, 0.1f), match(0.1f, 0.1f), match(-0.2f, -0.2f))
        )
        assertNotNull(result)
        assertFalse(result!!.stable)
        assertEquals(2, result.inlierCount)
    }

    @Test
    fun rejectsInvalidLandmarkCoordinates() {
        val invalid = LandmarkMatch(1.2f, 0.5f, 0.4f, 0.5f, 0.9f)
        assertNull(SceneRegistrationEstimator().estimate(listOf(invalid, match(0f, 0f), match(0f, 0f))))
    }

    @Test
    fun registrationTransformsCurrentFrameCoordinatesToPreviousScene() {
        val registration = SceneRegistration(0.12f, -0.08f, 0.9f, 4, 5, true)
        assertEquals(0.52f, registration.transformX(0.4f), 0.0001f)
        assertEquals(0.32f, registration.transformY(0.4f), 0.0001f)
    }
}
