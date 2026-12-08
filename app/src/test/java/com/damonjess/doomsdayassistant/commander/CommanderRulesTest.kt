package com.damonjess.doomsdayassistant.commander

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommanderRulesTest {

    @Test
    fun demoRecommendationsProduceExpectedTopAction() {
        val recommendations = CommanderRules.scoreCandidates(CommanderState.demo())
        assertEquals(29, recommendations.size)
        val top = recommendations.first()
        assertEquals("Gathering research 14 → 15", top.title)
        assertEquals(85.4, top.score, 0.5)
        assertEquals(CommanderConfidence.MEDIUM, top.confidence)
    }

    @Test
    fun plannerStartsWithFirstUnfinishedCoreBuilding() {
        val plan = CommanderRules.buildPlan(CommanderState.demo())
        val next = plan.first { it.status == CommanderStepStatus.NEXT }
        assertEquals("Barracks 22 → 23", next.title)
        assertTrue(plan.none { it.status == CommanderStepStatus.NEXT && it.id != next.id })
    }

    @Test
    fun savedCostReplacesDemoEstimate() {
        val state = CommanderState.demo()
        val key = commanderCostKey("building", "Barracks", 23)
        val updated = state.copy(costs = mapOf(key to CommanderCost(food = 1234, minutes = 5, known = true)))
        val cost = CommanderRules.resolveCost(updated, "building", "Barracks", 23)
        assertEquals(1234, cost.food)
        assertEquals(5, cost.minutes)
        assertEquals("user", cost.source)
        assertTrue(cost.known)
    }

    @Test
    fun unknownCostIsPenalised() {
        val state = CommanderState.demo()
        val key = commanderCostKey("building", "Barracks", 23)
        val updated = state.copy(costs = mapOf(key to CommanderCost(known = false, source = "unknown")))
        val recommendation = CommanderRules.scoreCandidates(updated).first { it.title == "Barracks 22 → 23" }
        assertEquals(CommanderConfidence.LOW, recommendation.confidence)
        assertTrue((recommendation.factors["efficiency"] ?: 1.0) < 0.3)
    }

    @Test
    fun heroAdvicePicksStrongestPveHeroAndNamesTheTradeOff() {
        val advice = CommanderRules.heroAdvice(CommanderState.demo())
        assertEquals("Miyamoto Doichi", advice.top?.name)
        assertTrue(advice.warning.contains("Norah"))
        assertEquals(5, advice.ranked.size)
    }

    @Test
    fun markingPlanStepDoneAdvancesTheLevel() {
        val state = CommanderState.demo()
        val step = CommanderRules.buildPlan(state).first { it.status == CommanderStepStatus.NEXT }
        val updated = CommanderRules.applyStepDone(state, step)
        assertEquals(23, CommanderRules.levelOf(updated, "Barracks"))
        val refreshed = CommanderRules.buildPlan(updated)
        // The completed level drops out of the regenerated plan, and the next step moves up.
        assertTrue(refreshed.none { it.id == step.id })
        assertEquals("Barracks 23 → 24", refreshed.first { it.status == CommanderStepStatus.NEXT }.title)
    }

    @Test
    fun eventAdviceOnlyUsesEnteredTags() {
        val state = CommanderState.demo()
        val event = state.events.first { it.name == "Zombie Siege" }
        val advice = CommanderRules.eventAdvice(state, event)
        assertTrue(advice.active)
        assertTrue(advice.spend.any { it.contains("stamina", ignoreCase = true) })
        assertTrue(advice.spend.any { it.contains("Train", ignoreCase = true) })
        // No gem/speedup tags, so there is nothing to hold back while it is live.
        assertTrue(advice.save.isEmpty())
    }

    @Test
    fun upcomingSpeedupEventCreatesHoldAdvice() {
        val state = CommanderState.demo()
        val event = state.events.first { it.name == "Alliance Duel" }
        val advice = CommanderRules.eventAdvice(state, event)
        assertTrue(advice.upcoming)
        assertTrue(advice.save.any { it.contains("speedups", ignoreCase = true) })
        assertTrue(advice.save.any { it.contains("begin", ignoreCase = true) })
    }

    @Test
    fun screenshotParserReadsSuffixesAndSeparators() {
        val parsed = CommanderOcr.parseResources(
            "Food 1.8M   Wood 1,500,000\nSteel 420K\nGasoline 180000\nGems 5.2K\nStamina 140"
        )
        assertEquals(1_800_000L, parsed["food"])
        assertEquals(1_500_000L, parsed["wood"])
        assertEquals(420_000L, parsed["steel"])
        assertEquals(180_000L, parsed["gasoline"])
        assertEquals(5_200L, parsed["gems"])
        assertEquals(140L, parsed["stamina"])
    }
}
