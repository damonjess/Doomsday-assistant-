package com.damonjess.doomsdayassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.Toast

class FloatingButtonService : Service() {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var floatingView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var mode = MODE_ANALYZE
    private var stoppedByUser = false
    private var lastTapTime = 0L
    private var captureInFlight = false

    private val recoveryRunnable = object : Runnable {
        override fun run() {
            if (!stoppedByUser) {
                ensureFloatingButton()
                mainHandler.postDelayed(this, RECOVERY_INTERVAL_MS)
            }
        }
    }

    companion object {
        const val MODE_ANALYZE = "analyze"
        const val MODE_SAVE_ARENA = "save_arena"
        const val ACTION_STOP = "com.damonjess.doomsdayassistant.STOP_FLOATING_BUTTON"
        const val ACTION_RESTORE = "com.damonjess.doomsdayassistant.RESTORE_FLOATING_BUTTON"
        private const val NOTIF_ID = 42
        private const val CHANNEL_ID = "doomsday_overlay"
        private const val RECOVERY_INTERVAL_MS = 2_000L
        private const val LONG_PRESS_MS = 600L
        const val EXTRA_CAPTURE_FINISHED = "capture_finished"

        private val OVERLAY_LOCK = Any()
        @Volatile private var globallyAttachedView: View? = null
        @Volatile private var globalWindowManager: WindowManager? = null

        private fun removeGloballyAttachedOverlay() {
            val view = globallyAttachedView ?: return
            try {
                globalWindowManager?.removeViewImmediate(view)
            } catch (_: Exception) {
                // The prior process/service may already have detached it.
            } finally {
                globallyAttachedView = null
                globalWindowManager = null
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        startForegroundCompat()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        ensureFloatingButton()
        mainHandler.post(recoveryRunnable)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stoppedByUser = true
                val stopCaptureIntent = Intent(this, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_STOP
                }
                startService(stopCaptureIntent)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RESTORE, null -> {
                stoppedByUser = false
                if (intent?.getBooleanExtra(EXTRA_CAPTURE_FINISHED, false) == true) {
                    captureInFlight = false
                    Toast.makeText(this, "Capture complete — button ready", Toast.LENGTH_SHORT).show()
                }
                ensureFloatingButton()
            }
        }
        return START_STICKY
    }

    private fun ensureFloatingButton() {
        if (stoppedByUser || !Settings.canDrawOverlays(this)) return
        synchronized(OVERLAY_LOCK) {
            val existing = floatingView
            if (existing != null && existing.isAttachedToWindow && globallyAttachedView === existing) return

            // A service restart can leave the old view visible even though this instance no longer
            // owns it. Remove that stale window before adding the one active control.
            safeRemoveFloatingButton()
            removeGloballyAttachedOverlay()
            try {
                val view = LayoutInflater.from(this).inflate(R.layout.floating_button, null)
                floatingView = view
                params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                    } else {
                        @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
                    },
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = 100
                    y = 200
                }
                installTouchHandler(view.findViewById(R.id.floating_button))
                windowManager.addView(view, params)
                globallyAttachedView = view
                globalWindowManager = windowManager
                Log.d("DoomsdayCapture", "Single floating button attached")
            } catch (error: Exception) {
                floatingView = null
                Log.e("DoomsdayCapture", "Could not attach floating button; will retry", error)
                mainHandler.postDelayed({ ensureFloatingButton() }, RECOVERY_INTERVAL_MS)
            }
        }
    }

    private fun installTouchHandler(button: ImageButton?) {
        button ?: return
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var isDragging = false
        var longPressTriggered = false
        var longPressRunnable: Runnable? = null

        button.setOnTouchListener { anchor, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params?.x ?: 100
                    initialY = params?.y ?: 200
                    touchX = event.rawX
                    touchY = event.rawY
                    isDragging = false
                    longPressTriggered = false
                    longPressRunnable = Runnable {
                        longPressTriggered = true
                        mode = MODE_SAVE_ARENA
                        Toast.makeText(this, "Saving hero…", Toast.LENGTH_SHORT).show()
                        triggerCapture()
                    }
                    mainHandler.postDelayed(longPressRunnable!!, LONG_PRESS_MS)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (!longPressTriggered && !isDragging &&
                        (kotlin.math.abs(dx) > 50 || kotlin.math.abs(dy) > 50)
                    ) {
                        longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                        isDragging = true
                    }
                    if (isDragging) {
                        params?.let { windowParams ->
                            windowParams.x = initialX + dx.toInt()
                            windowParams.y = initialY + dy.toInt()
                            try {
                                floatingView?.let { windowManager.updateViewLayout(it, windowParams) }
                            } catch (error: Exception) {
                                Log.w("DoomsdayCapture", "Floating button moved while detached", error)
                                ensureFloatingButton()
                            }
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    longPressRunnable?.let { mainHandler.removeCallbacks(it) }
                    if (event.action == MotionEvent.ACTION_UP && !isDragging && !longPressTriggered) {
                        val now = System.currentTimeMillis()
                        if (now - lastTapTime < 300) {
                            showModeMenu(anchor)
                        } else {
                            mode = MODE_ANALYZE
                            triggerCapture()
                        }
                        lastTapTime = now
                    }
                    isDragging = false
                }
            }
            true
        }
    }

    private fun triggerCapture() {
        try {
            if (captureInFlight) {
                Toast.makeText(this, "Already reading the current screen…", Toast.LENGTH_SHORT).show()
                return
            }
            if (ScreenCaptureState.resultCode != -1 || ScreenCaptureState.data == null) {
                Toast.makeText(this, "Start the assistant again to renew screen capture", Toast.LENGTH_LONG).show()
                ensureFloatingButton()
                return
            }
            captureInFlight = true
            Toast.makeText(this, "Reading hero profile…", Toast.LENGTH_SHORT).show()
            val captureIntent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_CAPTURE
                putExtra(ScreenCaptureService.EXTRA_MODE, mode)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(captureIntent)
            } else {
                startService(captureIntent)
            }
        } catch (error: Exception) {
            Log.e("DoomsdayCapture", "Could not start capture", error)
            captureInFlight = false
            Toast.makeText(this, "Capture could not start; the button is still ready", Toast.LENGTH_LONG).show()
            ensureFloatingButton()
        }
    }

    private fun showModeMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add("Open Arena of Doom").setOnMenuItemClickListener {
            startActivity(Intent(this, ArenaOfDoomActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            })
            true
        }
        popup.menu.add("Close Assistant").setOnMenuItemClickListener {
            stoppedByUser = true
            stopSelf()
            true
        }
        popup.show()
    }

    private fun safeRemoveFloatingButton() {
        val view = floatingView ?: return
        try {
            if (view.isAttachedToWindow) windowManager.removeView(view)
        } catch (error: Exception) {
            Log.w("DoomsdayCapture", "Floating button was already detached", error)
        } finally {
            if (globallyAttachedView === view) {
                globallyAttachedView = null
                globalWindowManager = null
            }
            floatingView = null
        }
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Doomsday Overlay", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val stopIntent = Intent(this, FloatingButtonService::class.java).apply { action = ACTION_STOP }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle("Doomsday Assistant")
            .setContentText("Capture button active")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Stop", stopPendingIntent)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onDestroy() {
        stoppedByUser = true
        mainHandler.removeCallbacksAndMessages(null)
        safeRemoveFloatingButton()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
