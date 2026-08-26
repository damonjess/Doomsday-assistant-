package com.damonjess.doomsdayassistant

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
import java.util.UUID

class ScreenCaptureService : Service() {

    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var storage: HeroCaptureStorage
    private var isInitialized = false
    @Volatile private var captureInProgress = false

    companion object {
        const val EXTRA_MODE = "capture_mode"
        const val ACTION_CAPTURE = "com.damonjess.doomsdayassistant.CAPTURE"
        const val ACTION_STOP = "com.damonjess.doomsdayassistant.STOP_CAPTURE"
        const val MODE_ANALYZE = "analyze"
        const val MODE_SAVE_ARENA = "save_arena"
        private const val NOTIF_ID = 1337
        private const val CHANNEL_ID = "doomsday_capture"
    }

    override fun onCreate() {
        super.onCreate()
        storage = HeroCaptureStorage(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android can restart a sticky foreground service with a null intent after a process crash.
        // A media-projection FGS cannot be recreated without a fresh user-approved projection token.
        if (intent == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent.action == ACTION_STOP) {
            stopMe()
            return START_NOT_STICKY
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIF_ID, buildNotification())
        }

        val mode = intent?.getStringExtra(EXTRA_MODE) ?: MODE_ANALYZE
        Log.d("DoomsdayCapture", "Service command received. Action: ${intent?.action}, Mode: $mode")

        // Lazy-init MediaProjection once per session
        if (ScreenCaptureState.mediaProjection == null) {
            val rc = ScreenCaptureState.resultCode
            val d = ScreenCaptureState.data
            if (rc == 0 || d == null) {
                toast("⚠️ Start the assistant from the app first!")
                stopMe()
                return START_NOT_STICKY
            }
            try {
                val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                ScreenCaptureState.mediaProjection = mgr.getMediaProjection(rc, d)
                toast("🎥 Screen capture ready")
            } catch (e: Exception) {
                Log.e("DoomsdayCapture", "Failed to get MediaProjection: ${e.message}", e)
                // Token already used, stale, or SecurityException (missing FGS type)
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
            if (captureInProgress) {
                status("Still reading the previous page — please wait")
                return START_STICKY
            }
            captureInProgress = true
            val worker = HandlerThread("DoomsdayCapture", Process.THREAD_PRIORITY_BACKGROUND)
            worker.start()
            val bg = Handler(worker.looper)
            bg.post {
                try {
                    // Allow Doomsday's hero panel and its numbers to finish redrawing after a new hero is selected.
                    Thread.sleep(350)
                    val bitmap = captureScreenWithRetry()
                    if (bitmap != null) {
                        Log.d("DoomsdayCapture", "Bitmap captured: ${bitmap.width}x${bitmap.height}")
                        status("Reading page…")
                        
                        // One small capture button supports a staged collection workflow:
                        // Profile first (selects the hero), then Talent Tree and each Skills page.
                        // Results are written to storage and confirmed by toast, leaving the game visible.
                        val stats = StatsExtractor(bitmap).extract()
                        val detectedHero = HeroDatabase.findHeroByName(stats.detectedHeroName)
                        val profileSaved = detectedHero != null && stats.level > 0 && saveCapturedHero(detectedHero, stats)

                        if (profileSaved) {
                            status("Saved ${detectedHero!!.name} profile — capture Talent Tree next")
                        } else {
                            val detectedScreen = ScreenTypeDetector().detectScreen(bitmap)
                            when (detectedScreen.screenType) {
                                ScreenType.TALENT_TREE -> {
                                    val savedHero = storage.saveTalentForActive(
                                        TalentScreenAnalyzer().analyze(bitmap, detectedScreen.rawText)
                                    )
                                    status(if (savedHero != null) {
                                        "Saved ${savedHero.name} Talent Tree — open Skills next"
                                    } else {
                                        "Capture this hero Profile first"
                                    })
                                }
                                ScreenType.SKILLS_DETAIL -> {
                                    val savedHero = storage.saveSkillForActive(
                                        SkillsScreenAnalyzer().analyze(bitmap, detectedScreen.rawText)
                                    )
                                    status(if (savedHero != null) {
                                        "Saved ${savedHero.name} skill — capture another or open Arena"
                                    } else {
                                        "Capture this hero Profile first"
                                    })
                                }
                                else -> if (mode == MODE_SAVE_ARENA) {
                                    mainHandler.post {
                                        toast("Hero details need confirmation")
                                        val overlayIntent = Intent(this@ScreenCaptureService, HeroPickerOverlay::class.java).apply {
                                            putExtra("level", stats.level)
                                            putExtra("power", stats.power)
                                            putExtra("stars", stats.stars)
                                            putExtra("skills", stats.skillLevels.toIntArray())
                                            putExtra("dmg", stats.dmg)
                                            putExtra("hp", stats.hp)
                                            putExtra("def", stats.def)
                                            putExtra("squad", stats.squad)
                                            putExtra("detected_hero_name", stats.detectedHeroName)
                                        }
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(overlayIntent) else startService(overlayIntent)
                                    }
                                } else {
                                    status("Open a Hero Profile, Talent Tree, or Skills page first")
                                }
                            }
                        }
                    } else {
                        Log.e("DoomsdayCapture", "Bitmap capture failed")
                        status("Capture failed — tap the button again")
                    }
                } catch (e: Exception) {
                    Log.e("DoomsdayCapture", "Capture error", e)
                    status("Capture error — button remains ready")
                } finally {
                    captureInProgress = false
                    worker.quitSafely()
                    // Clear the original button's busy state directly. Do not restart the overlay
                    // service here: a service restart can produce a second WindowManager overlay.
                    FloatingButtonService.notifyCaptureFinished()
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun initProjection() {
        val projection = ScreenCaptureState.mediaProjection
        if (projection == null) {
            Log.e("DoomsdayCapture", "Cannot init: MediaProjection is null")
            return
        }

        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        wm.defaultDisplay.getRealMetrics(metrics)
        val w = metrics.widthPixels
        val h = metrics.heightPixels
        val density = metrics.densityDpi

        // One-time registration of the mandatory callback for Android 14+
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                Log.d("DoomsdayCapture", "MediaProjection session stopped")
                
                // The OS killed this session — fully clear state so the
                // next attempt shows "start the assistant" instead of
                // trying to reuse a dead token.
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
        // acquireLatestImage can be empty immediately after creating the virtual display.
        // The caller retries briefly so a normal first tap produces a real frame.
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


    private fun saveCapturedHero(hero: Hero, stats: StatsExtractor.GameStats): Boolean {
        // Reject individual malformed values rather than allowing OCR artefacts such as Power 60
        // or DEF 4 to affect Arena scoring and in-app upgrade advice.
        val trustedPower = stats.power.takeIf { it >= 10_000 } ?: 0L
        val trustedDamage = stats.dmg.takeIf { it >= 100 } ?: 0
        val trustedHp = stats.hp.takeIf { it >= 1_000 } ?: 0
        val trustedDefense = stats.def.takeIf { it >= 100 } ?: 0
        val captured = CapturedHero(
            id = UUID.randomUUID().toString(),
            heroId = hero.id,
            name = hero.name,
            rarity = hero.rarity,
            role = hero.role,
            faction = hero.faction,
            level = stats.level,
            stars = stats.stars,
            power = trustedPower,
            stats = HeroStats(
                attack = trustedDamage,
                defense = trustedDefense,
                hp = trustedHp,
                speed = hero.baseStats.speed,
                critRate = hero.baseStats.critRate,
                critDamage = hero.baseStats.critDamage
            ),
            skillLevels = stats.skillLevels,
            isMaxed = false
        )
        return storage.saveProfile(captured)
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
            .setSmallIcon(android.R.drawable.ic_menu_camera)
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
