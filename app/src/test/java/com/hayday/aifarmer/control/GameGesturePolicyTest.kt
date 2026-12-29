package com.hayday.aifarmer.control

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GameGesturePolicyTest {
    private val bounds = GameDisplayBounds(1080, 2400)

    @Test fun tapRequiresExplicitArming() {
        assertFalse(GameGesturePolicy.canTap(100f, 200f, false, bounds))
        assertTrue(GameGesturePolicy.canTap(100f, 200f, true, bounds))
    }

    @Test fun tapRejectsCoordinatesOutsideCurrentDisplay() {
        assertFalse(GameGesturePolicy.canTap(-1f, 20f, true, bounds))
        assertFalse(GameGesturePolicy.canTap(1080f, 20f, true, bounds))
        assertFalse(GameGesturePolicy.canTap(20f, 2400f, true, bounds))
    }

    @Test fun tapRejectsNonFiniteCoordinates() {
        assertFalse(GameGesturePolicy.canTap(Float.NaN, 20f, true, bounds))
        assertFalse(GameGesturePolicy.canTap(Float.POSITIVE_INFINITY, 20f, true, bounds))
    }

    @Test fun swipeRequiresArmingValidEndpointsAndBoundedDuration() {
        assertTrue(GameGesturePolicy.canSwipe(10f, 20f, 900f, 2200f, 400L, true, bounds))
        assertFalse(GameGesturePolicy.canSwipe(10f, 20f, 900f, 2200f, 400L, false, bounds))
        assertFalse(GameGesturePolicy.canSwipe(10f, 20f, 1200f, 2200f, 400L, true, bounds))
        assertFalse(GameGesturePolicy.canSwipe(10f, 20f, 900f, 2200f, 20L, true, bounds))
        assertFalse(GameGesturePolicy.canSwipe(10f, 20f, 900f, 2200f, 2500L, true, bounds))
    }
}
