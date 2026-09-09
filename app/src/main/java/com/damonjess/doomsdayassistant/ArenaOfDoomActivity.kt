package com.damonjess.doomsdayassistant

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class ArenaOfDoomActivity : AppCompatActivity() {

    private lateinit var arenaScroll: ScrollView
    private lateinit var rosterRecycler: RecyclerView
    private lateinit var emptyState: TextView
    private lateinit var rosterCount: TextView
    private lateinit var optimizeButton: Button
    private lateinit var clearButton: Button
    private lateinit var resultContainer: LinearLayout

    private lateinit var storage: HeroCaptureStorage
    private lateinit var adapter: CapturedHeroAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_arena_of_doom)

        arenaScroll = findViewById(R.id.arena_scroll)
        rosterRecycler = findViewById(R.id.roster_recycler)
        emptyState = findViewById(R.id.empty_state)
        rosterCount = findViewById(R.id.roster_count)
        optimizeButton = findViewById(R.id.optimize_button)
        clearButton = findViewById(R.id.clear_button)
        resultContainer = findViewById(R.id.result_container)

        storage = HeroCaptureStorage(this)
        adapter = CapturedHeroAdapter(
            onRemove = { hero -> removeHero(hero) },
            onOpen = { hero ->
                startActivity(android.content.Intent(this, HeroAnalysisActivity::class.java).apply {
                    putExtra(HeroAnalysisActivity.EXTRA_HERO_ID, hero.heroId)
                })
            }
        )
        rosterRecycler.layoutManager = LinearLayoutManager(this)
        rosterRecycler.adapter = adapter

        clearButton.setOnClickListener {
            storage.clearRoster()
            refreshRoster()
        }
        optimizeButton.setOnClickListener { runOptimization() }
        refreshRoster()
    }

    override fun onResume() {
        super.onResume()
        refreshRoster()
    }

    private fun refreshRoster() {
        val heroes = storage.getAllHeroes()
        val reviewed = heroes.filter { it.profileVerified }
        rosterCount.text = "Reviewed: ${reviewed.size} | Total: ${heroes.size}/50"
        adapter.submitList(heroes)
        emptyState.visibility = if (heroes.isEmpty()) View.VISIBLE else View.GONE
        rosterRecycler.visibility = if (heroes.isEmpty()) View.GONE else View.VISIBLE
        optimizeButton.isEnabled = reviewed.size >= 2
        optimizeButton.alpha = if (reviewed.size >= 2) 1f else 0.55f
        if (heroes.isEmpty()) resultContainer.visibility = View.GONE
    }

    private fun removeHero(hero: CapturedHero) {
        storage.removeHero(hero.id)
        refreshRoster()
    }

    private fun runOptimization() {
        val roster = storage.getReviewedHeroes()
        if (roster.size < 2) {
            showMessage("Review and save at least two hero Profiles before comparing Arena pairs.")
            return
        }

        optimizeButton.isEnabled = false
        try {
            val pair = ArenaPairAdvisor.findBestPair(roster)
            if (pair == null) {
                showMessage("No valid hero pair was found. Re-capture the hero profiles and try again.")
                return
            }

            resultContainer.visibility = View.VISIBLE
            resultContainer.removeAllViews()
            addResultHeader("BEST ARENA PAIR")
            addResultText("${pair.first.name} + ${pair.second.name}")
            val sharedRow = if (pair.first.role == HeroRole.TANK || pair.first.role == HeroRole.CONTROL ||
                pair.second.role == HeroRole.TANK || pair.second.role == HeroRole.CONTROL) {
                "FRONT ROW"
            } else {
                "BACK ROW"
            }
            addResultText("PLACEMENT: $sharedRow — keep both paired heroes together")
            addResultText("Pair score: ${pair.score.toInt()}/100")
            addResultText(pair.explanation)
            pair.dataNotice?.let { addResultText("Data note: $it") }

            val result = ArenaOfDoomOptimizer().optimize(roster)
            if (roster.size == 2) {
                addResultHeader("PAIR ROW PLACEMENT")
                val formation = result.formation
                if (formation != null && formation.frontRowTiles.isNotEmpty()) {
                    addResultText("Place BOTH paired heroes in the FRONT row: ${formation.frontRowTiles.first().heroes.joinToString(" + ") { it.name }}")
                } else if (formation != null && formation.backRowTiles.isNotEmpty()) {
                    addResultText("Place BOTH paired heroes in the BACK row: ${formation.backRowTiles.first().heroes.joinToString(" + ") { it.name }}")
                }
                formation?.rationale?.let { addResultText(it) }
                addResultText("Add more heroes for a larger formation; paired heroes will remain together in one row.")
            } else if (result.topTeams.isEmpty()) {
                addResultHeader("FORMATION ADVICE")
                addResultText("Your best pair is shown above. Add more heroes for a larger formation.")
            } else {
                val bestTeam = result.bestOverallTeam
                addResultHeader("BEST ARENA FORMATION")
                val heroCount = bestTeam.allHeroes().filter { it.id.isNotBlank() }.size
                addResultText(
                    "Score: ${bestTeam.teamScore.toInt()}/100 | " +
                        "Synergy: ${bestTeam.synergyScore.toInt()} | Heroes: $heroCount/10"
                )
                result.formation?.let { formation ->
                    addResultHeader("FRONT ROW (2 Tiles max)")
                    if (formation.frontRowTiles.isEmpty()) addResultText("None")
                    formation.frontRowTiles.forEach { tile ->
                        addResultText("🛡️ " + tile.heroes.joinToString(" + ") { "${it.name} (${it.role})" })
                    }
                    
                    addResultHeader("BACK ROW (3 Tiles max)")
                    if (formation.backRowTiles.isEmpty()) addResultText("None")
                    formation.backRowTiles.forEach { tile ->
                        addResultText("🎯 " + tile.heroes.joinToString(" + ") { "${it.name} (${it.role})" })
                    }
                    addResultText("\n" + formation.rationale)
                }
            }

            addResultHeader("ROSTER COVERAGE")
            roster.groupingBy { it.role }.eachCount().forEach { (role, count) ->
                addResultText("$role: $count")
            }
        } catch (error: Exception) {
            showMessage("The full-team calculation could not finish. Your saved heroes remain safe. Try the best pair after re-opening Arena.")
        } finally {
            optimizeButton.isEnabled = roster.size >= 2
            optimizeButton.alpha = if (roster.size >= 2) 1f else 0.55f
            arenaScroll.post { arenaScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun showMessage(message: String) {
        resultContainer.visibility = View.VISIBLE
        resultContainer.removeAllViews()
        addResultHeader("ARENA ADVICE")
        addResultText(message)
        arenaScroll.post { arenaScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun addResultHeader(text: String) {
        val view = TextView(this).apply {
            this.text = "\n$text"
            textSize = 16f
            setTextColor(android.graphics.Color.parseColor("#e94560"))
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        resultContainer.addView(view)
    }

    private fun addResultText(text: String) {
        val view = TextView(this).apply {
            this.text = text
            textSize = 13f
            setTextColor(android.graphics.Color.parseColor("#e0e0e0"))
            setPadding(0, 4, 0, 4)
        }
        resultContainer.addView(view)
    }
}

class CapturedHeroAdapter(
    private val onRemove: (CapturedHero) -> Unit,
    private val onOpen: (CapturedHero) -> Unit
) : RecyclerView.Adapter<CapturedHeroAdapter.ViewHolder>() {

    private var heroes: List<CapturedHero> = emptyList()

    fun submitList(list: List<CapturedHero>) {
        heroes = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_captured_hero, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val hero = heroes[position]
        holder.name.text = hero.name
        val squadLabel = hero.squadType.takeIf { it.isNotBlank() } ?: "Squad"
        holder.info.text = "${hero.role} | ${hero.faction} | Lv${hero.level} | ${hero.stars}★\n${hero.captureStatus()} — tap for analysis"
        holder.power.text = when {
            hero.power > 0 -> "⚡ Might: ${hero.power.toString().replace(Regex("""(\d)(?=(\d{3})+$)"""), "$1,")}" 
            hero.stats.attack > 0 || hero.stats.hp > 0 || hero.stats.defense > 0 ->
                "⚔ DMG ${hero.stats.attack}  •  HP ${hero.stats.hp}  •  DEF ${hero.stats.defense}  •  $squadLabel ${hero.squad}"
            else -> "⚡ Combat details not read — re-capture the Profile panel"
        }
        holder.itemView.setOnClickListener { onOpen(hero) }
        holder.remove.setOnClickListener { onRemove(hero) }
    }

    override fun getItemCount() = heroes.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val name: TextView = view.findViewById(R.id.hero_name)
        val info: TextView = view.findViewById(R.id.hero_info)
        val power: TextView = view.findViewById(R.id.hero_power)
        val remove: android.widget.ImageButton = view.findViewById(R.id.remove_button)
    }
}
