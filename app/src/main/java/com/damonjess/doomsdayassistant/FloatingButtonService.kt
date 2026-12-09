package com.damonjess.doomsdayassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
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

/**
 * Owns exactly one floating capture control for the current assistant session.
 * There is deliberately no repeating recovery timer: restarting or re-adding an already visible
 * window was the source of duplicate buttons in previous builds.
 */
class FloatingButtonService : Service() {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private var floatingView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var isCaptureInFlight = false
    private var rejectedDuplicateSession = false
    private var pendingSingleTap: Runnable? = null
    private var prefs: SharedPreferences? = null

    /** Clears a capture flag that a crashed or killed capture worker never cleared. */
    private val captureWatchdog = Runnable {
        if (isCaptureInFlight) {
            isCaptureInFlight = false
            Log.w("DoomsdayCapture", "Capture watchdog released a stuck in-flight flag")
        }
    }

    companion object {
        const val MODE_ANALYZE = "analyze"
        const val MODE_SAVE_ARENA = "save_arena"
        const val ACTION_STOP = "com.damonjess.doomsdayassistant.STOP_FLOATING_BUTTON"
        const val ACTION_RESTORE = "com.damonjess.doomsdayassistant.RESTORE_FLOATING_BUTTON"
        const val EXTRA_CAPTURE_FINISHED = "capture_finished"
        private val SESSION_LOCK = Any()
        @Volatile private var activeInstance: FloatingButtonService? = null

        /** Returns true only while this process owns an attached capture overlay. */
        fun isOverlayActive(): Boolean = synchronized(SESSION_LOCK) {
            activeInstance?.floatingView != null
        }

        /** Called by the capture service; it never starts or attaches an overlay. */
        fun notifyCaptureFinished() {
            activeInstance?.mainHandler?.post {
                activeInstance?.finishCapture()
            }
        }

        private const val NOTIF_ID = 42
        private const val CHANNEL_ID = "doomsday_overlay"
        private const val LONG_PRESS_MS = 600L
        private const val DOUBLE_TAP_MS = 320L
        private const val CAPTURE_WATCHDOG_MS = 25_000L
        private const val PREFS_NAME = "DoomsdayFloatingButton"
        private const val KEY_X = "floating_x"
        private const val KEY_Y = "floating_y"
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        synchronized(SESSION_LOCK) {
            if (activeInstance != null && activeInstance !== this) {
                rejectedDuplicateSession = true
                stopSelf()
                return
            }
            activeInstance = this
        }
        startForegroundCompat()
        attachButtonIfNeeded()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (rejectedDuplicateSession) return START_NOT_STICKY
        when (intent?.action) {
            ACTION_STOP -> {
                stopCaptureService()
                removeButtonSafely()
                stopSelfResult(startId)
                return START_NOT_STICKY
            }
            ACTION_RESTORE -> {
                // A capture completion must never restart or re-attach the overlay. The original
                // button stays alive for the full session, so only clear its in-progress state.
                if (intent.getBooleanExtra(EXTRA_CAPTURE_FINISHED, false)) {
                    finishCapture()
                }
            }
            else -> attachButtonIfNeeded()
        }
        // A fresh Start Assistant action is required after an app process failure; do not allow
        // Android to relaunch an old overlay session in the background.
        return START_NOT_STICKY
    }

