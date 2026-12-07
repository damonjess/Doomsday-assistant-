package com.damonjess.doomsdayassistant

import android.R
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.util.Log
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Process
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast

class ScreenCaptureService : Service() {

    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var storage: HeroCaptureStorage
    private var isInitialized = false
    @Volatile private var captureInProgress = false
    private var inventorySession: InventoryScannerSession? = null
    private var isScanningInventory = false

    companion object {
        const val EXTRA_MODE = "capture_mode"
        const val ACTION_CAPTURE = "com.damonjess.doomsdayassistant.CAPTURE"
        const val ACTION_STOP = "com.damonjess.doomsdayassistant.STOP_CAPTURE"
        const val MODE_ANALYZE = "analyze"
        const val MODE_SAVE_ARENA = "save_arena"
        const val MODE_SCAN_INVENTORY = "scan_inventory"
        const val MODE_AUTO_SELECT = "auto_select"
        const val ACTION_STOP_INVENTORY = "com.damonjess.doomsdayassistant.STOP_INVENTORY"
        private const val NOTIF_ID = 1337
        private const val CHANNEL_ID = "doomsday_capture"
    }

    override fun onCreate() {
        super.onCreate()
        storage = HeroCaptureStorage(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_STOP) {
            stopMe()
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_STOP_INVENTORY) {
            isScanningInventory = false
            inventorySession = null
            CaptureStatusOverlayService.show(this, "Inventory Scan Stopped")
            FloatingButtonService.notifyCaptureFinished()
            return START_NOT_STICKY
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, buildNotification())
        }

        val mode = intent?.getStringExtra(EXTRA_MODE) ?: MODE_ANALYZE
        Log.d("DoomsdayCapture", "Service command received. Action: ${intent?.action}, Mode: $mode")

        if (ScreenCaptureState.mediaProjection == null) {
            val rc = ScreenCaptureState.resultCode
            val d = ScreenCaptureState.data
            if (rc == 0 || d == null) {
                toast("⚠️ Start the assistant from the app first!")
                stopMe()
                return START_NOT_STICKY
            }
            try {
                val mgr = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                ScreenCaptureState.mediaProjection = mgr.getMediaProjection(rc, d)
                toast("🎥 Screen capture ready")
            } catch (e: Exception) {
                Log.e("DoomsdayCapture", "Failed to get MediaProjection: ${e.message}", e)
                ScreenCaptureState.mediaProjection = null
                ScreenCaptureState.resultCode = 0
                ScreenCaptureState.data = null
                toast("⚠️ Session expired — restart the assistant from the app")
                stopMe()
                return START_NOT_STICKY
            }
        }

        if (!isInitialized) {
            initProjection()
        }

