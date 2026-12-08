package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Test

class ArmamentsHeroNameTest {

    @Test
    fun `picks the hero name instead of the faction banner`() {
        val header = "Scorched Earth Wanderer\nMiyamoto Doichi\nInfantry Squad\nGeneral\nSkills"

        assertEquals("Miyamoto Doichi", ArmamentsScreenAnalyzer.pickHeroName(header))
    }

    @Test
    fun `returns nothing when only tags are visible`() {
        val header = "Infantry Squad\nGeneral\nSkills"

        assertEquals("", ArmamentsScreenAnalyzer.pickHeroName(header))
    }

    @Test
    fun `keeps hyphenated hero names`() {
        val header = "Scorched Earth Wanderer\nPark Dong-wook\nInfantry Squad"

        assertEquals("Park Dong-wook", ArmamentsScreenAnalyzer.pickHeroName(header))
    }
}
