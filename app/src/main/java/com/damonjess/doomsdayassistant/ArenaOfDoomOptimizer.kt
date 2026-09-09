package com.damonjess.doomsdayassistant

import kotlin.math.min

class ArenaOfDoomOptimizer {

    companion object {
        const val MAX_TEAM_CANDIDATES = 100
        const val MAX_RESULTS = 5
    }

    fun optimize(roster: List<CapturedHero>): ArenaOptimizationResult {
        val reviewedRoster = roster.filter { it.profileVerified }
        if (reviewedRoster.isEmpty()) {
            return createEmptyResult()
        }

        // Broaden candidate pool so we can form up to 10 heroes (5 pairs) easily
        val candidates = reviewedRoster.sortedByDescending { it.combatScore() }
            .take(min(reviewedRoster.size, 20))

        val teams = generateTeams(candidates)
        val scoredTeams = teams.map { scoreTeam(it) }
            .sortedByDescending { it.teamScore }

        val bestTeam = scoredTeams.firstOrNull() ?: createPartialTeam(candidates)
        val bestPair = bestTeam.bestPair() ?: generatePairs(candidates).firstOrNull()

        val pairAnalysis = if (bestPair != null) {
            PairingEngine.analyzePair(bestPair.first, bestPair.second)
        } else {
            "Capture at least two hero Profiles to receive a pair recommendation."
        }

        return ArenaOptimizationResult(
            savedRoster = reviewedRoster,
            topTeams = scoredTeams.take(MAX_RESULTS),
            bestOverallTeam = bestTeam,
            bestPair = bestPair ?: Pair(
                CapturedHero("", "", "", HeroRarity.COMMON, HeroRole.TANK, Faction.WANDERERS, 0, 0, 0, HeroStats(0,0,0,0,0f,0f), emptyList()),
                CapturedHero("", "", "", HeroRarity.COMMON, HeroRole.TANK, Faction.WANDERERS, 0, 0, 0, HeroStats(0,0,0,0,0f,0f), emptyList())
            ),
            pairAnalysis = pairAnalysis,
            roleCoverage = countRoles(bestTeam.allHeroes()),
            factionBonus = countFactions(bestTeam.allHeroes()),
            formation = recommendFormation(bestTeam, bestPair)
        )
    }

    private fun generateTeams(candidates: List<CapturedHero>): List<ArenaTeam> {
        val teams = mutableListOf<ArenaTeam>()

        // Variation 1: Build the absolute best pairs first
        teams.add(buildTeamGreedy(candidates, skipFirstPair = false))

        // Variation 2: Skip the single best pair to force alternatives
        if (candidates.size >= 4) {
            teams.add(buildTeamGreedy(candidates, skipFirstPair = true))
        }

        // Variation 3: Prioritize high-power individual heroes first
        teams.add(buildTeamPowerFirst(candidates))

        return teams.filter { it.allHeroes().isNotEmpty() }
            .distinctBy { team -> team.allHeroes().map { it.id }.sorted().joinToString() }
    }

    private fun buildTeamGreedy(heroes: List<CapturedHero>, skipFirstPair: Boolean): ArenaTeam {
        val available = heroes.toMutableList()
        val tiles = mutableListOf<TileAssignment>()
        
        var allPairs = generatePairs(available)
        if (skipFirstPair && allPairs.isNotEmpty()) {
            allPairs = allPairs.drop(1)
        }

        // Build up to 5 paired tiles
        for (pair in allPairs) {
            if (tiles.size >= 5) break
            if (available.any { it.id == pair.first.id } && available.any { it.id == pair.second.id }) {
                tiles.add(TileAssignment(tiles.size + 1, listOf(pair.first, pair.second), true))
                available.removeIf { it.id == pair.first.id || it.id == pair.second.id }
            }
        }

        // Fill remaining tiles with solo heroes (if an odd number of heroes is available)
        available.sortByDescending { it.combatScore() }
        for (hero in available) {
            if (tiles.size >= 5) break
            tiles.add(TileAssignment(tiles.size + 1, listOf(hero), false))
        }

        // Pad with empty tiles to avoid crashes
        while (tiles.size < 5) {
            tiles.add(TileAssignment(tiles.size + 1, emptyList(), false))
        }

        return ArenaTeam(tiles[0], tiles[1], tiles[2], tiles[3], tiles[4], 0.0, 0.0, 0.0, 0.0)
    }

