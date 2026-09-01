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
        assertEquals(2, formation?.frontRow?.size)
        assertTrue(formation?.frontRow?.map { it.heroId }?.toSet() == setOf("tank", "damage"))
        assertTrue(formation?.backRow?.isEmpty() == true)
        assertTrue(formation?.rationale?.contains("FRONT") == true)
    }

    @Test
    fun damageSupportPairStaysTogetherInBackRow() {
        val result = ArenaOfDoomOptimizer().optimize(listOf(
            hero("damage", "Damage", HeroRole.DAMAGE, 180_000, 12_000),
            hero("support", "Support", HeroRole.SUPPORT, 200_000, 14_000)
        ))

        val formation = result.formation
        assertEquals(2, formation?.backRow?.size)
        assertTrue(formation?.backRow?.map { it.heroId }?.toSet() == setOf("damage", "support"))
        assertTrue(formation?.frontRow?.isEmpty() == true)
        assertTrue(formation?.rationale?.contains("BACK") == true)
    }

    private fun hero(id: String, name: String, role: HeroRole, hp: Int, defense: Int) = CapturedHero(
        id = id, heroId = id, name = name, rarity = HeroRarity.EPIC, role = role,
        faction = Faction.SURVIVORS, level = 60, stars = 6, power = 1_000_000,
        stats = HeroStats(5_000, defense, hp, 100, 0.1f, 1.5f),
        skillLevels = listOf(5, 5, 5, 5), profileVerified = true
    )
}
