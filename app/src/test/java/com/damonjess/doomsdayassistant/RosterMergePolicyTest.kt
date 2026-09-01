package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RosterMergePolicyTest {

    @Test
    fun retainsMoreThanEightDistinctHeroes() {
        var roster = emptyList<CapturedHero>()
        repeat(9) { index ->
            roster = RosterMergePolicy.mergeProfile(roster, hero("hero-$index", "Hero $index", power = 100_000L + index))
        }

        assertEquals(9, roster.size)
        assertEquals((0..8).map { "hero-$it" }.toSet(), roster.map { it.heroId }.toSet())
    }

    @Test
    fun recaptureUpdatesOnlyTheSameHeroAndKeepsTheOtherEight() {
        var roster = (0..8).map { index -> hero("hero-$index", "Hero $index", power = 100_000L + index) }
        roster = RosterMergePolicy.mergeProfile(roster, hero("hero-8", "Hero 8", power = 999_999L))

        assertEquals(9, roster.size)
        assertEquals(999_999L, roster.single { it.heroId == "hero-8" }.power)
        assertTrue(roster.any { it.heroId == "hero-0" })
        assertTrue(roster.any { it.heroId == "hero-7" })
    }

    private fun hero(id: String, name: String, power: Long): CapturedHero = CapturedHero(
        id = "capture-$id",
        heroId = id,
        name = name,
        rarity = HeroRarity.LEGENDARY,
        role = HeroRole.DAMAGE,
        faction = Faction.SURVIVORS,
        level = 60,
        stars = 6,
        power = power,
        stats = HeroStats(attack = 5_000, defense = 20_000, hp = 300_000, speed = 100, critRate = 0.1f, critDamage = 1.5f),
        skillLevels = listOf(5, 5, 5, 5, 5)
    )
}
