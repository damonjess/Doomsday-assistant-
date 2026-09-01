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
        val reviewedRoster = roster.filter { it.profileVerified }
        if (reviewedRoster.size < 2) return null

        val best = reviewedRoster.indices
            .flatMap { firstIndex ->
                (firstIndex + 1 until reviewedRoster.size).map { secondIndex ->
                    reviewedRoster[firstIndex] to reviewedRoster[secondIndex]
                }
            }
            .maxByOrNull { (first, second) -> PairingEngine.calculatePairScore(first, second) }
            ?: return null

        val (first, second) = best
        val incompleteData = listOf(first, second).any { hero ->
            hero.stats.attack <= 0 || hero.stats.hp <= 0 || hero.stats.defense <= 0 || hero.squad <= 0
        }
        val notice = if (incompleteData) {
            "Some labelled Profile combat rows were not read. The pair uses the verified fields that are available; re-capture only if you want a more precise comparison."
        } else if (listOf(first, second).any { it.power <= 0L }) {
            "This pair is ranked from verified DMG, HP, DEF, Squad, stars, level, and captured skills. Might was not visible, so it was not required."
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
