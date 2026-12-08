package com.damonjess.doomsdayassistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * Performs the two taps that pick the recommended heroes on the Arena hero-selection grid.
 *
 * It never reads window content and never taps on its own: the user triggers a tap sequence from
 * the floating button, and only the two coordinates the planner found on the current screenshot
 * are tapped. The confirmation button in the game is deliberately left for the user.
 */
class ArenaAutoSelectService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        Log.d(TAG, "Arena auto-select accessibility service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun dispatchSequence(
        points: List<PointF>,
        onProgress: (Int) -> Unit,
        onFinish: (Boolean) -> Unit
    ) {
        fun tapAt(index: Int) {
            if (index >= points.size) {
                onFinish(true)
                return
            }
            val point = points[index]
            val path = Path().apply { moveTo(point.x, point.y) }
            val gesture = GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(path, 0L, TAP_DURATION_MS))
                .build()

            val started = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(description: GestureDescription?) {
                    onProgress(index + 1)
                    mainHandler.postDelayed({ tapAt(index + 1) }, TAP_GAP_MS)
                }

                override fun onCancelled(description: GestureDescription?) {
                    Log.w(TAG, "Arena auto-select tap ${index + 1} was cancelled")
                    onFinish(false)
                }
            }, null)

            if (!started) {
                Log.w(TAG, "Arena auto-select could not dispatch tap ${index + 1}")
                onFinish(false)
            }
        }
        mainHandler.post { tapAt(0) }
    }

    private fun dispatchTap(point: PointF, durationMs: Long, onDone: (Boolean) -> Unit) {
        val path = Path().apply { moveTo(point.x, point.y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        val started = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(description: GestureDescription?) {
                onDone(true)
            }

            override fun onCancelled(description: GestureDescription?) {
                Log.w(TAG, "Tap was cancelled")
                onDone(false)
            }
        }, null)
        if (!started) {
            Log.w(TAG, "Could not dispatch tap")
            onDone(false)
        }
    }

    companion object {
        private const val TAG = "DoomsdayCapture"
        private const val TAP_DURATION_MS = 90L
        private const val TAP_GAP_MS = 700L

        @Volatile
        private var instance: ArenaAutoSelectService? = null

        /** True once Android has bound the service, so gestures can actually be dispatched. */
        fun isRunning(): Boolean = instance != null

        fun isEnabled(context: Context): Boolean {
            val component = ComponentName(context, ArenaAutoSelectService::class.java)
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
            if (enabled.isNullOrBlank()) return false
            return enabled.split(':').any { entry ->
                entry.equals(component.flattenToString(), ignoreCase = true) ||
                    entry.equals(component.flattenToShortString(), ignoreCase = true)
            }
        }

        /** Taps the given screen points one after another, then reports success. */
        fun tapHeroes(points: List<PointF>, onProgress: (Int) -> Unit, onFinish: (Boolean) -> Unit) {
            val service = instance
            if (service == null || points.isEmpty()) {
                onFinish(false)
                return
            }
            service.dispatchSequence(points, onProgress, onFinish)
        }

        /** Taps a single point; used by Auto-Play, Collect Everything and the map scans. */
        fun tapAt(point: PointF, onDone: (Boolean) -> Unit) {
            val service = instance
            if (service == null) {
                Log.w(
                    TAG,
                    "tapAt(${point.x.toInt()}, ${point.y.toInt()}) returned false: " +
                        "accessibility service is not connected"
                )
                onDone(false)
                return
            }
            service.dispatchTap(point, TAP_DURATION_MS) { accepted ->
                Log.d(
                    TAG,
                    "tapAt(${point.x.toInt()}, ${point.y.toInt()}) returned $accepted"
                )
                onDone(accepted)
            }
        }
    }
}
