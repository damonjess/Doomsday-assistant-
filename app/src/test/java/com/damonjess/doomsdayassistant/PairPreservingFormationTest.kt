package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PairPreservingFormationTest {

    @Test
    fun tankDamagePairStaysTogetherInFrontRow() {
        val result = ArenaOfDoomOptimizer().optimize(listOf(
            hero("tank", "Miyamoto Doichi", HeroRole.TANK, 500_000, 35_000),
            hero("damage", "Ammara", HeroRole.DAMAGE, 180_000, 12_000)
        ))

        val formation = result.formation
        assertEquals(1, formation?.frontRowTiles?.size)
        val heroes = formation?.frontRowTiles?.first()?.heroes?.map { it.heroId }?.toSet()
        assertTrue(heroes == setOf("tank", "damage"))
        assertTrue(formation?.backRowTiles?.isEmpty() == true)
    }

    @Test
    fun damageSupportPairStaysTogetherInBackRow() {
        val result = ArenaOfDoomOptimizer().optimize(listOf(
            hero("damage", "Damage", HeroRole.DAMAGE, 180_000, 12_000),
            hero("support", "Support", HeroRole.SUPPORT, 200_000, 14_000)
        ))

        val formation = result.formation
        assertEquals(1, formation?.backRowTiles?.size)
        val heroes = formation?.backRowTiles?.first()?.heroes?.map { it.heroId }?.toSet()
        assertTrue(heroes == setOf("damage", "support"))
        assertTrue(formation?.frontRowTiles?.isEmpty() == true)
    }

    private fun hero(id: String, name: String, role: HeroRole, hp: Int, defense: Int) = CapturedHero(
        id = id, heroId = id, name = name, rarity = HeroRarity.EPIC, role = role,
        faction = Faction.SURVIVORS, level = 60, stars = 6, power = 1_000_000,
        stats = HeroStats(5_000, defense, hp, 100, 0.1f, 1.5f),
        skillLevels = listOf(5, 5, 5, 5), profileVerified = true
    )
}
