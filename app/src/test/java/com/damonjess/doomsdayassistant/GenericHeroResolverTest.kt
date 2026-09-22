package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GenericHeroResolverTest {

    @Test
    fun readsIsabellaVincensFromHerTitleAndNamePanel() {
        val panel = "Fashion Diva\nIsabella Vincens\nLeader Cooperation Skills"
        assertEquals("Isabella Vincens", GenericHeroResolver.visibleNameFromPanel(panel))
    }

    @Test
    fun rejectsControlsWhenResolvingProfileName() {
        val panel = "Fashion Diva\nIsabella Vincens\nLeader\nCooperation\nSkills"
        assertEquals("Isabella Vincens", GenericHeroResolver.visibleNameFromPanel(panel))
    }

    @Test
    fun extractsNameWhenBadgeIsWrapped() {
        val panel = "Greenfield Mentor\nClaude Le Blanc\nLeader\nCooperati\non\nSupport"
        assertEquals("Claude Le Blanc", GenericHeroResolver.visibleNameFromPanel(panel))
    }

    @Test
    fun keepsTheConfirmedVisibleNameInsteadOfAnyCatalogueName() {
        val stats = StatsExtractor.GameStats(50, 413_630, 5, listOf(5, 4, 1, 1), 1_420, 189_421, 29_363, 203_500)
        val hero = GenericHeroResolver.resolve("Sven Schaefer", stats)
        assertNotNull(hero)
        assertEquals("Sven Schaefer", hero?.name)
        assertEquals("scanned_sven_schaefer", hero?.id)
    }

    @Test
    fun resolvesUnlistedVisibleNameWithoutHeroDatabase() {
        val stats = StatsExtractor.GameStats(
            level = 60,
            power = 592_900,
            stars = 6,
            skillLevels = listOf(4, 1, 2, 2),
            dmg = 6_477,
            hp = 322_831,
            def = 35_342,
            squad = 220_000,
            detectedHeroName = "Eileen Volt"
        )

        val hero = GenericHeroResolver.resolve("Eileen Volt", stats)
        assertNotNull(hero)
        assertEquals("scanned_eileen_volt", hero?.id)
        assertEquals("Eileen Volt", hero?.name)
        assertEquals(HeroRole.DAMAGE, hero?.role)
    }

    @Test
    fun genericPairExplainsItUsesCapturedEvidence() {
        val front = captured("scanned_front", "Front", HeroRole.TANK, attack = 4_000, defense = 40_000, hp = 500_000, power = 800_000)
        val back = captured("scanned_back", "Back", HeroRole.DAMAGE, attack = 8_000, defense = 15_000, hp = 250_000, power = 700_000)

        val explanation = PairingEngine.analyzePair(front, back)
        assertTrue(explanation.contains("captured stats and roles"))
        assertTrue(PairingEngine.calculatePairScore(front, back) > 0.0)
    }

    @Test
    fun recommendsPairAndFormationFromOnlyTwoGenericCaptures() {
        val front = captured("scanned_tank", "Tank", HeroRole.TANK, attack = 4_000, defense = 40_000, hp = 500_000, power = 800_000)
        val back = captured("scanned_damage", "Damage", HeroRole.DAMAGE, attack = 8_000, defense = 15_000, hp = 250_000, power = 700_000)

        val result = ArenaOfDoomOptimizer().optimize(listOf(front, back))
        assertEquals(setOf("Tank", "Damage"), setOf(result.bestPair.first.name, result.bestPair.second.name))
        assertEquals(setOf("Tank", "Damage"), result.formation?.frontRowTiles?.flatMap { it.heroes }?.map { it.name }?.toSet())
        assertTrue(result.formation?.backRowTiles?.isEmpty() == true)
    }

    private fun captured(
        id: String,
        name: String,
        role: HeroRole,
        attack: Int,
        defense: Int,
        hp: Int,
        power: Long
    ) = CapturedHero(
        id = id,
        heroId = id,
        name = name,
        rarity = HeroRarity.LEGENDARY,
        role = role,
        faction = Faction.SURVIVORS,
        level = 60,
        stars = 6,
        power = power,
        stats = HeroStats(attack, defense, hp, 100, 0.05f, 1.4f),
        skillLevels = listOf(4, 4, 4, 4)
    )
}
