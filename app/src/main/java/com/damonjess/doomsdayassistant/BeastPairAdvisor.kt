package com.damonjess.doomsdayassistant

import kotlin.math.roundToInt

/**
 * Recommends which two Biochemical Beasts to deploy and which one should be the Leader.
 *
 * Mechanics used:
 *  - A squad deploys one Leader and one Support Beast.
 *  - Only the Leader's type decides the +5% type advantage, so the Leader slot is chosen
 *    for the matchup, not only for raw stats.
 *  - The Support passes a share of its ATK as ATK_support² / (ATK_leader + ATK_support),
 *    so a much weaker Support adds very little.
 *  - Only the Leader's Leader Skill stays active; a Support contributes its Support-tagged
 *    skill parts and a share of its attributes (inheritance research raises that share).
 */
object BeastPairAdvisor {

    enum class Matchup { ADVANTAGE, NEUTRAL, DISADVANTAGE }

    data class BeastPair(
        val leader: Beast,
        val support: Beast,
        val score: Double,
        val combinedAttack: Double,
        val supportInheritedAttack: Double,
        val damageUpliftPercent: Int,
        val matchup: Matchup,
        val explanation: String
    )

    fun matchup(attacker: BeastType, defender: BeastType?): Matchup {
        if (defender == null) return Matchup.NEUTRAL
        return when {
            attacker.beats() == defender -> Matchup.ADVANTAGE
            defender.beats() == attacker -> Matchup.DISADVANTAGE
            else -> Matchup.NEUTRAL
        }
    }

    /** Share of a Support Beast's ATK that reaches the Leader. */
    fun inheritedSupportAttack(leaderAttack: Double, supportAttack: Double): Double {
        val total = leaderAttack + supportAttack
        if (total <= 0.0) return 0.0
        return (supportAttack * supportAttack) / total
    }

    fun combinedAttack(leader: Beast, support: Beast): Double =
        leader.attack.toDouble() +
            inheritedSupportAttack(leader.attack.toDouble(), support.attack.toDouble())

    /**
     * Every ordered Leader/Support assignment, best first. Both orders are scored because the
     * Leader slot carries the type matchup and keeps its Leader Skill.
     */
    fun rankedPairs(beasts: List<Beast>, enemyType: BeastType? = null): List<BeastPair> {
        if (beasts.size < 2) return emptyList()

        val candidates = beasts.indices.flatMap { leaderIndex ->
            beasts.indices
                .filter { supportIndex -> supportIndex != leaderIndex }
                .map { supportIndex ->
                    buildPair(beasts[leaderIndex], beasts[supportIndex], enemyType)
                }
        }
        val bestCombined = candidates.maxOfOrNull { it.combinedAttack } ?: 0.0
        return candidates
            .map { pair -> pair.copy(score = score(pair, bestCombined)) }
            .sortedWith(compareByDescending<BeastPair> { it.score }.thenByDescending { it.combinedAttack })
    }

    fun bestPair(beasts: List<Beast>, enemyType: BeastType? = null): BeastPair? =
        rankedPairs(beasts, enemyType).firstOrNull()

    /** Runner-up pairs that use a different combination of beasts than the winner. */
    fun alternatives(beasts: List<Beast>, enemyType: BeastType? = null, limit: Int = 2): List<BeastPair> {
        if (limit <= 0) return emptyList()
        val ranked = rankedPairs(beasts, enemyType)
        if (ranked.size < 2) return emptyList()

        val used = mutableSetOf(setOf(ranked.first().leader.id, ranked.first().support.id))
        val result = mutableListOf<BeastPair>()
        for (pair in ranked.drop(1)) {
            val key = setOf(pair.leader.id, pair.support.id)
            if (!used.add(key)) continue
            result.add(pair)
            if (result.size >= limit) break
        }
        return result
    }

    private fun buildPair(leader: Beast, support: Beast, enemyType: BeastType?): BeastPair {
        val inherited = inheritedSupportAttack(leader.attack.toDouble(), support.attack.toDouble())
        val combined = leader.attack.toDouble() + inherited
        val matchup = matchup(leader.type, enemyType)
        val uplift = if (leader.attack > 0) ((combined / leader.attack) - 1.0) * 100.0 else 0.0
        return BeastPair(
            leader = leader,
            support = support,
            score = 0.0,
            combinedAttack = combined,
            supportInheritedAttack = inherited,
            damageUpliftPercent = uplift.roundToInt(),
            matchup = matchup,
            explanation = explain(leader, support, inherited, combined, matchup, enemyType, uplift)
        )
    }

    private fun score(pair: BeastPair, bestCombined: Double): Double {
        val damage = if (bestCombined > 0.0) 60.0 * (pair.combinedAttack / bestCombined) else 0.0
        val leadership = 15.0 * pair.leader.maturity()
        val supportQuality = 10.0 * pair.support.maturity()
        val matchupScore = when (pair.matchup) {
            Matchup.ADVANTAGE -> 15.0
            Matchup.NEUTRAL -> 9.0
            Matchup.DISADVANTAGE -> 3.0
        }
        return (damage + leadership + supportQuality + matchupScore).coerceIn(0.0, 100.0)
    }

    private fun explain(
        leader: Beast,
        support: Beast,
        inherited: Double,
        combined: Double,
        matchup: Matchup,
        enemyType: BeastType?,
        uplift: Double
    ): String {
        val reasons = mutableListOf<String>()
        reasons.add(
            "${leader.name} takes the LEADER slot: only the Leader's type sets the matchup and " +
                "only the Leader keeps its Leader Skill."
        )
        reasons.add(
            "${support.name} takes the SUPPORT slot: it passes about ${inherited.roundToInt()} ATK into " +
                "${leader.name} (Support ATK² ÷ (Leader + Support ATK))."
        )
        reasons.add(
            "The pair fights at about ${combined.roundToInt()} ATK, ${uplift.roundToInt()}% more than " +
                "${leader.name} alone."
        )
        reasons.add(
            when (matchup) {
                Matchup.ADVANTAGE ->
                    "${leader.type.label} beats ${enemyType?.label ?: "that type"}: +5% damage for the whole beast layer."
                Matchup.DISADVANTAGE ->
                    "${leader.type.label} is beaten by ${enemyType?.label ?: "that type"}: there is no type bonus and " +
                        "the enemy gets +5%. Consider swapping the Leader."
                Matchup.NEUTRAL ->
                    if (enemyType == null) {
                        "Pick the enemy beast type to check the +5% matchup " +
                            "(Water → Fire → Grass → Water; Physical is neutral)."
                    } else {
                        "${leader.type.label} vs ${enemyType.label} is neutral " +
                            "(Water → Fire → Grass → Water; Physical is neutral)."
                    }
            }
        )
        if (matchup == Matchup.ADVANTAGE && support.attack > leader.attack * 1.2) {
            reasons.add(
                "${leader.name} leads even though it has less ATK, because the +5% " +
                    "${leader.type.label} matchup is worth more than the raw ATK swap."
            )
        }
        reasons.add(
            "The Support's own Leader Skill is inactive here; upgrading it still pays off because its " +
                "attributes and Support-tagged skills carry over."
        )
        return reasons.joinToString("\n• ", "• ")
    }
}
