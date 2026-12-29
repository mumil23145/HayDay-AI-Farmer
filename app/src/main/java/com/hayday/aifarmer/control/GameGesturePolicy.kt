package com.hayday.aifarmer.control

/** Display dimensions used to validate gestures against the current orientation. */
data class GameDisplayBounds(val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0)
    }
}

/**
 * Pure safety checks shared by the Android gesture bridge and JVM tests.
 * Coordinates are display pixels; right and bottom edges are exclusive.
 */
object GameGesturePolicy {
    fun canTap(x: Float, y: Float, armed: Boolean, bounds: GameDisplayBounds): Boolean =
        armed && x.isFinite() && y.isFinite() &&
            x >= 0f && y >= 0f && x < bounds.width && y < bounds.height

    fun canSwipe(
        startX: Float,
        startY: Float,
        endX: Float,
        endY: Float,
        durationMillis: Long,
        armed: Boolean,
        bounds: GameDisplayBounds
    ): Boolean = armed &&
        durationMillis in MIN_SWIPE_DURATION_MS..MAX_SWIPE_DURATION_MS &&
        canTap(startX, startY, true, bounds) &&
        canTap(endX, endY, true, bounds)

    const val MIN_SWIPE_DURATION_MS = 80L
    const val MAX_SWIPE_DURATION_MS = 2_000L
}
