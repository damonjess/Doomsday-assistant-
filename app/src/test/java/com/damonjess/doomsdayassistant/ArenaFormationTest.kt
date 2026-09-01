package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArenaFormationTest {

    @Test
    fun recommendsTankAndDurableControlInFrontRow() {
        val roster = listOf(
            hero("tank", "Miyamoto", HeroRole.TANK, hp = 500_000, defense = 35_000),
            hero("control", "Control", HeroRole.CONTROL, hp = 360_000, defense = 25_000),
            hero("damage", "Damage", HeroRole.DAMAGE, hp = 180_000, defense = 12_000),
            hero("support", "Support", HeroRole.SUPPORT, hp = 200_000, defense = 14_000),
            hero("assassin", "Assassin", HeroRole.ASSASSIN, hp = 160_000, defense = 10_000)
        )

        val formation = ArenaOfDoomOptimizer().optimize(roster).formation

        assertNotNull(formation)
        assertEquals(2, formation?.frontRow?.size)
        assertTrue(formation?.frontRow?.any { it.role == HeroRole.TANK } == true)
        assertTrue(formation?.backRow?.all { it.role != HeroRole.TANK } == true)
        assertEquals(3, formation?.backRow?.size)
    }

    private fun hero(id: String, name: String, role: HeroRole, hp: Int, defense: Int): CapturedHero =
        CapturedHero(
            id = id,
            heroId = id,
            name = name,
            rarity = HeroRarity.LEGENDARY,
            role = role,
            faction = Faction.SURVIVORS,
            level = 60,
            stars = 6,
            power = 1_500_000,
            stats = HeroStats(attack = 5_000, defense = defense, hp = hp, speed = 100, critRate = 0.1f, critDamage = 1.5f),
            skillLevels = listOf(5, 5, 5, 5, 5)
        )
}
