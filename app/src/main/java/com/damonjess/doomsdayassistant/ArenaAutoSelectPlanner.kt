package com.damonjess.doomsdayassistant

/**
 * Finds where the recommended heroes are printed on the current Arena screen.
 *
 * The game draws the hero roster as images, so the only reliable anchor is the hero name label
 * under each portrait. ML Kit reports one line per label with its bounding box; this object maps
 * the two recommended names onto those boxes and hands the centres to the accessibility service.
 * Pure Kotlin so the matching rules are unit-tested without a device.
 */
object ArenaAutoSelectPlanner {

    data class OcrToken(
        val text: String,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int
    ) {
        val centerX: Float get() = (left + right) / 2f
        val centerY: Float get() = (top + bottom) / 2f
        val area: Int get() = (right - left).coerceAtLeast(0) * (bottom - top).coerceAtLeast(0)
    }

    data class TapTarget(val heroName: String, val matchedText: String, val x: Float, val y: Float)

    /**
     * Returns one target per hero name that could be matched, in the order the names were given.
     * A label is never used for two heroes, and heroes that are not on screen are simply omitted
     * so the caller can tell the user which one to scroll to.
     */
    fun findTargets(tokens: List<OcrToken>, heroNames: List<String>): List<TapTarget> {
        val used = mutableSetOf<Int>()
        return heroNames.mapNotNull { name ->
            val best = tokens.asSequence()
                .mapIndexedNotNull { index, token ->
                    if (index in used) null
                    else score(token.text, name)?.let { score -> Triple(index, token, score) }
                }
                .sortedWith(
                    compareByDescending<Triple<Int, OcrToken, Int>> { it.third }
                        .thenByDescending { it.second.area }
                )
                .firstOrNull()
                ?: return@mapNotNull null

            used.add(best.first)
            TapTarget(name, best.second.text, best.second.centerX, best.second.centerY)
        }
    }

    /** Null when the label does not name the hero; higher scores are stronger matches. */
    private fun score(label: String, heroName: String): Int? {
        val needle = normalise(heroName)
        val haystack = normalise(label)
        if (needle.isEmpty() || haystack.isEmpty()) return null
        if (haystack == needle) return 4
        if (haystack.contains(needle)) return 3
        val words = needle.split(' ').filter { it.length >= 3 }
        if (words.size >= 2 && words.all(haystack::contains)) return 2
        if (needle.length >= 5 && haystack.length >= 5 && needle.contains(haystack)) return 1
        return null
    }

    private fun normalise(value: String): String = value
        .lowercase()
        .replace(Regex("""[^a-z0-9]+"""), " ")
        .trim()
        .replace(Regex("""\s+"""), " ")
}
