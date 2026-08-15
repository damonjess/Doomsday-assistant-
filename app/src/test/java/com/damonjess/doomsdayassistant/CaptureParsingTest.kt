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
}
