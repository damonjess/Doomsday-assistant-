package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BeastCaptureParserTest {

    @Test
    fun readsNameTypeLevelTierAndStatsFromBeastInfoPage() {
        val raw = """
            Beast Info
            WATER
            Ravager
            Lv. 60   Tier 4
            ATK 12,345   DEF 3,210   HP 45,678
            Leader Skill: Water allies gain 10% ATK
            Support Skill: Restores HP to the leader
        """.trimIndent()

        val parsed = BeastCaptureParser.parse(
            rawText = raw,
            topText = "WATER\nRavager\nLv. 60   Tier 4",
            statsText = "ATK 12,345   DEF 3,210   HP 45,678"
        )

        assertEquals("Ravager", parsed.name)
        assertEquals(BeastType.WATER, parsed.type)
        assertTrue(parsed.typeDetected)
        assertEquals(60, parsed.level)
        assertEquals(4, parsed.tier)
        assertEquals(12_345, parsed.attack)
        assertEquals(3_210, parsed.defense)
        assertEquals(45_678, parsed.hp)
        assertTrue(parsed.isUsable)
        assertTrue(parsed.missing.isEmpty())
    }

    @Test
    fun usesTheTerrainWhenTheTypeBadgeIsNotReadable() {
        val parsed = BeastCaptureParser.parse(
            rawText = "Beast Info\nNyx\nAquatic\nLv 12\nATK 900",
            topText = "Beast Info\nNyx\nAquatic\nLv 12"
        )

        assertEquals("Nyx", parsed.name)
        assertEquals(BeastType.WATER, parsed.type)
        assertTrue(parsed.typeDetected)
        assertEquals(12, parsed.level)
        assertEquals(900, parsed.attack)
    }

    @Test
    fun skipsUiLabelsAndSkillLinesWhenChoosingTheName() {
        val parsed = BeastCaptureParser.parse("Biochemical Beast\nAttack +5%\nRavager\nATK 900")

        assertEquals("Ravager", parsed.name)
        assertEquals(BeastType.PHYSICAL, parsed.type)
        assertFalse(parsed.typeDetected)
    }

    @Test
    fun readsTheNameAboveTheLevelBadgeOnTheBeastScreen() {
        val raw = """
            Support
            Gene
            Chip
            Attributes
            Volcano Rhino
            Lv.93
            CRIT DMG
            CRIT
            Rank up
            Index
            28/1000
        """.trimIndent()

        val parsed = BeastCaptureParser.parse(raw)

        assertEquals("Volcano Rhino", parsed.name)
        assertEquals(93, parsed.level)
        assertTrue(parsed.isUsable)
        assertFalse(parsed.typeDetected)
    }

    @Test
    fun doesNotTreatTheBeastScreenTabsAsAName() {
        val parsed = BeastCaptureParser.parse("Support\nGene\nChip\nAttributes\nRank up\nIndex")

        assertEquals(BeastCaptureParser.UNKNOWN_NAME, parsed.name)
        assertFalse(parsed.isUsable)
    }

    @Test
    fun rejectsAPageWithNoReadableBeast() {
        val parsed = BeastCaptureParser.parse("Beast Info\nLeader Skill\n")

        assertFalse(parsed.isUsable)
    }
}
