package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class ProfileScreenAnalyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    data class ProfileAnalysis(
        val heroName: String,
        val heroTitle: String,
        val level: Int,
        val isMaxLevel: Boolean,
        val stars: Int,
        val power: Long,
        val stats: HeroStatsExtracted,
        val skillLevels: List<SkillLevelInfo>,
        val recommendations: List<String>
    )

    data class HeroStatsExtracted(val dmg: Int, val hp: Int, val def: Int, val squad: Int)
    data class SkillLevelInfo(val slot: Int, val current: Int, val max: Int, val isMaxed: Boolean)

    fun analyze(bitmap: Bitmap, rawText: String): ProfileAnalysis {
        val extractor = ScreenRegionExtractor(bitmap)
        val regions = extractor.getHeroProfileRegions()
        fun regionText(name: String) = ocr(extractor.crop(regions.first { it.name == name }))

        val nameText = regionText("hero_name")
        val levelText = regionText("level_exp")
        val statsText = regionText("stats_block")
        val powerText = regionText("power_score")
        val skillText = regionText("skill_icons")
        val starsText = regionText("stars")
        val allText = listOf(rawText, nameText, levelText, statsText, powerText, skillText, starsText)
            .filter { it.isNotBlank() }
            .joinToString("\n")

        val detectedHero = HeroDatabase.findHeroByName(nameText) ?: HeroDatabase.findHeroByName(rawText)
        val heroName = detectedHero?.name ?: extractFallbackName(nameText)
        val heroTitle = extractHeroTitle(nameText)
        val level = CaptureParsing.parseLevel(levelText).takeIf { it > 0 } ?: CaptureParsing.parseLevel(rawText)
        val isMaxLevel = allText.contains("max", ignoreCase = true) ||
            Regex("""\b(3,?100,?000)\s*/\s*\1\b""").containsMatchIn(allText)
        val stats = extractStats("$statsText\n$rawText")
        val power = CaptureParsing.parseLargestNumber(powerText).takeIf { it > 0 }
            ?: CaptureParsing.parseLabeledNumber(rawText, "power", "might").toLong()
        val skillLevels = extractSkillLevels("$skillText\n$rawText")
        val stars = CaptureParsing.parseStars("$starsText\n$nameText\n$rawText")
        val recommendations = generateProfileRecommendations(heroName, level, isMaxLevel, stats, skillLevels, power)

        return ProfileAnalysis(heroName, heroTitle, level, isMaxLevel, stars, power, stats, skillLevels, recommendations)
    }

    private fun extractFallbackName(text: String): String {
        return CaptureParsing.firstMeaningfulLine(
            text,
            setOf("hero", "skills", "level", "power", "might", "details")
        ).ifBlank { "Unknown hero" }
    }

    private fun extractHeroTitle(text: String): String {
        val lines = text.lineSequence().map(String::trim).filter(String::isNotBlank).toList()
        return lines.drop(1).firstOrNull { it.any(Char::isLetter) && it.length >= 4 } ?: ""
    }

    private fun extractStats(text: String): HeroStatsExtracted {
        return HeroStatsExtracted(
            dmg = CaptureParsing.parseLabeledNumber(text, "dmg", "damage", "atk", "attack"),
            hp = CaptureParsing.parseLabeledNumber(text, "hp", "health"),
            def = CaptureParsing.parseLabeledNumber(text, "def", "defense"),
            squad = CaptureParsing.parseLabeledNumber(text, "squad", "troops")
        )
    }

    private fun extractSkillLevels(text: String): List<SkillLevelInfo> {
        val levels = CaptureParsing.parseFractionPairs(text)
            .filter { (_, max) -> max in 1..10 }
            .take(5)
            .map { it.first to it.second }
            .ifEmpty {
                CaptureParsing.parseSkillLevels(text).map { it to 5 }
            }
        return levels.mapIndexed { index, (current, max) ->
            SkillLevelInfo(index + 1, current, max, current >= max)
        }
    }

    private fun generateProfileRecommendations(
        heroName: String,
        level: Int,
        isMaxLevel: Boolean,
        stats: HeroStatsExtracted,
        skillLevels: List<SkillLevelInfo>,
        power: Long
    ): List<String> {
        val recs = mutableListOf<String>()
        recs.add("$heroName profile analysis")
        if (power > 0) recs.add("Power: ${formatNumber(power)}")

        when {
            level <= 0 -> recs.add("Capture the level area clearly before choosing an upgrade priority.")
            !isMaxLevel -> recs.add("Level $level is not maxed; increase level before spending scarce skill resources.")
            else -> recs.add("Level $level is maxed.")
        }

        val incompleteSkills = skillLevels.filter { !it.isMaxed }
        if (incompleteSkills.isNotEmpty()) {
            incompleteSkills.sortedBy { it.current.toFloat() / it.max }.forEach { skill ->
                recs.add("Next skill target: slot ${skill.slot} (${skill.current}/${skill.max}).")
            }
        } else if (skillLevels.isNotEmpty()) {
            recs.add("All detected skills are at their current cap.")
        } else {
            recs.add("No skill levels were read; open the skill page and capture it for specific advice.")
        }

        if (stats.dmg > 0 || stats.hp > 0 || stats.def > 0 || stats.squad > 0) {
            recs.add("Stats read — DMG ${formatNumber(stats.dmg)}, HP ${formatNumber(stats.hp)}, DEF ${formatNumber(stats.def)}, Squad ${formatNumber(stats.squad)}.")
        }

        HeroDatabase.findHeroByName(heroName)?.let { hero ->
            recs.add("Arena role: ${hero.role}; faction: ${hero.faction}.")
            hero.skills.sortedBy { it.priority }.firstOrNull()?.let { skill ->
                recs.add("Priority skill: ${skill.name} — ${skill.description}")
            }
        }
        return recs
    }

    private fun formatNumber(value: Number): String = value.toString()
        .replace(Regex("""(\d)(?=(\d{3})+$)"""), "$1,")

    private fun ocr(bitmap: Bitmap): String {
        var result = ""
        val latch = CountDownLatch(1)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result = it.text; latch.countDown() }
            .addOnFailureListener { latch.countDown() }
        latch.await(4, TimeUnit.SECONDS)
        return result
    }
}
