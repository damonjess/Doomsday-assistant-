package com.damonjess.doomsdayassistant.commander

import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class CommanderCandidate(
    val id: String,
    val kindId: String,
    val name: String,
    val targetLevel: Int,
    val category: String,
    val tags: List<String>,
    val subtype: String,
    val heroId: String,
    val hero: CommanderHero?,
    val productionBuilding: String,
    val cost: CommanderCost,
    val prerequisites: List<String>,
    val benefit: String,
    val detail: String
)

data class CommanderRecommendation(
    val candidate: CommanderCandidate,
    val title: String,
    val factors: Map<String, Double>,
    val score: Double,
    val confidence: CommanderConfidence,
    val why: String,
    val saveInstead: String
) {
    val id: String get() = candidate.id
    val cost: CommanderCost get() = candidate.cost
}

enum class CommanderStepStatus { DONE, NEXT, LOCKED, INFO }

data class CommanderPlanStep(
    val id: String,
    val title: String,
    val category: String,
    val cost: CommanderCost,
    val minutes: Int,
    val prerequisites: List<String>,
    val note: String,
    val kindId: String,
    val name: String,
    val targetLevel: Int,
    val subtype: String,
    val heroId: String,
    val productionBuilding: String,
    val informational: Boolean,
    val status: CommanderStepStatus
)

data class CommanderHeroScore(val hero: CommanderHero, val score: Int)

data class CommanderHeroAdvice(
    val ranked: List<CommanderHeroScore>,
    val warning: String,
    val fragmentTip: String?,
    val experienceTip: String?,
    val medalTip: String?
) {
    val top: CommanderHero? get() = ranked.firstOrNull()?.hero
    val alternative: CommanderHero? get() = ranked.getOrNull(1)?.hero
}

data class CommanderEventAdvice(
    val active: Boolean,
    val upcoming: Boolean,
    val spend: List<String>,
    val save: List<String>
)

data class CommanderNextEvent(val event: CommanderEvent, val start: Long, val end: Long)

object CommanderRules {

    val DEFAULT_WEIGHTS: Map<String, Map<String, Double>> = mapOf(
        "balanced" to mapOf("goal" to 1.0, "efficiency" to 1.0, "benefit" to 1.0, "prereq" to 1.0, "event" to 0.8, "opportunity" to 1.0, "blocking" to 0.8),
        "ftp" to mapOf("goal" to 1.1, "efficiency" to 1.4, "benefit" to 0.9, "prereq" to 1.0, "event" to 0.7, "opportunity" to 1.2, "blocking" to 0.8),
        "pve" to mapOf("goal" to 1.3, "efficiency" to 0.9, "benefit" to 1.2, "prereq" to 0.9, "event" to 0.9, "opportunity" to 0.9, "blocking" to 0.7),
        "pvp" to mapOf("goal" to 1.3, "efficiency" to 0.9, "benefit" to 1.2, "prereq" to 1.0, "event" to 1.0, "opportunity" to 0.9, "blocking" to 0.8),
        "power" to mapOf("goal" to 1.3, "efficiency" to 0.8, "benefit" to 1.3, "prereq" to 0.9, "event" to 0.9, "opportunity" to 0.8, "blocking" to 0.7)
    )

    val FACTOR_LABELS: Map<String, String> = linkedMapOf(
        "goal" to "Goal progress",
        "efficiency" to "Resource efficiency",
        "benefit" to "Game benefit",
        "prereq" to "Prerequisite value",
        "event" to "Event timing",
        "opportunity" to "Opportunity cost",
        "blocking" to "Unlocks / blocks"
    )

    val PLANNER_ASSUMPTIONS = listOf(
        "Buildings cannot exceed your Headquarters level; each Headquarters level expects Barracks, Garage, Range and Research Lab within one level.",
        "Research cannot exceed your Headquarters or Research Lab level.",
        "A troop tier needs the matching production building (Barracks, Garage or Range) at that level.",
        "These are planning assumptions, not confirmed game rules. Edit CommanderRules.kt if your game differs."
    )

    private val CORE_BUILDINGS = listOf("Barracks", "Garage", "Range", "Research Lab")

    fun levelOf(state: CommanderState, name: String): Int =
        state.buildings.firstOrNull { it.name == name }?.level ?: 0

    fun researchLevel(state: CommanderState, name: String): Int =
        state.research.firstOrNull { it.name == name }?.level ?: 0

    fun hqLevel(state: CommanderState): Int =
        levelOf(state, "Headquarters").takeIf { it > 0 } ?: state.profile.hqLevel.coerceAtLeast(1)

