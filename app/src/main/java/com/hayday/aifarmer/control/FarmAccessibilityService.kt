package com.hayday.aifarmer.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * User-enabled gesture bridge for the farm agent.
 *
 * Android requires the user to explicitly enable this accessibility service.
 * Even after that, game gestures remain disarmed until the user arms them
 * from the floating assistant. No screen contents are read by this service.
 */
class FarmAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
        executionArmed = false
        Log.i(TAG, "Accessibility gesture bridge connected; execution remains disarmed")
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) = Unit

    override fun onInterrupt() {
        executionArmed = false
    }

    override fun onDestroy() {
        if (activeService === this) activeService = null
        executionArmed = false
        super.onDestroy()
    }

    private fun dispatchTapInternal(x: Float, y: Float): Boolean {
        val metrics = resources.displayMetrics
        if (!GameGesturePolicy.canTap(x, y, executionArmed,
                GameDisplayBounds(metrics.widthPixels, metrics.heightPixels))) return false

        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS))
            .build()
        return dispatchGesture(gesture, null, Handler(Looper.getMainLooper()))
    }

    private fun dispatchSwipeInternal(
        startX: Float, startY: Float, endX: Float, endY: Float, durationMillis: Long
    ): Boolean {
        val metrics = resources.displayMetrics
        if (!GameGesturePolicy.canSwipe(
                startX, startY, endX, endY, durationMillis, executionArmed,
                GameDisplayBounds(metrics.widthPixels, metrics.heightPixels)
            )) return false

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(endX, endY)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMillis))
            .build()
        return dispatchGesture(gesture, null, Handler(Looper.getMainLooper()))
    }

    companion object {
        private const val TAG = "HayDayAccessibility"
        private const val TAP_DURATION_MS = 90L

        @Volatile private var activeService: FarmAccessibilityService? = null
        @Volatile private var executionArmed: Boolean = false

        fun isConnected(): Boolean = activeService != null

        fun isExecutionArmed(): Boolean = executionArmed

        /**
         * Arms or disarms game input. Arming is refused unless Android has
         * connected the user-enabled accessibility service.
         */
        fun setExecutionArmed(armed: Boolean): Boolean {
            if (armed && activeService == null) return false
            executionArmed = armed
            return true
        }

        /**
         * Dispatches one bounded tap only while explicitly armed by the user.
         * Coordinates are display pixels in the current device orientation.
         */
        fun tap(x: Float, y: Float): Boolean {
            val service = activeService ?: return false
            return service.dispatchTapInternal(x, y)
        }

        /** Dispatches a bounded drag/swipe only while game control is armed. */
        fun swipe(
            startX: Float, startY: Float, endX: Float, endY: Float, durationMillis: Long = 400L
        ): Boolean {
            val service = activeService ?: return false
            return service.dispatchSwipeInternal(startX, startY, endX, endY, durationMillis)
        }
    }
}
