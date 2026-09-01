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
}