    fun resolveCost(state: CommanderState, kind: String, name: String, targetLevel: Int): CommanderCost {
        val key = commanderCostKey(kind, name, targetLevel)
        val override = state.costs[key]
        if (override != null) {
            if (!override.known) {
                return CommanderCost(key = key, known = false, source = "unknown")
            }
            return override.copy(key = key, source = "user", known = true)
        }
        return CommanderDemo.estimate(kind, targetLevel).copy(key = key)
    }

    private fun customCost(state: CommanderState, key: String, fallback: CommanderCost): CommanderCost {
        val override = state.costs[key] ?: return fallback.copy(key = key)
        if (!override.known) return fallback.copy(key = key, known = false, source = "unknown")
        return override.copy(key = key, known = true, source = "user")
    }

    private fun makeCandidate(
        state: CommanderState,
        kindId: String,
        name: String,
        targetLevel: Int,
        category: String,
        tags: List<String>,
        hero: CommanderHero? = null,
        subtype: String = "",
        productionBuilding: String = ""
    ): CommanderCandidate {
        val hq = hqLevel(state)
        var cost = resolveCost(state, kindId, name, targetLevel)
        val prerequisites = mutableListOf<String>()
        var benefit = ""
        var detail = ""

        when {
            kindId == "building" && name == "Headquarters" -> {
                CORE_BUILDINGS.forEach { core ->
                    val level = levelOf(state, core)
                    if (level < hq - 1) {
                        prerequisites += "$core to at least ${hq - 1} (currently $level)"
                    }
                }
                benefit = "Unlocks the next tier of buildings, research and troops."
                detail = "Headquarters $hq → $targetLevel"
            }
            kindId == "building" -> {
                if (targetLevel > hq) prerequisites += "Headquarters to $targetLevel first"
                benefit = "Raises building power and supports higher-level queues."
                detail = "$name ${targetLevel - 1} → $targetLevel"
            }
            kindId == "research" -> {
                val lab = levelOf(state, "Research Lab")
                if (lab < targetLevel) prerequisites += "Research Lab to $targetLevel (currently $lab)"
                benefit = "Permanent stat and economy bonuses that survive every march."
                detail = "$name research ${targetLevel - 1} → $targetLevel"
            }
            kindId == "hero" && subtype == "skill" -> {
                val heroValue = hero ?: return CommanderCandidate(
                    "", kindId, name, targetLevel, category, tags, subtype, "", null,
                    productionBuilding, cost, prerequisites, benefit, detail
                )
                val skill = heroValue.skills.minOrNull() ?: 0
                val fallback = resolveCost(state, "hero", heroValue.name, heroValue.level).copy(
                    xp = 0,
                    medals = (20 + heroValue.level).toLong(),
                    minutes = 0
                )
                // Key by hero only: including the level lost the user's saved cost each time
                // that hero levelled up.
                cost = customCost(state, "hero-skill:${heroValue.name}", fallback)
                if (heroValue.fragments < 20) prerequisites += "20 skill medals or fragments (not tracked exactly)"
                benefit = "Improves ${heroValue.name}'s ${heroValue.role} performance."
                detail = "${heroValue.name} skill $skill → ${skill + 1}"
            }
            kindId == "hero" -> {
                val heroValue = hero ?: return CommanderCandidate(
                    "", kindId, name, targetLevel, category, tags, subtype, "", null,
                    productionBuilding, cost, prerequisites, benefit, detail
                )
                if (heroValue.level >= 70) prerequisites += "High-level XP curve — confirm the cost"
                benefit = "Raises ${heroValue.name}'s stats and skill scaling."
                detail = "${heroValue.name} Lv ${heroValue.level} → ${heroValue.level + 1}"
            }
            kindId == "troop" && subtype == "train" -> {
                val tier = targetLevel
                val production = productionBuilding.ifBlank { "Barracks" }
                val productionLevel = levelOf(state, production)
                if (productionLevel < tier) prerequisites += "$production to $tier (currently $productionLevel)"
                cost = customCost(
                    state,
                    commanderCostKey("troop", "train", tier),
                    CommanderCost(
                        food = 90_000L * tier,
                        wood = 70_000L * tier,
                        steel = 18_000L * tier,
                        gasoline = 4_000L * tier,
                        minutes = 45 * tier,
                        source = "demo",
                        known = true
                    )
                )
                benefit = "Adds Tier $tier power; strongest for troop-power and PvP goals."
                detail = "Train 5,000 Tier $tier troops"
            }
            kindId == "troop" && subtype == "heal" -> {
                val hospital = levelOf(state, "Hospital")
                if (hospital < 15) prerequisites += "Hospital to 15 (currently $hospital)"
                cost = customCost(
                    state,
                    commanderCostKey("troop", "heal", 0),
                    CommanderCost(steel = 250_000, minutes = 30, source = "demo", known = true)
                )
                benefit = "Recovers power you already paid for — usually the cheapest power in the game."
                detail = "Heal wounded troops"
            }
            kindId == "economy" && subtype == "gather" -> {
                cost = customCost(
                    state,
                    commanderCostKey("economy", "gather", 0),
                    CommanderCost(minutes = 60, source = "demo", known = true)
                )
                benefit = "Steady food and wood income without spending speedups."
                detail = "Run a gathering march"
            }
            kindId == "economy" && subtype == "save-gems" -> {
                cost = customCost(
                    state,
                    commanderCostKey("economy", "save-gems", 0),
                    CommanderCost(source = "demo", known = true)
                )
                benefit = "Keeps a gem reserve for an event you actually care about."
                detail = "Save gems instead of spending them"
            }
            kindId == "economy" && subtype == "speedup" -> {
                cost = customCost(
                    state,
                    commanderCostKey("economy", "speedup", 0),
                    CommanderCost(source = "demo", known = true)
                )
                benefit = "Finishes the queue you already started instead of starting a new spend."
                detail = "Use construction speedups on the current queue"
            }
            kindId == "economy" && subtype == "daily" -> {
                cost = CommanderCost(key = commanderCostKey("economy", "daily", 0), source = "user", known = true)
                benefit = "Free actions you should not miss: spend stamina, refill queues, check the shield and collect idle production."
                detail = "Daily priorities"
            }
            kindId == "economy" && subtype == "weekly" -> {
                cost = CommanderCost(key = commanderCostKey("economy", "weekly", 0), source = "user", known = true)
                benefit = "Weekly planning: bank speedups and gems for the event you actually want to score in."
                detail = "Weekly priorities"
            }
        }

        return CommanderCandidate(
            id = "$kindId:$name:$targetLevel:$subtype",
            kindId = kindId,
            name = name,
            targetLevel = targetLevel,
            category = category,
            tags = tags,
            subtype = subtype,
            heroId = hero?.id ?: "",
            hero = hero,
            productionBuilding = productionBuilding,
            cost = cost,
            prerequisites = prerequisites,
            benefit = benefit,
            detail = detail
        )
    }

