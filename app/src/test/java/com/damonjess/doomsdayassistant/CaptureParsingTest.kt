package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class CaptureParsingTest {

    @Test
    fun parsesHeroProfileValuesWithCommonOcrSeparators() {
        val text = """
            Lv. 87
            DMG 12,345
            HP: 456 789
            DEF | 1,234
            Squad - 99,999
            6 ★
        """.trimIndent()

        assertEquals(87, CaptureParsing.parseLevel(text))
        assertEquals(12_345, CaptureParsing.parseLabeledNumber(text, "dmg", "attack"))
        assertEquals(456_789, CaptureParsing.parseLabeledNumber(text, "hp"))
        assertEquals(1_234, CaptureParsing.parseLabeledNumber(text, "def"))
        assertEquals(99_999, CaptureParsing.parseLabeledNumber(text, "squad"))
        assertEquals(6, CaptureParsing.parseStars(text))
    }

    @Test
    fun recognisesFractionsAndSkillLevelsWithoutExactLayout() {
        val text = "Skill level 3 / 5\nPassive 4/5\nFragments 20/80"
        assertEquals(listOf(3 to 5, 4 to 5, 20 to 80), CaptureParsing.parseFractionPairs(text))
        assertEquals(listOf(3, 4), CaptureParsing.parseSkillLevels(text, expectedCount = 2))
    }

    @Test
    fun resolvesKnownHeroWhenOcrChangesSpacingAndZero() {
        val hero = HeroDatabase.findHeroByName("MIYAMAT0 D0ICHI")
        assertNotNull(hero)
        assertEquals("Miyamoto Doichi", hero?.name)
    }

    @Test
    fun resolvesEileenVoltFromHerVisibleProfilePanel() {
        val hero = HeroDatabase.findHeroByName("Arc Engineer\nEileen Volt\nInfantry Squad General Skills")
        assertNotNull(hero)
        assertEquals("eileen_volt", hero?.id)
        assertEquals("Eileen Volt", hero?.name)
    }

    @Test
    fun resolvesHeroFromTheFullProfilePanelText() {
        val hero = HeroDatabase.findHeroByName("Scorched Earth Wanderer\nMiyamoto Doichi\nInfantry Squad General Skills")
        assertNotNull(hero)
        assertEquals("Miyamoto Doichi", hero?.name)
    }

    @Test
    fun parsesStandaloneLevelBadgeWithoutMistakingExpForALevel() {
        assertEquals(60, CaptureParsing.parseProfileLevelBadge("60\nEXP 3,100,000/3,100,000"))
        assertEquals(0, CaptureParsing.parseProfileLevelBadge("EXP 3,100,000/3,100,000"))
    }

    @Test
    fun keepsFullScreenLevelFallbackStrictlyLabelled() {
        assertEquals(60, CaptureParsing.parseLevel("Miyamoto Doichi  LV 60  EXP 3,100,000/3,100,000"))
        assertEquals(0, CaptureParsing.parseLevel("Miyamoto Doichi  60  EXP 3,100,000/3,100,000"))
    }

    @Test
    fun readsLabelledMightWithoutSelectingExpTotals() {
        val fullScreen = "LV 60 EXP 3,100,000/3,100,000 Might 1,872,430"
        assertEquals(1_872_430, CaptureParsing.parseLabeledNumber(fullScreen, "power", "might"))
    }

    @Test
    fun readsUnlabelledSkillFractionFallback() {
        assertEquals(listOf(4 to 5), CaptureParsing.parseFractionPairs("Selected badge 4/5").take(1))
    }

    @Test
    fun parsesTheVisibleHeroCardStatLabels() {
        val profileData = "DMG 5,233    HP 488,159\nDEF 37,882    Squad 220,000"
        assertEquals(5_233, CaptureParsing.parseLabeledNumber(profileData, "dmg"))
        assertEquals(488_159, CaptureParsing.parseLabeledNumber(profileData, "hp"))
        assertEquals(37_882, CaptureParsing.parseLabeledNumber(profileData, "def"))
        assertEquals(220_000, CaptureParsing.parseLabeledNumber(profileData, "squad"))
    }
}
