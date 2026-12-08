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
import android.graphics.PointF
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
import java.util.Random

class ScreenCaptureService : Service() {

    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var storage: HeroCaptureStorage
    private var isInitialized = false
    @Volatile private var captureInProgress = false
    private var inventorySession: InventoryScannerSession? = null
    private var isScanningInventory = false
    private var autoPlayRunning = false
    private var autoPlayWorker: HandlerThread? = null
    private var autoPlayTaps = 0
    private var autoPlayMisses = 0
    private var autoPlayStartedAt = 0L
    private var autoPlayStatusCounter = 0
    private var collectRunning = false
    private var collectWorker: HandlerThread? = null
    private var collectPass = 0
    private var collectTaps = 0
    private var lastCollectSignature = ""
    private val random = Random()

    companion object {
        const val EXTRA_MODE = "capture_mode"
        const val ACTION_CAPTURE = "com.damonjess.doomsdayassistant.CAPTURE"
        const val ACTION_STOP = "com.damonjess.doomsdayassistant.STOP_CAPTURE"
        const val MODE_ANALYZE = "analyze"
        const val MODE_SAVE_ARENA = "save_arena"
        const val MODE_SCAN_INVENTORY = "scan_inventory"
        const val MODE_AUTO_SELECT = "auto_select"
        const val MODE_AUTO_PLAY = "auto_play"
        const val MODE_COLLECT_ALL = "collect_all"
        const val MODE_MAP_SCAN = "map_scan"
        const val ACTION_STOP_INVENTORY = "com.damonjess.doomsdayassistant.STOP_INVENTORY"
        const val ACTION_STOP_AUTO_PLAY = "com.damonjess.doomsdayassistant.STOP_AUTO_PLAY"
        const val ACTION_STOP_COLLECT = "com.damonjess.doomsdayassistant.STOP_COLLECT"
        const val ACTION_TEST_OCR = "com.damonjess.doomsdayassistant.TEST_OCR"
        private const val NOTIF_ID = 1337
        private const val CHANNEL_ID = "doomsday_capture"
        private const val AUTO_PLAY_MAX_TAPS = 800
        private const val AUTO_PLAY_MAX_MS = 30 * 60_000L
        private const val COLLECT_MAX_PASSES = 5

        @Volatile private var autoPlayActive = false
        fun isAutoPlaying(): Boolean = autoPlayActive

        /** Capture pages are read-only targets; Auto-Play must never tab through them. */
        private val PROFILE_SCREENS = setOf(
            ScreenType.HERO_PROFILE,
            ScreenType.TALENT_TREE,
            ScreenType.SKILLS_DETAIL,
            ScreenType.ARMAMENTS,
            ScreenType.BEAST_INFO
        )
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
        if (intent.action == ACTION_STOP_AUTO_PLAY) {
            stopAutoPlay("Auto-Play stopped")
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_STOP_COLLECT) {
            stopCollect("Collect stopped")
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
                Log.e("DoomsdayCapture", "Screen capture not ready: resultCode=$rc, data=${d != null}")
                AutomationDiagnostics.recordStop("Screen capture not ready — start the assistant from the app first")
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

        if (intent?.action == ACTION_TEST_OCR) {
            Log.d("DoomsdayCapture", "AUTOMATION STATE: Test OCR requested")
            AutomationDiagnostics.recordState("Test OCR requested")
            runTestOcr()
            return START_NOT_STICKY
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
                MODE_AUTO_PLAY -> startAutoPlay()
                MODE_COLLECT_ALL -> startCollectAll()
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
                            if (rawBitmap != null) {
                                logBitmap(rawBitmap, "Capture($mode)")
                            }
                            if (rawBitmap != null && mode == MODE_AUTO_SELECT) {
                                autoSelectFromScreen(rawBitmap)
                            } else if (rawBitmap != null && mode == MODE_MAP_SCAN) {
                                findGemNodes(rawBitmap)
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
                                        val analysis = ArmamentsScreenAnalyzer().analyze(croppedBitmap, detectedScreen.rawText)
                                        // Attach to the hero named on this page, never to whoever happened
                                        // to be the last reviewed Profile.
                                        val target = storage.findHeroByName(analysis.heroName)
                                        if (target == null) {
                                            status(
                                                if (analysis.heroName.isBlank()) {
                                                    "Could not read the hero name on this Armaments page — open that hero's Profile first"
                                                } else {
                                                    "Armaments are for ${analysis.heroName}, who is not in your roster — capture that Profile first"
                                                }
                                            )
                                        } else {
                                            val savedHero = storage.saveArmamentsFor(target, analysis)
                                            status(if (savedHero != null) {
                                                "Saved ${savedHero.name} Armaments"
                                            } else {
                                                "Could not save ${analysis.heroName}'s Armaments — capture that Profile again"
                                            })
                                        }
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
        repeat(6) { attempt ->
            captureScreen()?.let { bitmap ->
                Log.d("DoomsdayCapture", "captureScreenWithRetry succeeded on attempt ${attempt + 1}/6")
                return bitmap
            }
            Log.w("DoomsdayCapture", "captureScreenWithRetry attempt ${attempt + 1}/6 returned null")
            Thread.sleep(125)
        }
        Log.e("DoomsdayCapture", "captureScreenWithRetry FAILED after 6 attempts")
        AutomationDiagnostics.recordCaptureError("captureScreenWithRetry returned null after 6 attempts")
        return null
    }

    /** Logs and records the frame size plus how much of it is non-black. */
    private fun logBitmap(bitmap: Bitmap, stage: String) {
        val stats = AutomationDiagnostics.analyse(bitmap)
        AutomationDiagnostics.recordCapture(bitmap.width, bitmap.height, stats)
        Log.d(
            "DoomsdayCapture",
            "$stage bitmap ${bitmap.width}x${bitmap.height}, " +
                "non-black=${stats.nonBlackPercent}%, blank=${stats.blank}"
        )
        if (stats.blank) {
            Log.w("DoomsdayCapture", "$stage bitmap looks blank/black — MediaProjection frame may be unusable")
        }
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
            val cropped = Bitmap.createBitmap(bitmap, 0, 0, image.width, image.height)
            if (cropped !== bitmap) bitmap.recycle()
            return cropped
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
        Log.d("DoomsdayCapture", "AUTOMATION STATE: Auto-Select started")
        AutomationDiagnostics.recordState("Auto-Select started")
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
        autoPlayRunning = false
        autoPlayActive = false
        collectRunning = false
        autoPlayWorker?.quitSafely()
        collectWorker?.quitSafely()
        autoPlayWorker = null
        collectWorker = null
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

    private fun startAutoPlay() {
        if (autoPlayRunning) {
            status("Auto-Play is already running")
            return
        }
        if (!ArenaAutoSelectService.isRunning()) {
            AutomationDiagnostics.recordStop("Auto-Play not started — accessibility service is not connected")
            status("Turn on Doomsday Arena Auto-Select in Settings > Accessibility")
            return
        }
        Log.d("DoomsdayCapture", "AUTOMATION STATE: Auto-Play started")
        AutomationDiagnostics.recordState("Auto-Play started")
        autoPlayRunning = true
        autoPlayActive = true
        autoPlayTaps = 0
        autoPlayMisses = 0
        autoPlayStatusCounter = 0
        autoPlayStartedAt = System.currentTimeMillis()
        status("Auto-Play started — open the screen you want it to drive")
        val thread = HandlerThread("DoomsdayAutoPlay", Process.THREAD_PRIORITY_BACKGROUND)
        thread.start()
        autoPlayWorker = thread
        val background = Handler(thread.looper)
        background.post { autoPlayStep(background) }
    }

    /**
     * One Auto-Play step: read the current screen, pick the single most useful visible button and
     * tap its centre. Nothing is tapped when the screen is unknown or shows a spending dialog.
     */
    private fun autoPlayStep(background: Handler) {
        if (!autoPlayRunning) {
            autoPlayActive = false
            return
        }
        if (autoPlayTaps >= AUTO_PLAY_MAX_TAPS ||
            System.currentTimeMillis() - autoPlayStartedAt > AUTO_PLAY_MAX_MS
        ) {
            stopAutoPlay("Auto-Play reached its time limit")
            return
        }
        val bitmap = captureScreenWithRetry()
        if (bitmap == null) {
            Log.w("DoomsdayCapture", "Auto-Play step: capture returned null (miss ${autoPlayMisses + 1}/3)")
            AutomationDiagnostics.recordCaptureError("Auto-Play capture returned null")
            AutomationDiagnostics.recordState("Auto-Play capture failed")
            autoPlayMisses++
            if (autoPlayMisses >= 3) {
                stopAutoPlay("Auto-Play stopped — screen capture was lost")
            } else {
                background.postDelayed({ autoPlayStep(background) }, 1200L)
            }
            return
        }
        logBitmap(bitmap, "Auto-Play")
        val tokens = ArenaScreenTextReader().read(bitmap)
        Log.d("DoomsdayCapture", "Auto-Play OCR tokens: ${tokens.size}")
        val width = bitmap.width
        val height = bitmap.height
        bitmap.recycle()

        val screenText = tokens.joinToString("\n") { it.text }
        if (ScreenTypeDetector.classifyLandmarks(screenText) in PROFILE_SCREENS) {
            stopAutoPlay("Auto-Play stopped — this looks like a hero or beast page")
            return
        }

        val decision = AutoPlayPlanner.decide(tokens, width, height)
        Log.d(
            "DoomsdayCapture",
            "Auto-Play planner: ${decision.reason} — ${decision.detail}"
        )
        AutomationDiagnostics.recordPlanner(
            "Auto-Play", decision.reason.name, decision.detail, tokens.size
        )
        val blockedBy = decision.blockedBy
        if (blockedBy != null) {
            stopAutoPlay("Auto-Play stopped — \"$blockedBy\" popup, nothing was tapped")
            return
        }
        val action = decision.action
        if (action == null) {
            autoPlayMisses++
            Log.d("DoomsdayCapture", "Auto-Play no action (miss $autoPlayMisses/4): ${decision.reason} ${decision.detail}")
            AutomationDiagnostics.recordState(
                "Auto-Play retry $autoPlayMisses/4: ${decision.reason}"
            )
            if (autoPlayMisses >= 4) {
                stopAutoPlay("Auto-Play stopped — no recognised button on this screen")
            } else {
                background.postDelayed({ autoPlayStep(background) }, 1000L)
            }
            return
        }
        autoPlayMisses = 0
        autoPlayStatusCounter++
        if (autoPlayStatusCounter % 8 == 1) {
            mainHandler.post { status("Auto-Play: ${action.label}") }
        }
        AutomationDiagnostics.recordState("Auto-Play tapping \"${action.label}\"")
        ArenaAutoSelectService.tapAt(PointF(action.x, action.y)) { accepted ->
            Log.d(
                "DoomsdayCapture",
                "Auto-Play tapAt result=$accepted for \"${action.label}\" " +
                    "at (${action.x.toInt()}, ${action.y.toInt()})"
            )
            AutomationDiagnostics.recordGesture(
                accepted,
                "Auto-Play: ${action.label} @ (${action.x.toInt()}, ${action.y.toInt()})"
            )
            if (!accepted) {
                stopAutoPlay("Auto-Play stopped — the game did not accept the tap")
                return@tapAt
            }
            autoPlayTaps++
            background.postDelayed({ autoPlayStep(background) }, 850L + random.nextInt(700).toLong())
        }
    }

    private fun stopAutoPlay(message: String) {
        val wasRunning = autoPlayRunning || autoPlayActive
        Log.d("DoomsdayCapture", "AUTOMATION STATE: Auto-Play stopped — $message")
        AutomationDiagnostics.recordStop(message)
        autoPlayRunning = false
        autoPlayActive = false
        autoPlayWorker?.quitSafely()
        autoPlayWorker = null
        status(message)
        if (wasRunning) FloatingButtonService.notifyCaptureFinished()
    }

    private fun startCollectAll() {
        if (collectRunning) {
            status("Collect is already running")
            return
        }
        if (!ArenaAutoSelectService.isRunning()) {
            AutomationDiagnostics.recordStop("Collect not started — accessibility service is not connected")
            status("Turn on Doomsday Arena Auto-Select in Settings > Accessibility")
            return
        }
        Log.d("DoomsdayCapture", "AUTOMATION STATE: Collect Everything started")
        AutomationDiagnostics.recordState("Collect Everything started")
        collectRunning = true
        collectPass = 0
        collectTaps = 0
        lastCollectSignature = ""
        status("Collecting visible rewards…")
        val thread = HandlerThread("DoomsdayCollect", Process.THREAD_PRIORITY_BACKGROUND)
        thread.start()
        collectWorker = thread
        val background = Handler(thread.looper)
        background.post { collectStep(background) }
    }

    private fun collectStep(background: Handler) {
        if (!collectRunning) return
        if (collectPass >= COLLECT_MAX_PASSES) {
            stopCollect("Collect finished — checked $COLLECT_MAX_PASSES screens ($collectTaps buttons)")
            return
        }
        val bitmap = captureScreenWithRetry()
        if (bitmap == null) {
            Log.w("DoomsdayCapture", "Collect step: capture returned null")
            AutomationDiagnostics.recordCaptureError("Collect capture returned null")
            AutomationDiagnostics.recordState("Collect capture failed")
            stopCollect("Collect stopped — screen capture was lost")
            return
        }
        logBitmap(bitmap, "Collect Everything")
        val tokens = ArenaScreenTextReader().read(bitmap)
        Log.d("DoomsdayCapture", "Collect OCR tokens: ${tokens.size}")
        val width = bitmap.width
        val height = bitmap.height
        bitmap.recycle()

        val targets = AutoPlayPlanner.claimTargets(tokens, width, height)
        Log.d("DoomsdayCapture", "Collect planner: ${targets.size} target(s) in ${tokens.size} OCR token(s)")
        AutomationDiagnostics.recordPlanner(
            "Collect Everything",
            if (targets.isEmpty()) "NO_TARGETS" else "TARGETS",
            if (targets.isEmpty()) {
                "No collect/claim box in ${tokens.size} OCR token(s). Bounds are 0.8% height / 1.5% width."
            } else {
                "Found ${targets.size}: ${targets.joinToString { it.label }}"
            },
            tokens.size
        )
        if (targets.isEmpty()) {
            stopCollect(
                if (collectTaps == 0) "No collect buttons on this screen"
                else "Collected $collectTaps button(s) — nothing else on this screen"
            )
            return
        }
        val signature = targets.joinToString("|") { "${it.label}@${it.x.toInt()},${it.y.toInt()}" }
        if (signature == lastCollectSignature) {
            stopCollect("Collect finished — the same buttons are still there ($collectTaps tapped)")
            return
        }
        lastCollectSignature = signature

        fun tapNext(index: Int) {
            if (!collectRunning) return
            if (index >= targets.size) {
                collectPass++
                background.postDelayed({ collectStep(background) }, 1200L)
                return
            }
            val target = targets[index]
            ArenaAutoSelectService.tapAt(PointF(target.x, target.y)) { accepted ->
                Log.d(
                    "DoomsdayCapture",
                    "Collect tapAt result=$accepted for \"${target.label}\" " +
                        "at (${target.x.toInt()}, ${target.y.toInt()})"
                )
                AutomationDiagnostics.recordGesture(
                    accepted,
                    "Collect: ${target.label} @ (${target.x.toInt()}, ${target.y.toInt()})"
                )
                if (!accepted) {
                    stopCollect("Collect stopped — the game did not accept a tap")
                    return@tapAt
                }
                collectTaps++
                background.postDelayed({ tapNext(index + 1) }, 550L)
            }
        }
        mainHandler.post { status("Collecting ${targets.size} button(s)…") }
        tapNext(0)
    }

    private fun stopCollect(message: String) {
        val wasRunning = collectRunning
        Log.d("DoomsdayCapture", "AUTOMATION STATE: Collect stopped — $message")
        AutomationDiagnostics.recordStop(message)
        collectRunning = false
        collectWorker?.quitSafely()
        collectWorker = null
        status(message)
        if (wasRunning) FloatingButtonService.notifyCaptureFinished()
    }

    /**
     * Captures exactly one frame and reports every OCR token. Never taps the game.
     * Triggered from the Diagnostics screen's Test OCR button.
     */
    private fun runTestOcr() {
        if (captureInProgress) {
            val message = "Test OCR paused: another capture is still running"
            Log.w("DoomsdayCapture", message)
            AutomationDiagnostics.recordTestOcrFailure(message)
            status("Another capture is running — try Test OCR again")
            return
        }
        if (autoPlayRunning || collectRunning) {
            val message = "Test OCR paused: stop Auto-Play / Collect Everything first"
            Log.w("DoomsdayCapture", message)
            AutomationDiagnostics.recordTestOcrFailure(message)
            status("Stop Auto-Play or Collect Everything before Test OCR")
            return
        }
        if (!isInitialized || ScreenCaptureState.mediaProjection == null) {
            val message = "Test OCR failed: screen capture is not initialised"
            Log.e("DoomsdayCapture", message)
            AutomationDiagnostics.recordTestOcrFailure(message)
            status("Test OCR failed — start the assistant first")
            return
        }
        status("Test OCR: capturing one frame (nothing will be tapped)…")
        val thread = HandlerThread("DoomsdayTestOcr", Process.THREAD_PRIORITY_BACKGROUND)
        thread.start()
        Handler(thread.looper).post {
            try {
                Thread.sleep(350)
                val bitmap = captureScreenWithRetry()
                if (bitmap == null) {
                    val message = "Test OCR: capture returned null after retries"
                    Log.e("DoomsdayCapture", message)
                    AutomationDiagnostics.recordTestOcrFailure(message)
                    mainHandler.post { status("Test OCR failed — no frame captured") }
                } else {
                    logBitmap(bitmap, "Test OCR")
                    val result = ArenaScreenTextReader().readDetailed(bitmap, isTest = true)
                    Log.d(
                        "DoomsdayCapture",
                        "Test OCR finished: tokens=${result.tokens.size}, " +
                            "error=${result.error}, timedOut=${result.timedOut}, " +
                            "elapsed=${result.elapsedMs}ms"
                    )
                    val message = when {
                        result.timedOut -> "Test OCR timed out after 6s — see Diagnostics"
                        result.error != null -> "Test OCR error: ${result.error}"
                        result.tokens.isEmpty() -> "Test OCR read 0 tokens — frame may be black or blurred"
                        else -> "Test OCR: ${result.tokens.size} token(s) — see Diagnostics"
                    }
                    mainHandler.post { status(message) }
                    bitmap.recycle()
                }
            } catch (error: Exception) {
                Log.e("DoomsdayCapture", "Test OCR failed", error)
                AutomationDiagnostics.recordTestOcrFailure(
                    "Test OCR exception: ${error.message ?: error.javaClass.simpleName}"
                )
                mainHandler.post { status("Test OCR failed — see Diagnostics") }
            } finally {
                thread.quitSafely()
                FloatingButtonService.notifyCaptureFinished()
            }
        }
    }

    private fun findGemNodes(bitmap: Bitmap) {
        val nodes = MapNodeDetector.detect(bitmap)
        if (nodes.isEmpty()) {
            status("No gem-like nodes in view — zoom out a step and scan again")
            return
        }
        MapMarkerOverlayService.show(this, nodes)
        status("Found ${nodes.size} gem candidate(s) — rings clear in ${MapMarkerOverlayService.DISMISS_SECONDS}s")
    }

    private fun status(message: String) {
        Log.d("DoomsdayCapture", "Status: $message")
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

    override fun onDestroy() {
        autoPlayRunning = false
        autoPlayActive = false
        collectRunning = false
        autoPlayWorker?.quitSafely()
        collectWorker?.quitSafely()
        autoPlayWorker = null
        collectWorker = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
