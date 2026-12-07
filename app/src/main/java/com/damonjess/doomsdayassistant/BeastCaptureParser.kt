package com.damonjess.doomsdayassistant

/**
 * Reads the OCR text of a Beast Info page into a [Beast].
 *
 * The game shows the name, type badge, level/tier badge, and an ATK/DEF/HP panel, but never all
 * of them in the same place on every phone. So the parser takes the page text plus the two
 * regions the analyzer crops (top banner and stat panel) and falls back from one to the other.
 * Kept free of Android types so it can be covered by plain JVM unit tests.
 */
object BeastCaptureParser {

    const val UNKNOWN_NAME = "Unknown beast"

    data class ParsedBeast(
        val name: String,
        val type: BeastType,
        val typeDetected: Boolean,
        val rarity: BeastRarity,
        val level: Int,
        val tier: Int,
        val attack: Int,
        val defense: Int,
        val hp: Int
    ) {
        /** A capture with no name or no numbers would only pollute the roster. */
        val isUsable: Boolean
            get() = name.isNotBlank() && name != UNKNOWN_NAME && (attack > 0 || level > 0)

        val missing: List<String>
            get() = buildList {
                if (level <= 0) add("level")
                if (tier <= 0) add("tier")
                if (attack <= 0) add("ATK")
                if (!typeDetected) add("type")
            }

        fun toBeast(): Beast = Beast(
            name = name,
            type = type,
            rarity = rarity,
            level = level.coerceIn(1, BEAST_MAX_LEVEL),
            tier = tier.coerceIn(0, BEAST_MAX_TIER),
            attack = attack.coerceAtLeast(0),
            defense = defense.coerceAtLeast(0),
            hp = hp.coerceAtLeast(0)
        )

        fun summary(): String {
            val check = missing.takeIf { it.isNotEmpty() }?.joinToString(", ") ?: "all fields read"
            return "$name • ${type.label} • ${rarity.label} • Lv$level • T$tier • ATK $attack ($check)"
        }
    }

    private val ignoredNameLines = setOf(
        "beast info", "biochemical beast", "biochemical beasts", "beast", "beasts", "info",
        "leader skill", "support skill", "beast skill", "beast skills", "skill", "skills",
        "inheritance", "inherit", "chip array", "chips", "chip", "attribute", "attributes",
        "stat", "stats", "details", "level", "level up", "star up", "evolve", "evolution",
        "upgrade", "tier", "rarity", "type", "terrain", "fire", "water", "grass", "physical",
        "desert", "aquatic", "forest", "plains", "legendary", "elite", "locked", "unlock",
        "beast development", "development", "back", "close",
        // Beast screen chrome: these sit right next to the name and must never become one.
        "support", "leader", "gene", "gene matrix", "index", "rank", "rank up", "search",
        "crit", "crit dmg", "crit damage", "power", "might", "attack", "defense", "health"
    )

    private val typeWords = mapOf(
        "fire" to BeastType.FIRE,
        "water" to BeastType.WATER,
        "grass" to BeastType.GRASS,
        "physical" to BeastType.PHYSICAL
    )

    /** The Beast Info page prints the terrain next to the type badge. */
    private val terrainWords = mapOf(
        "desert" to BeastType.FIRE,
        "aquatic" to BeastType.WATER,
        "forest" to BeastType.GRASS,
        "plains" to BeastType.PHYSICAL
    )

    private data class TypeGuess(val type: BeastType, val detected: Boolean)

    /**
     * @param rawText full-screen OCR text.
     * @param topText OCR of the name/type banner; the most reliable place for the beast name.
     * @param statsText OCR of the ATK/DEF/HP panel; preferred over description text that also
     *   mentions "attack" or "HP" while explaining a skill.
     */
    fun parse(rawText: String, topText: String = "", statsText: String = ""): ParsedBeast {
        val combined = listOf(rawText, topText, statsText)
            .filter { it.isNotBlank() }
            .joinToString("\n")

        val name = extractName(topText)
            .ifBlank { extractNameNearLevel(rawText) }
            .ifBlank { extractNameNearLevel(combined) }
            .ifBlank { extractName(rawText) }
            .ifBlank { UNKNOWN_NAME }

        val guess = detectType(topText)
            ?: detectType(statsText)
            ?: detectType(rawText)

        val level = CaptureParsing.parseLevel(combined).takeIf { it in 1..BEAST_MAX_LEVEL } ?: 0
        val tier = Regex("""(?i)\btier\b\s*[:#.\-]?\s*(\d{1,2})""")
            .find(combined)
            ?.groupValues?.get(1)?.toIntOrNull()
            ?.takeIf { it in 0..BEAST_MAX_TIER } ?: 0
        val rarity = if (Regex("""(?i)\belite\b""").containsMatchIn(combined)) {
            BeastRarity.ELITE
        } else {
            BeastRarity.LEGENDARY
        }

        val attack = stat(statsText, "atk", "attack").takeIf { it > 0 }
            ?: stat(rawText, "atk", "attack")
        val defense = stat(statsText, "def", "defense", "defence").takeIf { it > 0 }
            ?: stat(rawText, "def", "defense", "defence")
        val hp = stat(statsText, "hp", "health").takeIf { it > 0 }
            ?: stat(rawText, "hp", "health")

        return ParsedBeast(
            name = name,
            type = guess?.type ?: BeastType.PHYSICAL,
            typeDetected = guess?.detected == true,
            rarity = rarity,
            level = level,
            tier = tier,
            attack = attack,
            defense = defense,
            hp = hp
        )
    }

