package com.damonjess.doomsdayassistant

enum class MarchType { ARENA, OPEN_FIELD, RALLY, GARRISON }

object PairingEngine {

    fun calculatePairScore(hero1: CapturedHero, hero2: CapturedHero, marchType: MarchType = MarchType.ARENA): Double {
        var score = 0.0
        score += roleSynergy(hero1.role, hero2.role, marchType)
        score += squadTypeSynergy(hero1, hero2, marchType)
        
        if (!isGenericCapture(hero1) && !isGenericCapture(hero2)) {
            score += factionSynergy(hero1.faction, hero2.faction)
            score += databaseSynergy(hero1, hero2)
        }
        score += statComplement(hero1, hero2)
        score += powerBalance(hero1, hero2)
        score += investmentContribution(hero1, hero2)
        return score.coerceIn(0.0, 100.0)
    }

    fun analyzePair(hero1: CapturedHero, hero2: CapturedHero, marchType: MarchType = MarchType.ARENA): String {
        val reasons = mutableListOf<String>()
        
        when (marchType) {
            MarchType.OPEN_FIELD -> reasons.add("Open-Field: Focuses on mobility, AoE damage, and matching troop types.")
            MarchType.RALLY -> reasons.add("Rally: Focuses on extreme single-target damage and defense shredding.")
            MarchType.GARRISON -> reasons.add("Garrison: Focuses on extreme durability, healing, and counter-attacks.")
            MarchType.ARENA -> {}
        }

        when {
            hero1.role == HeroRole.TANK && hero2.role == HeroRole.SUPPORT ->
                reasons.add("${hero1.name} tanks while ${hero2.name} keeps them alive")
            hero1.role == HeroRole.SUPPORT && hero2.role == HeroRole.TANK ->
                reasons.add("${hero2.name} tanks while ${hero1.name} keeps them alive")
            hero1.role == HeroRole.DAMAGE && hero2.role == HeroRole.CONTROL ->
                reasons.add("${hero2.name} locks enemies down so ${hero1.name} can burst them")
            hero1.role == HeroRole.CONTROL && hero2.role == HeroRole.DAMAGE ->
                reasons.add("${hero1.name} locks enemies down so ${hero2.name} can burst them")
            hero1.role == hero2.role && hero1.role == HeroRole.TANK ->
                reasons.add("Double tank = nearly unkillable defensive wall")
            hero1.role == hero2.role && hero1.role == HeroRole.DAMAGE ->
                reasons.add("Double DPS = massive burst damage potential")
            else -> reasons.add("Balanced role coverage")
        }

        if (hero1.squadType.isNotBlank() && hero1.squadType.equals(hero2.squadType, ignoreCase = true)) {
            reasons.add("Matching Squad Types (${hero1.squadType}) increases march efficiency")
        }

        if (!isGenericCapture(hero1) && !isGenericCapture(hero2)) {
            if (hero1.faction == hero2.faction) {
                reasons.add("Same faction (${hero1.faction}) = faction bonuses stack")
            }
            val dbHero1 = HeroDatabase.findHeroByName(hero1.heroId)
            val dbHero2 = HeroDatabase.findHeroByName(hero2.heroId)
            if (dbHero1?.synergies?.contains(hero2.heroId) == true) {
                reasons.add("${hero1.name} has built-in synergy with ${hero2.name}")
            }
            if (dbHero2?.synergies?.contains(hero1.heroId) == true) {
                reasons.add("${hero2.name} has built-in synergy with ${hero1.name}")
            }
        } else {
            reasons.add("Recommendation is based on captured stats and roles, not a preset catalogue")
        }

        val maxPower = maxOf(hero1.power, hero2.power)
        val minPower = minOf(hero1.power, hero2.power)
        val ratio = if (maxPower > 0) minPower.toDouble() / maxPower else 0.0
        if (ratio < 0.8) {
            reasons.add("⚠️ Power gap is large — upgrade the weaker hero")
        }

        val invested = listOf(hero1, hero2).filter {
            it.skillLevels.isNotEmpty() || it.talent.captured || it.armaments.captured
        }
        if (invested.isNotEmpty()) {
            reasons.add(invested.joinToString(", ") { hero -> "${hero.name} — ${investmentSummary(hero)}" })
        }

        return reasons.joinToString("\n• ", "• ")
    }

    private fun isGenericCapture(hero: CapturedHero): Boolean = hero.heroId.startsWith("scanned_")

    private fun squadTypeSynergy(h1: CapturedHero, h2: CapturedHero, marchType: MarchType): Double {
        if (h1.squadType.isBlank() || h2.squadType.isBlank()) return 0.0
        val match = h1.squadType.equals(h2.squadType, ignoreCase = true)
        
        // Open-field and Rallies heavily penalize mixed troops due to movement speed and buff limits
        return when {
            match && marchType == MarchType.OPEN_FIELD -> 15.0
            match && marchType == MarchType.RALLY -> 15.0
            match && marchType == MarchType.GARRISON -> 10.0
            match -> 5.0
            else -> 0.0
        }
    }