    fun buildCandidates(state: CommanderState): List<CommanderCandidate> {
        val list = mutableListOf<CommanderCandidate>()
        val hq = hqLevel(state)

        state.buildings.forEach { building ->
            if (building.level >= 39) return@forEach
            if (building.name != "Headquarters" && building.level + 1 > hq) return@forEach
            list += makeCandidate(
                state, "building", building.name, building.level + 1,
                category = "Buildings", tags = listOf("build")
            )
        }

        state.research.forEach { research ->
            if (research.level + 1 > hq) return@forEach
            list += makeCandidate(
                state, "research", research.name, research.level + 1,
                category = "Research", tags = listOf("research")
            )
        }

        state.heroes.forEach { hero ->
            if (hero.level < 80) {
                list += makeCandidate(
                    state, "hero", hero.name, hero.level + 1,
                    category = "Heroes", tags = listOf("hero"), hero = hero, subtype = "level"
                )
            }
            val lowest = hero.skills.minOrNull() ?: 0
            if (lowest < 10) {
                list += makeCandidate(
                    state, "hero", hero.name, lowest + 1,
                    category = "Heroes", tags = listOf("hero"), hero = hero, subtype = "skill"
                )
            }
        }

        val maxTier = state.troops.maxOfOrNull { it.tier } ?: 0
        if (maxTier < 10) {
            val type = troopTypeForTier(state) ?: "Infantry"
            val production = when (type) {
                "Rider" -> "Garage"
                "Hunter" -> "Range"
                else -> "Barracks"
            }
            list += makeCandidate(
                state, "troop", "Tier ${maxTier + 1} $type", maxTier + 1,
                category = "Troops", tags = listOf("train"), subtype = "train", productionBuilding = production
            )
        }
        list += makeCandidate(state, "troop", "Heal wounded troops", 0, "Troops", listOf("heal"), subtype = "heal")
        list += makeCandidate(state, "economy", "Run a gathering march", 0, "Economy", listOf("gather"), subtype = "gather")
        list += makeCandidate(state, "economy", "Save gems for the next event", 0, "Economy", listOf("gems"), subtype = "save-gems")
        list += makeCandidate(state, "economy", "Use construction speedups", 0, "Economy", listOf("speedups"), subtype = "speedup")
        list += makeCandidate(state, "economy", "Daily priorities", 0, "Routine", listOf("stamina", "gather"), subtype = "daily")
        list += makeCandidate(state, "economy", "Weekly priorities", 0, "Routine", listOf("speedups", "gems"), subtype = "weekly")
        return list
    }

