package com.damonjess.doomsdayassistant.commander

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.UUID
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class CommanderGoal(val id: String, val label: String, val blurb: String) {
    BALANCED("balanced", "Balanced development", "Spread upgrades, avoid long bottlenecks."),
    FTP("ftp", "Free-to-play growth", "Protect resources, favour economy and research."),
    PVE("pve", "PvE / zombie hunting", "Hero damage, stamina efficiency and troop sustain."),
    PVP("pvp", "PvP", "Defence research, wall, troop power and PvP heroes."),
    POWER("power", "Troop power", "Highest total power per resource spent.");

    companion object {
        fun fromId(id: String?): CommanderGoal = entries.firstOrNull { it.id == id } ?: BALANCED
    }
}

enum class CommanderPinnedGoal(val id: String, val label: String, val blurb: String) {
    HQ("hq", "Next Headquarters level", "Clear the core-building prerequisites, then push Headquarters."),
    PVE("pve", "PvE / zombie power", "Hero damage, combat research and sustainable troops."),
    PVP("pvp", "PvP defence", "Wall, defence research, hospital and PvP heroes."),
    TROOP_INFANTRY("troop-infantry", "Build an Infantry army", "Barracks, training research and the next Infantry tier."),
    TROOP_RIDER("troop-rider", "Build a Rider army", "Garage, training research and the next Rider tier."),
    TROOP_HUNTER("troop-hunter", "Build a Hunter army", "Range, training research and the next Hunter tier."),
    EVENT("event", "Prepare for the next event", "Spend only what the event actually scores.");

    companion object {
        fun fromId(id: String?): CommanderPinnedGoal = entries.firstOrNull { it.id == id } ?: HQ
    }
}

enum class CommanderActionKind { BUILDING, RESEARCH, HERO, TROOP, ECONOMY }
enum class CommanderConfidence { HIGH, MEDIUM, LOW }

object CommanderLists {
    val BUILDINGS = listOf(
        "Headquarters", "Barracks", "Garage", "Range", "Research Lab",
        "Hospital", "Warehouse", "Wall", "Infirmary", "Radar"
    )
    val RESEARCH = listOf(
        "Economy", "Food Production", "Wood Production", "Steel Production",
        "Gasoline Production", "Combat", "Defense", "Training", "Gathering", "Logistics"
    )
    val RARITIES = listOf("Common", "Uncommon", "Rare", "Epic", "Legendary", "Mythic")
    val ROLES = listOf("Tank", "Damage", "Support", "Control", "Assassin")
    val TROOP_TYPES = listOf("Infantry", "Rider", "Hunter")
    val QUEUE_TYPES = listOf("Construction", "Research", "Training", "Healing")

    val EVENT_TAGS = linkedMapOf(
        "build" to "Building power",
        "research" to "Research power",
        "train" to "Training troops",
        "stamina" to "Stamina use",
        "gems" to "Gem spending",
        "speedups" to "Speedup use",
        "heal" to "Healing",
        "gather" to "Gathering"
    )
}

data class CommanderProfile(
    val commander: String = "Sample Commander",
    val hqLevel: Int = 24,
    val goal: String = CommanderGoal.BALANCED.id,
    val pinnedGoal: String = CommanderPinnedGoal.HQ.id,
    val shieldUntil: Long = 0L,
    val dailyResetHour: Int = 0,
    val notes: String = ""
)

data class CommanderBuilding(val id: String, val name: String, val level: Int)
data class CommanderResearch(val id: String, val name: String, val level: Int)

data class CommanderHero(
    val id: String,
    val name: String,
    val level: Int,
    val rarity: String,
    val troopType: String,
    val role: String,
    val skills: List<Int>,
    val fragments: Int,
    val stars: Int,
    val pve: Int,
    val pvp: Int,
    val utility: Int
)

data class CommanderTroop(val id: String, val type: String, val tier: Int, val count: Int)

