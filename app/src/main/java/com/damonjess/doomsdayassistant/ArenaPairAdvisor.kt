package com.damonjess.doomsdayassistant

/**
 * Produces a reliable Arena of Doom pair recommendation from the saved roster.
 * It deliberately evaluates every pair first, so a useful result is available even when a
 * five-tile formation cannot be built or a hero screenshot has incomplete numeric stats.
 */
object ArenaPairAdvisor {

    data class PairRecommendation(
        val first: CapturedHero,
        val second: CapturedHero,
        val score: Double,
        val explanation: String,
        val dataNotice: String?
    )

    fun findBestPair(roster: List<CapturedHero>): PairRecommendation? {
        if (roster.size < 2) return null

        val best = roster.indices
            .flatMap { firstIndex ->
                (firstIndex + 1 until roster.size).map { secondIndex ->
                    roster[firstIndex] to roster[secondIndex]
                }
            }
            .maxByOrNull { (first, second) -> PairingEngine.calculatePairScore(first, second) }
            ?: return null

        val (first, second) = best
        val incompleteData = listOf(first, second).any { hero ->
            hero.power <= 0L || (hero.stats.attack <= 0 && hero.stats.hp <= 0 && hero.stats.defense <= 0)
        }
        val notice = if (incompleteData) {
            "This pair is ranked from role, faction, and built-in hero synergy. Re-capture the two hero profiles after installing this update to include power and stat balance."
        } else {
            null
        }

        return PairRecommendation(
            first = first,
            second = second,
            score = PairingEngine.calculatePairScore(first, second),
            explanation = PairingEngine.analyzePair(first, second),
            dataNotice = notice
        )
    }
}
