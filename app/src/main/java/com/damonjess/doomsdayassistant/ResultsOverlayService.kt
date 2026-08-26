package com.damonjess.doomsdayassistant

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.*
import android.widget.*

class ResultsOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null

    companion object {
        private const val NOTIF_ID = 202
        private const val CHANNEL_ID = "doomsday_results"
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Staged captures now persist data for in-app analysis. Retain this service only as a safe
        // compatibility endpoint for any old caller; never obscure the game with a full-screen panel.
        val title = intent?.getStringExtra("title") ?: "Capture complete"
        CaptureStatusOverlayService.show(this, "$title saved — open Arena for analysis")
        stopSelf()
        return START_NOT_STICKY
    }

    private fun showOverlay(intent: Intent?) {
        if (overlayView != null) {
            windowManager.removeView(overlayView)
            overlayView = null
        }

        val view = LayoutInflater.from(this).inflate(R.layout.results_overlay, null)
        overlayView = view

        val title = view.findViewById<TextView>(R.id.results_title)
        val scoreBar = view.findViewById<ProgressBar>(R.id.priority_score_bar)
        val scoreText = view.findViewById<TextView>(R.id.priority_score_text)
        val upgradesTabButton = view.findViewById<Button>(R.id.upgrades_tab_button)
        val arenaTabButton = view.findViewById<Button>(R.id.arena_tab_button)
        val recommendationsText = view.findViewById<TextView>(R.id.recommendations_text)
        val arenaText = view.findViewById<TextView>(R.id.arena_text)
        val closeButton = view.findViewById<Button>(R.id.close_button)

        val screenTitle = intent?.getStringExtra("title") ?: "Analysis"
        val priorityScore = intent?.getIntExtra("priority_score", 50) ?: 50
        val headers = intent?.getStringArrayListExtra("sections_headers") ?: arrayListOf()
        val items = intent?.getStringArrayListExtra("sections_items") ?: arrayListOf()

        title.text = screenTitle
        scoreBar.progress = priorityScore
        scoreText.text = "Priority: $priorityScore/100"
        scoreText.setTextColor(
            when {
                priorityScore >= 80 -> android.graphics.Color.parseColor("#ff4444")
                priorityScore >= 50 -> android.graphics.Color.parseColor("#ffaa00")
                else -> android.graphics.Color.parseColor("#4CAF50")
            }
        )

        val allText = StringBuilder()
        for (i in headers.indices) {
            allText.appendLine("═══ ${headers[i]} ═══")
            allText.appendLine(items.getOrElse(i) { "" })
            allText.appendLine()
        }

        recommendationsText.text = allText.toString().trim()

        fun showUpgrades() {
            recommendationsText.visibility = View.VISIBLE
            arenaText.visibility = View.GONE
            upgradesTabButton.setBackgroundColor(android.graphics.Color.parseColor("#e94560"))
            arenaTabButton.setBackgroundColor(android.graphics.Color.parseColor("#333333"))
        }
        fun showArena() {
            recommendationsText.visibility = View.GONE
            arenaText.visibility = View.VISIBLE
            if (arenaText.text.isEmpty()) {
                arenaText.text = "Arena pairing is available in the Arena of Doom screen.\n\nDouble-tap the one floating button and choose Open Arena of Doom."
            }
            upgradesTabButton.setBackgroundColor(android.graphics.Color.parseColor("#333333"))
            arenaTabButton.setBackgroundColor(android.graphics.Color.parseColor("#e94560"))
        }
        upgradesTabButton.setOnClickListener { showUpgrades() }
        arenaTabButton.setOnClickListener { showArena() }
        showUpgrades()

        closeButton.setOnClickListener {
            closeOverlay()
        }

        view.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) {
                val y = event.y
                if (y < view.height * 0.2f) {
                    closeOverlay()
                }
            }
            true
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        )

        windowManager.addView(view, params)
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Analysis Results", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Doomsday Analysis")
            .setContentText("Results ready")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .build()
    }

    private fun closeOverlay() {
        overlayView?.let { 
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        overlayView = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onDestroy() {
        closeOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