    private fun buildTeamPowerFirst(heroes: List<CapturedHero>): ArenaTeam {
        val available = heroes.sortedByDescending { it.combatScore() }.toMutableList()
        val tiles = mutableListOf<TileAssignment>()
        
        val topGroup = available.take(10).toMutableList()
        val pairs = generatePairs(topGroup)
        
        for (pair in pairs) {
            if (tiles.size >= 5) break
            if (topGroup.any { it.id == pair.first.id } && topGroup.any { it.id == pair.second.id }) {
                tiles.add(TileAssignment(tiles.size + 1, listOf(pair.first, pair.second), true))
                topGroup.removeIf { it.id == pair.first.id || it.id == pair.second.id }
            }
        }
        
        for (hero in topGroup) {
            if (tiles.size >= 5) break
            tiles.add(TileAssignment(tiles.size + 1, listOf(hero), false))
        }
        
        while (tiles.size < 5) {
            tiles.add(TileAssignment(tiles.size + 1, emptyList(), false))
        }
        
        return ArenaTeam(tiles[0], tiles[1], tiles[2], tiles[3], tiles[4], 0.0, 0.0, 0.0, 0.0)
    }

    private fun generatePairs(heroes: List<CapturedHero>): List<Pair<CapturedHero, CapturedHero>> {
        val pairs = mutableListOf<Pair<CapturedHero, CapturedHero>>()
        for (i in heroes.indices) {
            for (j in i + 1 until heroes.size) {
                pairs.add(Pair(heroes[i], heroes[j]))
            }
        }
        return pairs.sortedByDescending { PairingEngine.calculatePairScore(it.first, it.second) }
    }

    private fun scoreTeam(team: ArenaTeam): ArenaTeam {
        val heroes = team.allHeroes()
        val synergyScore = calculateTeamSynergy(heroes)
        val coverageScore = calculateCoverageScore(heroes)
        val pairScore = team.bestPair()?.let {
            PairingEngine.calculatePairScore(it.first, it.second)
        } ?: 0.0
        val powerScore = heroes.sumOf { it.combatScore() } * 0.01
        val factionScore = calculateFactionBonus(heroes)
        val totalScore = synergyScore * 0.3 + coverageScore * 0.25 +
                pairScore * 0.25 + powerScore * 0.1 + factionScore * 0.1

        return team.copy(
            teamScore = totalScore,
            synergyScore = synergyScore,
            coverageScore = coverageScore,
            pairScore = pairScore
        )
    }

    private fun calculateTeamSynergy(heroes: List<CapturedHero>): Double {
        var total = 0.0
        var count = 0
        for (i in heroes.indices) {
            for (j in i + 1 until heroes.size) {
                total += PairingEngine.calculatePairScore(heroes[i], heroes[j])
                count++
            }
        }
        return if (count > 0) total / count else 0.0
    }

    private fun calculateCoverageScore(heroes: List<CapturedHero>): Double {
        val roles = heroes.map { it.role }.distinct()
        val score = when (roles.size) {
            5 -> 100.0
            4 -> 85.0
            3 -> 70.0
            2 -> 50.0
            else -> 30.0
        }
        val hasCore = heroes.any { it.role == HeroRole.TANK } &&
                heroes.any { it.role == HeroRole.SUPPORT || it.role == HeroRole.CONTROL } &&
                heroes.any { it.role == HeroRole.DAMAGE || it.role == HeroRole.ASSASSIN }
        return if (hasCore) score + 10 else score
    }

    private fun calculateFactionBonus(heroes: List<CapturedHero>): Double {
        val knownFactionHeroes = heroes.filterNot { it.heroId.startsWith("scanned_") }
        if (knownFactionHeroes.isEmpty()) return 0.0
        val factionCounts = knownFactionHeroes.groupingBy { it.faction }.eachCount()
        val maxSameFaction = factionCounts.values.maxOrNull() ?: 0
        return when {
            maxSameFaction >= 4 -> 100.0
            maxSameFaction == 3 -> 75.0
            maxSameFaction == 2 -> 50.0
            else -> 25.0
        }
    }