    private fun troopTypeForTier(state: CommanderState): String? {
        val counts = linkedMapOf("Infantry" to 0L, "Rider" to 0L, "Hunter" to 0L)
        state.troops.forEach { troop ->
            if (counts.containsKey(troop.type)) counts[troop.type] = counts.getValue(troop.type) + troop.count
        }
        return counts.maxByOrNull { it.value }?.key
    }

    private fun goalFactor(candidate: CommanderCandidate, state: CommanderState): Double {
        val goal = state.profile.goal
        if (candidate.kindId == "hero") {
            val hero = candidate.hero ?: return 0.3
            return when (goal) {
                "pve" -> clamp(hero.pve / 10.0, 0.1, 1.0)
                "pvp" -> clamp(hero.pvp / 10.0, 0.1, 1.0)
                "power" -> clamp(0.5 + hero.utility / 20.0, 0.1, 1.0)
                else -> clamp(0.45 + (hero.pve + hero.pvp) / 40.0, 0.1, 1.0)
            }
        }
        val table = when (goal) {
            "ftp" -> mapOf("building" to 0.7, "research" to 0.95, "troop" to 0.55, "economy" to 1.0)
            "pve" -> mapOf("building" to 0.4, "research" to 0.85, "troop" to 0.85, "economy" to 0.5)
            "pvp" -> mapOf("building" to 0.7, "research" to 0.95, "troop" to 0.95, "economy" to 0.4)
            "power" -> mapOf("building" to 0.45, "research" to 0.7, "troop" to 1.0, "economy" to 0.4)
            else -> mapOf("building" to 0.9, "research" to 0.9, "troop" to 0.7, "economy" to 0.6)
        }
        var base = table[candidate.kindId] ?: 0.5
        if (candidate.name == "Headquarters") base = maxOf(base, 0.95)
        if (candidate.kindId == "building" && candidate.name in CORE_BUILDINGS) base += 0.05
        return clamp(base, 0.1, 1.0)
    }

    private fun efficiencyFactor(state: CommanderState, candidate: CommanderCandidate): Double {
        if (!candidate.cost.known) return 0.2
        val cost = candidate.cost
        val spend = cost.food + cost.wood + cost.steel + cost.gasoline + cost.gems * 50
        if (spend == 0L) return 0.85
        val stock = state.resources.food + state.resources.wood + state.resources.steel +
            state.resources.gasoline + state.resources.gems * 50
        val ratio = spend.toDouble() / maxOf(stock, 1L)
        return clamp(1 - ratio / 1.6, 0.15, 1.0)
    }

    private fun benefitFactor(candidate: CommanderCandidate): Double = when (candidate.kindId) {
        "building" -> if (candidate.name == "Headquarters") 1.0 else 0.65
        "research" -> 0.78
        "hero" -> 0.72
        "troop" -> 0.82
        "economy" -> 0.45
        else -> 0.5
    }

    private fun eventFactor(state: CommanderState, candidate: CommanderCandidate, now: Long): Double {
        val tags = candidate.tags
        val relevant = state.events.filter { event ->
            val end = CommanderDates.parse(event.end)
            val start = CommanderDates.parse(event.start)
            end != null && start != null && end >= now && start <= now + 48 * 3_600_000L
        }
        if (relevant.any { event -> event.tags.any { it in tags } }) return 1.0
        if (relevant.isNotEmpty()) return 0.7
        return 0.3
    }

    private fun opportunityFactor(state: CommanderState, candidate: CommanderCandidate, now: Long): Double {
        var score = 1.0
        if (candidate.cost.gems > 0) score -= 0.35
        if (candidate.cost.food > state.resources.food * 0.7) score -= 0.25
        val speedEvent = state.events.any { event ->
            val start = CommanderDates.parse(event.start)
            start != null && start >= now && start <= now + 72 * 3_600_000L && "speedups" in event.tags
        }
        if (speedEvent && ("speedups" in candidate.tags || candidate.kindId == "building")) score -= 0.2
        return clamp(score, 0.1, 1.0)
    }

    private fun blockingFactor(state: CommanderState, candidate: CommanderCandidate): Double {
        val pinned = state.profile.pinnedGoal
        if (pinned == CommanderPinnedGoal.HQ.id) {
            if (candidate.name == "Headquarters") return 1.0
            if (candidate.name in CORE_BUILDINGS) return 0.9
        }
        if (pinned == CommanderPinnedGoal.EVENT.id) {
            val next = nextEvent(state)
            if (next != null && next.event.tags.any { it in candidate.tags }) return 0.9
        }
        if (pinned.startsWith("troop-") && candidate.name in listOf("Barracks", "Garage", "Range", "Training")) return 0.9
        if (pinned == CommanderPinnedGoal.PVP.id && candidate.name in listOf("Wall", "Defense", "Hospital")) return 0.9
        if (pinned == CommanderPinnedGoal.PVE.id && candidate.kindId == "hero") return 0.85
        return 0.5
    }

