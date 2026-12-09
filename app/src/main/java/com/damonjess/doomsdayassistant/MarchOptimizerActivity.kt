package com.damonjess.doomsdayassistant

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

class MarchOptimizerActivity : AppCompatActivity() {

    private lateinit var btnOpenField: Button
    private lateinit var btnRally: Button
    private lateinit var btnGarrison: Button
    private lateinit var resultsContainer: LinearLayout
    private lateinit var storage: HeroCaptureStorage
    
    private var currentMode = MarchType.OPEN_FIELD

    /** Text sizes use sp, but padding and margins must be converted from dp. */
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_march_optimizer)

        btnOpenField = findViewById(R.id.btn_open_field)
        btnRally = findViewById(R.id.btn_rally)
        btnGarrison = findViewById(R.id.btn_garrison)
        resultsContainer = findViewById(R.id.march_results_container)
        
        storage = HeroCaptureStorage(this)

        btnOpenField.setOnClickListener { setMode(MarchType.OPEN_FIELD) }
        btnRally.setOnClickListener { setMode(MarchType.RALLY) }
        btnGarrison.setOnClickListener { setMode(MarchType.GARRISON) }

        // Initial load
        setMode(MarchType.OPEN_FIELD)
    }

    private fun setMode(mode: MarchType) {
        currentMode = mode
        
        // Update Button Colors
        val activeColor = Color.parseColor("#e94560")
        val inactiveColor = Color.parseColor("#333333")
        
        btnOpenField.backgroundTintList = ColorStateList.valueOf(if (mode == MarchType.OPEN_FIELD) activeColor else inactiveColor)
        btnRally.backgroundTintList = ColorStateList.valueOf(if (mode == MarchType.RALLY) activeColor else inactiveColor)
        btnGarrison.backgroundTintList = ColorStateList.valueOf(if (mode == MarchType.GARRISON) activeColor else inactiveColor)

        calculateAndDisplayPairs()
    }

    private fun calculateAndDisplayPairs() {
        resultsContainer.removeAllViews()
        val roster = storage.getReviewedHeroes()

        if (roster.size < 2) {
            addText("Not enough heroes.", 16f, "#e94560", true)
            addText("Please capture and review at least two heroes to generate march pairings.", 14f, "#a0a0a0")
            return
        }

        // Generate all possible unique pairs and score them
        val pairs = mutableListOf<Pair<CapturedHero, CapturedHero>>()
        for (i in roster.indices) {
            for (j in i + 1 until roster.size) {
                pairs.add(Pair(roster[i], roster[j]))
            }
        }

        val topPairs = pairs.sortedByDescending { 
            PairingEngine.calculatePairScore(it.first, it.second, currentMode) 
        }.take(5)

        addText("TOP 5 PAIRS FOR ${currentMode.name.replace("_", " ")}", 14f, "#888888", true)
        
        topPairs.forEachIndexed { index, pair ->
            val score = PairingEngine.calculatePairScore(pair.first, pair.second, currentMode)
            val explanation = PairingEngine.analyzePair(pair.first, pair.second, currentMode)
            
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#1a1a2e"))
                setPadding(dp(12), dp(12), dp(12), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    setMargins(0, dp(8), 0, dp(8))
                }
            }
            
            // Rank and Names
            val titleText = TextView(this).apply {
                text = "#${index + 1}: ${pair.first.name} & ${pair.second.name}"
                textSize = 18f
                setTextColor(Color.parseColor("#ffffff"))
                setTypeface(null, Typeface.BOLD)
                setPadding(0, 0, 0, dp(4))
            }
            
            // Score
            val scoreText = TextView(this).apply {
                text = "Synergy Score: ${score.toInt()}/100"
                textSize = 14f
                setTextColor(Color.parseColor("#4CAF50"))
                setPadding(0, 0, 0, dp(6))
            }

            // Explanation
            val explanationText = TextView(this).apply {
                text = explanation
                textSize = 13f
                setTextColor(Color.parseColor("#a0a0a0"))
                setLineSpacing(0f, 1.2f)
            }

            card.addView(titleText)
            card.addView(scoreText)
            card.addView(explanationText)
            resultsContainer.addView(card)
        }
    }

    private fun addText(text: String, size: Float, colorHex: String, isBold: Boolean = false) {
        val tv = TextView(this).apply {
            this.text = text
            this.textSize = size
            this.setTextColor(Color.parseColor(colorHex))
            if (isBold) setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(8), 0, dp(8))
        }
        resultsContainer.addView(tv)
    }
}
