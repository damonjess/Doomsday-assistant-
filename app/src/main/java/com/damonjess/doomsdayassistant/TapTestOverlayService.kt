package com.damonjess.doomsdayassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.roundToInt

/**
 * Touch result shared between the test overlay and the capture service (both live in this process).
 */
object TapTestState {

    data class Touch(val x: Float, val y: Float, val at: Long)

    @Volatile private var readyAt = 0L
    @Volatile private var touch: Touch? = null

    fun markReady() {
        readyAt = System.currentTimeMillis()
    }

    fun record(x: Float, y: Float) {
        touch = Touch(x, y, System.currentTimeMillis())
    }

    fun clear() {
        readyAt = 0L
        touch = null
    }

    fun awaitReady(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (readyAt > 0L) return true
            Thread.sleep(25L)
        }
        return readyAt > 0L
    }

    fun awaitTouch(timeoutMs: Long): Touch? {
        val deadline = System.currentTimeMillis() + timeoutMs
        var found = touch
        while (found == null && System.currentTimeMillis() < deadline) {
            Thread.sleep(25L)
            found = touch
        }
        return found
    }
}

/**
 * Draws the tap-alignment target at an absolute screen coordinate and reports the touch hit.
 *
 * The ring is what MediaProjection captures and what the accessibility tap is aimed at, so the two
 * coordinate spaces can be compared. The overlay consumes the touch itself: the test tap can never
 * reach the game underneath.
 */
class TapTestOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var targetView: View? = null

    companion object {
        private const val TAG = "DoomsdayCapture"
        private const val NOTIFICATION_ID = 204
        private const val CHANNEL_ID = "doomsday_tap_test"

        const val EXTRA_TARGET_X = "tap_test_target_x"
        const val EXTRA_TARGET_Y = "tap_test_target_y"

        /** Magenta is unlikely to appear in game UI and is matched by the capture-side detector. */
        val RING_COLOR: Int = Color.rgb(255, 0, 255)

        fun show(context: Context, targetX: Float, targetY: Float) {
            val intent = Intent(context, TapTestOverlayService::class.java)
                .putExtra(EXTRA_TARGET_X, targetX)
                .putExtra(EXTRA_TARGET_Y, targetY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun hide(context: Context) {
            context.stopService(Intent(context, TapTestOverlayService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        val x = intent?.getFloatExtra(EXTRA_TARGET_X, Float.NaN) ?: Float.NaN
        val y = intent?.getFloatExtra(EXTRA_TARGET_Y, Float.NaN) ?: Float.NaN
        if (x.isNaN() || y.isNaN()) {
            Log.w(TAG, "Tap test overlay started without a target point")
            stopSelf()
            return START_NOT_STICKY
        }
        showRing(x, y)
        return START_NOT_STICKY
    }

    private fun showRing(targetX: Float, targetY: Float) {
        targetView?.let { previous ->
            try { windowManager.removeViewImmediate(previous) } catch (_: Exception) { }
        }
        val display = ScreenGeometry.read(this)
        val view = TargetView(this, targetX, targetY)
        val params = WindowManager.LayoutParams(
            display.width,
            display.height,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        try {
            windowManager.addView(view, params)
            targetView = view
            TapTestState.markReady()
            Log.d(
                TAG,
                "Tap test ring drawn at (${targetX.roundToInt()}, ${targetY.roundToInt()}) " +
                    "on ${display.width}x${display.height}"
            )
        } catch (error: Exception) {
            Log.e(TAG, "Could not draw the tap test ring", error)
            stopSelf()
        }
    }

    private class TargetView(
        context: Context,
        private val targetX: Float,
        private val targetY: Float
    ) : View(context) {

        private val density = resources.displayMetrics.density
        private var touchX = Float.NaN
        private var touchY = Float.NaN

        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(3f)
            color = RING_COLOR
        }
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(11f)
            color = Color.argb(80, 255, 0, 255)
        }
        private val hitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.WHITE
        }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = dp(15f)
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = dp(12f)
            textAlign = Paint.Align.CENTER
        }

        private fun dp(value: Float): Float = value * density

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val location = IntArray(2)
            getLocationOnScreen(location)
            val cx = targetX - location[0]
            val cy = targetY - location[1]

            canvas.drawCircle(cx, cy, dp(26f), glowPaint)
            canvas.drawCircle(cx, cy, dp(26f), ringPaint)
            canvas.drawLine(cx - dp(42f), cy, cx - dp(12f), cy, ringPaint)
            canvas.drawLine(cx + dp(12f), cy, cx + dp(42f), cy, ringPaint)
            canvas.drawLine(cx, cy - dp(42f), cx, cy - dp(12f), ringPaint)
            canvas.drawLine(cx, cy + dp(12f), cx, cy + dp(42f), ringPaint)
            canvas.drawText("Tap alignment test", cx, (cy - dp(54f)).coerceAtLeast(dp(20f)), labelPaint)
            canvas.drawText(
                "The ring is tapped, not the game",
                cx,
                (cy + dp(60f)).coerceAtMost(height - dp(10f)),
                hintPaint
            )

            if (!touchX.isNaN()) {
                canvas.drawCircle(touchX - location[0], touchY - location[1], dp(7f), hitPaint)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_DOWN ||
                event.actionMasked == MotionEvent.ACTION_UP
            ) {
                touchX = event.rawX
                touchY = event.rawY
                TapTestState.record(touchX, touchY)
                invalidate()
            }
            return true
        }
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "Doomsday tap test",
                    NotificationManager.IMPORTANCE_MIN
                )
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle("Doomsday Assistant")
            .setContentText("Tap alignment test")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        targetView?.let { view ->
            try { windowManager.removeViewImmediate(view) } catch (_: Exception) { }
        }
        targetView = null
        TapTestState.clear()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