    private fun roleSynergy(role1: HeroRole, role2: HeroRole, marchType: MarchType): Double {
        return when (marchType) {
            MarchType.GARRISON -> when {
                role1 == HeroRole.TANK && role2 == HeroRole.TANK -> 30.0
                (role1 == HeroRole.TANK && role2 == HeroRole.SUPPORT) || (role1 == HeroRole.SUPPORT && role2 == HeroRole.TANK) -> 28.0
                (role1 == HeroRole.TANK && role2 == HeroRole.CONTROL) || (role1 == HeroRole.CONTROL && role2 == HeroRole.TANK) -> 25.0
                else -> 10.0
            }
            MarchType.RALLY -> when {
                role1 == HeroRole.DAMAGE && role2 == HeroRole.DAMAGE -> 30.0
                (role1 == HeroRole.DAMAGE && role2 == HeroRole.SUPPORT) || (role1 == HeroRole.SUPPORT && role2 == HeroRole.DAMAGE) -> 28.0
                (role1 == HeroRole.DAMAGE && role2 == HeroRole.ASSASSIN) || (role1 == HeroRole.ASSASSIN && role2 == HeroRole.DAMAGE) -> 25.0
                else -> 10.0
            }
            MarchType.OPEN_FIELD -> when {
                (role1 == HeroRole.DAMAGE && role2 == HeroRole.CONTROL) || (role1 == HeroRole.CONTROL && role2 == HeroRole.DAMAGE) -> 30.0
                (role1 == HeroRole.TANK && role2 == HeroRole.DAMAGE) || (role1 == HeroRole.DAMAGE && role2 == HeroRole.TANK) -> 28.0
                role1 == HeroRole.DAMAGE && role2 == HeroRole.DAMAGE -> 25.0
                else -> 15.0
            }
            MarchType.ARENA -> when {
                (role1 == HeroRole.TANK && role2 == HeroRole.SUPPORT) || (role1 == HeroRole.SUPPORT && role2 == HeroRole.TANK) -> 30.0
                (role1 == HeroRole.TANK && role2 == HeroRole.DAMAGE) || (role1 == HeroRole.DAMAGE && role2 == HeroRole.TANK) -> 28.0
                (role1 == HeroRole.CONTROL && role2 == HeroRole.DAMAGE) || (role1 == HeroRole.DAMAGE && role2 == HeroRole.CONTROL) -> 27.0
                role1 == role2 && role1 == HeroRole.TANK -> 22.0
                role1 == role2 && role1 == HeroRole.DAMAGE -> 20.0
                else -> 15.0
            }
        }
    }

    private fun factionSynergy(f1: Faction, f2: Faction): Double = if (f1 == f2) 15.0 else 5.0

    private fun databaseSynergy(h1: CapturedHero, h2: CapturedHero): Double {
        val db1 = HeroDatabase.findHeroByName(h1.heroId)
        val db2 = HeroDatabase.findHeroByName(h2.heroId)
        var score = 0.0
        if (db1?.synergies?.contains(h2.heroId) == true) score += 15.0
        if (db2?.synergies?.contains(h1.heroId) == true) score += 15.0
        if (db1?.counters?.contains(h2.heroId) == true) score -= 10.0
        if (db2?.counters?.contains(h1.heroId) == true) score -= 10.0
        return score.coerceIn(0.0, 25.0)
    }

    private fun statComplement(h1: CapturedHero, h2: CapturedHero): Double {
        var score = 0.0
        if (h1.stats.hp > h2.stats.hp * 2 && h2.stats.attack > h1.stats.attack) score += 8.0
        if (h2.stats.hp > h1.stats.hp * 2 && h1.stats.attack > h2.stats.attack) score += 8.0
        return score.coerceIn(0.0, 15.0)
    }

    private fun powerBalance(h1: CapturedHero, h2: CapturedHero): Double {
        val maxPower = maxOf(h1.power, h2.power)
        val minPower = minOf(h1.power, h2.power)
        val ratio = if (maxPower > 0) minPower.toDouble() / maxPower else 0.0
        return (ratio * 10).coerceIn(0.0, 10.0)
    }

    /**
     * Rewards the pair whose two heroes actually carry captured Skill levels, Talent nodes and
     * Armaments, so two similarly-rated heroes are separated by what the player has built.
     * Symmetric, so it never decides which hero is stronger on its own.
     */
    private fun investmentContribution(hero1: CapturedHero, hero2: CapturedHero): Double =
        (investmentScore(hero1) + investmentScore(hero2)) / 2.0

    private fun investmentScore(hero: CapturedHero): Double {
        val skill = if (hero.skillLevels.isEmpty()) {
            0.0
        } else {
            (hero.skillLevels.average() / 10.0).coerceIn(0.0, 1.0) * 6.0
        }
        val talent = if (hero.talent.captured) 2.0 else 0.0
        val armaments = if (hero.armaments.captured) 2.0 else 0.0
        return skill + talent + armaments
    }

    private fun investmentSummary(hero: CapturedHero): String {
        val parts = mutableListOf<String>()
        if (hero.skillLevels.isNotEmpty()) {
            val average = kotlin.math.round(hero.skillLevels.average() * 10) / 10.0
            parts.add("skills avg $average (${hero.skillLevels.joinToString("/")})")
        }
        if (hero.talent.captured) parts.add("talent saved")
        if (hero.armaments.captured) parts.add("armaments saved")
        return parts.joinToString(", ")
    }
}
