package com.damonjess.doomsdayassistant

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class ReviewedArenaInputTest {

    @Test
    fun `unreviewed profile is excluded from Arena pair selection`() {
        val first = hero("reviewed_one", 1_200, 55_000, 12_000, 150_000, true)
        val second = hero("reviewed_two", 1_600, 70_000, 15_000, 160_000, true)
        val unsafe = hero("unsafe_ocr", 200_000, 9_000_000, 9_000_000, 9_000_000, false)

        val pair = ArenaPairAdvisor.findBestPair(listOf(first, second, unsafe))

        assertNotNull(pair)
        assertFalse(pair!!.first.heroId == unsafe.heroId || pair.second.heroId == unsafe.heroId)
    }

    private fun hero(id: String, dmg: Int, hp: Int, def: Int, squad: Int, reviewed: Boolean) = CapturedHero(
        id = id,
        heroId = id,
        name = id,
        rarity = HeroRarity.EPIC,
        role = HeroRole.DAMAGE,
        faction = Faction.SURVIVORS,
        level = 50,
        stars = 5,
        power = 300_000,
        stats = HeroStats(dmg, def, hp, 100, 0.05f, 1.4f),
        skillLevels = listOf(3, 3, 3, 3),
        squad = squad,
        profileVerified = reviewed
    )
}
