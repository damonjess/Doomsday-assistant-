package com.damonjess.doomsdayassistant

/**
 * OCR is imperfect, so all capture flows use this one normalisation and parsing layer instead
 * of relying on exact spacing, separators, or capitalisation from a particular phone layout.
 */
object CaptureParsing {

    fun normalise(text: String): String = text
        .lowercase()
        .replace('0', 'o')
        .replace(Regex("""[^a-z0-9]+"""), " ")
        .trim()
        .replace(Regex("""\s+"""), " ")

    fun compact(text: String): String = normalise(text).replace(" ", "")

    fun parseLevel(text: String): Int {
        val match = Regex("""(?:lv|level)\s*[:.\-]?\s*(\d{1,3})""", RegexOption.IGNORE_CASE)
            .find(text)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..999 } ?: 0
    }

    /**
     * Parses the Profile level badge. The crop is restricted to the LV circle and its adjacent EXP
     * panel, so a standalone 1–3 digit number may safely be accepted after normal LV parsing.
     * Numbers that are part of comma-separated EXP totals are excluded.
     */
    fun parseProfileLevelBadge(text: String): Int {
        parseLevel(text).takeIf { it > 0 }?.let { return it }
        return Regex("""(?<!\d)([1-9]\d{0,2})(?![\d,])""")
            .findAll(text)
            .mapNotNull { match -> match.groupValues[1].toIntOrNull() }
            .firstOrNull { it in 1..120 } ?: 0
    }

    fun parseStars(text: String): Int {
        val numeric = Regex("""(\d{1,2})\s*[★⭐]""").find(text)?.groupValues?.getOrNull(1)?.toIntOrNull()
        if (numeric != null && numeric in 1..12) return numeric
        val counted = text.count { it == '★' || it == '⭐' }
        return counted.takeIf { it in 1..12 } ?: 0
    }

    fun parseLabeledNumber(text: String, vararg labels: String): Int {
        val labelPart = labels.joinToString("|") { Regex.escape(it) }
        val match = Regex(
            """(?:$labelPart)\s*(?:[:=|\-])?\s*([0-9][0-9, .]*)""",
            RegexOption.IGNORE_CASE
        ).find(text) ?: return 0
        return digitsToLong(match.groupValues[1])?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 0
    }

    fun parseLargestNumber(text: String): Long {
        return Regex("""\d[\d, .]*""").findAll(text)
            .mapNotNull { digitsToLong(it.value) }
            .maxOrNull() ?: 0L
    }

    fun parseFractionPairs(text: String): List<Pair<Int, Int>> {
        return Regex("""(\d{1,4})\s*(?:/|of)\s*(\d{1,4})""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .mapNotNull { match ->
                val current = match.groupValues[1].toIntOrNull()
                val max = match.groupValues[2].toIntOrNull()
                if (current != null && max != null && max > 0 && current <= max) current to max else null
            }
            .distinct()
            .toList()
    }

    fun parseSkillLevels(text: String, expectedCount: Int = 5): List<Int> {
        val pairs = parseFractionPairs(text)
            .filter { (_, max) -> max in 1..10 }
            .map { it.first }
        if (pairs.isNotEmpty()) return pairs.take(expectedCount)

        return Regex("""(?<!\d)([1-5])(?!\d)""").findAll(text)
            .mapNotNull { it.groupValues[1].toIntOrNull() }
            .take(expectedCount)
            .toList()
    }

    fun firstMeaningfulLine(text: String, excludedWords: Set<String> = emptySet()): String {
        return text.lineSequence()
            .map { it.trim() }
            .firstOrNull { line ->
                line.length >= 3 && line.any(Char::isLetter) && excludedWords.none { word ->
                    line.equals(word, ignoreCase = true)
                }
            }
            .orEmpty()
    }

    private fun digitsToLong(value: String): Long? = value.filter(Char::isDigit).toLongOrNull()
}
