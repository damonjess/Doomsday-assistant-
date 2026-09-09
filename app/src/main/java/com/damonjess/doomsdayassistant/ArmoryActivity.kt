package com.damonjess.doomsdayassistant

import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class ArmoryActivity : AppCompatActivity() {

    private lateinit var resultsContainer: LinearLayout
    private lateinit var storage: HeroCaptureStorage

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_armory)

        resultsContainer = findViewById(R.id.armory_results_container)
        storage = HeroCaptureStorage(this)

        loadArmory()
    }

    private fun loadArmory() {
        resultsContainer.removeAllViews()
        val roster = storage.getReviewedHeroes()
        val gearedHeroes = roster.filter { it.armaments.captured }.sortedByDescending { it.power }

        if (gearedHeroes.isEmpty()) {
            addText("No armaments captured yet.", 16f, "#e94560", true)
            addText("Open a hero's Armaments page in Doomsday and tap the floating button to scan their gear.", 14f, "#a0a0a0")
            return
        }

        addText("HERO LOADOUTS", 14f, "#888888", true)

        gearedHeroes.forEach { hero ->
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#1a1a2e"))
                setPadding(24, 24, 24, 24)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, 16, 0, 16)
                }
            }

            // Name
            val titleText = TextView(this).apply {
                text = hero.name
                textSize = 18f
                setTextColor(Color.parseColor("#ffffff"))
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 0, 0, 8)
            }
            
            // Attributes
            val attributesText = TextView(this).apply {
                text = "Squad ATK: ${hero.armaments.squadAtk}% | Squad DEF: ${hero.armaments.squadDef}%\nLethality: ${hero.armaments.lethality}"
                textSize = 13f
                setTextColor(Color.parseColor("#4CAF50"))
                setPadding(0, 0, 0, 8)
            }

            // Advice / Next Upgrade
            val adviceText = TextView(this).apply {
                text = "Target: ${hero.armaments.nextUpgrade}"
                textSize = 14f
                setTextColor(Color.parseColor("#e94560"))
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 8, 0, 0)
            }

            card.addView(titleText)
            card.addView(attributesText)
            card.addView(adviceText)
            resultsContainer.addView(card)
        }
    }

    private fun addText(text: String, size: Float, colorHex: String, isBold: Boolean = false) {
        val tv = TextView(this).apply {
            this.text = text
            this.textSize = size
            this.setTextColor(Color.parseColor(colorHex))
            if (isBold) setTypeface(null, Typeface.BOLD)
            setPadding(0, 16, 0, 16)
        }
        resultsContainer.addView(tv)
    }
}