        if (intent?.action == ACTION_CAPTURE) {
            when (mode) {
                MODE_SCAN_INVENTORY -> {
                    if (!isScanningInventory) {
                        isScanningInventory = true
                        inventorySession = InventoryScannerSession()
                        startContinuousInventoryScan()
                    }
                    FloatingButtonService.notifyCaptureFinished()
                }
                else -> {
                    if (captureInProgress) {
                        status("Still reading the previous page — please wait")
                        return START_STICKY
                    }
                    captureInProgress = true
                    val worker = HandlerThread("DoomsdayCapture", Process.THREAD_PRIORITY_BACKGROUND)
                    worker.start()
                    val bg = Handler(worker.looper)
                    bg.post {
                        var rawBitmap: Bitmap? = null
                        var croppedBitmap: Bitmap? = null
                        try {
                            Thread.sleep(350)
                            rawBitmap = captureScreenWithRetry()
                            if (rawBitmap != null && mode == MODE_AUTO_SELECT) {
                                autoSelectFromScreen(rawBitmap)
                            } else if (rawBitmap != null) {
                                // CRITICAL FIX: Trim off black letterbox borders before the analyzer runs
                                // so the screen percentages align with the actual game UI.
                                croppedBitmap = ProfileEvidenceStore.cropGameSurface(rawBitmap)
                                
                                Log.d("DoomsdayCapture", "Bitmap captured and cropped: ${croppedBitmap.width}x${croppedBitmap.height}")
                                status("Reading page…")
                                
                                val stats = StatsExtractor(croppedBitmap).extract()
                                val detectedScreen = ScreenTypeDetector().detectScreen(croppedBitmap)
                                when (detectedScreen.screenType) {
                                    ScreenType.HERO_PROFILE -> {
                                        val evidencePath = ProfileEvidenceStore.save(this@ScreenCaptureService, croppedBitmap)
                                        if (evidencePath == null) {
                                            status("Could not retain the Profile image — tap capture again")
                                        } else {
                                            requestHeroConfirmation(stats, evidencePath)
                                            status("Review the captured Profile before saving it")
                                        }
                                    }
                                    ScreenType.TALENT_TREE -> {
                                        val savedHero = storage.saveTalentForActive(
                                            TalentScreenAnalyzer().analyze(croppedBitmap, detectedScreen.rawText)
                                        )
                                        status(if (savedHero != null) {
                                            "Saved ${savedHero.name} Talent Tree — open Skills next"
                                        } else {
                                            "Save a reviewed Hero Profile first"
                                        })
                                    }
                                    ScreenType.SKILLS_DETAIL -> {
                                        val savedHero = storage.saveSkillForActive(
                                            SkillsScreenAnalyzer().analyze(croppedBitmap, detectedScreen.rawText)
                                        )
                                        status(if (savedHero != null) {
                                            "Saved ${savedHero.name} skill — capture another or open Arena"
                                        } else {
                                            "Save a reviewed Hero Profile first"
                                        })
                                    }
                                    ScreenType.ARMAMENTS -> {
                                        val savedHero = storage.saveArmamentsForActive(
                                            ArmamentsScreenAnalyzer().analyze(croppedBitmap, detectedScreen.rawText)
                                        )
                                        status(if (savedHero != null) {
                                            "Saved ${savedHero.name} Armaments"
                                        } else {
                                            "Save a reviewed Hero Profile first"
                                        })
                                    }
                                    ScreenType.BEAST_INFO -> {
                                        val parsed = BeastScreenAnalyzer().analyze(croppedBitmap, detectedScreen.rawText)
                                        if (!parsed.isUsable) {
                                            status("Could not read this beast — keep the Beast Info page fully visible and tap again")
                                        } else {
                                            val existing = storage.getAllBeasts()
                                                .firstOrNull { it.name.equals(parsed.name, ignoreCase = true) }
                                            val beast = parsed.toBeast().let { fresh ->
                                                if (existing != null) fresh.copy(id = existing.id, addedAt = existing.addedAt) else fresh
                                            }
                                            storage.saveBeast(beast)
                                            val typePart = if (parsed.typeDetected) " ${beast.type.label}" else ""
                                            // The main beast tab has no ATK/DEF/HP panel; saying so is clearer
                                            // than listing every stat that could not be read.
                                            val hint = if (parsed.attack <= 0) {
                                                " — open Attributes and capture again to fill ATK/DEF/HP"
                                            } else {
                                                ""
                                            }
                                            status("Saved beast ${beast.name}$typePart Lv${beast.level}$hint")
                                        }
                                    }
                                    else -> status("Open a Hero Profile, Beast Info, Talent Tree, Skills, or Armaments page first")
                                }
                            } else {
                                Log.e("DoomsdayCapture", "Bitmap capture failed")
                                status("Capture failed — tap the button again")
                            }
                        } catch (e: Exception) {
                            Log.e("DoomsdayCapture", "Capture error", e)
                            status("Capture error — button remains ready")
                        } finally {
                            // Clean up bitmaps to free memory
                            if (rawBitmap != null && rawBitmap !== croppedBitmap) {
                                rawBitmap.recycle()
                            }
                            captureInProgress = false
                            worker.quitSafely()
                            FloatingButtonService.notifyCaptureFinished()
                        }
                    }
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun startContinuousInventoryScan() {
        val worker = HandlerThread("InventoryScanner", Process.THREAD_PRIORITY_BACKGROUND)
        worker.start()
        val bg = Handler(worker.looper)

        val scanRunnable = object : Runnable {
            override fun run() {
                if (!isScanningInventory) {
                    worker.quitSafely()
                    return
                }

                val bitmap = captureScreen() // Use raw uncropped screen for inventory
                if (bitmap != null) {
                    val currentTotalStr = inventorySession?.processFrame(bitmap) ?: "0m"
                    // Show live updating total
                    status("Total Speedups: $currentTotalStr\n(Scroll slowly...)")
                    bitmap.recycle()
                }

                // Schedule next frame in 800ms
                if (isScanningInventory) {
                    bg.postDelayed(this, 800)
                }
            }
        }
        bg.post(scanRunnable)
    }

    private fun initProjection() {
        val projection = ScreenCaptureState.mediaProjection
        if (projection == null) {
            Log.e("DoomsdayCapture", "Cannot init: MediaProjection is null")
            return
        }

        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(metrics)
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val density = metrics.densityDpi

        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Log.d("DoomsdayCapture", "MediaProjection session stopped")
                ScreenCaptureState.mediaProjection = null
                ScreenCaptureState.resultCode = 0
                ScreenCaptureState.data = null

                isInitialized = false
                virtualDisplay?.release()
                virtualDisplay = null
                imageReader?.close()
                imageReader = null
            }
        }, mainHandler)

        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        virtualDisplay = projection.createVirtualDisplay(
            "DoomsdayCapture",
            w, h, density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, null
        )
        
        isInitialized = true
        Log.d("DoomsdayCapture", "Projection and VirtualDisplay initialized")
    }

