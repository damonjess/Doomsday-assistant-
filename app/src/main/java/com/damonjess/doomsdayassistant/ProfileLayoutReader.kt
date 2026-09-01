package com.damonjess.doomsdayassistant

import android.graphics.Rect
import com.google.mlkit.vision.text.Text

/**
 * Reads the Doomsday Profile's right-side labelled rows from ML Kit line geometry.
 * It deliberately associates a value only with the matching label on the same line,
 * rather than assuming fixed percentages that vary when Android captures the game in
 * a differently scaled or rotated surface.
 */
object ProfileLayoutReader {

    data class ProfileValues(
        val name: String? = null,
        val level: Int? = null,
        val dmg: Int? = null,
        val hp: Int? = null,
        val def: Int? = null,
        val squad: Int? = null
    )

    private data class LocatedLine(val text: String, val bounds: Rect)

    fun read(visionText: Text, imageWidth: Int, imageHeight: Int): ProfileValues {
        val lines = visionText.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line -> line.boundingBox?.let { LocatedLine(line.text, it) } }
        }.filter { line ->
            // Ignore the left roster sidebar and Android status text. The current hero Profile
            // values live on the right half of the captured game surface.
            line.bounds.centerX() >= imageWidth * 0.52 &&
                line.bounds.centerY() in (imageHeight * 0.04).toInt()..(imageHeight * 0.68).toInt()
        }

        val textValues = parseRecognizedRows(lines.map { it.text })
        return textValues.copy(
            name = findHeroName(lines),
            level = findLevel(lines) ?: textValues.level
        )
    }

    private fun findHeroName(lines: List<LocatedLine>): String? {
        val excluded = setOf(
            "leader", "general", "support", "damage", "control", "siege", "attack",
            "skills", "strategy", "comment", "chronicles", "hero talent", "skill", "might", "exp"
        )
        val statOrLevel = Regex("""\b(?:lv|level|exp|dmg|hp|def|squad)\b""", RegexOption.IGNORE_CASE)
        val headerBottom = lines.filter { statOrLevel.containsMatchIn(it.text) }
            .minOfOrNull { it.bounds.top } ?: Int.MAX_VALUE
        return lines.asSequence()
            // The hero title/name card is above the level badge and stat rows. The name is the
            // lower of the title/name lines, immediately before Leader/Siege/Attack badges.
            .filter { it.bounds.bottom < headerBottom }
            .filter { line ->
                val clean = line.text.trim()
                clean.length in 3..40 &&
                    clean.count(Char::isLetter) >= 3 &&
                    clean.lowercase() !in excluded &&
                    !statOrLevel.containsMatchIn(clean)
            }
            .sortedByDescending { it.bounds.centerY() }
            .map { it.text.trim().replace(Regex("""\s+"""), " ") }
            .firstOrNull()
    }

    /** Pure label-to-value parser shared by tests and live OCR geometry. */
    internal fun parseRecognizedRows(rows: List<String>): ProfileValues = ProfileValues(
        level = rows.asSequence().mapNotNull { row ->
            Regex("""\b(?:lv|level)\s*[:=-]?\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
                .find(row)?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..100 }
        }.firstOrNull(),
        dmg = valueForTextRows(rows, listOf("dmg", "damage", "atk", "attack"), 100, 10_000_000),
        hp = valueForTextRows(rows, listOf("hp", "health"), 1_000, 100_000_000),
        def = valueForTextRows(rows, listOf("def", "defense"), 100, 10_000_000),
        squad = valueForTextRows(rows, listOf("squad", "troops"), 1_000, 10_000_000)
    )

    private fun valueForTextRows(rows: List<String>, labels: List<String>, minimum: Int, maximum: Int): Int? {
        val labelPattern = labels.joinToString("|") { Regex.escape(it) }
        val labelRegex = Regex("""\b(?:$labelPattern)\b""", RegexOption.IGNORE_CASE)
        return rows.asSequence().mapNotNull { row ->
            val match = labelRegex.find(row) ?: return@mapNotNull null
            standaloneNumber(row.substring(match.range.last + 1), minimum, maximum)
        }.firstOrNull()
    }

    private fun findLevel(lines: List<LocatedLine>): Int? {
        val labelled = Regex("""\b(?:lv|level)\s*[:=-]?\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
        lines.forEach { line ->
            labelled.find(line.text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { level ->
                if (level in 1..100) return level
            }
        }

        // Some ML Kit reads split the small circular badge into a line containing LV and a
        // neighbouring numeric line. Only accept a nearby 1–3 digit number in that same badge row.
        lines.filter { it.text.trim().equals("lv", ignoreCase = true) }.forEach { label ->
            lines.asSequence()
                .filter { candidate ->
                    candidate.bounds.left >= label.bounds.left - 12 &&
                        candidate.bounds.left <= label.bounds.right + 180 &&
                        kotlin.math.abs(candidate.bounds.centerY() - label.bounds.centerY()) <= 100
                }
                .mapNotNull { candidate -> standaloneNumber(candidate.text, 1, 100) }
                .firstOrNull()
                ?.let { return it }
        }
        return null
    }

    private fun valueForLabel(
        lines: List<LocatedLine>,
        labels: List<String>,
        minimum: Int,
        maximum: Int
    ): Int? {
        val labelPattern = labels.joinToString("|") { Regex.escape(it) }
        val labelRegex = Regex("""\b(?:$labelPattern)\b""", RegexOption.IGNORE_CASE)
        return lines.asSequence()
            .filter { line -> labelRegex.containsMatchIn(line.text) }
            .mapNotNull { line ->
                // Only read the first number after the matched label. In rows such as
                // "DMG 1,420    HP 189,421", this prevents the adjacent HP value being used.
                val match = labelRegex.find(line.text) ?: return@mapNotNull null
                val tail = line.text.substring(match.range.last + 1)
                standaloneNumber(tail, minimum, maximum)
            }
            .firstOrNull()
    }

    private fun standaloneNumber(text: String, minimum: Int, maximum: Int): Int? =
        Regex("""\d[\d, .]*""").findAll(text)
            .mapNotNull { it.value.filter(Char::isDigit).toLongOrNull() }
            .firstOrNull { it in minimum.toLong()..maximum.toLong() }
            ?.toInt()
}
