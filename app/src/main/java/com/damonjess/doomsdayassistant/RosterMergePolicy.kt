package com.damonjess.doomsdayassistant

/**
 * Pure roster identity policy. A capture can only replace a record with the same catalogue heroId;
 * it can never displace a different hero merely because the scan count has increased.
 */
object RosterMergePolicy {
    const val MAX_ROSTER_SIZE = 100

    fun mergeProfile(roster: List<CapturedHero>, hero: CapturedHero): List<CapturedHero> {
        val previous = roster.firstOrNull { it.heroId == hero.heroId }
        val merged = hero.copy(
            talent = if (hero.talent.captured) hero.talent else previous?.talent ?: hero.talent,
            capturedSkills = if (hero.capturedSkills.isNotEmpty()) hero.capturedSkills else previous?.capturedSkills ?: emptyList(),
            profileCaptured = true
        )
        return (roster.filterNot { it.heroId == hero.heroId } + merged)
            .sortedBy { it.capturedAt }
            .takeLast(MAX_ROSTER_SIZE)
    }
}
