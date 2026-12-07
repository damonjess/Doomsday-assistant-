package com.damonjess.doomsdayassistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeastPairAdvisorTest {

    @Test
    fun `type chart follows the in game cycle`() {
        assertEquals(BeastType.FIRE, BeastType.WATER.beats())
        assertEquals(BeastType.GRASS, BeastType.FIRE.beats())
        assertEquals(BeastType.WATER, BeastType.GRASS.beats())
        assertNull(BeastType.PHYSICAL.beats())
    }

    @Test
    fun `support inheritance follows the in game formula`() {
        assertEquals(500.0, BeastPairAdvisor.inheritedSupportAttack(1000.0, 1000.0), 0.001)
        assertEquals(250_000.0 / 1500.0, BeastPairAdvisor.inheritedSupportAttack(1000.0, 500.0), 0.001)
        assertEquals(0.0, BeastPairAdvisor.inheritedSupportAttack(0.0, 0.0), 0.001)
    }

    @Test
    fun `combined attack adds only the inherited support share`() {
        val leader = beast("leader", 2000, BeastType.PHYSICAL, 100, 13)
        val support = beast("support", 1000, BeastType.PHYSICAL, 50, 6)

        assertEquals(2000.0 + 1_000_000.0 / 3000.0, BeastPairAdvisor.combinedAttack(leader, support), 0.001)
    }

    @Test
    fun `stronger beast takes the leader slot when there is no matchup`() {
        val strong = beast("strong", 2000, BeastType.PHYSICAL, 100, 13)
        val weaker = beast("weaker", 1000, BeastType.PHYSICAL, 50, 6)

        val pair = BeastPairAdvisor.bestPair(listOf(strong, weaker))

        assertNotNull(pair)
        assertEquals("strong", pair!!.leader.id)
        assertEquals("weaker", pair.support.id)
    }

    @Test
    fun `advantaged leader beats a stronger neutral leader`() {
        val physical = beast("physical", 2000, BeastType.PHYSICAL, 100, 13)
        val water = beast("water", 1400, BeastType.WATER, 50, 6)

        val pair = BeastPairAdvisor.bestPair(listOf(physical, water), BeastType.FIRE)

        assertNotNull(pair)
        assertEquals("water", pair!!.leader.id)
        assertEquals(BeastPairAdvisor.Matchup.ADVANTAGE, pair.matchup)
    }

    @Test
    fun `needs two beasts`() {
        assertNull(BeastPairAdvisor.bestPair(emptyList()))
        assertNull(BeastPairAdvisor.bestPair(listOf(beast("only", 1000, BeastType.FIRE, 10, 2))))
        assertTrue(BeastPairAdvisor.rankedPairs(emptyList()).isEmpty())
    }

    @Test
    fun `runner up uses a different pair of beasts`() {
        val beasts = listOf(
            beast("a", 3000, BeastType.FIRE, 100, 13),
            beast("b", 2000, BeastType.WATER, 80, 10),
            beast("c", 1000, BeastType.GRASS, 40, 5)
        )

        val best = BeastPairAdvisor.bestPair(beasts)!!
        val runnerUp = BeastPairAdvisor.alternatives(beasts, null, 1).first()

        assertEquals(setOf("a", "b"), setOf(best.leader.id, best.support.id))
        assertTrue(runnerUp.leader.id != best.leader.id || runnerUp.support.id != best.support.id)
    }

    @Test
    fun `a swapped pair is not offered as an alternative`() {
        val beasts = listOf(
            beast("a", 3000, BeastType.FIRE, 100, 13),
            beast("b", 2000, BeastType.WATER, 80, 10)
        )

        assertTrue(BeastPairAdvisor.alternatives(beasts, null, 2).isEmpty())
    }

    private fun beast(id: String, attack: Int, type: BeastType, level: Int, tier: Int) = Beast(
        id = id,
        name = id,
        type = type,
        level = level,
        tier = tier,
        attack = attack,
        defense = 500,
        hp = 5000
    )
}