data class CommanderResources(
    val food: Long = 0,
    val wood: Long = 0,
    val steel: Long = 0,
    val gasoline: Long = 0,
    val gems: Long = 0,
    val stamina: Long = 0,
    val speedupConstruction: Long = 0,
    val speedupResearch: Long = 0,
    val speedupTraining: Long = 0,
    val speedupHealing: Long = 0
)

data class CommanderQueue(
    val id: String,
    val type: String,
    val used: Int,
    val capacity: Int,
    val busyUntil: Long,
    val note: String
)

data class CommanderEvent(
    val id: String,
    val name: String,
    val start: String,
    val end: String,
    val tags: List<String>,
    val rules: String
)

data class CommanderCost(
    val food: Long = 0,
    val wood: Long = 0,
    val steel: Long = 0,
    val gasoline: Long = 0,
    val gems: Long = 0,
    val xp: Long = 0,
    val medals: Long = 0,
    val minutes: Int = 0,
    val known: Boolean = true,
    val source: String = "demo",
    val key: String = ""
) {
    val spend: Long get() = food + wood + steel + gasoline + gems * 50
}

data class CommanderState(
    val profile: CommanderProfile = CommanderProfile(),
    val buildings: List<CommanderBuilding> = emptyList(),
    val research: List<CommanderResearch> = emptyList(),
    val heroes: List<CommanderHero> = emptyList(),
    val troops: List<CommanderTroop> = emptyList(),
    val resources: CommanderResources = CommanderResources(),
    val queues: List<CommanderQueue> = emptyList(),
    val events: List<CommanderEvent> = emptyList(),
    val costs: Map<String, CommanderCost> = emptyMap(),
    val weights: Map<String, Double>? = null,
    val lastSaved: Long = 0L
) {
    companion object {
        fun demo(): CommanderState = CommanderDemo.state()
        fun blank(): CommanderState = CommanderDemo.blank()
    }
}

fun commanderCostKey(kind: String, name: String, level: Int): String = "$kind:$name:$level"

fun commanderId(prefix: String): String = "$prefix-${UUID.randomUUID().toString().take(8)}"

private data class CostCurve(
    val food: Long,
    val wood: Long,
    val steel: Long,
    val gasoline: Long,
    val minutes: Int,
    val growth: Double,
    val timeGrowth: Double
)

object CommanderDemo {

    private val buildingCurve = CostCurve(60_000, 55_000, 12_000, 0, 30, 1.17, 1.14)
    private val researchCurve = CostCurve(45_000, 42_000, 9_000, 0, 40, 1.18, 1.15)

    fun estimate(kind: String, level: Int): CommanderCost {
        val safe = level.coerceAtLeast(1)
        if (kind == "hero") {
            return CommanderCost(
                xp = (2500 * 1.06.pow(safe)).roundToLong(),
                medals = (15 + safe * 1.5).roundToLong(),
                source = "demo",
                known = true
            )
        }
        val curve = if (kind == "research") researchCurve else buildingCurve
        val growth = curve.growth.pow(safe - 1)
        return CommanderCost(
            food = (curve.food * growth).roundToLong(),
            wood = (curve.wood * growth).roundToLong(),
            steel = (curve.steel * growth).roundToLong(),
            gasoline = (curve.gasoline * growth).roundToLong(),
            minutes = (curve.minutes * curve.timeGrowth.pow(safe - 1)).roundToInt(),
            source = "demo",
            known = true
        )
    }

