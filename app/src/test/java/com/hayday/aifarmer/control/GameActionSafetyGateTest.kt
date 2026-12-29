package com.hayday.aifarmer.control

import com.hayday.aifarmer.agent.ProposedGameGesture
import com.hayday.aifarmer.agent.ProposedGestureType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameActionSafetyGateTest {
    private fun tap(confidence: Double = 0.95) = ProposedGameGesture(
        type = ProposedGestureType.TAP,
        x = 500,
        y = 500,
        confidence = confidence,
        reason = "Visible empty plot",
        expectedOutcome = "The seed selection or planting state changes"
    )

    @Test fun requiresExplicitCommandAndArmedControl() {
        assertFalse(GameActionSafetyGate.canDispatch(tap(), false, true, 100))
        assertFalse(GameActionSafetyGate.canDispatch(tap(), true, false, 100))
        assertTrue(GameActionSafetyGate.canDispatch(tap(), true, true, 100))
    }

    @Test fun rejectsStaleFramesAndLowConfidence() {
        assertFalse(GameActionSafetyGate.canDispatch(tap(), true, true, 5_001))
        assertFalse(GameActionSafetyGate.canDispatch(tap(0.89), true, true, 100))
    }

    @Test fun rejectsInvalidCoordinatesAndMissingRationale() {
        assertFalse(GameActionSafetyGate.canDispatch(tap().copy(x = 1001), true, true, 100))
        assertFalse(GameActionSafetyGate.canDispatch(tap().copy(reason = ""), true, true, 100))
        assertFalse(GameActionSafetyGate.canDispatch(tap().copy(expectedOutcome = ""), true, true, 100))
    }

    @Test fun validatesSwipeEndpointsAndDuration() {
        val swipe = ProposedGameGesture(
            type = ProposedGestureType.SWIPE,
            x = 100, y = 200, endX = 900, endY = 800,
            durationMillis = 400,
            confidence = 0.96,
            reason = "Visible row of empty plots",
            expectedOutcome = "The wheat planting gesture is applied across the row"
        )
        assertTrue(GameActionSafetyGate.canDispatch(swipe, true, true, 500))
        assertFalse(GameActionSafetyGate.canDispatch(swipe.copy(endX = 1001), true, true, 500))
        assertFalse(GameActionSafetyGate.canDispatch(swipe.copy(durationMillis = 30), true, true, 500))
    }
}
