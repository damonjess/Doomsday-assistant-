package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class StatsExtractor(private val bitmap: Bitmap) : java.io.Closeable {

    /** One extractor is used for one capture; release its native model when done. */
    override fun close() {
        runCatching { recognizer.close() }
    }

    companion object {
        /** Whole-capture OCR budget; a hero capture must open its review instead of hanging. */
        private const val TIME_BUDGET_MS = 12_000L

        /** Per-pass OCR timeout inside a region. */
        private const val OCR_TIMEOUT_MS = 3_000L

        /** Pure parser for one pre-cropped Profile stat cell; safe for unit tests without ML Kit. */
        internal fun valueFromCrop(text: String, minimum: Int, maximum: Int): Int? =
            Regex("""\d[\d, .]*""").findAll(text)
                .mapNotNull { it.value.filter(Char::isDigit).toLongOrNull() }
                .firstOrNull { it in minimum.toLong()..maximum.toLong() }
                ?.toInt()

        internal fun extractProfileTags(text: String): List<String> {
            val knownTags = listOf(
                "Infantry Squad", "Rider Squad", "Hunter Squad", "General", "Leader",
                "Cooperation", "Siege", "Support", "Damage", "Control", "Skills"
            )
            val compactText = text.filter(Char::isLetter).lowercase()
            return knownTags.filter { tag ->
                val compactTag = tag.filter(Char::isLetter).lowercase()
                compactText.contains(compactTag)
            }
        }
    }

    data class GameStats(
        val level: Int,
        val power: Long,
        val stars: Int,
        val skillLevels: List<Int>,
        val dmg: Int,
        val hp: Int,
        val def: Int,
        val squad: Int,
        /** Profile name read directly from the game UI, independent of the optional catalogue. */
        val detectedHeroName: String = "",
        /** Visible squad category such as Infantry Squad, Rider Squad, or Hunter Squad. */
        val squadType: String = "",
        /** Visible profile tags such as General, Support, Siege, or Cooperation. */
        val profileTags: List<String> = emptyList()
    ) {
        /** Only use a profile for stat-weighted analysis when the labelled value row is plausible. */
        fun hasUsefulStats(): Boolean = level > 0 && (
            power >= 10_000 || (dmg >= 100 && hp >= 1_000 && def >= 100 && squad >= 1_000)
        )
    }

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val deadlineNanos = System.nanoTime() + TIME_BUDGET_MS * 1_000_000L

    fun extract(): GameStats {
        val extractor = ScreenRegionExtractor(bitmap)
        val regions = extractor.getHeroProfileRegions()
        fun regionText(name: String): String {
            val crop = extractor.crop(regions.first { it.name == name })
            return try {
                ocr(crop)
            } finally {
                crop.recycle()
            }
        }

        val structuredText = readVisionText(bitmap)
        val fullText = structuredText?.text ?: ocr(bitmap)
        val layoutValues = structuredText?.let { ProfileLayoutReader.read(it, bitmap.width, bitmap.height) }
        
        val nameText = regionText("hero_name")
        val levelText = regionText("level_exp")
        val powerText = regionText("power_score")
        val classText = regionText("hero_class")
        val skillsText = regionText("skill_icons")
        val statsText = regionText("stats_block")
        
        val dmgValueText = regionText("dmg_value")
        val hpValueText = regionText("hp_value")
        val defValueText = regionText("def_value")
        val squadValueText = regionText("squad_value")
        
        val starsBitmap = extractor.crop(regions.first { it.name == "stars" })
        val starsText = ocr(starsBitmap)
        val goldStars = estimateGoldStars(starsBitmap)
        starsBitmap.recycle()

        val layoutName = layoutValues?.name?.takeIf { it.isNotBlank() }
        val visibleName = GenericHeroResolver.visibleNameFromPanel(layoutName ?: nameText)
            .ifBlank { GenericHeroResolver.visibleNameFromPanel(nameText) }
        val profileTags = extractProfileTags(classText)
        val squadType = profileTags.firstOrNull { it.endsWith("Squad", ignoreCase = true) }.orEmpty()
        val skillPairs = CaptureParsing.parseFractionPairs(skillsText)
            .filter { (_, max) -> max in 1..10 }
            .take(5)
            
        val skills = if (skillPairs.isNotEmpty()) {
            skillPairs.map { it.first }
        } else {
            CaptureParsing.parseSkillLevels(skillsText)
        }

        val profileLevel = layoutValues?.level
            ?: CaptureParsing.parseProfileLevelBadge(levelText).takeIf { it > 0 }
            ?: CaptureParsing.parseLevel(fullText)

        return GameStats(
            level = profileLevel,
            // Prefer spatially extracted power to avoid mistakenly grabbing roster stats from the left side
            power = layoutValues?.power ?: plausibleNumbers(powerText, 10_000L, 1_000_000_000L).maxOrNull()
                ?: CaptureParsing.parseLabeledNumber(fullText, "power", "might").toLong().takeIf { it > 0 }
                ?: 0L,
            stars = CaptureParsing.parseStars("$starsText\n$nameText")
                .takeIf { it > 0 } ?: goldStars,
            skillLevels = skills,
            dmg = layoutValues?.dmg ?: valueFromCrop(dmgValueText, 100, 10_000_000)
                ?: labelledValue(statsText, listOf("dmg", "damage", "atk", "attack"), 100, 10_000_000).takeIf { it > 0 }
                ?: labelledValue(fullText, listOf("dmg", "damage", "atk", "attack"), 100, 10_000_000),
            hp = layoutValues?.hp ?: valueFromCrop(hpValueText, 1_000, 100_000_000)
                ?: labelledValue(statsText, listOf("hp", "health"), 1_000, 100_000_000).takeIf { it > 0 }
                ?: labelledValue(fullText, listOf("hp", "health"), 1_000, 100_000_000),
            def = layoutValues?.def ?: valueFromCrop(defValueText, 100, 10_000_000)
                ?: labelledValue(statsText, listOf("def", "defense"), 100, 10_000_000).takeIf { it > 0 }
                ?: labelledValue(fullText, listOf("def", "defense"), 100, 10_000_000),
            squad = layoutValues?.squad ?: valueFromCrop(squadValueText, 1_000, 10_000_000)
                ?: labelledValue(statsText, listOf("squad", "troops"), 1_000, 10_000_000).takeIf { it > 0 }
                ?: labelledValue(fullText, listOf("squad", "troops"), 1_000, 10_000_000),
            detectedHeroName = visibleName,
            squadType = squadType,
            profileTags = profileTags
        )
    }

    private fun labelledValue(text: String, labels: List<String>, minimum: Int, maximum: Int): Int {
        val labelPattern = labels.joinToString("|") { Regex.escape(it) }
        return Regex("""(?:$labelPattern)\s*[:=|-]?\s*([0-9][0-9, .]*)""", RegexOption.IGNORE_CASE)
            .findAll(text)
            .mapNotNull { match -> match.groupValues[1].filter(Char::isDigit).toLongOrNull() }
            .firstOrNull { value -> value in minimum.toLong()..maximum.toLong() }
            ?.toInt() ?: 0
    }

    private fun plausibleNumbers(text: String, minimum: Long, maximum: Long): List<Long> =
        Regex("""\d[\d, .]*""").findAll(text)
            .mapNotNull { it.value.filter(Char::isDigit).toLongOrNull() }
            .filter { it in minimum..maximum }
            .toList()

    private fun estimateGoldStars(bitmap: Bitmap): Int {
        val width = bitmap.width
        val height = bitmap.height
        if (width < 8 || height < 8) return 0
        val hsv = FloatArray(3)
        val mask = BooleanArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                Color.colorToHSV(bitmap.getPixel(x, y), hsv)
                // Gold/yellow star icons keep their hue through anti-aliasing and JPEG scaling.
                mask[y * width + x] = hsv[0] in 28f..62f && hsv[1] > 0.35f && hsv[2] > 0.5f
            }
        }
        // Icon bounds are relative to the crop, not to an assumed star size. An absolute limit
        // silently rejected every real star on high-resolution screens and returned 0.
        return StarRowCounter.count(mask, width, height)
    }

    private fun ocr(imageBitmap: Bitmap): String {
        val original = readText(imageBitmap)
        // A plain read that already contains digits is enough. The enlarged, high-contrast passes
        // are only a fallback: running them for every region made a hero capture take tens of
        // seconds and look like a dead button.
        if (original.any(Char::isDigit) || imageBitmap.width > 1400) return original
        if (budgetLeftMs() <= 0L) return original

        var enlarged: Bitmap? = null
        var contrasted: Bitmap? = null
        return try {
            val scale = 2
            val big = Bitmap.createScaledBitmap(
                imageBitmap,
                imageBitmap.width * scale,
                imageBitmap.height * scale,
                true
            )
            enlarged = big
            val mono = Bitmap.createBitmap(big.width, big.height, Bitmap.Config.ARGB_8888)
            contrasted = mono
            val matrix = ColorMatrix().apply { setSaturation(0f) }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }
            Canvas(mono).drawBitmap(big, 0f, 0f, paint)
            listOf(original, readText(big), readText(mono))
                .filter { it.isNotBlank() }
                .joinToString("\n")
        } finally {
            contrasted?.recycle()
            enlarged?.recycle()
        }
    }

    private fun budgetLeftMs(): Long = (deadlineNanos - System.nanoTime()) / 1_000_000L

    private fun readVisionText(imageBitmap: Bitmap): Text? {
        val timeout = minOf(OCR_TIMEOUT_MS, budgetLeftMs())
        if (timeout <= 0L) return null
        var result: Text? = null
        val latch = CountDownLatch(1)
        recognizer.process(InputImage.fromBitmap(imageBitmap, 0))
            .addOnSuccessListener { result = it; latch.countDown() }
            .addOnFailureListener { error -> Log.e("DoomsdayCapture", "Structured OCR failed", error); latch.countDown() }
        latch.await(timeout, TimeUnit.MILLISECONDS)
        return result
    }

    private fun readText(imageBitmap: Bitmap): String {
        val timeout = minOf(OCR_TIMEOUT_MS, budgetLeftMs())
        if (timeout <= 0L) return ""
        var result = ""
        val latch = CountDownLatch(1)
        recognizer.process(InputImage.fromBitmap(imageBitmap, 0))
            .addOnSuccessListener {
                result = it.text
                Log.d("DoomsdayCapture", "OCR read ${result.length} characters")
                latch.countDown()
            }
            .addOnFailureListener {
                Log.e("DoomsdayCapture", "OCR failed", it)
                latch.countDown()
            }
        latch.await(timeout, TimeUnit.MILLISECONDS)
        return result
    }
}