    fun scoreCandidates(
        state: CommanderState,
        overrideWeights: Map<String, Double>? = null,
        now: Long = System.currentTimeMillis()
    ): List<CommanderRecommendation> {
        val goal = state.profile.goal
        val weights = overrideWeights ?: state.weights ?: DEFAULT_WEIGHTS[goal] ?: DEFAULT_WEIGHTS.getValue("balanced")
        val weightSum = weights.values.sum().takeIf { it > 0 } ?: 1.0

        return buildCandidates(state).map { candidate ->
            val factors = linkedMapOf(
                "goal" to goalFactor(candidate, state),
                "efficiency" to efficiencyFactor(state, candidate),
                "benefit" to benefitFactor(candidate),
                "prereq" to if (candidate.prerequisites.isNotEmpty()) 0.15 else 0.9,
                "event" to eventFactor(state, candidate, now),
                "opportunity" to opportunityFactor(state, candidate, now),
                "blocking" to blockingFactor(state, candidate)
            )
            val total = factors.entries.sumOf { (key, value) -> value * (weights[key] ?: 0.0) } / weightSum
            val confidence = when {
                !candidate.cost.known -> CommanderConfidence.LOW
                candidate.prerequisites.isNotEmpty() -> CommanderConfidence.MEDIUM
                candidate.cost.source == "demo" -> CommanderConfidence.MEDIUM
                else -> CommanderConfidence.HIGH
            }
            CommanderRecommendation(
                candidate = candidate,
                title = candidate.detail,
                factors = factors,
                score = (total * 1000).roundToInt() / 10.0,
                confidence = confidence,
                why = whyText(candidate, factors),
                saveInstead = saveText(state, candidate)
            )
        }.sortedByDescending { it.score }
    }

    private fun whyText(candidate: CommanderCandidate, factors: Map<String, Double>): String {
        val top = factors.entries.sortedByDescending { it.value }.take(2)
            .map { FACTOR_LABELS[it.key]?.lowercase() ?: it.key }
        return "${candidate.benefit} Strongest on ${top.joinToString(" and ")}."
    }

    private fun saveText(state: CommanderState, candidate: CommanderCandidate): String {
        val event = nextEvent(state)
        if (event != null && "speedups" in event.event.tags &&
            (candidate.kindId == "building" || "speedups" in candidate.tags)
        ) {
            return "Hold speedups for ${event.event.name} instead of finishing this early."
        }
        if (candidate.kindId == "building") {
            return "Keep about ${shortNumber(candidate.cost.food + candidate.cost.wood)} food and wood banked so the pinned plan does not stall."
        }
        if (candidate.kindId == "hero") {
            return "Bank the medals until you have enough for a full skill level instead of partial spending."
        }
        return "Save the unspent resources for the next step in the planner."
    }

    fun nextEvent(state: CommanderState): CommanderNextEvent? {
        val now = System.currentTimeMillis()
        return state.events.mapNotNull { event ->
            val start = CommanderDates.parse(event.start) ?: return@mapNotNull null
            val end = CommanderDates.parse(event.end) ?: return@mapNotNull null
            if (end < now) null else CommanderNextEvent(event, start, end)
        }.minByOrNull { it.start }
    }

    private fun shortNumber(value: Long): String = when {
        value >= 1_000_000_000L -> String.format("%.1fB", value / 1_000_000_000.0)
        value >= 1_000_000L -> String.format("%.1fM", value / 1_000_000.0)
        value >= 1_000L -> String.format("%.0fK", value / 1_000.0)
        else -> value.toString()
    }

    /* ------------------------------------------------------------ planner */

