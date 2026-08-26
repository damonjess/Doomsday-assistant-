package com.damonjess.doomsdayassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView

/** A small temporary banner used instead of a blocking full-screen results overlay. */
class CaptureStatusOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var statusView: TextView? = null

    companion object {
        const val EXTRA_MESSAGE = "capture_status_message"
        private const val NOTIFICATION_ID = 203
        private const val CHANNEL_ID = "doomsday_capture_status"
        private const val DISMISS_AFTER_MS = 2_600L

        fun show(context: Context, message: String) {
            val intent = Intent(context, CaptureStatusOverlayService::class.java).putExtra(EXTRA_MESSAGE, message)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent) else context.startService(intent)
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        showBanner(intent?.getStringExtra(EXTRA_MESSAGE) ?: "Capture complete")
        return START_NOT_STICKY
    }

    private fun showBanner(message: String) {
        statusView?.let { previous ->
            try { windowManager.removeViewImmediate(previous) } catch (_: Exception) { }
        }
        val view = TextView(this).apply {
            text = "✓ $message"
            setTextColor(Color.WHITE)
            textSize = 15f
            setPadding(28, 16, 28, 16)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 32f
                setColor(Color.parseColor("#D91F5138"))
                setStroke(2, Color.parseColor("#7CFFFFFF"))
            }
            elevation = 20f
        }
        statusView = view
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 90
        }
        try { windowManager.addView(view, params) } catch (_: Exception) { stopSelf() }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ dismiss() }, DISMISS_AFTER_MS)
    }

    private fun dismiss() {
        statusView?.let { view -> try { windowManager.removeViewImmediate(view) } catch (_: Exception) { } }
        statusView = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Doomsday Capture Status", NotificationManager.IMPORTANCE_MIN)
            )
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID) else @Suppress("DEPRECATION") Notification.Builder(this)
        val built = notification.setContentTitle("Doomsday Assistant").setContentText("Capture status").setSmallIcon(android.R.drawable.ic_menu_camera).build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) startForeground(NOTIFICATION_ID, built, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(NOTIFICATION_ID, built)
    }

    override fun onDestroy() { dismiss(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null
}
