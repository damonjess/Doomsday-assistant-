package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SkillsScreenAnalyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    data class SkillsAnalysis(
        val skillName: String, val skillType: String, val currentLevel: Int, val maxLevel: Int,
        val description: String, val upgradePreview: String,
        val fragments: FragmentStatus, val recommendations: List<String>
    )

    data class FragmentStatus(val current: Int, val needed: Int, val owned: Int, val canExchange: Boolean)

    fun analyze(bitmap: Bitmap, rawText: String): SkillsAnalysis {
        val extractor = ScreenRegionExtractor(bitmap)
        val regions = extractor.getSkillsDetailRegions()
        fun regionText(name: String) = ocr(extractor.crop(regions.first { it.name == name }))

        val nameText = regionText("skill_name")
        val descriptionText = regionText("skill_description")
        val previewText = regionText("upgrade_preview")
        val fragmentText = regionText("fragment_info")
        val levelsText = regionText("skill_levels")
        val combined = listOf(rawText, nameText, descriptionText, previewText, fragmentText, levelsText)
            .filter { it.isNotBlank() }
            .joinToString("\n")
        val skillName = extractSkillName("$nameText\n$rawText")
        val skillType = extractSkillType(combined)
        val level = extractSkillLevel("$levelsText\n$rawText")
        val fragments = extractFragments("$fragmentText\n$rawText")
        val description = descriptionText.ifBlank { rawText }.take(400)
        val recommendations = generateSkillRecommendations(skillName, skillType, level.first, level.second, fragments, description)

        return SkillsAnalysis(skillName, skillType, level.first, level.second, description.take(200), previewText, fragments, recommendations)
    }

    private fun extractSkillName(text: String): String {
        // On the supplied screen the top crop also contains controls such as "Skills Reset",
        // Battle, and Adventure.  Never save one of those labels as the captured skill name.
        val ignored = setOf(
            "skill", "skills reset", "active skill", "passive skill", "hero skill info",
            "upgrade preview", "level up", "exchange", "battle", "adventure", "owned"
        )
        return text.lineSequence()
            .map { it.trim() }
            .firstOrNull { line ->
                val normalised = CaptureParsing.normalise(line)
                line.length >= 3 &&
                    line.any(Char::isLetter) &&
                    ignored.none { ignoredLabel -> normalised == CaptureParsing.normalise(ignoredLabel) }
            }
            .orEmpty()
            .ifBlank { "Unknown skill" }
    }

    private fun extractSkillType(text: String): String = when {
        text.contains("passive", ignoreCase = true) -> "Passive"
        text.contains("active", ignoreCase = true) -> "Active"
        text.contains("ultimate", ignoreCase = true) -> "Ultimate"
        text.contains("awaken", ignoreCase = true) -> "Awakened"
        else -> "Unknown"
    }

    private fun extractSkillLevel(text: String): Pair<Int, Int> {
        // The game shows several other skills' 5/5 or 4/5 badges around the selected skill.
        // Do not treat the first badge in the screenshot as the selected skill's level.
        val labeled = Regex("""(?:selected\s+)?(?:skill\s+)?(?:level|lv)\s*[:.]?\s*(\d+)\s*/\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(text)
        val current = labeled?.groupValues?.getOrNull(1)?.toIntOrNull()
        val maximum = labeled?.groupValues?.getOrNull(2)?.toIntOrNull()
        if (current != null && maximum != null && current in 0..10 && maximum in current..10) {
            return current to maximum
        }
        // Some skill pages render only fraction badges rather than a labelled Level field.
        // A bounded X/Y pair is more useful than reporting 0/0, while the surrounding Skill
        // name and description still identify the captured page.
        return CaptureParsing.parseFractionPairs(text)
            .firstOrNull { (_, max) -> max in 1..10 }
            ?: (0 to 0)
    }

    private fun extractFragments(text: String): FragmentStatus {
        val labeled = Regex("""(?:fragment|shard)[^0-9]{0,20}(\d+)\s*/\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(text)
        val pair = labeled?.let { it.groupValues[1].toIntOrNull() to it.groupValues[2].toIntOrNull() }
            ?: CaptureParsing.parseFractionPairs(text).firstOrNull { (_, max) -> max > 10 }
        val current = pair?.first ?: 0
        val needed = pair?.second ?: 0
        val owned = Regex("""(?:owned|have)\s*[:=]?\s*(\d+)""", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        return FragmentStatus(current, needed, owned, needed > 0 && (owned > 0 || current >= needed))
    }

    private fun generateSkillRecommendations(
        skillName: String,
        skillType: String,
        currentLevel: Int,
        maxLevel: Int,
        fragments: FragmentStatus,
        description: String
    ): List<String> {
        val recs = mutableListOf<String>()
        recs.add("$skillName [$skillType]")
        if (maxLevel <= 0) {
            recs.add("The skill level was not readable. Capture the level and fragment area at full size for a precise upgrade recommendation.")
            return recs
        }

        recs.add("Level: $currentLevel/$maxLevel")
        if (currentLevel >= maxLevel) {
            recs.add("This detected skill is at its current cap; direct resources to another incomplete skill.")
        } else if (fragments.needed > 0) {
            if (fragments.canExchange) {
                recs.add("Enough fragments appear available; exchange or upgrade this skill now.")
            } else {
                recs.add("Need ${(fragments.needed - fragments.current).coerceAtLeast(0)} more fragments (${fragments.current}/${fragments.needed}).")
            }
        } else {
            recs.add("This is not maxed. Check the required material on screen, then prioritise it after the hero's core active skill.")
        }

        val percentageValues = Regex("""(\d+(?:\.\d+)?)%""").findAll(description).map { it.groupValues[1] }.toList()
        if (percentageValues.size >= 2) recs.add("Detected effect change: ${percentageValues[0]}% to ${percentageValues[1]}%.")
        return recs
    }

    private fun ocr(imageBitmap: Bitmap): String {
        var result = ""
        val latch = CountDownLatch(1)
        recognizer.process(InputImage.fromBitmap(imageBitmap, 0))
            .addOnSuccessListener { result = it.text; latch.countDown() }
            .addOnFailureListener { latch.countDown() }
        latch.await(4, TimeUnit.SECONDS)
        return result
    }
}
