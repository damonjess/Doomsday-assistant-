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
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import java.util.UUID

/**
 * Review-first Profile overlay. OCR is used only to suggest values. The user compares each editable
 * field with the retained game screenshot before saving the record used by Arena recommendations.
 */
class HeroPickerOverlay : Service() {

    private lateinit var wm: WindowManager
    private var overlayView: View? = null
    private lateinit var storage: HeroCaptureStorage
    private var gameStats: StatsExtractor.GameStats? = null
    private var detectedName = ""
    private var evidencePath = ""

    companion object {
        private const val NOTIF_ID = 101
        private const val CHANNEL_ID = "doomsday_profile_review"
    }

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        storage = HeroCaptureStorage(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIF_ID, buildNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else startForeground(NOTIF_ID, buildNotification())

        detectedName = intent?.getStringExtra("detected_hero_name").orEmpty()
        evidencePath = intent?.getStringExtra("profile_evidence_path").orEmpty()
        gameStats = StatsExtractor.GameStats(
            level = intent?.getIntExtra("level", 0) ?: 0,
            power = intent?.getLongExtra("power", 0) ?: 0L,
            stars = intent?.getIntExtra("stars", 0) ?: 0,
            skillLevels = intent?.getIntArrayExtra("skills")?.toList() ?: emptyList(),
            dmg = intent?.getIntExtra("dmg", 0) ?: 0,
            hp = intent?.getIntExtra("hp", 0) ?: 0,
            def = intent?.getIntExtra("def", 0) ?: 0,
            squad = intent?.getIntExtra("squad", 0) ?: 0,
            detectedHeroName = detectedName,
            squadType = intent?.getStringExtra("squad_type").orEmpty(),
            profileTags = intent?.getStringArrayListExtra("profile_tags") ?: emptyList()
        )
        showEvidenceViewer()
        return START_NOT_STICKY
    }

    private fun showEvidenceViewer() {
        overlayView?.let { runCatching { wm.removeView(it) } }
        val view = LayoutInflater.from(this).inflate(R.layout.profile_evidence_overlay, null)
        overlayView = view
        val evidence = ProfileEvidenceStore.load(evidencePath)
        if (evidence == null) {
            Toast.makeText(this, "The Profile evidence image could not be opened. Capture the Profile again.", Toast.LENGTH_LONG).show()
            closeOverlay()
            return
        }
        view.findViewById<android.widget.ImageView>(R.id.evidence_fullscreen_image).setImageBitmap(evidence)
        view.findViewById<Button>(R.id.evidence_cancel_btn).setOnClickListener { closeOverlay() }
        view.findViewById<Button>(R.id.evidence_review_btn).setOnClickListener { showReviewForm() }
        wm.addView(view, overlayParams())
    }

