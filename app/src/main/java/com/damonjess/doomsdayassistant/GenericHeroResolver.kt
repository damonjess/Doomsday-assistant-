package com.damonjess.doomsdayassistant

/**
 * Converts a Profile read into a stable local hero identity without relying on HeroDatabase.
 * The optional catalogue remains enrichment only; it is never required to save a visible hero.
 */
object GenericHeroResolver {

    data class ResolvedHero(
        val id: String,
        val name: String,
        val rarity: HeroRarity,
        val role: HeroRole,
        val faction: Faction
    )

    fun visibleNameFromPanel(panelText: String): String {
        val stopPatterns = listOf(
            "infantry", "hunter", "rider", "squad", "general", "skill",
            "leader", "cooperat", "battle", "adventure", "strategy", "comment",
            "chronicles", "might", "talent", "level", "exp", "support",
            "damage", "control", "siege", "lv", "hp", "dmg", "def"
        )
        return panelText.lineSequence()
            .map { it.trim().replace(Regex("""[^\p{L}\p{N}' -]"""), " ").trim() }
            .takeWhile { line ->
                stopPatterns.none { stop -> line.contains(stop, ignoreCase = true) }
            }
            .filter { line ->
                line.length in 3..48 && line.any(Char::isLetter)
            }
            // The dedicated Profile panel renders title followed by hero name.
            .lastOrNull()
            .orEmpty()
    }

    fun resolve(visibleName: String, stats: StatsExtractor.GameStats): ResolvedHero? {
        val name = cleanName(visibleName)
        // Manual Profile confirmation may save a named partial record when a single OCR field
        // is unavailable. The automatic route remains stricter in ScreenCaptureService.
        if (name.length < 3 || !name.any(Char::isLetter)) return null
        return ResolvedHero(
            id = "scanned_" + CaptureParsing.normalise(name).replace(' ', '_'),
            name = name,
            rarity = inferRarity(stats.stars),
            role = inferRole(stats),
            // Faction is not visible on every Profile. Keep a neutral local value; pair scoring
            // for scanned heroes is stat-driven and does not use this as a fabricated bonus.
            faction = Faction.SURVIVORS
        )
    }

    private fun cleanName(value: String): String = value
        .replace(Regex("""[^\p{L}\p{N}' -]"""), " ")
        .replace(Regex("""\s+"""), " ")
        .trim()
        .take(64)

    private fun inferRarity(stars: Int): HeroRarity = when {
        stars >= 6 -> HeroRarity.LEGENDARY
        stars == 5 -> HeroRarity.EPIC
        stars == 4 -> HeroRarity.RARE
        stars == 3 -> HeroRarity.UNCOMMON
        else -> HeroRarity.COMMON
    }

    /**
     * Durable profiles are placed in front; high-damage profiles are protected in back. This is an
     * evidence-based role estimate that updates as Profile data improves, not a catalogue claim.
     */
    private fun inferRole(stats: StatsExtractor.GameStats): HeroRole = when {
        // A high HP-and-DEF profile can absorb the opening attack and is suited to the front row.
        stats.hp >= 400_000 && stats.def >= 30_000 -> HeroRole.TANK
        // Profiles with high visible damage but lower durability are protected in the back row.
        stats.dmg >= 6_000 -> HeroRole.DAMAGE
        stats.def >= 28_000 || stats.hp >= 330_000 -> HeroRole.CONTROL
        else -> HeroRole.SUPPORT
    }
}