    fun buildPlan(state: CommanderState): List<CommanderPlanStep> {
        val pin = state.profile.pinnedGoal
        val hq = hqLevel(state)
        val steps = mutableListOf<CommanderPlanStep>()

        fun add(candidate: CommanderCandidate, note: String) {
            steps += CommanderPlanStep(
                id = candidate.id,
                title = candidate.detail,
                category = candidate.category,
                cost = candidate.cost,
                minutes = candidate.cost.minutes,
                prerequisites = candidate.prerequisites,
                note = note,
                kindId = candidate.kindId,
                name = candidate.name,
                targetLevel = candidate.targetLevel,
                subtype = candidate.subtype,
                heroId = candidate.heroId,
                productionBuilding = candidate.productionBuilding,
                informational = candidate.kindId == "economy" || candidate.kindId == "event",
                status = CommanderStepStatus.LOCKED
            )
        }

        fun candidate(
            kind: String,
            name: String,
            target: Int,
            tags: List<String> = emptyList(),
            hero: CommanderHero? = null,
            subtype: String = "",
            productionBuilding: String = "",
            category: String = "Plan"
        ) = makeCandidate(
            state, kind, name, target, category, tags, hero = hero,
            subtype = subtype, productionBuilding = productionBuilding
        )

        when (pin) {
            CommanderPinnedGoal.HQ.id -> {
                CORE_BUILDINGS.forEach { name ->
                    val current = levelOf(state, name)
                    // Only the next two levels per building: listing every level up to HQ
                    // produced dozens of locked cards that could never become NEXT.
                    for (target in current + 1..min(hq, current + 2)) {
                        add(
                            candidate("building", name, target, listOf("build"), category = "Buildings"),
                            "Core prerequisite for the Headquarters push."
                        )
                    }
                }
                add(
                    candidate("building", "Headquarters", hq + 1, listOf("build"), category = "Buildings"),
                    "The pinned long-term goal."
                )
                add(
                    candidate(
                        "research", "Economy",
                        min(hq, researchLevel(state, "Economy") + 1),
                        listOf("research"), category = "Research"
                    ),
                    "Keeps the economy moving while the Headquarters queue runs."
                )
            }
            CommanderPinnedGoal.PVE.id -> {
                val hero = state.heroes.maxByOrNull { it.pve }
                if (hero != null) {
                    add(
                        candidate("hero", hero.name, hero.level + 1, listOf("hero"), hero = hero, subtype = "level", category = "Heroes"),
                        "Top PvE hero (${hero.pve}/10)."
                    )
                    val lowest = hero.skills.minOrNull() ?: 0
                    if (lowest < 10) {
                        add(
                            candidate("hero", hero.name, lowest + 1, listOf("hero"), hero = hero, subtype = "skill", category = "Heroes"),
                            "Raise the lowest skill first for the cheapest damage gain."
                        )
                    }
                }
                add(
                    candidate("research", "Combat", min(hq, researchLevel(state, "Combat") + 1), listOf("research"), category = "Research"),
                    "Permanent damage for every march."
                )
                add(
                    candidate("research", "Gathering", min(hq, researchLevel(state, "Gathering") + 1), listOf("research"), category = "Research"),
                    "Feeds stamina-hungry PvE sessions."
                )
            }
            CommanderPinnedGoal.PVP.id -> {
                add(
                    candidate("building", "Wall", min(hq, levelOf(state, "Wall") + 1), listOf("build"), category = "Buildings"),
                    "Wall is the cheapest visible defence gain."
                )
                add(
                    candidate("research", "Defense", min(hq, researchLevel(state, "Defense") + 1), listOf("research"), category = "Research"),
                    "Reduces losses when you are attacked."
                )
                add(
                    candidate("building", "Hospital", min(hq, levelOf(state, "Hospital") + 1), listOf("build"), category = "Buildings"),
                    "More beds means more power recovered after a hit."
                )
                val hero = state.heroes.maxByOrNull { it.pvp }
                if (hero != null) {
                    add(
                        candidate("hero", hero.name, hero.level + 1, listOf("hero"), hero = hero, subtype = "level", category = "Heroes"),
                        "Top PvP hero (${hero.pvp}/10)."
                    )
                }
            }
            CommanderPinnedGoal.TROOP_INFANTRY.id,
            CommanderPinnedGoal.TROOP_RIDER.id,
            CommanderPinnedGoal.TROOP_HUNTER.id -> {
                val type = when (pin) {
                    CommanderPinnedGoal.TROOP_RIDER.id -> "Rider"
                    CommanderPinnedGoal.TROOP_HUNTER.id -> "Hunter"
                    else -> "Infantry"
                }
                val building = when (type) {
                    "Rider" -> "Garage"
                    "Hunter" -> "Range"
                    else -> "Barracks"
                }
                add(
                    candidate("building", building, min(hq, levelOf(state, building) + 1), listOf("build"), category = "Buildings"),
                    "Production building for $type troops."
                )
                add(
                    candidate("research", "Training", min(hq, researchLevel(state, "Training") + 1), listOf("research"), category = "Research"),
                    "Training speed and capacity."
                )
                val maxTier = state.troops.filter { it.type == type }.maxOfOrNull { it.tier } ?: 1
                // Tier 10 is the highest tier in the game; never propose Tier 11.
                if (maxTier < 10) {
                    add(
                        candidate(
                            "troop", "Tier ${maxTier + 1} $type", maxTier + 1,
                            listOf("train"), subtype = "train", productionBuilding = building, category = "Troops"
                        ),
                        "The payoff step for this goal."
                    )
                }
            }
            CommanderPinnedGoal.EVENT.id -> {
                val next = nextEvent(state)
                val tags = next?.event?.tags ?: emptyList()
                if ("build" in tags) {
                    add(
                        candidate("building", "Barracks", min(hq, levelOf(state, "Barracks") + 1), listOf("build"), category = "Buildings"),
                        "Scores building power during ${next?.event?.name ?: "the event"}."
                    )
                }
                if ("research" in tags) {
                    add(
                        candidate("research", "Combat", min(hq, researchLevel(state, "Combat") + 1), listOf("research"), category = "Research"),
                        "Scores research power."
                    )
                }
                if ("train" in tags) {
                    val mainTroop = state.troops.maxByOrNull { it.tier }
                    val maxTier = mainTroop?.tier ?: 1
                    val type = mainTroop?.type ?: "Infantry"
                    if (maxTier < 10) {
                        add(
                            candidate(
                                "troop", "Tier ${maxTier + 1} $type", maxTier + 1,
                                listOf("train"), subtype = "train",
                                productionBuilding = buildingForTroopType(type), category = "Troops"
                            ),
                            "Train during the scoring window, not before it."
                        )
                    }
                }
                steps += CommanderPlanStep(
                    id = "event:speedups:0:",
                    title = "Bank speedups until the event starts",
                    category = "Event",
                    cost = CommanderCost(known = true),
                    minutes = 0,
                    prerequisites = emptyList(),
                    note = "No cost — this is a hold recommendation.",
                    kindId = "event",
                    name = "Save speedups",
                    targetLevel = 0,
                    subtype = "save",
                    heroId = "",
                    productionBuilding = "",
                    informational = true,
                    status = CommanderStepStatus.INFO
                )
            }
        }
        return finalizeSteps(state, steps)
    }

