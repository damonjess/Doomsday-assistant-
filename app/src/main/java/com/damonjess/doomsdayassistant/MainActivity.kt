package com.damonjess.doomsdayassistant

import android.content.Context
import android.content.Intent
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

    private val REQUEST_OVERLAY = 1001
    private val REQUEST_SCREEN_CAPTURE = 1002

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
            if (!Settings.canDrawOverlays(this)) {
                statusText.text = "❌ Overlay permission required first!"
                return@setOnClickListener
            }
            if (FloatingButtonService.isOverlayActive()) {
                statusText.text = "🟢 Assistant is already active — use the existing floating button"
                return@setOnClickListener
            }
            startScreenCapture()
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
    }

    override fun onResume() {
        super.onResume()
        updateUI()
    }

    private fun updateUI() {
        val hasOverlay = Settings.canDrawOverlays(this)
        statusText.text = if (hasOverlay) "✅ Ready to start" else "⏳ Grant overlay permission"
        permissionButton.text = if (hasOverlay) "Overlay Permission ✅" else "Grant Overlay Permission"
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

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_OVERLAY) {
            updateUI()
        } else if (requestCode == REQUEST_SCREEN_CAPTURE && resultCode == RESULT_OK && data != null) {
            Log.d("DoomsdayCapture", "Screen capture permission granted. ResultCode: $resultCode")
            
            // Save state but DON'T call getMediaProjection yet. 
            // On Android 14+, it MUST be called after the service starts its foreground notification.
            ScreenCaptureState.resultCode = resultCode
            ScreenCaptureState.data = data
            
            // Start the ScreenCaptureService immediately. 
            // It will call getMediaProjection after calling startForeground().
            
            // Start the ScreenCaptureService immediately so it stays alive
            val captureServiceIntent = Intent(this, ScreenCaptureService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(captureServiceIntent)
            } else {
                startService(captureServiceIntent)
            }
            
            val serviceIntent = Intent(this, FloatingButtonService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            statusText.text = "🟢 Assistant is active!"
        }
    }
}
