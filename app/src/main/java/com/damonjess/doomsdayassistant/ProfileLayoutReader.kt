package com.damonjess.doomsdayassistant

import android.graphics.Rect
import com.google.mlkit.vision.text.Text

object ProfileLayoutReader {

    data class ProfileValues(
        val name: String? = null,
        val level: Int? = null,
        val dmg: Int? = null,
        val hp: Int? = null,
        val def: Int? = null,
        val squad: Int? = null,
        val power: Long? = null
    )

    private data class LocatedLine(val text: String, val bounds: Rect)

    fun read(visionText: Text, imageWidth: Int, imageHeight: Int): ProfileValues {
        val allLines = visionText.textBlocks.flatMap { block ->
            block.lines.mapNotNull { line -> line.boundingBox?.let { LocatedLine(line.text, it) } }
        }
        
        val rightSideLines = allLines.filter { line ->
            // Include everything on the right half, expanding the center to catch wide names
            line.bounds.centerX() >= imageWidth * 0.4 &&
                line.bounds.centerY() in (imageHeight * 0.04).toInt()..(imageHeight * 0.95).toInt()
        }

        val textValues = parseRecognizedRows(rightSideLines.map { it.text })
        
        // Spatial search for stats that might be split across lines by ML Kit
        val dmg = textValues.dmg ?: findStatValue(rightSideLines, listOf("dmg", "damage", "atk", "attack"), 100, 10_000_000)?.toInt()
        val hp = textValues.hp ?: findStatValue(rightSideLines, listOf("hp", "health"), 1_000, 100_000_000)?.toInt()
        val def = textValues.def ?: findStatValue(rightSideLines, listOf("def", "defense"), 100, 10_000_000)?.toInt()
        val squad = textValues.squad ?: findStatValue(rightSideLines, listOf("squad", "troops"), 1_000, 10_000_000)?.toInt()
        
        val power = findStatValue(rightSideLines, listOf("power", "might"), 10_000, 1_000_000_000, searchBelow = true)
            ?: findUnlabeledPower(allLines, imageWidth, imageHeight)

        return ProfileValues(
            name = findHeroName(rightSideLines),
            level = findLevel(rightSideLines) ?: textValues.level,
            dmg = dmg,
            hp = hp,
            def = def,
            squad = squad,
            power = power
        )
    }

    private fun findStatValue(
        lines: List<LocatedLine>,
        labels: List<String>,
        minimum: Long,
        maximum: Long,
        searchRight: Boolean = true,
        searchBelow: Boolean = false
    ): Long? {
        val labelPattern = labels.joinToString("|") { Regex.escape(it) }
        val labelRegex = Regex("""\b(?:$labelPattern)(?![a-zA-Z])""", RegexOption.IGNORE_CASE)

        lines.forEach { line ->
            val match = labelRegex.find(line.text)
            if (match != null) {
                // Check if the value is in the same line
                val tail = line.text.substring(match.range.last + 1)
                val inlineValue = standaloneNumberLong(tail, minimum, maximum)
                if (inlineValue != null) return inlineValue

                // Check nearby lines
                val candidateLines = lines.asSequence()
                    .filter { candidate ->
                        if (candidate == line) return@filter false
                        // The value must start at or after the label's right edge. The old test
                        // (left > label.left - 20) was always true and could read the next
                        // column's number as this label's value.
                        val isToRight = candidate.bounds.left >= line.bounds.right - 12 &&
                            kotlin.math.abs(candidate.bounds.centerY() - line.bounds.centerY()) <= line.bounds.height()
                        val isBelow = candidate.bounds.top >= line.bounds.bottom - 10 &&
                            candidate.bounds.top <= line.bounds.bottom + line.bounds.height() * 3 &&
                            kotlin.math.abs(candidate.bounds.centerX() - line.bounds.centerX()) <= line.bounds.width() * 2
                        (searchRight && isToRight) || (searchBelow && isBelow)
                    }
                    .sortedBy { if (searchRight) it.bounds.left else it.bounds.top }

                for (candidate in candidateLines) {
                    val value = standaloneNumberLong(candidate.text, minimum, maximum)
                    if (value != null) return value
                }
            }
        }
        return null
    }
    
    private fun findUnlabeledPower(lines: List<LocatedLine>, imageWidth: Int, imageHeight: Int): Long? {
        // Look specifically for the unlabelled Might value floating at the bottom center of the game UI
        return lines.asSequence()
            .filter { line ->
                line.bounds.centerX() in (imageWidth * 0.35).toInt()..(imageWidth * 0.65).toInt() &&
                line.bounds.centerY() > (imageHeight * 0.75).toInt()
            }
            .mapNotNull { standaloneNumberLong(it.text, 10_000, 1_000_000_000) }
            .maxOrNull()
    }

    private fun standaloneNumberLong(text: String, minimum: Long, maximum: Long): Long? =
        Regex("""\d[\d, .]*""").findAll(text)
            .mapNotNull { it.value.filter(Char::isDigit).toLongOrNull() }
            .firstOrNull { it in minimum..maximum }

    private fun findHeroName(lines: List<LocatedLine>): String? {
        val stopPatterns = listOf(
            "leader", "general", "support", "damage", "control", "siege", "attack",
            "skills", "skill", "strategy", "comment", "chronicles", "hero talent", "talent",
            "might", "exp", "cooperat", "infantry", "hunter", "rider", "squad", "battle", "adventure"
        )
        val statOrLevel = Regex("""\b(?:lv|level|exp|dmg|hp|def|squad)\b""", RegexOption.IGNORE_CASE)
        val headerBottom = lines.filter { statOrLevel.containsMatchIn(it.text) }
            .minOfOrNull { it.bounds.top } ?: Int.MAX_VALUE
            
        return lines.asSequence()
            .filter { it.bounds.bottom < headerBottom }
            .filter { line ->
                val clean = line.text.trim()
                clean.length in 3..40 &&
                    clean.count(Char::isLetter) >= 3 &&
                    stopPatterns.none { stop -> clean.contains(stop, ignoreCase = true) } &&
                    !statOrLevel.containsMatchIn(clean)
            }
            .sortedByDescending { it.bounds.centerY() }
            .map { it.text.trim().replace(Regex("""\s+"""), " ") }
            .firstOrNull()
    }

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
        val labelRegex = Regex("""\b(?:$labelPattern)(?![a-zA-Z])""", RegexOption.IGNORE_CASE)
        return rows.asSequence().mapNotNull { row ->
            val match = labelRegex.find(row) ?: return@mapNotNull null
            standaloneNumberLong(row.substring(match.range.last + 1), minimum.toLong(), maximum.toLong())?.toInt()
        }.firstOrNull()
    }

    private fun findLevel(lines: List<LocatedLine>): Int? {
        val labelled = Regex("""\b(?:lv|level)\s*[:=-]?\s*(\d{1,3})\b""", RegexOption.IGNORE_CASE)
        lines.forEach { line ->
            labelled.find(line.text)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { level ->
                if (level in 1..100) return level
            }
        }

        lines.filter { it.text.trim().equals("lv", ignoreCase = true) }.forEach { label ->
            lines.asSequence()
                .filter { candidate ->
                    candidate.bounds.left >= label.bounds.left - 12 &&
                        candidate.bounds.left <= label.bounds.right + 180 &&
                        kotlin.math.abs(candidate.bounds.centerY() - label.bounds.centerY()) <= 100
                }
                .mapNotNull { candidate -> standaloneNumberLong(candidate.text, 1, 100)?.toInt() }
                .firstOrNull()
                ?.let { return it }
        }
        return null
    }
}
