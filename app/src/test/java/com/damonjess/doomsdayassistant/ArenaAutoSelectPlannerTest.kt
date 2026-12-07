package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Test

class ArenaAutoSelectPlannerTest {

    private fun token(text: String, left: Int, top: Int, right: Int, bottom: Int) =
        ArenaAutoSelectPlanner.OcrToken(text, left, top, right, bottom)

    @Test
    fun findsBothRecommendedHeroPortraits() {
        val tokens = listOf(
            token("Nyx", 300, 900, 380, 940),
            token("Miyamoto Doichi", 100, 900, 260, 940),
            token("Formation Complete", 600, 1500, 900, 1540)
        )

        val targets = ArenaAutoSelectPlanner.findTargets(tokens, listOf("Nyx", "Miyamoto Doichi"))

        assertEquals(2, targets.size)
        assertEquals("Nyx", targets[0].heroName)
        assertEquals(340f, targets[0].x)
        assertEquals(920f, targets[0].y)
        assertEquals("Miyamoto Doichi", targets[1].heroName)
        assertEquals(180f, targets[1].x)
    }

    @Test
    fun matchesLabelsWithDifferentCaseAndSpacing() {
        val targets = ArenaAutoSelectPlanner.findTargets(
            listOf(token("MIYAMOTO   DOICHI", 10, 20, 210, 60)),
            listOf("Miyamoto Doichi")
        )

        assertEquals(1, targets.size)
        assertEquals(110f, targets[0].x)
        assertEquals(40f, targets[0].y)
    }

    @Test
    fun neverUsesOneLabelForTwoHeroes() {
        val targets = ArenaAutoSelectPlanner.findTargets(
            listOf(token("Nyx", 0, 0, 100, 40)),
            listOf("Nyx", "Nyx")
        )

        assertEquals(1, targets.size)
    }

    @Test
    fun reportsOnlyTheHeroesThatAreActuallyVisible() {
        val targets = ArenaAutoSelectPlanner.findTargets(
            listOf(token("Nyx", 0, 0, 100, 40)),
            listOf("Nyx", "Ares")
        )

        assertEquals(1, targets.size)
        assertEquals("Nyx", targets[0].heroName)
    }

    @Test
    fun prefersTheExactNameOverALongerLabel() {
        val targets = ArenaAutoSelectPlanner.findTargets(
            listOf(
                token("Nyx the Undying", 0, 0, 300, 40),
                token("Nyx", 400, 0, 480, 40)
            ),
            listOf("Nyx")
        )

        assertEquals("Nyx", targets[0].matchedText)
        assertEquals(440f, targets[0].x)
    }
}
