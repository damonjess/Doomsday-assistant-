package com.damonjess.doomsdayassistant.commander

/**
 * Best-effort parser for ML Kit text from a resource screenshot. Never writes anything by itself:
 * the UI always shows the parsed values for confirmation first.
 */
object CommanderOcr {

    private val resourcePattern = Regex(
        "(?i)\\b(food|wood|steel|gasoline|gas|gems?|stamina)\\b[^0-9\\n]{0,20}(\\d[\\d.,]*)\\s*([kmb])?"
    )

    fun parseResources(text: String): Map<String, Long> {
        val found = linkedMapOf<String, Long>()
        resourcePattern.findAll(text).forEach { match ->
            val label = match.groupValues[1].lowercase()
            val key = when (label) {
                "gas", "gasoline" -> "gasoline"
                "gem", "gems" -> "gems"
                else -> label
            }
            if (key !in CommanderResourceLabels) return@forEach
            val value = parseNumber(match.groupValues[2], match.groupValues[3].lowercase()) ?: return@forEach
            if (value > 0) found[key] = maxOf(found[key] ?: 0L, value)
        }
        return found
    }

    private fun parseNumber(raw: String, suffix: String): Long? {
        val cleaned = raw.trim().trimEnd('.', ',')
        if (cleaned.isBlank()) return null
        val multiplier = when (suffix) {
            "k" -> 1_000L
            "m" -> 1_000_000L
            "b" -> 1_000_000_000L
            else -> 1L
        }
        return if (multiplier > 1) {
            cleaned.replace(",", ".").toDoubleOrNull()?.let { (it * multiplier).toLong() }
        } else {
            cleaned.replace(",", "").replace(".", "").toLongOrNull()
        }
    }
}
