package com.hayday.aifarmer.control

import com.hayday.aifarmer.agent.ProposedGameGesture
import com.hayday.aifarmer.agent.ProposedGestureType

/**
 * Final local gate before an AI-proposed gesture reaches Android Accessibility.
 * ChatGPT cannot bypass explicit user arming, freshness, confidence, or bounds.
 */
object GameActionSafetyGate {
    const val MIN_CONFIDENCE = 0.90
    const val MAX_FRAME_AGE_MILLIS = 5_000L

    fun canDispatch(
        action: ProposedGameGesture,
        explicitlyRequested: Boolean,
        executionArmed: Boolean,
        frameAgeMillis: Long
    ): Boolean {
        if (!explicitlyRequested || !executionArmed) return false
        if (frameAgeMillis !in 0L..MAX_FRAME_AGE_MILLIS) return false
        if (!action.confidence.isFinite() || action.confidence < MIN_CONFIDENCE ||
            action.confidence > 1.0) return false
        if (action.reason.isBlank() || action.expectedOutcome.isBlank()) return false
        if (action.x !in 0..1000 || action.y !in 0..1000) return false
        return when (action.type) {
            ProposedGestureType.TAP -> action.endX == null && action.endY == null
            ProposedGestureType.SWIPE ->
                action.endX?.let { it in 0..1000 } == true &&
                    action.endY?.let { it in 0..1000 } == true &&
                    action.durationMillis in 80L..2_000L
        }
    }
}
