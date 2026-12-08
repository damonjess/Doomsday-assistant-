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
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Draws temporary rings over gem-node candidates on the world map.
 *
 * The window is not touchable, so the game stays fully usable underneath; it clears itself after a
 * few seconds because the rings are a snapshot of one scan and would drift if the map is dragged.
 */
class MapMarkerOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null

    companion object {
        private const val NOTIF_ID = 205
        private const val CHANNEL_ID = "doomsday_map_markers"
        private const val DISMISS_AFTER_MS = 15_000L
        internal const val DISMISS_SECONDS = 15
        private const val EXTRA_X = "marker_x"
        private const val EXTRA_Y = "marker_y"
        private const val EXTRA_RADIUS = "marker_radius"
        private const val EXTRA_SCORE = "marker_score"

        fun show(context: Context, nodes: List<MapNodeDetector.Node>) {
            if (nodes.isEmpty()) return
            val intent = Intent(context, MapMarkerOverlayService::class.java).apply {
                putExtra(EXTRA_X, nodes.map { it.x }.toFloatArray())
                putExtra(EXTRA_Y, nodes.map { it.y }.toFloatArray())
                putExtra(EXTRA_RADIUS, nodes.map { it.radius }.toFloatArray())
                putExtra(EXTRA_SCORE, nodes.map { it.score }.toFloatArray())
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun clear(context: Context) {
            context.stopService(Intent(context, MapMarkerOverlayService::class.java))
        }
    }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat()
        val xs = intent?.getFloatArrayExtra(EXTRA_X) ?: floatArrayOf()
        val ys = intent?.getFloatArrayExtra(EXTRA_Y) ?: floatArrayOf()
        val radii = intent?.getFloatArrayExtra(EXTRA_RADIUS) ?: floatArrayOf()
        val scores = intent?.getFloatArrayExtra(EXTRA_SCORE) ?: floatArrayOf()
        val count = minOf(xs.size, ys.size, radii.size)
        if (count == 0) {
            stopSelf()
            return START_NOT_STICKY
        }
        val nodes = (0 until count).map { index ->
            MapNodeDetector.Node(
                x = xs[index],
                y = ys[index],
                radius = radii[index],
                score = scores.getOrElse(index) { 0f }
            )
        }
        showMarkers(nodes)
        return START_NOT_STICKY
    }

    private fun showMarkers(nodes: List<MapNodeDetector.Node>) {
        removeOverlay()
        val view = MarkerView(this).apply { this.nodes = nodes }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }
        try {
            windowManager.addView(view, params)
            overlayView = view
        } catch (_: Exception) {
            stopSelf()
            return
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ dismiss() }, DISMISS_AFTER_MS)
    }

    private fun dismiss() {
        removeOverlay()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION") stopForeground(true)
        }
        stopSelf()
    }

    private fun removeOverlay() {
        overlayView?.let { view ->
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: Exception) {
                // Already detached.
            }
        }
        overlayView = null
    }

    private fun startForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Map markers", NotificationManager.IMPORTANCE_MIN)
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle("Doomsday Assistant")
            .setContentText("Gem candidates marked on the map")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        removeOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private class MarkerView(context: Context) : View(context) {

        var nodes: List<MapNodeDetector.Node> = emptyList()
        private val density = resources.displayMetrics.density

        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f * density
            color = Color.parseColor("#FF3BE6FF")
            setShadowLayer(8f, 0f, 0f, Color.parseColor("#CC00323F"))
        }
        private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E6001A22")
        }
        private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 13f * density
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
        }
        private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFE7FBFF")
            textSize = 14f * density
            textAlign = Paint.Align.CENTER
            setShadowLayer(6f, 0f, 0f, Color.BLACK)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val viewWidth = width.toFloat()
            val viewHeight = height.toFloat()
            if (viewWidth <= 0f || viewHeight <= 0f) return
            val ringRadius = (viewWidth * 0.035f).coerceAtLeast(22f * density)

            nodes.forEachIndexed { index, node ->
                val centreX = node.x * viewWidth
                val centreY = node.y * viewHeight
                canvas.drawCircle(centreX, centreY, ringRadius, ringPaint)
                val badgeY = (centreY - ringRadius - 14f * density).coerceAtLeast(96f * density)
                canvas.drawCircle(centreX, badgeY, 12f * density, badgePaint)
                canvas.drawText("${index + 1}", centreX, badgeY + 4.5f * density, badgeTextPaint)
            }

            val label = "${nodes.size} gem candidates - clears in ${DISMISS_SECONDS}s"
            canvas.drawText(label, viewWidth / 2f, 72f * density, hintPaint)
        }
    }
}
