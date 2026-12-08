package com.damonjess.doomsdayassistant

import com.damonjess.doomsdayassistant.ArenaAutoSelectPlanner.OcrToken
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoPlayPlannerTest {

    private val width = 1600
    private val height = 720

    private fun token(text: String, left: Int, top: Int, right: Int, bottom: Int) =
        OcrToken(text, left, top, right, bottom)

    @Test
    fun `skip wins over attack on a battle screen`() {
        val tokens = listOf(
            token("Attack", 1200, 600, 1400, 660),
            token("Skip", 1450, 50, 1560, 100)
        )

        val decision = AutoPlayPlanner.decide(tokens, width, height)

        assertEquals(AutoPlayPlanner.Kind.SKIP, decision.action?.kind)
        assertEquals("skip", decision.action?.label)
        assertEquals(1505f, decision.action?.x ?: 0f, 0.5f)
        assertEquals(75f, decision.action?.y ?: 0f, 0.5f)
    }

    @Test
    fun `a purchase prompt blocks the loop instead of being tapped`() {
        val tokens = listOf(
            token("Attack", 1200, 600, 1400, 660),
            token("Recharge", 700, 300, 900, 360)
        )

        val decision = AutoPlayPlanner.decide(tokens, width, height)

        assertNull(decision.action)
        assertEquals("Recharge", decision.blockedBy)
    }

    @Test
    fun `prose containing a keyword is not treated as a button`() {
        val tokens = listOf(
            token("Attack boosts damage", 600, 400, 940, 440),
            token("Collect 5 resources for your squad", 600, 500, 1100, 540)
        )

        val decision = AutoPlayPlanner.decide(tokens, width, height)

        assertNull(decision.action)
        assertTrue(AutoPlayPlanner.claimTargets(tokens, width, height).isEmpty())
    }

    @Test
    fun `labels in the top status strip are ignored`() {
        val decision = AutoPlayPlanner.decide(
            listOf(token("Attack", 100, 10, 260, 40)),
            width,
            height
        )

        assertNull(decision.action)
    }

    @Test
    fun `collect targets are returned top to bottom`() {
        val tokens = listOf(
            token("Collect All", 900, 500, 1100, 550),
            token("Claim", 300, 200, 460, 250),
            token("Attack", 1200, 600, 1400, 660)
        )

        val targets = AutoPlayPlanner.claimTargets(tokens, width, height)

        assertEquals(2, targets.size)
        assertEquals("claim", targets[0].label)
        assertEquals("collect all", targets[1].label)
    }

    @Test
    fun `small OCR box previously rejected by the height threshold is now tappable`() {
        val tallWidth = 1080
        val tallHeight = 2400
        // 24 px high = 1.0% of 2400; the old 1.8% minimum was 43 px.
        val tokens = listOf(token("Collect", 300, 1600, 420, 1624))

        val decision = AutoPlayPlanner.decide(tokens, tallWidth, tallHeight)

        assertEquals(AutoPlayPlanner.Reason.SELECTED, decision.reason)
        assertEquals(AutoPlayPlanner.Kind.CLAIM, decision.action?.kind)
        assertEquals(360f, decision.action?.x ?: 0f, 0.5f)
        assertEquals(1612f, decision.action?.y ?: 0f, 0.5f)
    }

    @Test
    fun `collect all split across two lines is still a claim target`() {
        val targets = AutoPlayPlanner.claimTargets(
            listOf(token("Collect\nAll", 300, 1000, 460, 1060)),
            1080,
            2400
        )

        assertEquals(1, targets.size)
        assertEquals("collect all", targets[0].label)
    }

    @Test
    fun `start battle and next stage variants are recognised`() {
        val tallWidth = 1080
        val tallHeight = 2400
        val battle = AutoPlayPlanner.decide(
            listOf(token("Start Battle", 300, 1200, 520, 1260)),
            tallWidth,
            tallHeight
        )
        val next = AutoPlayPlanner.decide(
            listOf(token("Next Stage", 300, 800, 500, 860)),
            tallWidth,
            tallHeight
        )

        assertEquals(AutoPlayPlanner.Kind.FIGHT, battle.action?.kind)
        assertEquals("start battle", battle.action?.label)
        assertEquals(AutoPlayPlanner.Kind.NEXT, next.action?.kind)
        assertEquals("next stage", next.action?.label)
    }

    @Test
    fun `diagnostics distinguish no tokens and no keyword`() {
        val noTokens = AutoPlayPlanner.decide(emptyList(), width, height)
        val noKeyword = AutoPlayPlanner.decide(
            listOf(token("Random HUD text", 300, 300, 520, 350)),
            width,
            height
        )

        assertEquals(AutoPlayPlanner.Reason.NO_TOKENS, noTokens.reason)
        assertEquals(AutoPlayPlanner.Reason.NO_KEYWORD, noKeyword.reason)
        assertTrue(noKeyword.detail.contains("Random HUD text"))
    }

    @Test
    fun `diagnostics explain a keyword rejected by the safe top edge`() {
        val decision = AutoPlayPlanner.decide(
            listOf(token("Collect", 300, 20, 420, 44)),
            1080,
            2400
        )

        assertEquals(AutoPlayPlanner.Reason.REJECTED_BOUNDS, decision.reason)
        assertNull(decision.action)
        assertTrue(decision.detail.contains("top HUD"))
    }

    @Test
    fun `diagnostics report a blocker`() {
        val decision = AutoPlayPlanner.decide(
            listOf(token("Recharge", 300, 300, 500, 360)),
            width,
            height
        )

        assertEquals(AutoPlayPlanner.Reason.BLOCKED, decision.reason)
        assertEquals("Recharge", decision.blockedBy)
    }

    @Test
    fun `keyword matching requires a whole short label`() {
        assertTrue(AutoPlayPlanner.matchesKeyword("Next (1)", "next"))
        assertTrue(AutoPlayPlanner.matchesKeyword("Attack", "attack"))
        assertTrue(!AutoPlayPlanner.matchesKeyword("Attack boosts damage", "attack"))
        assertTrue(!AutoPlayPlanner.matchesKeyword("Collecting rewards", "collect"))
    }
}