    private fun extractName(text: String): String {
        if (text.isBlank()) return ""
        for (line in text.lineSequence()) {
            val cleaned = cleanName(line.trim())
            if (isPlausibleName(cleaned)) return cleaned
        }
        return ""
    }

    /**
     * The beast screen prints the name directly above the `Lv.N` badge, surrounded by unrelated
     * labels (Support, Gene, Chip, Rank up, Index). Reading the line next to the level badge is far
     * more reliable than taking the first text-like line on the page.
     */
    private fun extractNameNearLevel(text: String): String {
        if (text.isBlank()) return ""
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        lines.forEachIndexed { index, line ->
            if (!levelBadge.containsMatchIn(line)) return@forEachIndexed
            val firstCandidate = (index - 3).coerceAtLeast(0)
            for (candidateIndex in index - 1 downTo firstCandidate) {
                val cleaned = cleanName(lines[candidateIndex])
                if (isPlausibleName(cleaned)) return cleaned
            }
        }
        return ""
    }

    private fun isPlausibleName(cleaned: String): Boolean {
        if (cleaned.length < 3 || cleaned.count(Char::isLetter) < 3) return false
        if (levelBadge.containsMatchIn(cleaned)) return false
        if (cleaned.contains('%')) return false
        val key = CaptureParsing.normalise(cleaned)
        if (key.isEmpty() || key in ignoredNameLines) return false
        if (key.all(Char::isDigit)) return false
        if (statLabelPrefix.containsMatchIn(key)) return false
        return true
    }

    /** Strips badges that OCR puts on the same line as the name ("Ravager Lv. 60 ★★★★★"). */
    private fun cleanName(line: String): String {
        var value = line
        value = value.replace(Regex("""(?i)\b(?:lv|level)\.?\s*\d{1,3}\b"""), " ")
        value = value.replace(Regex("""(?i)\btier\s*[:#.\-]?\s*\d{1,2}\b"""), " ")
        value = value.replace(Regex("""(?i)\b(?:beast info|biochemical beast)\b"""), " ")
        value = value.replace(Regex("""[★⭐]+"""), " ")
        return value.replace(Regex("""\s{2,}"""), " ")
            .trim(' ', '-', '|', ':', '.', ',', '•')
    }

    private fun detectType(text: String): TypeGuess? {
        if (text.isBlank()) return null

        Regex("""(?i)\b(?:type|attribute|element)\b\s*[:\-]?\s*(fire|water|grass|physical)\b""")
            .find(text)
            ?.let { match -> return TypeGuess(typeWords.getValue(match.groupValues[1].lowercase()), true) }

        for (line in text.lineSequence().map { it.trim() }) {
            val key = CaptureParsing.normalise(line)
            if (key.isEmpty()) continue
            typeWords[key]?.let { return TypeGuess(it, true) }
            terrainWords[key]?.let { return TypeGuess(it, true) }
        }

        Regex("""(?i)\b(desert|aquatic|forest|plains)\b""").find(text)?.let { match ->
            return TypeGuess(terrainWords.getValue(match.groupValues[1].lowercase()), true)
        }

        // A type word somewhere in the page (usually the badge) is still a useful guess, but the
        // caller is told it was not confirmed so the screen can ask the user to check it.
        Regex("""(?i)\b(fire|water|grass|physical)\b""").find(text)?.let { match ->
            return TypeGuess(typeWords.getValue(match.groupValues[1].lowercase()), false)
        }
        return null
    }

    private val levelBadge = Regex("""(?i)\b(?:lv|level)\.?\s*\d{1,3}\b""")

    private val statLabelPrefix = Regex("""^(?:atk|attack|def|defense|hp|health|power|might|level|lv|tier)\b""")

    private fun stat(text: String, vararg labels: String): Int {
        if (text.isBlank()) return 0
        val labelAlt = labels.joinToString("|") { Regex.escape(it) }
        val match = Regex("""(?i)\b(?:$labelAlt)\b\s*[:.=]?\s*(\d[\d,.]*)""").find(text) ?: return 0
        val digits = match.groupValues[1].filter(Char::isDigit)
        return digits.toIntOrNull()?.takeIf { it in 1..99_999_999 } ?: 0
    }
}