    private fun isStepComplete(state: CommanderState, step: CommanderPlanStep): Boolean {
        if (step.informational) return false
        return when (step.kindId) {
            "building" -> levelOf(state, step.name) >= step.targetLevel
            "research" -> researchLevel(state, step.name) >= step.targetLevel
            "troop" -> {
                val type = troopTypeForBuilding(step.productionBuilding)
                state.troops.any { it.type == type && it.tier >= step.targetLevel }
            }
            "hero" -> {
                // A deleted hero must not turn its plan step into a silent DONE.
                val hero = state.heroes.firstOrNull { it.id == step.heroId } ?: return false
                if (step.subtype == "skill") (hero.skills.minOrNull() ?: 0) >= step.targetLevel
                else hero.level >= step.targetLevel
            }
            else -> false
        }
    }

    /** Barracks trains Infantry, Garage trains Riders, Range trains Hunters. */
    private fun troopTypeForBuilding(building: String): String = when (building) {
        "Garage" -> "Rider"
        "Range" -> "Hunter"
        else -> "Infantry"
    }

    private fun buildingForTroopType(type: String): String = when (type) {
        "Rider" -> "Garage"
        "Hunter" -> "Range"
        else -> "Barracks"
    }

    private fun finalizeSteps(state: CommanderState, steps: List<CommanderPlanStep>): List<CommanderPlanStep> {
        var seenPending = false
        return steps.map { step ->
            if (step.informational) {
                step.copy(status = CommanderStepStatus.INFO)
            } else if (isStepComplete(state, step)) {
                step.copy(status = CommanderStepStatus.DONE)
            } else if (!seenPending) {
                seenPending = true
                step.copy(status = CommanderStepStatus.NEXT)
            } else {
                step.copy(status = CommanderStepStatus.LOCKED)
            }
        }
    }

    /* -------------------------------------------------------------- heroes */

    fun heroAdvice(state: CommanderState): CommanderHeroAdvice {
        val ranked = state.heroes.map { hero ->
            CommanderHeroScore(hero, (heroScore(hero, state.profile.goal) * 100).roundToInt())
        }.sortedByDescending { it.score }
        val top = ranked.firstOrNull()
        val alternative = ranked.getOrNull(1)
        val warning = if (top != null && alternative != null) {
            "Investing in ${top.hero.name} means ${alternative.hero.name} (Lv ${alternative.hero.level}, skills ${alternative.hero.skills.joinToString("/")}) receives the next fragments and medals instead. Confirm that matches your goal before spending."
        } else {
            "Add at least two heroes to see the trade-off between investment targets."
        }
        return CommanderHeroAdvice(
            ranked = ranked,
            warning = warning,
            fragmentTip = top?.let { "Save fragments for ${it.hero.name}'s next star (${it.hero.fragments} saved)." },
            experienceTip = top?.let { "Level ${it.hero.name} toward 60+ before spreading XP across the roster." },
            medalTip = top?.let { "Raise ${it.hero.name}'s lowest skill (${it.hero.skills.minOrNull() ?: 0}/10) first." }
        )
    }

