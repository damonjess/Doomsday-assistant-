package com.damonjess.doomsdayassistant

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

class BeastsActivity : AppCompatActivity() {

    private lateinit var storage: HeroCaptureStorage
    private lateinit var beastCount: TextView
    private lateinit var beastEmpty: TextView
    private lateinit var beastList: LinearLayout
    private lateinit var beastResult: LinearLayout
    private lateinit var nameField: EditText
    private lateinit var levelField: EditText
    private lateinit var tierField: EditText
    private lateinit var attackField: EditText
    private lateinit var defenseField: EditText
    private lateinit var hpField: EditText
    private lateinit var typeGroup: RadioGroup
    private lateinit var rarityGroup: RadioGroup
    private lateinit var enemyGroup: RadioGroup
    private lateinit var addButton: Button
    private lateinit var recommendButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_beasts)

        storage = HeroCaptureStorage(this)
        beastCount = findViewById(R.id.beast_count)
        beastEmpty = findViewById(R.id.beast_empty)
        beastList = findViewById(R.id.beast_list)
        beastResult = findViewById(R.id.beast_result)
        nameField = findViewById(R.id.beast_name)
        levelField = findViewById(R.id.beast_level)
        tierField = findViewById(R.id.beast_tier)
        attackField = findViewById(R.id.beast_attack)
        defenseField = findViewById(R.id.beast_defense)
        hpField = findViewById(R.id.beast_hp)
        typeGroup = findViewById(R.id.type_group)
        rarityGroup = findViewById(R.id.rarity_group)
        enemyGroup = findViewById(R.id.enemy_group)
        addButton = findViewById(R.id.add_beast_button)
        recommendButton = findViewById(R.id.recommend_button)

        typeGroup.check(R.id.type_fire)
        rarityGroup.check(R.id.rarity_legendary)
        enemyGroup.check(R.id.enemy_none)

        addButton.setOnClickListener { addBeast() }
        recommendButton.setOnClickListener { showRecommendation() }

        refreshBeasts()
    }

    private fun refreshBeasts() {
        val beasts = storage.getAllBeasts()
        beastCount.text = "Beasts saved: ${beasts.size}"
        beastEmpty.visibility = if (beasts.isEmpty()) View.VISIBLE else View.GONE
        beastList.removeAllViews()
        beasts.forEach { beast -> beastList.addView(buildBeastRow(beast)) }
        recommendButton.isEnabled = beasts.size >= 2
        recommendButton.alpha = if (beasts.size >= 2) 1f else 0.55f
        if (beasts.isEmpty()) beastResult.visibility = View.GONE
    }

    private fun buildBeastRow(beast: Beast): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 6, 0, 6)
        }
        val info = TextView(this).apply {
            text = beast.displayString()
            textSize = 13f
            setTextColor(Color.parseColor("#e0e0e0"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val remove = Button(this).apply {
            text = "✕"
            textSize = 12f
            minWidth = 0
            minimumWidth = 0
            setTextColor(Color.parseColor("#ff4444"))
            backgroundTintList = ColorStateList.valueOf(Color.parseColor("#333333"))
            setOnClickListener {
                AlertDialog.Builder(this@BeastsActivity)
                    .setTitle("Remove ${beast.name}?")
                    .setMessage("This removes the saved beast from this phone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Remove") { _, _ ->
                        storage.removeBeast(beast.id)
                        refreshBeasts()
                    }
                    .show()
            }
        }
        row.addView(info)
        row.addView(remove)
        return row
    }

    private fun addBeast() {
        val name = nameField.text.toString().trim()
        if (name.isBlank()) {
            toast("Enter the beast name shown in game.")
            return
        }
        val level = levelField.text.toString().toIntOrNull()
        if (level == null || level !in 1..BEAST_MAX_LEVEL) {
            toast("Level must be a number from 1 to 100.")
            return
        }
        val tier = tierField.text.toString().toIntOrNull()
        if (tier == null || tier !in 0..BEAST_MAX_TIER) {
            toast("Tier must be a number from 0 to 13.")
            return
        }
        val attack = attackField.text.toString().toIntOrNull()
        if (attack == null || attack <= 0) {
            toast("Enter the ATK value from the Beast Info page.")
            return
        }
        val defense = defenseField.text.toString().toIntOrNull()
        val hp = hpField.text.toString().toIntOrNull()
        if (defense == null || defense < 0 || hp == null || hp < 0) {
            toast("DEF and HP must be numbers. Use 0 if they are not visible.")
            return
        }

        val beast = Beast(
            name = name,
            type = selectedType(),
            rarity = selectedRarity(),
            level = level,
            tier = tier,
            attack = attack,
            defense = defense,
            hp = hp
        )
        storage.saveBeast(beast)
        nameField.text.clear()
        levelField.text.clear()
        tierField.text.clear()
        attackField.text.clear()
        defenseField.text.clear()
        hpField.text.clear()
        refreshBeasts()
        toast("Saved $name")
    }

    private fun showRecommendation() {
        val beasts = storage.getAllBeasts()
        if (beasts.size < 2) {
            toast("Save at least two beasts first.")
            return
        }
        val enemyType = selectedEnemyType()
        val best = BeastPairAdvisor.bestPair(beasts, enemyType) ?: return

        beastResult.visibility = View.VISIBLE
        beastResult.removeAllViews()
        addHeader("BEST BEAST PAIR")
        addText("LEADER: ${best.leader.name} (${best.leader.type.label} • Lv${best.leader.level} • T${best.leader.tier})")
        addText("SUPPORT: ${best.support.name} (${best.support.type.label} • Lv${best.support.level} • T${best.support.tier})")
        addText(
            "Pair score: ${best.score.roundToInt()}/100 • Combined ATK ≈ ${best.combinedAttack.roundToInt()} " +
                "(+${best.damageUpliftPercent}% over the leader alone)"
        )
        addText(best.explanation)

        val runnerUp = BeastPairAdvisor.alternatives(beasts, enemyType, 1).firstOrNull()
        if (runnerUp != null) {
            addHeader("IF THAT LEADER IS BUSY")
            addText(
                "${runnerUp.leader.name} leads with ${runnerUp.support.name} supporting " +
                    "(score ${runnerUp.score.roundToInt()}/100, combined ATK ≈ ${runnerUp.combinedAttack.roundToInt()})."
            )
        }

        addHeader("HOW BEAST PAIRING WORKS")
        addText("• A squad fields one Leader and one Support; the Leader fights with its full kit.")
        addText("• Only the Leader's type gives the +5% advantage: Water → Fire → Grass → Water. Physical is neutral.")
        addText("• The Support passes a share of its ATK (Support ATK² ÷ (Leader ATK + Support ATK)), so pairing two strong beasts beats one strong plus one weak.")
        addText("• A Support's own Leader Skill is inactive; its attributes, Support-tagged skills and chip arrays still carry over.")
        addText("• Beast Development Center research raises the Support inheritance share (up to 70%), so better research makes the same pair hit harder.")
    }

    private fun selectedType(): BeastType = when (typeGroup.checkedRadioButtonId) {
        R.id.type_water -> BeastType.WATER
        R.id.type_grass -> BeastType.GRASS
        R.id.type_physical -> BeastType.PHYSICAL
        else -> BeastType.FIRE
    }

    private fun selectedRarity(): BeastRarity =
        if (rarityGroup.checkedRadioButtonId == R.id.rarity_elite) BeastRarity.ELITE else BeastRarity.LEGENDARY

    private fun selectedEnemyType(): BeastType? = when (enemyGroup.checkedRadioButtonId) {
        R.id.enemy_fire -> BeastType.FIRE
        R.id.enemy_water -> BeastType.WATER
        R.id.enemy_grass -> BeastType.GRASS
        R.id.enemy_physical -> BeastType.PHYSICAL
        else -> null
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private fun addHeader(text: String) {
        val view = TextView(this).apply {
            this.text = "\n$text"
            textSize = 16f
            setTextColor(Color.parseColor("#e94560"))
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        beastResult.addView(view)
    }

    private fun addText(text: String) {
        val view = TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(Color.parseColor("#e0e0e0"))
            setPadding(0, 4, 0, 4)
        }
        beastResult.addView(view)
    }
}
