package com.damonjess.doomsdayassistant

import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.UUID

/**
 * A normal, dismissible app screen for Profile evidence and manual review. It never behaves as a
 * system overlay, so Home, Back, and normal phone navigation remain available.
 */
class ProfileReviewActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RESUME_DRAFT = "resume_profile_review_draft"
    }

    private lateinit var drafts: ProfileReviewDraftStore
    private lateinit var storage: HeroCaptureStorage
    private var currentDraft: ProfileReviewDraftStore.Draft? = null
    private var showingEntry = false
    /** The evidence JPEG is decoded once; showEvidence reuses it instead of decoding again. */
    private var evidenceBitmap: Bitmap? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drafts = ProfileReviewDraftStore(this)
        storage = HeroCaptureStorage(this)
        currentDraft = if (intent.getBooleanExtra(EXTRA_RESUME_DRAFT, false)) {
            drafts.load()
        } else {
            draftFromIntent(intent)
        }
        val evidence = currentDraft?.let { ProfileEvidenceStore.load(it.evidencePath) }
        if (currentDraft == null || evidence == null) {
            drafts.clear()
            Toast.makeText(this, "This review image is no longer available. Capture the Profile again.", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        evidenceBitmap = evidence
        drafts.save(currentDraft!!)
        showEvidence()
    }

    /**
     * A second hero capture can reuse this activity because the capture service starts it with
     * FLAG_ACTIVITY_SINGLE_TOP. Without this, the previous hero's evidence stayed on screen.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val next = if (intent.getBooleanExtra(EXTRA_RESUME_DRAFT, false)) {
            drafts.load()
        } else {
            draftFromIntent(intent)
        }
        val evidence = next?.let { ProfileEvidenceStore.load(it.evidencePath) }
        if (next == null || evidence == null) {
            Toast.makeText(
                this,
                "This review image is no longer available. Capture the Profile again.",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        evidenceBitmap?.let { previous -> if (previous !== evidence) previous.recycle() }
        evidenceBitmap = evidence
        currentDraft = next
        drafts.save(next)
        showEvidence()
    }

    private fun draftFromIntent(intent: Intent): ProfileReviewDraftStore.Draft = ProfileReviewDraftStore.Draft(
        evidencePath = intent.getStringExtra("profile_evidence_path").orEmpty(),
        name = intent.getStringExtra("detected_hero_name").orEmpty(),
        level = numberOrBlank(intent.getIntExtra("level", 0)),
        stars = numberOrBlank(intent.getIntExtra("stars", 0)),
        power = numberOrBlank(intent.getLongExtra("power", 0L)),
        dmg = numberOrBlank(intent.getIntExtra("dmg", 0)),
        hp = numberOrBlank(intent.getIntExtra("hp", 0)),
        def = numberOrBlank(intent.getIntExtra("def", 0)),
        squad = numberOrBlank(intent.getIntExtra("squad", 0)),
        squadType = intent.getStringExtra("squad_type").orEmpty(),
        tags = intent.getStringArrayListExtra("profile_tags")?.joinToString(", ").orEmpty(),
        skills = intent.getIntArrayExtra("skills")?.joinToString(", ").orEmpty()
    )

    private fun showEvidence() {
        showingEntry = false
        setContentView(R.layout.profile_evidence_overlay)
        findViewById<ImageView>(R.id.evidence_fullscreen_image).setImageBitmap(evidenceBitmap)
        findViewById<Button>(R.id.evidence_cancel_btn).apply {
            text = "Close"
            setOnClickListener { finish() }
        }
        findViewById<Button>(R.id.evidence_review_btn).setOnClickListener { showEntry() }
    }

    private fun showEntry() {
        showingEntry = true
        setContentView(R.layout.hero_picker_overlay)
        val draft = requireNotNull(currentDraft)
        val validation = findViewById<TextView>(R.id.picker_validation_text)
        validation.text = "Your draft is saved automatically when you view evidence, go Home, or press Back."
        val name = findViewById<EditText>(R.id.picker_name_input).apply { setText(draft.name) }
        val level = findViewById<EditText>(R.id.picker_level_input).apply { setText(draft.level) }
        val stars = findViewById<EditText>(R.id.picker_stars_input).apply { setText(draft.stars) }
        val power = findViewById<EditText>(R.id.picker_power_input).apply { setText(draft.power) }
        val dmg = findViewById<EditText>(R.id.picker_dmg_input).apply { setText(draft.dmg) }
        val hp = findViewById<EditText>(R.id.picker_hp_input).apply { setText(draft.hp) }
        val def = findViewById<EditText>(R.id.picker_def_input).apply { setText(draft.def) }
        val squad = findViewById<EditText>(R.id.picker_squad_input).apply { setText(draft.squad) }
        val squadType = findViewById<EditText>(R.id.picker_squad_type_input).apply { setText(draft.squadType) }
        val tags = findViewById<EditText>(R.id.picker_tags_input).apply { setText(draft.tags) }
        val skills = findViewById<EditText>(R.id.picker_skills_input).apply { setText(draft.skills) }

        fun takeDraft(): ProfileReviewDraftStore.Draft = ProfileReviewDraftStore.Draft(
            evidencePath = requireNotNull(currentDraft).evidencePath,
            name = name.text.toString(), level = level.text.toString(), stars = stars.text.toString(),
            power = power.text.toString(), dmg = dmg.text.toString(), hp = hp.text.toString(),
            def = def.text.toString(), squad = squad.text.toString(), squadType = squadType.text.toString(),
            tags = tags.text.toString(), skills = skills.text.toString()
        )
        findViewById<Button>(R.id.picker_view_evidence_btn).setOnClickListener {
            currentDraft = takeDraft().also(drafts::save)
            showEvidence()
        }
        findViewById<Button>(R.id.picker_cancel_btn).apply {
            text = "Save Draft & Close"
            setOnClickListener {
                currentDraft = takeDraft().also(drafts::save)
                Toast.makeText(this@ProfileReviewActivity, "Profile draft saved. Resume it from the assistant home screen.", Toast.LENGTH_LONG).show()
                finish()
            }
        }
        findViewById<Button>(R.id.picker_save_btn).setOnClickListener {
            val reviewed = ProfileReviewValidator.Fields(
                name.text.toString().trim(), parseInt(level), parseInt(stars), parseLong(power), parseInt(dmg),
                parseInt(hp), parseInt(def), parseInt(squad)
            )
            val check = ProfileReviewValidator.validate(reviewed)
            validation.text = check.message
            if (!check.valid) return@setOnClickListener
            currentDraft = takeDraft().also(drafts::save)
            val stats = StatsExtractor.GameStats(
                level = reviewed.level, power = reviewed.power, stars = reviewed.stars,
                skillLevels = parseSkills(skills.text.toString()), dmg = reviewed.dmg, hp = reviewed.hp,
                def = reviewed.def, squad = reviewed.squad, detectedHeroName = reviewed.name,
                squadType = squadType.text.toString().trim(), profileTags = parseTags(tags.text.toString())
            )
            val hero = GenericHeroResolver.resolve(reviewed.name, stats)
            if (hero == null) {
                validation.text = "Enter the name visible in the Profile evidence."
                return@setOnClickListener
            }
            val captured = CapturedHero(
                id = UUID.randomUUID().toString(), heroId = hero.id, name = hero.name,
                rarity = hero.rarity, role = hero.role, faction = hero.faction,
                level = stats.level, stars = stats.stars, power = stats.power,
                stats = HeroStats(stats.dmg, stats.def, stats.hp, 100, 0.05f, 1.4f),
                skillLevels = stats.skillLevels, squad = stats.squad, squadType = stats.squadType,
                profileTags = stats.profileTags, profileCaptured = true, profileVerified = true,
                profileEvidencePath = requireNotNull(currentDraft).evidencePath
            )
            if (!storage.saveProfile(captured)) {
                validation.text = "Could not save this Profile. Your draft is still available."
                return@setOnClickListener
            }
            drafts.clear()
            // The Profile is saved: do not let onPause write its draft back.
            showingEntry = false
            Toast.makeText(this, "Reviewed ${hero.name} saved. Talent and Skills will attach to this hero.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onPause() {
        super.onPause()
        // Form fields are saved whenever the user backgrounds the app. The screen does not reopen
        // itself; it can only be resumed intentionally from the home screen. A finished review
        // must not recreate the draft that was just saved.
        if (showingEntry && !isFinishing) saveVisibleDraft()
    }

    override fun onBackPressed() {
        if (showingEntry) {
            saveVisibleDraft()
            Toast.makeText(this, "Profile draft saved. Resume it from the assistant home screen.", Toast.LENGTH_SHORT).show()
        }
        super.onBackPressed()
    }

    private fun saveVisibleDraft() {
        val ids = listOf(
            R.id.picker_name_input, R.id.picker_level_input, R.id.picker_stars_input, R.id.picker_power_input,
            R.id.picker_dmg_input, R.id.picker_hp_input, R.id.picker_def_input, R.id.picker_squad_input,
            R.id.picker_squad_type_input, R.id.picker_tags_input, R.id.picker_skills_input
        )
        if (ids.any { findViewById<EditText>(it) == null }) return
        val fields = ids.map { findViewById<EditText>(it).text.toString() }
        currentDraft = ProfileReviewDraftStore.Draft(
            evidencePath = requireNotNull(currentDraft).evidencePath,
            name = fields[0], level = fields[1], stars = fields[2], power = fields[3],
            dmg = fields[4], hp = fields[5], def = fields[6], squad = fields[7],
            squadType = fields[8], tags = fields[9], skills = fields[10]
        )
        drafts.save(currentDraft!!)
    }

    override fun onDestroy() {
        evidenceBitmap?.recycle()
        evidenceBitmap = null
        super.onDestroy()
    }

    private fun parseTags(value: String): List<String> = value.split(',', '\n').map(String::trim).filter(String::isNotBlank)
    private fun parseSkills(value: String): List<Int> = parseTags(value).mapNotNull(String::toIntOrNull).filter { it in 0..10 }
    private fun parseInt(input: EditText): Int = input.text.toString().filter(Char::isDigit).toIntOrNull() ?: 0
    private fun parseLong(input: EditText): Long = input.text.toString().filter(Char::isDigit).toLongOrNull() ?: 0L
    private fun numberOrBlank(value: Int): String = value.takeIf { it > 0 }?.toString().orEmpty()
    private fun numberOrBlank(value: Long): String = value.takeIf { it > 0 }?.toString().orEmpty()
}
