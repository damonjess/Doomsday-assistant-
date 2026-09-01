package com.damonjess.doomsdayassistant

import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilePanelDataTest {

    @Test
    fun highlightedMiyamotoProfileIsUsefulWithoutMight() {
        val stats = StatsExtractor.GameStats(
            level = 60,
            power = 0L,
            stars = 6,
            skillLevels = listOf(5, 4, 5, 5),
            dmg = 5_233,
            hp = 488_159,
            def = 37_882,
            squad = 220_000,
            detectedHeroName = "Miyamoto Doichi",
            squadType = "Infantry Squad",
            profileTags = listOf("Infantry Squad", "General", "Skills")
        )

        assertTrue(stats.hasUsefulStats())
        assertTrue(GenericHeroResolver.resolve(stats.detectedHeroName, stats) != null)
    }

    @Test
    fun combatScoreIncludesVerifiedProfileDetailsWithoutMight() {
        val hero = CapturedHero(
            id = "capture-miyamoto",
            heroId = "scanned_miyamoto_doichi",
            name = "Miyamoto Doichi",
            rarity = HeroRarity.LEGENDARY,
            role = HeroRole.TANK,
            faction = Faction.SURVIVORS,
            level = 60,
            stars = 6,
            power = 0L,
            stats = HeroStats(5_233, 37_882, 488_159, 100, 0.05f, 1.4f),
            skillLevels = listOf(5, 4, 5, 5),
            squad = 220_000,
            squadType = "Infantry Squad",
            profileTags = listOf("Infantry Squad", "General", "Skills")
        )

        assertTrue(hero.combatScore() > 0.0)
    }
}


class ProfileStatCellReaderTest {

    @Test
    fun readsEachHighlightedStatCellWithoutCrossColumnSwaps() {
        org.junit.Assert.assertEquals(5_233, StatsExtractor.valueFromCrop("5,233", 100, 10_000_000))
        org.junit.Assert.assertEquals(488_159, StatsExtractor.valueFromCrop("488,159", 1_000, 100_000_000))
        org.junit.Assert.assertEquals(37_882, StatsExtractor.valueFromCrop("37,882", 100, 10_000_000))
        org.junit.Assert.assertEquals(220_000, StatsExtractor.valueFromCrop("220,000", 1_000, 10_000_000))
    }
}
