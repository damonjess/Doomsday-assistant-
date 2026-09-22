package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileLayoutReaderTest {

    @Test
    fun `parses Peter Karelin labelled rows without using EXP as damage`() {
        val values = ProfileLayoutReader.parseRecognizedRows(
            listOf(
                "LV 40",
                "EXP 449,796/580,000",
                "DMG 1,223     HP 61,531",
                "DEF 26,447    Squad 207,400"
            )
        )

        assertEquals(40, values.level)
        assertEquals(1_223, values.dmg)
        assertEquals(61_531, values.hp)
        assertEquals(26_447, values.def)
        assertEquals(207_400, values.squad)
    }

    @Test
    fun `does not map an unlabeled EXP number to damage`() {
        val values = ProfileLayoutReader.parseRecognizedRows(
            listOf("LV 40", "EXP 449,796/580,000", "HP 61,531")
        )

        assertEquals(40, values.level)
        assertEquals(null, values.dmg)
        assertEquals(61_531, values.hp)
    }

    @Test
    fun `extracts profile tags from wrapped text`() {
        val tags = StatsExtractor.extractProfileTags("Leader\nCooperati\non\nSupport")
        assertEquals(listOf("Leader", "Cooperation", "Support"), tags)
    }

    @Test
    fun `parses glued stat labels without spaces`() {
        val values = ProfileLayoutReader.parseRecognizedRows(
            listOf(
                "DMG5,950 HP322,831",
                "DEF37,564 Squad Capacity226,000"
            )
        )

        assertEquals(5_950, values.dmg)
        assertEquals(322_831, values.hp)
        assertEquals(37_564, values.def)
        assertEquals(226_000, values.squad)
    }

    @Test
    fun `prefers power value over nearby time text`() {
        val power = StatsExtractor.valueFromCrop("918,590\n50 days", 10_000, 1_000_000_000)
        assertEquals(918_590, power)
    }
}
