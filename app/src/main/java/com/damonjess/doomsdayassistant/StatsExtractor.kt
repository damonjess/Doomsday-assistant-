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

class StatsExtractor(private val bitmap: Bitmap) {

    companion object {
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

    fun extract(): GameStats {
        val extractor = ScreenRegionExtractor(bitmap)
        val regions = extractor.getHeroProfileRegions()
        fun regionText(name: String) = ocr(extractor.crop(regions.first { it.name == name }))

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
                .takeIf { it > 0 } ?: estimateGoldStars(starsBitmap),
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
        val visited = BooleanArray(width * height)
        var stars = 0
        // A single star is a small, roughly square gold icon. The crop can still brush against the
        // gold LV badge ring, so anything much larger than a star is an ornament, not a star.
        val maxStarWidth = width * 0.045f
        val maxStarHeight = height * 0.09f

        fun isGold(x: Int, y: Int): Boolean {
            val hsv = FloatArray(3)
            Color.colorToHSV(bitmap.getPixel(x, y), hsv)
            val hue = hsv[0]
            val saturation = hsv[1]
            val value = hsv[2]
            // Gold star icons retain their yellow hue across anti-aliasing, compression, and the
            // game background better than a fixed RGB range.
            return hue in 35f..55f && saturation > 0.45f && value > 0.55f
        }

        for (y in 0 until height step 2) {
            for (x in 0 until width step 2) {
                val index = y * width + x
                if (visited[index] || !isGold(x, y)) continue
                val queue = ArrayDeque<Pair<Int, Int>>()
                queue.add(x to y)
                visited[index] = true
                var pixels = 0
                var minX = x
                var maxX = x
                var minY = y
                var maxY = y
                while (queue.isNotEmpty()) {
                    val (currentX, currentY) = queue.removeFirst()
                    pixels++
                    if (currentX < minX) minX = currentX
                    if (currentX > maxX) maxX = currentX
                    if (currentY < minY) minY = currentY
                    if (currentY > maxY) maxY = currentY
                    for (offsetX in -2..2 step 2) {
                        for (offsetY in -2..2 step 2) {
                            val nextX = currentX + offsetX
                            val nextY = currentY + offsetY
                            if (nextX !in 0 until width || nextY !in 0 until height) continue
                            val nextIndex = nextY * width + nextX
                            if (!visited[nextIndex] && isGold(nextX, nextY)) {
                                visited[nextIndex] = true
                                queue.add(nextX to nextY)
                            }
                        }
                    }
                }
                // JPEG scaling can leave each icon as a smaller detected component.
                val componentWidth = maxX - minX + 1
                val componentHeight = maxY - minY + 1
                if (pixels >= 12 &&
                    componentWidth in 6..maxStarWidth.toInt() &&
                    componentHeight in 6..maxStarHeight.toInt()
                ) {
                    stars++
                }
            }
        }
        return stars.coerceIn(0, 12)
    }

    private fun ocr(imageBitmap: Bitmap): String {
        val original = readText(imageBitmap)
        // Game UI labels and values are small against a busy background. Enlarging only modest-sized
        // crops and running a high-contrast pass makes ML Kit considerably more likely to retain digits.
        if (imageBitmap.width > 1400) return original

        val scale = 2
        val enlarged = Bitmap.createScaledBitmap(
            imageBitmap,
            imageBitmap.width * scale,
            imageBitmap.height * scale,
            true
        )
        val contrasted = Bitmap.createBitmap(enlarged.width, enlarged.height, Bitmap.Config.ARGB_8888)
        val matrix = ColorMatrix().apply { setSaturation(0f) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        Canvas(contrasted).drawBitmap(enlarged, 0f, 0f, paint)
        return listOf(original, readText(enlarged), readText(contrasted))
            .filter { it.isNotBlank() }
            .joinToString("\n")
    }

    private fun readVisionText(imageBitmap: Bitmap): Text? {
        var result: Text? = null
        val latch = CountDownLatch(1)
        recognizer.process(InputImage.fromBitmap(imageBitmap, 0))
            .addOnSuccessListener { result = it; latch.countDown() }
            .addOnFailureListener { error -> Log.e("DoomsdayCapture", "Structured OCR failed", error); latch.countDown() }
        latch.await(5, TimeUnit.SECONDS)
        return result
    }

    private fun readText(imageBitmap: Bitmap): String {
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
        latch.await(5, TimeUnit.SECONDS)
        return result
    }
}
