package com.damonjess.doomsdayassistant

import android.graphics.Bitmap
import android.graphics.Rect
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.pow
import kotlin.math.sqrt

class InventoryAnalyzer {

    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    data class ScannedItem(
        val rawName: String,
        val durationMinutes: Long,
        val quantity: Int,
        val bounds: Rect
    ) {
        // Used for deduplication. Two items are considered the same if they have 
        // the same duration and quantity in sequential frames.
        val signature: String get() = "${durationMinutes}m_$quantity"
    }

    fun analyzeFrame(bitmap: Bitmap): List<ScannedItem> {
        var visionText: Text? = null
        val latch = CountDownLatch(1)
        
        recognizer.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { visionText = it; latch.countDown() }
            .addOnFailureListener { latch.countDown() }
        latch.await(3, TimeUnit.SECONDS)

        val blocks = visionText?.textBlocks ?: return emptyList()
        val allLines = blocks.flatMap { it.lines }

        val durationRegex = Regex("""\b(\d+)\s*([mhd])\b""", RegexOption.IGNORE_CASE)
        val quantityRegex = Regex("""(?:x|X)?\s*(\d{1,5})""")

        val foundDurations = mutableListOf<Pair<Long, Rect>>()
        val foundQuantities = mutableListOf<Pair<Int, Rect>>()

        // Step 1: Identify all durations and quantities on screen
        allLines.forEach { line ->
            val text = line.text.trim()
            val bounds = line.boundingBox ?: return@forEach

            val durationMatch = durationRegex.find(text)
            if (durationMatch != null) {
                val value = durationMatch.groupValues[1].toLongOrNull() ?: 0L
                val unit = durationMatch.groupValues[2].lowercase()
                val minutes = when (unit) {
                    "m" -> value
                    "h" -> value * 60
                    "d" -> value * 1440
                    else -> 0L
                }
                if (minutes > 0) foundDurations.add(minutes to bounds)
            } else {
                val qtyMatch = quantityRegex.find(text)
                // Filter out tiny numbers or random letters to avoid false quantities
                if (qtyMatch != null && text.length <= 6) {
                    val qty = qtyMatch.groupValues[1].toIntOrNull() ?: 0
                    if (qty > 0) foundQuantities.add(qty to bounds)
                }
            }
        }

        // Step 2: Pair them up based on spatial proximity (closest quantity to the duration label)
        val items = mutableListOf<ScannedItem>()
        val usedQuantities = mutableSetOf<Rect>()

        foundDurations.forEach { (minutes, durBounds) ->
            val closestQty = foundQuantities
                .filter { it.second !in usedQuantities }
                .minByOrNull { distance(durBounds, it.second) }

            // Ensure the quantity is reasonably close to the label (within ~300 pixels)
            if (closestQty != null && distance(durBounds, closestQty.second) < 300) {
                usedQuantities.add(closestQty.second)
                items.add(ScannedItem("${minutes}m Speedup", minutes, closestQty.first, durBounds))
            }
        }

        return items
    }

    private fun distance(r1: Rect, r2: Rect): Double {
        val dx = r1.centerX() - r2.centerX().toDouble()
        val dy = r1.centerY() - r2.centerY().toDouble()
        return sqrt(dx.pow(2) + dy.pow(2))
    }
}