    private fun showReviewForm() {
        overlayView?.let { runCatching { wm.removeView(it) } }
        val view = LayoutInflater.from(this).inflate(R.layout.hero_picker_overlay, null)
        overlayView = view
        val suggestions = requireNotNull(gameStats)

        val validation = view.findViewById<TextView>(R.id.picker_validation_text)
        validation.text = "Enter the values you read from the full-size evidence image. OCR suggestions may be wrong."
        view.findViewById<Button>(R.id.picker_view_evidence_btn).setOnClickListener { showEvidenceViewer() }

        val nameInput = view.findViewById<EditText>(R.id.picker_name_input).apply { setText(detectedName) }
        val levelInput = view.findViewById<EditText>(R.id.picker_level_input).apply { setText(numberOrBlank(suggestions.level)) }
        val starsInput = view.findViewById<EditText>(R.id.picker_stars_input).apply { setText(numberOrBlank(suggestions.stars)) }
        val powerInput = view.findViewById<EditText>(R.id.picker_power_input).apply { setText(numberOrBlank(suggestions.power)) }
        val dmgInput = view.findViewById<EditText>(R.id.picker_dmg_input).apply { setText(numberOrBlank(suggestions.dmg)) }
        val hpInput = view.findViewById<EditText>(R.id.picker_hp_input).apply { setText(numberOrBlank(suggestions.hp)) }
        val defInput = view.findViewById<EditText>(R.id.picker_def_input).apply { setText(numberOrBlank(suggestions.def)) }
        val squadInput = view.findViewById<EditText>(R.id.picker_squad_input).apply { setText(numberOrBlank(suggestions.squad)) }
        val squadTypeInput = view.findViewById<EditText>(R.id.picker_squad_type_input).apply { setText(suggestions.squadType) }
        val tagsInput = view.findViewById<EditText>(R.id.picker_tags_input).apply { setText(suggestions.profileTags.joinToString(", ")) }
        val skillsInput = view.findViewById<EditText>(R.id.picker_skills_input).apply { setText(suggestions.skillLevels.joinToString(", ")) }

        view.findViewById<Button>(R.id.picker_save_btn).setOnClickListener {
            if (evidencePath.isBlank()) {
                validation.text = "Cannot verify without the captured Profile image. Cancel and tap capture again."
                return@setOnClickListener
            }
            val reviewed = ProfileReviewValidator.Fields(
                name = nameInput.text.toString().trim(),
                level = parseInt(levelInput),
                stars = parseInt(starsInput),
                power = parseLong(powerInput),
                dmg = parseInt(dmgInput),
                hp = parseInt(hpInput),
                def = parseInt(defInput),
                squad = parseInt(squadInput)
            )
            val check = ProfileReviewValidator.validate(reviewed)
            validation.text = check.message
            if (!check.valid) return@setOnClickListener

            val reviewedStats = suggestions.copy(
                level = reviewed.level,
                power = reviewed.power,
                stars = reviewed.stars,
                dmg = reviewed.dmg,
                hp = reviewed.hp,
                def = reviewed.def,
                squad = reviewed.squad,
                detectedHeroName = reviewed.name,
                squadType = squadTypeInput.text.toString().trim(),
                profileTags = commaSeparated(tagsInput),
                skillLevels = commaSeparated(skillsInput).mapNotNull { it.toIntOrNull() }.filter { it in 0..10 }
            )
            val hero = GenericHeroResolver.resolve(reviewed.name, reviewedStats)
            if (hero == null) {
                validation.text = "Enter the visible hero name before saving."
                return@setOnClickListener
            }
            if (!saveReviewedHero(hero, reviewedStats, evidencePath)) {
                validation.text = "Could not save this reviewed Profile. Keep this screen open and try again."
                return@setOnClickListener
            }
            val rosterCount = storage.getRosterSize()
            CaptureStatusOverlayService.show(this, "Reviewed ${hero.name} saved — roster: $rosterCount")
            Toast.makeText(this, "Reviewed ${hero.name} saved (roster: $rosterCount).", Toast.LENGTH_LONG).show()
            closeOverlay()
        }
        view.findViewById<Button>(R.id.picker_cancel_btn).setOnClickListener { closeOverlay() }

        wm.addView(view, overlayParams())
        nameInput.requestFocus()
    }

    private fun overlayParams() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT
    )

    private fun saveReviewedHero(
        hero: GenericHeroResolver.ResolvedHero,
        stats: StatsExtractor.GameStats,
        evidence: String
    ): Boolean {
        val captured = CapturedHero(
            id = UUID.randomUUID().toString(),
            heroId = hero.id,
            name = hero.name,
            rarity = hero.rarity,
            role = hero.role,
            faction = hero.faction,
            level = stats.level,
            stars = stats.stars,
            power = stats.power,
            stats = HeroStats(
                attack = stats.dmg,
                defense = stats.def,
                hp = stats.hp,
                speed = 100,
                critRate = 0.05f,
                critDamage = 1.4f
            ),
            skillLevels = stats.skillLevels,
            squad = stats.squad,
            squadType = stats.squadType,
            profileTags = stats.profileTags,
            profileCaptured = true,
            profileVerified = true,
            profileEvidencePath = evidence
        )
        return storage.saveProfile(captured)
    }

    private fun commaSeparated(input: EditText): List<String> = input.text.toString()
        .split(',', '\n')
        .map(String::trim)
        .filter(String::isNotBlank)

    private fun parseInt(input: EditText): Int = input.text.toString().filter(Char::isDigit).toIntOrNull() ?: 0
    private fun parseLong(input: EditText): Long = input.text.toString().filter(Char::isDigit).toLongOrNull() ?: 0L
    private fun numberOrBlank(value: Int): String = value.takeIf { it > 0 }?.toString().orEmpty()
    private fun numberOrBlank(value: Long): String = value.takeIf { it > 0 }?.toString().orEmpty()

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "Profile review", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, CHANNEL_ID)
        else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder
            .setContentTitle("Review scanned Profile")
            .setContentText("Check the evidence and approve the Profile values")
            .setSmallIcon(android.R.drawable.ic_menu_add)
            .build()
    }

    private fun closeOverlay() {
        overlayView?.let { runCatching { wm.removeView(it) } }
        overlayView = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE)
        else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    override fun onDestroy() {
        closeOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
