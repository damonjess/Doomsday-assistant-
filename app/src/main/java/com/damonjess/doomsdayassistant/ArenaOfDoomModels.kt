package com.damonjess.doomsdayassistant

data class CapturedArmamentsData(
    val captured: Boolean = false,
    val squadAtk: Float = 0f,
    val squadDef: Float = 0f,
    val lethality: Int = 0,
    val gearSummary: String = "Gear not captured yet.",
    val nextUpgrade: String = "Open this hero's Armaments page and tap the capture button."
)

data class CapturedTalentData(
    val captured: Boolean = false,
    val pointsAvailable: Int = 0,
    val summary: String = "Talent tree not captured yet.",
    val nextUpgrade: String = "Open this hero's Talent Tree and tap the capture button."
)

data class CapturedSkillData(
    val name: String,
    val type: String,
    val currentLevel: Int,
    val maxLevel: Int,
    val fragmentsCurrent: Int,
    val fragmentsNeeded: Int,
    val fragmentsOwned: Int,
    val nextUpgrade: String
)

data class CapturedHero(
    val id: String,
    val heroId: String,
    val name: String,
    val rarity: HeroRarity,
    val role: HeroRole,
    val faction: Faction,
    val level: Int,
    val stars: Int,
    val power: Long,
    val stats: HeroStats,
    val skillLevels: List<Int>,
    val squad: Int = 0,
    val squadType: String = "",
    val profileTags: List<String> = emptyList(),
    val profileCaptured: Boolean = true,
    val profileVerified: Boolean = true,
    val profileEvidencePath: String = "",
    val talent: CapturedTalentData = CapturedTalentData(),
    val capturedSkills: List<CapturedSkillData> = emptyList(),
    val armaments: CapturedArmamentsData = CapturedArmamentsData(),
    val capturedAt: Long = System.currentTimeMillis(),
    val isMaxed: Boolean = false
) {
    fun combatScore(): Double {
        var score = 0.0
        score += stats.attack * 0.5
        score += stats.defense * 0.3
        score += stats.hp * 0.001
        score += squad * 0.002
        score += stats.speed * 2.0
        score += stats.critRate * 1000
        score += stats.critDamage * 500
        score *= (1 + level * 0.01)
        score *= (1 + stars * 0.15)
        score *= when (rarity) {
            HeroRarity.COMMON -> 1.0
            HeroRarity.UNCOMMON -> 1.1
            HeroRarity.RARE -> 1.25
            HeroRarity.EPIC -> 1.5
            HeroRarity.LEGENDARY -> 2.0
            HeroRarity.MYTHIC -> 2.5
        }
        val avgSkill = if (skillLevels.isNotEmpty()) skillLevels.average() else 0.0
        score *= (1 + avgSkill * 0.05)
        return score
    }

    fun captureStatus(): String = buildList {
        add(if (profileVerified) "Reviewed Profile" else "Unreviewed Profile")
        if (talent.captured) add("Talent")
        if (capturedSkills.isNotEmpty()) add("Skills ${capturedSkills.size}")
        if (armaments.captured) add("Armaments")
    }.joinToString(" • ")

    fun displayString(): String {
        val rarityEmoji = when (rarity) {
            HeroRarity.LEGENDARY -> "🟠"
            HeroRarity.EPIC -> "🟣"
            HeroRarity.RARE -> "🔵"
            else -> "⚪"
        }
        val powerStr = if (power > 0) power.toString().replace(Regex("""(\d)(?=(\d{3})+$)"""), "$1,") else "Power pending"
        return "$rarityEmoji $name | Lv$level | ${stars}★ | $powerStr"
    }
}

data class ArenaTeam(
    val tile1: TileAssignment,
    val tile2: TileAssignment,
    val tile3: TileAssignment,
    val tile4: TileAssignment,
    val tile5: TileAssignment,
    val teamScore: Double,
    val synergyScore: Double,
    val coverageScore: Double,
    val pairScore: Double
) {
    fun allHeroes(): List<CapturedHero> = listOf(tile1, tile2, tile3, tile4, tile5).flatMap { it.heroes }

    fun bestPair(): Pair<CapturedHero, CapturedHero>? {
        val heroes = allHeroes()
        if (heroes.size < 2) return null
        return heroes.indices.flatMap { first ->
            (first + 1 until heroes.size).map { second -> heroes[first] to heroes[second] }
        }.maxByOrNull { (first, second) -> PairingEngine.calculatePairScore(first, second) }
    }
}

data class TileAssignment(
    val tileNumber: Int,
    val heroes: List<CapturedHero>,
    val isPaired: Boolean = heroes.size == 2
) {
    init { require(heroes.size in 0..2) { "Tile must have at most 2 heroes" } }
    fun tilePower(): Long = heroes.sumOf { it.power }
    fun tileScore(): Double = heroes.sumOf { it.combatScore() }
}

data class ArenaFormation(
    val frontRowTiles: List<TileAssignment>,
    val backRowTiles: List<TileAssignment>,
    val rationale: String
)

data class ArenaOptimizationResult(
    val savedRoster: List<CapturedHero>,
    val topTeams: List<ArenaTeam>,
    val bestOverallTeam: ArenaTeam,
    val bestPair: Pair<CapturedHero, CapturedHero>,
    val pairAnalysis: String,
    val roleCoverage: Map<HeroRole, Int>,
    val factionBonus: Map<Faction, Int>,
    val formation: ArenaFormation? = null
)
