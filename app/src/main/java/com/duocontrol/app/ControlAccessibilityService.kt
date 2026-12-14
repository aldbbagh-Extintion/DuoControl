package com.duocontrol.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Receives input events (from the host session) and injects them as real
 * gestures. This is the single sanctioned way a non-root Android app can tap
 * and swipe on behalf of a remote user, and it only works after the user
 * enables this service once in Accessibility settings.
 */
class ControlAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.i(TAG, "accessibility connected")
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* unused */ }
    override fun onInterrupt() { /* unused */ }

    private fun screenSize(): Pair<Int, Int> {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(m)
        return m.widthPixels to m.heightPixels
    }

    fun perform(event: InputEvent) {
        val (w, h) = screenSize()
        when (event) {
            is InputEvent.Tap -> dispatchPath(
                pathOf(event.x * w, event.y * h), 0, 60
            )
            is InputEvent.LongPress -> dispatchPath(
                pathOf(event.x * w, event.y * h), 0, event.durationMs
            )
            is InputEvent.Swipe -> dispatchPath(
                pathOf(event.x1 * w, event.y1 * h, event.x2 * w, event.y2 * h),
                0, event.durationMs
            )
            is InputEvent.Key -> performKey(event.key)
        }
    }

    private fun performKey(key: String) {
        val action = when (key) {
            "home" -> GLOBAL_ACTION_HOME
            "back" -> GLOBAL_ACTION_BACK
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            else -> return
        }
        performGlobalAction(action)
    }

    private fun pathOf(x: Float, y: Float): Path =
        Path().apply { moveTo(x, y) }

    private fun pathOf(x1: Float, y1: Float, x2: Float, y2: Float): Path =
        Path().apply { moveTo(x1, y1); lineTo(x2, y2) }

    private fun dispatchPath(path: Path, startTime: Long, duration: Long) {
        val stroke = GestureDescription.StrokeDescription(
            path, startTime, duration.coerceAtLeast(1)
        )
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    companion object {
        private const val TAG = "DuoA11y"

        @Volatile
        var instance: ControlAccessibilityService? = null
            private set

        val isRunning: Boolean get() = instance != null

        fun dispatch(event: InputEvent) {
            instance?.perform(event)
        }
    }
}
