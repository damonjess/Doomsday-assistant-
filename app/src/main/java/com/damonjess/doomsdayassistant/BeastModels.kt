package com.damonjess.doomsdayassistant

/**
 * Biochemical Beast types. The advantage cycle comes from the in-game type chart:
 * Water beats Fire, Fire beats Grass and Grass beats Water.
 * Physical sits outside the cycle: it never gains or suffers a type advantage.
 */
enum class BeastType(val label: String, val terrain: String) {
    FIRE("Fire", "Desert"),
    WATER("Water", "Aquatic"),
    GRASS("Grass", "Forest"),
    PHYSICAL("Physical", "Plains");

    /** The type this beast deals +5% damage to, or null when it has no advantage. */
    fun beats(): BeastType? = when (this) {
        WATER -> FIRE
        FIRE -> GRASS
        GRASS -> WATER
        PHYSICAL -> null
    }
}

enum class BeastRarity(val label: String) { ELITE("Elite"), LEGENDARY("Legendary") }

const val BEAST_MAX_LEVEL = 100
const val BEAST_MAX_TIER = 13

/**
 * One Biochemical Beast the player owns. Only values that are visible on the in-game
 * Beast Info page are stored, because the game publishes no complete public stat table.
 */
data class Beast(
    val id: String = java.util.UUID.randomUUID().toString(),
    val name: String,
    val type: BeastType,
    val rarity: BeastRarity = BeastRarity.LEGENDARY,
    val level: Int = 1,
    val tier: Int = 0,
    val attack: Int = 0,
    val defense: Int = 0,
    val hp: Int = 0,
    val addedAt: Long = System.currentTimeMillis()
) {
    /** 0..1 blend of Level (max 100) and Tier (max 13), used to compare development. */
    fun maturity(): Double {
        val levelShare = level.coerceIn(0, BEAST_MAX_LEVEL).toDouble() / BEAST_MAX_LEVEL
        val tierShare = tier.coerceIn(0, BEAST_MAX_TIER).toDouble() / BEAST_MAX_TIER
        return levelShare * 0.5 + tierShare * 0.5
    }

    fun displayString(): String {
        val icon = when (type) {
            BeastType.FIRE -> "🔥"
            BeastType.WATER -> "💧"
            BeastType.GRASS -> "🌿"
            BeastType.PHYSICAL -> "🪨"
        }
        return "$icon $name • ${type.label} • ${rarity.label} • Lv$level • T$tier\n" +
            "ATK $attack / DEF $defense / HP $hp"
    }
}
