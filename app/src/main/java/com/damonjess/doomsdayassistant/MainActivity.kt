package com.damonjess.doomsdayassistant

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.damonjess.doomsdayassistant.commander.CommanderActivity

class MainActivity : AppCompatActivity() {

    companion object {
        /** Set by the floating button when the screen-capture session is gone and must be renewed. */
        const val EXTRA_RENEW_CAPTURE = "renew_capture"
        private const val REQUEST_OVERLAY = 1001
        private const val REQUEST_SCREEN_CAPTURE = 1002
        private const val REQUEST_NOTIFICATIONS = 1003
    }

    private lateinit var statusText: TextView
    private lateinit var permissionButton: Button
    private lateinit var startButton: Button
    private lateinit var resumeDraftButton: Button
    private lateinit var arenaButton: Button
    private lateinit var marchOptimizerButton: Button
    private lateinit var commanderButton: Button
    private lateinit var diagnosticsButton: Button

    private lateinit var storage: HeroCaptureStorage
    private lateinit var drafts: ProfileReviewDraftStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.status_text)
        permissionButton = findViewById(R.id.permission_button)
        startButton = findViewById(R.id.start_button)
        resumeDraftButton = findViewById(R.id.resume_draft_button)
        arenaButton = findViewById(R.id.arena_button)
        marchOptimizerButton = findViewById(R.id.march_optimizer_button)
        commanderButton = findViewById(R.id.commander_button)
        diagnosticsButton = findViewById(R.id.automation_diagnostics_button)

        storage = HeroCaptureStorage(this)
        drafts = ProfileReviewDraftStore(this)

        updateUI()

        permissionButton.setOnClickListener {
            requestOverlayPermission()
        }

        startButton.setOnClickListener {
            startOrRenewAssistant()
        }

        resumeDraftButton.setOnClickListener {
            startActivity(Intent(this, ProfileReviewActivity::class.java).apply {
                putExtra(ProfileReviewActivity.EXTRA_RESUME_DRAFT, true)
            })
        }

        arenaButton.setOnClickListener {
            startActivity(Intent(this, ArenaOfDoomActivity::class.java))
        }

        marchOptimizerButton.setOnClickListener {
            startActivity(Intent(this, MarchOptimizerActivity::class.java))
        }

        commanderButton.setOnClickListener {
            startActivity(Intent(this, CommanderActivity::class.java))
        }

        diagnosticsButton.setOnClickListener {
            startActivity(Intent(this, AutomationDiagnosticsActivity::class.java))
        }

        if (consumeRenewRequest(intent)) {
            window.decorView.post { requestScreenCaptureWithSetup() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (consumeRenewRequest(intent)) {
            requestScreenCaptureWithSetup()
        }
    }

    override fun onResume() {
        super.onResume()
        updateUI()
    }

    /** Reads and removes the one-shot renewal flag so it cannot re-prompt on every resume. */
    private fun consumeRenewRequest(intent: Intent?): Boolean {
        if (intent?.getBooleanExtra(EXTRA_RENEW_CAPTURE, false) != true) return false
        intent.removeExtra(EXTRA_RENEW_CAPTURE)
        return true
    }

    private fun startOrRenewAssistant() {
        if (!Settings.canDrawOverlays(this)) {
            statusText.text = "❌ Overlay permission required first!"
            requestOverlayPermission()
            return
        }
        val captureAlive = ScreenCaptureState.mediaProjection != null
        if (FloatingButtonService.isOverlayActive() && captureAlive) {
            statusText.text = "🟢 Assistant is already active — use the floating button"
            return
        }
        if (captureAlive) {
            // The capture session survived but the floating control did not. Re-attach it
            // without asking for screen-capture consent again.
            startFloatingButtonService()
            statusText.text = "🟢 Floating button restored"
            return
        }
        // No usable session: request a new consent token. This used to dead-end when the old
        // floating button was still on screen but its MediaProjection had been stopped.
        startScreenCapture()
    }

    private fun requestScreenCaptureWithSetup() {
        if (!Settings.canDrawOverlays(this)) {
            statusText.text = "⏳ Grant overlay permission, then tap Start Assistant"
            requestOverlayPermission()
            return
        }
        startScreenCapture()
    }

    private fun updateUI() {
        val hasOverlay = Settings.canDrawOverlays(this)
        permissionButton.text = if (hasOverlay) "Overlay Permission ✅" else "Grant Overlay Permission"
        permissionButton.isEnabled = !hasOverlay
        val captureAlive = ScreenCaptureState.mediaProjection != null
        val buttonActive = FloatingButtonService.isOverlayActive()
        statusText.text = when {
            !hasOverlay -> "⏳ Grant overlay permission"
            buttonActive && captureAlive -> "🟢 Assistant is active — use the floating button"
            captureAlive -> "🟡 Screen capture ready — tap Start Assistant to show the button"
            else -> "⏳ Ready to start"
        }
        arenaButton.text = "🏟️ Arena of Doom (${storage.getRosterSize()} heroes)"
        resumeDraftButton.visibility = if (drafts.load() != null) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun requestOverlayPermission() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivityForResult(intent, REQUEST_OVERLAY)
        }
    }

    private fun startScreenCapture() {
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(projectionManager.createScreenCaptureIntent(), REQUEST_SCREEN_CAPTURE)
    }

    /**
     * Android 13+ hides the ongoing assistant notification (which carries the Stop action) until
     * the user allows notifications. The service still runs, but the user needs this control.
     */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
    }

    private fun startFloatingButtonService() {
        val serviceIntent = Intent(this, FloatingButtonService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OVERLAY) {
            updateUI()
        } else if (requestCode == REQUEST_SCREEN_CAPTURE) {
            if (resultCode == RESULT_OK && data != null) {
                Log.d("DoomsdayCapture", "Screen capture permission granted. ResultCode: $resultCode")

                // Save state but DON'T call getMediaProjection yet.
                // On Android 14+, it MUST be called after the service starts its foreground notification.
                ScreenCaptureState.resultCode = resultCode
                ScreenCaptureState.data = data

                // Start the ScreenCaptureService immediately so it stays alive.
                val captureServiceIntent = Intent(this, ScreenCaptureService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(captureServiceIntent)
                } else {
                    startService(captureServiceIntent)
                }

                startFloatingButtonService()
                // Ask for notifications after the capture dialog has closed: two system dialogs
                // launched at once raced and the notification prompt could be swallowed.
                requestNotificationPermissionIfNeeded()
                statusText.text = "🟢 Assistant is active!"
                // The capture service sets up its projection on its own thread; refresh the
                // status once that has happened so the home screen does not stay on "Ready".
                window.decorView.postDelayed({ updateUI() }, 700L)
            } else {
                statusText.text = "❌ Screen capture was not granted — tap Start Assistant again"
            }
        }
    }
}
