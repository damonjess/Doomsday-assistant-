package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Crops the parts of a Beast Info page that identify the beast, then parses them. */
class BeastScreenAnalyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    fun analyze(bitmap: Bitmap, rawText: String): BeastCaptureParser.ParsedBeast {
        val extractor = ScreenRegionExtractor(bitmap)
        val regions = extractor.getBeastInfoRegions()
        fun regionText(name: String): String {
            val region = regions.firstOrNull { it.name == name } ?: return ""
            return ocr(extractor.crop(region))
        }

        val bannerText = listOf(regionText("beast_name"), regionText("beast_type"))
            .filter { it.isNotBlank() }
            .joinToString("\n")
        val statsText = listOf(regionText("beast_stats"), regionText("beast_skills"))
            .filter { it.isNotBlank() }
            .joinToString("\n")

        return BeastCaptureParser.parse(rawText = rawText, topText = bannerText, statsText = statsText)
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
}