    private fun captureScreenWithRetry(): Bitmap? {
        repeat(6) {
            captureScreen()?.let { return it }
            Thread.sleep(125)
        }
        return null
    }

    private fun captureScreen(): Bitmap? {
        val image = imageReader?.acquireLatestImage() ?: return null
        try {
            val planes = image.planes
            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * image.width

            val bitmap = Bitmap.createBitmap(
                image.width + rowPadding / pixelStride,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            bitmap.copyPixelsFromBuffer(buffer)
            return Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
        } finally {
            image.close()
        }
    }

    /**
     * Taps the two recommended heroes on the visible Arena hero grid. The screenshot is used
     * uncropped because the tap coordinates must match the real display, not the cropped game
     * surface used by the profile analyzers.
     */
    private fun autoSelectFromScreen(bitmap: Bitmap) {
        val roster = storage.getReviewedHeroes()
        if (roster.size < 2) {
            status("Capture and review two hero Profiles before auto-selecting an Arena pair")
            return
        }
        val pair = ArenaPairAdvisor.findBestPair(roster)
        if (pair == null) {
            status("No valid hero pair was found — re-capture the hero Profiles")
            return
        }
        if (!ArenaAutoSelectService.isEnabled(this)) {
            status("Turn on Doomsday Arena Auto-Select in Settings › Accessibility")
            return
        }
        if (!ArenaAutoSelectService.isRunning()) {
            status("Auto-Select is enabled but not running — toggle it in Accessibility")
            return
        }

        val names = listOf(pair.first.name, pair.second.name)
        status("Looking for ${names.joinToString(" and ")} on this screen…")
        val tokens = ArenaScreenTextReader().read(bitmap)
        val targets = ArenaAutoSelectPlanner.findTargets(tokens, names)
        val missing = names.filter { name -> targets.none { it.heroName == name } }
        if (targets.isEmpty()) {
            status("Could not find ${missing.joinToString(" and ")} — open the Arena hero grid with both portraits visible")
            return
        }
        if (targets.size < 2) {
            status("Found ${targets.first().heroName} but not ${missing.joinToString(" and ")} — scroll the hero list and tap again")
            return
        }

        ArenaAutoSelectService.tapHeroes(
            points = targets.map { android.graphics.PointF(it.x, it.y) },
            onProgress = { done -> status("Selecting hero $done of ${targets.size}…") },
            onFinish = { ok ->
                if (ok) {
                    status("Selected ${names.joinToString(" + ")} — confirm the formation in game")
                } else {
                    status("Auto-select tap was interrupted — try again from the floating button")
                }
            }
        )
    }

    private fun requestHeroConfirmation(stats: StatsExtractor.GameStats, evidencePath: String) {
        mainHandler.post {
            stopService(Intent(this@ScreenCaptureService, HeroPickerOverlay::class.java))
            val reviewIntent = Intent(this@ScreenCaptureService, ProfileReviewActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra("level", stats.level)
                putExtra("power", stats.power)
                putExtra("stars", stats.stars)
                putExtra("skills", stats.skillLevels.toIntArray())
                putExtra("dmg", stats.dmg)
                putExtra("hp", stats.hp)
                putExtra("def", stats.def)
                putExtra("squad", stats.squad)
                putExtra("squad_type", stats.squadType)
                putStringArrayListExtra("profile_tags", ArrayList(stats.profileTags))
                putExtra("detected_hero_name", stats.detectedHeroName)
                putExtra("profile_evidence_path", evidencePath)
            }
            startActivity(reviewIntent)
        }
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Screen Capture", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Doomsday Assistant")
            .setContentText("Active")
            .setSmallIcon(R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()
    }

    private fun stopMe() {
        isInitialized = false
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        ScreenCaptureState.mediaProjection?.stop()
        ScreenCaptureState.mediaProjection = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    private fun status(message: String) {
        try {
            CaptureStatusOverlayService.show(this, message)
        } catch (_: Exception) {
            toast(message)
        }
    }

    private fun toast(message: String) {
        mainHandler.post {
            Toast.makeText(this@ScreenCaptureService, message, Toast.LENGTH_LONG).show()
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