    private fun heroScore(hero: CommanderHero, goal: String): Double {
        val rating = when (goal) {
            "pve" -> hero.pve.toDouble()
            "pvp" -> hero.pvp.toDouble()
            else -> (hero.pve + hero.pvp) / 2.0
        }
        val skills = if (hero.skills.isNotEmpty()) hero.skills.average() else 0.0
        // Clamp the final value: the fragment bonus used to push the score above 100/100.
        return clamp(
            clamp(rating / 10.0, 0.0, 1.0) * 0.5 +
                clamp(hero.level / 80.0, 0.0, 1.0) * 0.3 +
                clamp(skills / 10.0, 0.0, 1.0) * 0.2 +
                if (hero.fragments >= 20) 0.05 else 0.0,
            0.0,
            1.0
        )
    }

    /* -------------------------------------------------------------- events */

    fun applyStepDone(state: CommanderState, step: CommanderPlanStep): CommanderState = when (step.kindId) {
        "building" -> {
            val exists = state.buildings.any { it.name == step.name }
            val buildings = if (exists) {
                state.buildings.map { building ->
                    if (building.name == step.name) building.copy(level = maxOf(building.level, step.targetLevel)) else building
                }
            } else {
                // "Mark done" on a building that has no Resources row used to change nothing, so
                // the plan never advanced. Add the row instead.
                state.buildings + CommanderBuilding(
                    id = "plan-building-${step.name.lowercase()}",
                    name = step.name,
                    level = step.targetLevel
                )
            }
            state.copy(buildings = buildings)
        }
        "research" -> {
            val exists = state.research.any { it.name == step.name }
            val research = if (exists) {
                state.research.map { row ->
                    if (row.name == step.name) row.copy(level = maxOf(row.level, step.targetLevel)) else row
                }
            } else {
                state.research + CommanderResearch(
                    id = "plan-research-${step.name.lowercase()}",
                    name = step.name,
                    level = step.targetLevel
                )
            }
            state.copy(research = research)
        }
        "troop" -> {
            val type = troopTypeForBuilding(step.productionBuilding)
            val existing = state.troops.firstOrNull { it.type == type && it.tier == step.targetLevel }
            val troops = if (existing != null) {
                state.troops.map { troop ->
                    if (troop.id == existing.id) troop.copy(count = maxOf(troop.count, 5_000)) else troop
                }
            } else {
                state.troops + CommanderTroop(
                    id = "plan-troop-${type.lowercase()}-${step.targetLevel}",
                    type = type,
                    tier = step.targetLevel,
                    count = 5_000
                )
            }
            state.copy(troops = troops)
        }
        "hero" -> state.copy(
            heroes = state.heroes.map { hero ->
                if (hero.id != step.heroId) return@map hero
                if (step.subtype == "skill") {
                    val lowest = hero.skills.minOrNull() ?: 0
                    val index = hero.skills.indexOf(lowest)
                    hero.copy(
                        skills = hero.skills.mapIndexed { position, level ->
                            if (position == index) maxOf(level, step.targetLevel) else level
                        }
                    )
                } else {
                    hero.copy(level = maxOf(hero.level, step.targetLevel))
                }
            }
        )
        else -> state
    }

    fun eventAdvice(state: CommanderState, event: CommanderEvent): CommanderEventAdvice {
        val tags = event.tags
        val now = System.currentTimeMillis()
        val start = CommanderDates.parse(event.start)
        val end = CommanderDates.parse(event.end)
        val active = start != null && end != null && now in start..end
        val upcoming = start != null && start > now
        val spend = mutableListOf<String>()
        val save = mutableListOf<String>()

        if ("build" in tags) spend += "Queue a building upgrade that finishes inside the event window."
        if ("research" in tags) spend += "Start a research upgrade if the queue is free."
        if ("train" in tags) spend += "Train troops during the window, not the night before."
        if ("stamina" in tags) spend += "Use stamina while the event is scoring."
        if ("heal" in tags) spend += "Heal wounded troops before the event ends."
        if ("gather" in tags) spend += "Send gathering marches so they return inside the window."
        if ("gems" in tags) save += "Do not spend gems before you know the event rewards."
        if ("speedups" in tags) save += "Bank speedups until the event starts."
        if (upcoming) save += "Wait for the event to begin before spending resources or speedups."
        if (!active && !upcoming) save += "This event has ended — keep the resources for the next one."
        if (spend.isEmpty()) spend += "No scoring actions selected yet — edit the event and tick what it scores."

        return CommanderEventAdvice(active, upcoming, spend, save)
    }

    fun clamp(value: Double, min: Double, max: Double): Double = maxOf(min, minOf(max, value))
}
