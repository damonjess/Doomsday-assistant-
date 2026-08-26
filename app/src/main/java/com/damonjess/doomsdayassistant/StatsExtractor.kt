package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.util.Log
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class StatsExtractor(private val bitmap: Bitmap) {

    data class GameStats(
        val level: Int,
        val power: Long,
        val stars: Int,
        val skillLevels: List<Int>,
        val dmg: Int,
        val hp: Int,
        val def: Int,
        val squad: Int,
        val detectedHeroName: String = ""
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

        val fullText = ocr(bitmap)
        val nameText = regionText("hero_name")
        val levelText = regionText("level_exp")
        val powerText = regionText("power_score")
        val skillsText = regionText("skill_icons")
        val statsText = regionText("stats_block")
        val starsBitmap = extractor.crop(regions.first { it.name == "stars" })
        val starsText = ocr(starsBitmap)

        val hero = HeroDatabase.findHeroByName(nameText) ?: HeroDatabase.findHeroByName(fullText)
        val skillPairs = CaptureParsing.parseFractionPairs(skillsText)
            .filter { (_, max) -> max in 1..10 }
            .take(5)
        val skills = if (skillPairs.isNotEmpty()) {
            skillPairs.map { it.first }
        } else {
            CaptureParsing.parseSkillLevels(skillsText)
        }

        return GameStats(
            level = CaptureParsing.parseLevel(levelText),
            // The gold Might value is deliberately parsed only from its own crop; the full screen
            // also contains EXP and portrait levels that can otherwise win a "largest number" match.
            power = plausibleNumbers(powerText, 10_000L, 1_000_000_000L).maxOrNull() ?: 0L,
            stars = CaptureParsing.parseStars("$starsText\n$nameText")
                .takeIf { it > 0 } ?: estimateGoldStars(starsBitmap),
            skillLevels = skills,
            dmg = labelledValue(statsText, listOf("dmg", "damage", "atk", "attack"), 100, 10_000_000),
            hp = labelledValue(statsText, listOf("hp", "health"), 1_000, 100_000_000),
            def = labelledValue(statsText, listOf("def", "defense"), 100, 10_000_000),
            squad = labelledValue(statsText, listOf("squad", "troops"), 1_000, 10_000_000),
            detectedHeroName = hero?.name.orEmpty()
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
        var components = 0

        fun isGold(x: Int, y: Int): Boolean {
            val color = bitmap.getPixel(x, y)
            val red = Color.red(color)
            val green = Color.green(color)
            val blue = Color.blue(color)
            return red >= 150 && green >= 95 && green <= 210 && blue <= 100 && red > blue * 2
        }

        for (y in 0 until height step 2) {
            for (x in 0 until width step 2) {
                val index = y * width + x
                if (visited[index] || !isGold(x, y)) continue
                val queue = ArrayDeque<Pair<Int, Int>>()
                queue.add(x to y)
                visited[index] = true
                var pixels = 0
                while (queue.isNotEmpty()) {
                    val (currentX, currentY) = queue.removeFirst()
                    pixels++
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
                if (pixels >= 20) components++
            }
        }
        return components.coerceIn(0, 12)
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