    fun state(): CommanderState {
        val now = System.currentTimeMillis()
        val hour = 3_600_000L
        val day = 24 * hour
        return CommanderState(
            profile = CommanderProfile(
                commander = "Sample Commander",
                hqLevel = 24,
                goal = CommanderGoal.BALANCED.id,
                pinnedGoal = CommanderPinnedGoal.HQ.id,
                shieldUntil = now + 18 * hour,
                notes = "Demo profile. Replace every value with your own."
            ),
            buildings = listOf(
                CommanderBuilding("b-hq", "Headquarters", 24),
                CommanderBuilding("b-barracks", "Barracks", 22),
                CommanderBuilding("b-garage", "Garage", 22),
                CommanderBuilding("b-range", "Range", 21),
                CommanderBuilding("b-lab", "Research Lab", 23),
                CommanderBuilding("b-hospital", "Hospital", 20),
                CommanderBuilding("b-warehouse", "Warehouse", 21),
                CommanderBuilding("b-wall", "Wall", 18)
            ),
            research = listOf(
                CommanderResearch("r-economy", "Economy", 18),
                CommanderResearch("r-combat", "Combat", 17),
                CommanderResearch("r-defense", "Defense", 16),
                CommanderResearch("r-training", "Training", 15),
                CommanderResearch("r-gathering", "Gathering", 14)
            ),
            heroes = listOf(
                CommanderHero("h-miyamoto", "Miyamoto Doichi", 60, "Legendary", "Infantry", "Tank", listOf(5, 5, 5, 5, 5), 120, 5, 8, 9, 6),
                CommanderHero("h-norah", "Norah", 58, "Legendary", "Rider", "Damage", listOf(4, 4, 5, 4, 3), 64, 4, 9, 6, 5),
                CommanderHero("h-ammara", "Ammara", 55, "Epic", "Hunter", "Support", listOf(4, 3, 4, 3, 4), 38, 4, 7, 5, 8),
                CommanderHero("h-lynn", "Lynne", 52, "Epic", "Infantry", "Control", listOf(3, 3, 3, 4, 3), 22, 3, 5, 7, 6),
                CommanderHero("h-park", "Park Dong-wook", 49, "Epic", "Rider", "Damage", listOf(3, 2, 3, 2, 3), 12, 3, 6, 4, 4)
            ),
            troops = listOf(
                CommanderTroop("t-10-inf", "Infantry", 10, 180_000),
                CommanderTroop("t-10-rid", "Rider", 10, 120_000),
                CommanderTroop("t-9-hun", "Hunter", 9, 95_000)
            ),
            resources = CommanderResources(
                food = 1_800_000,
                wood = 1_500_000,
                steel = 420_000,
                gasoline = 180_000,
                gems = 5_200,
                stamina = 140,
                speedupConstruction = 1_440,
                speedupResearch = 720,
                speedupTraining = 480,
                speedupHealing = 240
            ),
            queues = listOf(
                CommanderQueue("q-construction", "Construction", 1, 2, now + 2 * hour, "Barracks upgrade"),
                CommanderQueue("q-research", "Research", 0, 1, 0L, ""),
                CommanderQueue("q-training", "Training", 1, 2, now + 45 * 60_000L, "Tier 10 Infantry"),
                CommanderQueue("q-healing", "Healing", 0, 1, 0L, "")
            ),
            events = listOf(
                CommanderEvent(
                    id = "e-zombie",
                    name = "Zombie Siege",
                    start = localDateTime(now - 6 * hour),
                    end = localDateTime(now + 42 * hour),
                    tags = listOf("stamina", "train"),
                    rules = "Sample event. Kill zombies for points; stamina spent during the window counts."
                ),
                CommanderEvent(
                    id = "e-duel",
                    name = "Alliance Duel",
                    start = localDateTime(now + 2 * day),
                    end = localDateTime(now + 4 * day),
                    tags = listOf("build", "research", "train", "speedups"),
                    rules = "Sample event. Upgrade power and train troops during the preparation day."
                )
            )
        )
    }

    fun blank(): CommanderState = CommanderState(
        profile = CommanderProfile(commander = "Commander", hqLevel = 1, shieldUntil = 0L),
        buildings = listOf(CommanderBuilding("b-hq", "Headquarters", 1)),
        research = emptyList(),
        heroes = emptyList(),
        troops = emptyList(),
        resources = CommanderResources(),
        queues = emptyList(),
        events = emptyList()
    )

    private fun localDateTime(timestamp: Long): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))
}

object CommanderDates {
    fun parse(value: String?): Long? {
        if (value.isNullOrBlank()) return null
        return runCatching {
            LocalDateTime.parse(value).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull()
    }

    fun format(timestamp: Long): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm"))

    fun formatDisplay(timestamp: Long): String =
        LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("d MMM HH:mm"))
}