    private fun attachButtonIfNeeded() {
        if (!Settings.canDrawOverlays(this)) {
            Log.w("DoomsdayCapture", "Floating button not attached: overlay permission is missing")
            Toast.makeText(
                this,
                "Allow display over other apps, then start the assistant again",
                Toast.LENGTH_LONG
            ).show()
            stopSelf()
            return
        }

        // Window attachment is asynchronous.  Checking isAttachedToWindow here created a race:
        // a second service start could clear this reference before the first window reported itself
        // attached, leaving that first red button visible and adding another one.  A non-null view
        // is the single source of truth for this service session.
        if (floatingView != null) return

        try {
            val view = LayoutInflater.from(this).inflate(R.layout.floating_button, null)
            val metrics = resources.displayMetrics
            val savedX = prefs?.getInt(KEY_X, 100) ?: 100
            val savedY = prefs?.getInt(KEY_Y, 200) ?: 200
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
                },
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = savedX.coerceIn(0, maxOf(0, metrics.widthPixels - 32))
                y = savedY.coerceIn(0, maxOf(0, metrics.heightPixels - 32))
            }
            installTouchHandler(view.findViewById(R.id.floating_button))
            windowManager.addView(view, params)
            floatingView = view
            layoutParams = params
            Log.d("DoomsdayCapture", "One floating button attached")
        } catch (error: Exception) {
            floatingView = null
            layoutParams = null
            Log.e("DoomsdayCapture", "Unable to attach floating button", error)
            Toast.makeText(this, "Overlay unavailable — restart the assistant", Toast.LENGTH_LONG).show()
        }
    }

    private fun installTouchHandler(button: ImageButton?) {
        button ?: return
        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f
        var dragging = false
        var longPressed = false
        var secondTap = false
        var longPress: Runnable? = null

        button.setOnTouchListener { anchor, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = layoutParams?.x ?: 100
                    initialY = layoutParams?.y ?: 200
                    touchX = event.rawX
                    touchY = event.rawY
                    dragging = false
                    longPressed = false
                    secondTap = false
                    // A pending single-tap capture must not fire while the second tap starts.
                    pendingSingleTap?.let { mainHandler.removeCallbacks(it) }
                    if (pendingSingleTap != null) {
                        pendingSingleTap = null
                        secondTap = true
                    }
                    longPress = Runnable {
                        longPressed = true
                        // README behaviour: a long press ends Auto-Play; otherwise it opens the menu.
                        if (ScreenCaptureService.isAutoPlaying()) {
                            stopAutoPlay()
                            Toast.makeText(this, "Auto-Play stopped", Toast.LENGTH_SHORT).show()
                        } else {
                            showMenu(anchor)
                        }
                    }
                    mainHandler.postDelayed(longPress!!, LONG_PRESS_MS)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - touchX
                    val dy = event.rawY - touchY
                    if (!dragging && (kotlin.math.abs(dx) > 40 || kotlin.math.abs(dy) > 40)) {
                        longPress?.let { mainHandler.removeCallbacks(it) }
                        dragging = true
                    }
                    if (dragging) {
                        val params = layoutParams ?: return@setOnTouchListener true
                        params.x = initialX + dx.toInt()
                        params.y = initialY + dy.toInt()
                        try {
                            floatingView?.let { windowManager.updateViewLayout(it, params) }
                        } catch (error: Exception) {
                            Log.e("DoomsdayCapture", "Overlay move failed", error)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    longPress?.let { mainHandler.removeCallbacks(it) }
                    if (event.actionMasked == MotionEvent.ACTION_UP && !dragging && !longPressed) {
                        if (secondTap) {
                            // Double tap: open the menu. No capture starts, so every menu action
                            // is immediately available.
                            showMenu(anchor)
                        } else {
                            // Delay a single tap so a second tap can open the menu instead. A tap
                            // that starts a capture on the first press made the menu unusable.
                            val capture = Runnable {
                                pendingSingleTap = null
                                requestCapture(MODE_ANALYZE)
                            }
                            pendingSingleTap = capture
                            mainHandler.postDelayed(capture, DOUBLE_TAP_MS)
                        }
                    } else if (dragging) {
                        layoutParams?.let { params ->
                            prefs?.edit()
                                ?.putInt(KEY_X, params.x)
                                ?.putInt(KEY_Y, params.y)
                                ?.apply()
                        }
                    }
                    dragging = false
                }
            }
            true
        }
    }

    private fun hasCaptureSession(): Boolean =
        ScreenCaptureState.resultCode != 0 && ScreenCaptureState.data != null

    private fun requestCapture(mode: String) {
        if (isCaptureInFlight) {
            Toast.makeText(this, "Already reading the current screen…", Toast.LENGTH_SHORT).show()
            return
        }
        if (!hasCaptureSession()) {
            openCaptureSetup("Screen capture expired — tap Start Assistant to renew it")
            return
        }

        beginCaptureWait()
        val message = when (mode) {
            ScreenCaptureService.MODE_SCAN_INVENTORY -> "Starting speedup scan…"
            ScreenCaptureService.MODE_AUTO_SELECT -> "Finding your best pair on this screen…"
            else -> "Reading the current page…"
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        try {
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_CAPTURE
                putExtra(ScreenCaptureService.EXTRA_MODE, mode)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (error: Exception) {
            finishCapture()
            Log.e("DoomsdayCapture", "Capture start failed", error)
            Toast.makeText(this, "Capture failed to start — button remains active", Toast.LENGTH_LONG).show()
        }
    }

    private fun beginCaptureWait() {
        isCaptureInFlight = true
        mainHandler.removeCallbacks(captureWatchdog)
        mainHandler.postDelayed(captureWatchdog, CAPTURE_WATCHDOG_MS)
    }

    private fun finishCapture() {
        isCaptureInFlight = false
        mainHandler.removeCallbacks(captureWatchdog)
    }

    private fun showMenu(anchor: View) {
        try {
            showMenuUnsafe(anchor)
        } catch (error: Exception) {
            // PopupMenu.show() can throw BadTokenException on some OEM overlays.
            Log.e("DoomsdayCapture", "Floating menu could not open", error)
            Toast.makeText(this, "Menu unavailable — reopen the app", Toast.LENGTH_LONG).show()
        }
    }

    private fun showMenuUnsafe(anchor: View) {
        PopupMenu(this, anchor).apply {
            menu.add("Open Arena of Doom").setOnMenuItemClickListener {
                startActivity(Intent(this@FloatingButtonService, ArenaOfDoomActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                })
                true
            }
            menu.add("🎯 Auto-Select Best Pair").setOnMenuItemClickListener {
                requestCapture(ScreenCaptureService.MODE_AUTO_SELECT)
                true
            }
            menu.add(if (ScreenCaptureService.isAutoPlaying()) "⏹ Stop Auto-Play" else "▶ Auto-Play").setOnMenuItemClickListener {
                if (ScreenCaptureService.isAutoPlaying()) {
                    stopAutoPlay()
                } else {
                    startAutomation(ScreenCaptureService.MODE_AUTO_PLAY, "Auto-Play is reading the screen…")
                }
                true
            }
            menu.add("🎁 Collect Everything").setOnMenuItemClickListener {
                startAutomation(ScreenCaptureService.MODE_COLLECT_ALL, "Looking for collect buttons…")
                true
            }
            menu.add("🧪 Test OCR (no taps)").setOnMenuItemClickListener {
                startTestOcr()
                true
            }
            menu.add("💎 Find Gem Nodes").setOnMenuItemClickListener {
                requestCapture(ScreenCaptureService.MODE_MAP_SCAN)
                true
            }
            menu.add("✖ Clear Map Markers").setOnMenuItemClickListener {
                MapMarkerOverlayService.clear(this@FloatingButtonService)
                Toast.makeText(this@FloatingButtonService, "Map markers cleared", Toast.LENGTH_SHORT).show()
                true
            }
            menu.add("Start Speedup Scan").setOnMenuItemClickListener {
                requestCapture(ScreenCaptureService.MODE_SCAN_INVENTORY)
                true
            }
            menu.add("Stop Speedup Scan").setOnMenuItemClickListener {
                startService(Intent(this@FloatingButtonService, ScreenCaptureService::class.java).apply {
                    action = ScreenCaptureService.ACTION_STOP_INVENTORY
                })
                true
            }
            menu.add("🔄 Renew screen capture").setOnMenuItemClickListener {
                openCaptureSetup("Tap Start Assistant to renew screen capture")
                true
            }
            menu.add("Close Assistant").setOnMenuItemClickListener {
                stopCaptureService()
                stopSelf()
                true
            }
            show()
        }
    }

    /**
     * A MediaProjection consent token can only be requested from an Activity. Opening the app with
     * a renewal flag is the only way out when the system has stopped the capture session, so the
     * button never becomes a dead end.
     */
    private fun openCaptureSetup(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
        try {
            startActivity(Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_RENEW_CAPTURE, true)
            })
        } catch (error: Exception) {
            Log.e("DoomsdayCapture", "Could not open the app to renew screen capture", error)
        }
    }

    /** Starts a long-running automation loop without blocking the button on a single capture. */
    private fun startAutomation(mode: String, message: String) {
        if (!hasCaptureSession()) {
            openCaptureSetup("Screen capture expired — tap Start Assistant to renew it")
            return
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        try {
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_CAPTURE
                putExtra(ScreenCaptureService.EXTRA_MODE, mode)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (error: Exception) {
            Log.e("DoomsdayCapture", "Automation start failed", error)
            Toast.makeText(this, "Could not start — the button remains active", Toast.LENGTH_LONG).show()
        }
    }

    /** Captures one frame for the Diagnostics screen; never taps. */
    private fun startTestOcr() {
        if (!hasCaptureSession()) {
            openCaptureSetup("Tap Start Assistant to set up screen capture first")
            return
        }
        try {
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_TEST_OCR
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
            Toast.makeText(this, "Reading one frame — nothing will be tapped", Toast.LENGTH_SHORT).show()
        } catch (error: Exception) {
            Log.e("DoomsdayCapture", "Test OCR start failed", error)
            Toast.makeText(this, "Could not start Test OCR", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopAutoPlay() {
        try {
            startService(Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_STOP_AUTO_PLAY
            })
        } catch (error: Exception) {
            Log.w("DoomsdayCapture", "Auto-Play was already stopped", error)
        }
    }

    private fun stopCaptureService() {
        try {
            startService(Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_STOP
            })
        } catch (error: Exception) {
            Log.w("DoomsdayCapture", "Capture service was already stopped", error)
        }
    }

    private fun removeButtonSafely() {
        pendingSingleTap?.let { mainHandler.removeCallbacks(it) }
        pendingSingleTap = null
        val view = floatingView ?: return
        try {
            // Removal must be attempted even when attachment has not yet been reported.  Otherwise
            // the first window can remain orphaned while the service loses its only reference to it.
            windowManager.removeViewImmediate(view)
        } catch (error: Exception) {
            Log.w("DoomsdayCapture", "Overlay was already detached", error)
        } finally {
            floatingView = null
            layoutParams = null
        }
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Doomsday Overlay", NotificationManager.IMPORTANCE_LOW)
            )
        }
        val stopIntent = Intent(this, FloatingButtonService::class.java).apply { action = ACTION_STOP }
        val stopPendingIntent = PendingIntent.getService(
            this, 0, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notificationBuilder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        val notification = notificationBuilder
            .setContentTitle("Doomsday Assistant")
            .setContentText("One capture button active")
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
        synchronized(SESSION_LOCK) {
            if (activeInstance === this) activeInstance = null
        }
        mainHandler.removeCallbacksAndMessages(null)
        pendingSingleTap = null
        isCaptureInFlight = false
        removeButtonSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