    private fun recommendFormation(team: ArenaTeam, recommendedPair: Pair<CapturedHero, CapturedHero>? = null): ArenaFormation? {
        val heroes = team.allHeroes().filter { it.id.isNotBlank() }
        if (heroes.isEmpty()) return null

        if (heroes.size == 2 && recommendedPair != null) {
            val tile = TileAssignment(1, listOf(recommendedPair.first, recommendedPair.second), true)
            val shouldFront = tile.heroes.any { it.role == HeroRole.TANK || it.role == HeroRole.CONTROL }
            return if (shouldFront) {
                ArenaFormation(listOf(tile), emptyList(), "Keep this pair together in the FRONT row: its tank/control member needs to absorb or disrupt opening pressure.")
            } else {
                ArenaFormation(emptyList(), listOf(tile), "Keep this pair together in the BACK row: neither hero is a frontline tank/control anchor.")
            }
        }

        fun durability(hero: CapturedHero): Long =
            hero.stats.hp.toLong() + hero.stats.defense.toLong() * 8L + hero.power / 10L

        fun frontPriority(hero: CapturedHero): Int = when (hero.role) {
            HeroRole.TANK -> 500
            HeroRole.CONTROL -> 350
            HeroRole.SUPPORT -> 180
            HeroRole.DAMAGE -> 80
            HeroRole.ASSASSIN -> 40
        }

        val tiles = listOf(team.tile1, team.tile2, team.tile3, team.tile4, team.tile5)
            .filter { it.heroes.any { hero -> hero.id.isNotBlank() } }
            
        // Arena formation uses 2 slots in the front, 3 slots in the back
        val frontTileCount = if (tiles.size >= 4) 2 else 1
        
        // Sort tiles by the highest front priority of ANY hero in the tile, so the entire pair moves together
        val frontTiles = tiles.sortedWith(
            compareByDescending<TileAssignment> { tile -> tile.heroes.maxOfOrNull { frontPriority(it) } ?: 0 }
                .thenByDescending { tile -> tile.heroes.sumOf { durability(it) } }
                .thenByDescending { tile -> tile.tileScore() }
        ).take(frontTileCount)
        
        val frontTileNumbers = frontTiles.map { it.tileNumber }.toSet()
        val backTiles = tiles.filterNot { it.tileNumber in frontTileNumbers }

        val front = frontTiles.flatMap { it.heroes }
        val back = backTiles.flatMap { it.heroes }

        val frontReason = when {
            front.any { it.role == HeroRole.TANK } -> "Tank protection anchors the front row."
            front.any { it.role == HeroRole.CONTROL } -> "Your most durable control hero opens in front to disrupt the enemy."
            else -> "Your most durable available pairs protect the back line."
        }
        val backReason = if (back.any { it.role == HeroRole.SUPPORT }) {
            "Support stays protected while it sustains the damage dealers."
        } else {
            "Damage heroes remain protected so they can keep attacking."
        }

        return ArenaFormation(frontTiles, backTiles, "$frontReason $backReason")
    }

    private fun countRoles(heroes: List<CapturedHero>): Map<HeroRole, Int> {
        return heroes.groupingBy { it.role }.eachCount()
    }

    private fun countFactions(heroes: List<CapturedHero>): Map<Faction, Int> {
        return heroes.groupingBy { it.faction }.eachCount()
    }

    private fun createPartialTeam(heroes: List<CapturedHero>): ArenaTeam {
        val slots = (0 until 5).map { index ->
            heroes.getOrNull(index)?.let { TileAssignment(index + 1, listOf(it)) }
                ?: TileAssignment(index + 1, emptyList())
        }
        return ArenaTeam(
            tile1 = slots[0], tile2 = slots[1], tile3 = slots[2], tile4 = slots[3], tile5 = slots[4],
            teamScore = 0.0, synergyScore = 0.0, coverageScore = 0.0, pairScore = 0.0
        )
    }

    private fun createEmptyResult(): ArenaOptimizationResult {
        val dummy = CapturedHero("", "", "", HeroRarity.COMMON, HeroRole.TANK, Faction.WANDERERS, 0, 0, 0, HeroStats(0,0,0,0,0f,0f), emptyList())
        return ArenaOptimizationResult(
            savedRoster = emptyList(),
            topTeams = emptyList(),
            bestOverallTeam = createEmptyTeam(),
            bestPair = Pair(dummy, dummy),
            pairAnalysis = "No heroes captured yet. Go to a hero screen and tap the floating button to save heroes to your Arena of Doom roster.",
            roleCoverage = emptyMap(),
            factionBonus = emptyMap()
        )
    }

    private fun createEmptyTeam(): ArenaTeam {
        val empty = CapturedHero("", "", "", HeroRarity.COMMON, HeroRole.TANK, Faction.WANDERERS, 0, 0, 0, HeroStats(0,0,0,0,0f,0f), emptyList())
        return ArenaTeam(
            tile1 = TileAssignment(1, listOf(empty)),
            tile2 = TileAssignment(2, listOf(empty)),
            tile3 = TileAssignment(3, listOf(empty)),
            tile4 = TileAssignment(4, listOf(empty)),
            tile5 = TileAssignment(5, listOf(empty)),
            teamScore = 0.0, synergyScore = 0.0, coverageScore = 0.0, pairScore = 0.0
        )
    }
}
