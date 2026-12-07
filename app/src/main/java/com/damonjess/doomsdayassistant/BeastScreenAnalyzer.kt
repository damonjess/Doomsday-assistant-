package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Reads a Biochemical Beast page.
 *
 * The beast screen does not have a "Beast Info" banner: it prints the beast name directly above
 * the `Lv.N` badge and only shows the ATK/DEF/HP panel on its Attributes tab. The analyzer therefore
 * reads the name from the OCR lines immediately above the level badge instead of a fixed crop, and
 * still OCRs the stat panel region for layouts that display it.
 */
class BeastScreenAnalyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun analyze(bitmap: Bitmap, rawText: String): BeastCaptureParser.ParsedBeast {
        val extractor = ScreenRegionExtractor(bitmap)
        val regions = extractor.getBeastInfoRegions()
        fun regionText(name: String): String {
            val region = regions.firstOrNull { it.name == name } ?: return ""
            return ocr(extractor.crop(region))
        }

        val bannerText = nameBanner(readVisionText(bitmap))
        val statsText = listOf(regionText("beast_stats"), regionText("beast_skills"))
            .filter { it.isNotBlank() }
            .joinToString("\n")

        return BeastCaptureParser.parse(rawText, bannerText, statsText)
    }

    /** The lines directly above the level badge carry the beast name and any type label. */
    private fun nameBanner(vision: Text?): String {
        val lines = vision?.textBlocks
            ?.flatMap { block ->
                block.lines.mapNotNull { line -> line.boundingBox?.let { line.text.trim() to it } }
            }
            .orEmpty()
            .filter { (text, _) -> text.isNotBlank() }
        if (lines.isEmpty()) return ""

        val sorted = lines.sortedWith(compareBy({ it.second.top }, { it.second.left }))
        val levelIndex = sorted.indexOfFirst { (text, _) -> LEVEL_BADGE.containsMatchIn(text) }
        if (levelIndex < 0) return ""

        val start = (levelIndex - 2).coerceAtLeast(0)
        return sorted.subList(start, levelIndex + 1).joinToString("\n") { it.first }
    }

    private fun readVisionText(bitmap: Bitmap): Text? {
        var result: Text? = null
        val latch = CountDownLatch(1)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result = it; latch.countDown() }
            .addOnFailureListener { latch.countDown() }
        latch.await(5, TimeUnit.SECONDS)
        return result
    }

    private fun ocr(bitmap: Bitmap): String {
        var result = ""
        val latch = CountDownLatch(1)
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { result = it.text; latch.countDown() }
            .addOnFailureListener { latch.countDown() }
        latch.await(4, TimeUnit.SECONDS)
        return result
    }

    private companion object {
        val LEVEL_BADGE = Regex("""(?i)\b(?:lv|level)\.?\s*\d{1,3}\b""")
    }
}
