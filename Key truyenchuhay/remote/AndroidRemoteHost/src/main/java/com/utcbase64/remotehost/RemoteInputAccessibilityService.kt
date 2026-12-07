package com.utcbase64.remotehost

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent

class RemoteInputAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile private var instance: RemoteInputAccessibilityService? = null

        fun tap(xRatio: Float, yRatio: Float) {
            instance?.performTap(xRatio.coerceIn(0f, 1f), yRatio.coerceIn(0f, 1f))
        }

        fun swipe(startXRatio: Float, startYRatio: Float, endXRatio: Float, endYRatio: Float, durationMs: Long) {
            instance?.performSwipe(
                startXRatio.coerceIn(0f, 1f),
                startYRatio.coerceIn(0f, 1f),
                endXRatio.coerceIn(0f, 1f),
                endYRatio.coerceIn(0f, 1f),
                durationMs.coerceIn(80L, 1200L)
            )
        }

        fun back() {
            instance?.performGlobalAction(GLOBAL_ACTION_BACK)
        }

        fun home() {
            instance?.performGlobalAction(GLOBAL_ACTION_HOME)
        }

        fun recents() {
            instance?.performGlobalAction(GLOBAL_ACTION_RECENTS)
        }

        fun notifications() {
            instance?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
        }
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
    }

    override fun onInterrupt() {
    }

    private fun performTap(xRatio: Float, yRatio: Float) {
        val width = resources.displayMetrics.widthPixels.toFloat()
        val height = resources.displayMetrics.heightPixels.toFloat()
        val path = Path().apply { moveTo(width * xRatio, height * yRatio) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 70))
            .build()
        dispatchGesture(gesture, null, null)
    }

    private fun performSwipe(startXRatio: Float, startYRatio: Float, endXRatio: Float, endYRatio: Float, durationMs: Long) {
        val width = resources.displayMetrics.widthPixels.toFloat()
        val height = resources.displayMetrics.heightPixels.toFloat()
        val path = Path().apply {
            moveTo(width * startXRatio, height * startYRatio)
            lineTo(width * endXRatio, height * endYRatio)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, durationMs))
            .build()
        dispatchGesture(gesture, null, null)
    }
}
