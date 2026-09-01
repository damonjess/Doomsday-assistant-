package com.damonjess.doomsdayassistant

import android.os.Bundle
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class HeroAnalysisActivity : AppCompatActivity() {

    companion object { const val EXTRA_HERO_ID = "hero_id" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_hero_analysis)

        val storage = HeroCaptureStorage(this)
        val heroId = intent.getStringExtra(EXTRA_HERO_ID)
        val hero = storage.getAllHeroes().firstOrNull { it.heroId == heroId }
        if (hero == null) {
            finish()
            return
        }

        findViewById<TextView>(R.id.analysis_title).text = hero.name
        findViewById<TextView>(R.id.capture_status).text = "Captured: ${hero.captureStatus()}"
        findViewById<TextView>(R.id.profile_data).text = buildString {
            if (!hero.profileVerified) appendLine("UNREVIEWED: Re-capture this Profile and confirm fields against its evidence image before using it in Arena.")
            appendLine("Level ${hero.level}  •  ${hero.stars} stars")
            appendLine(if (hero.power > 0) "Power: ${hero.power}" else "Power: not verified — re-capture this hero profile for stat weighting.")
            if (hero.stats.attack > 0 && hero.stats.hp > 0 && hero.stats.defense > 0) {
                appendLine("DMG ${hero.stats.attack}  •  HP ${hero.stats.hp}  •  DEF ${hero.stats.defense}")
            } else {
                appendLine("Core stats: not verified — malformed OCR values are excluded from analysis.")
            }
        }.trim()
        findViewById<TextView>(R.id.talent_advice).text = buildString {
            appendLine("TALENT TREE")
            appendLine(hero.talent.summary)
            appendLine("Next: ${hero.talent.nextUpgrade}")
        }.trim()
        findViewById<TextView>(R.id.skill_advice).text = buildString {
            appendLine("SKILL PRIORITY")
            if (hero.capturedSkills.isEmpty()) {
                append("No skill pages captured yet. Open this hero’s Skill page, select each skill you want analysed, and tap the capture button.")
            } else {
                val ordered = hero.capturedSkills.sortedWith(compareBy<CapturedSkillData> {
                    if (it.maxLevel > 0 && it.currentLevel < it.maxLevel) 0 else 1
                }.thenBy { it.currentLevel })
                ordered.forEachIndexed { index, skill ->
                    appendLine("${index + 1}. ${skill.name} (${skill.type}) ${skill.currentLevel}/${skill.maxLevel}")
                    appendLine("   ${skill.nextUpgrade}")
                }
            }
        }.trim()

        val pair = ArenaPairAdvisor.findBestPair(storage.getReviewedHeroes())
        findViewById<TextView>(R.id.arena_advice).text = if (pair != null) {
            "ARENA OF DOOM\nBest roster pair: ${pair.first.name} + ${pair.second.name}\nScore: ${pair.score.toInt()}/100\n${pair.explanation}"
        } else {
            "ARENA OF DOOM\nReview and save at least two hero Profiles to calculate a best pair."
        }
    }
}
